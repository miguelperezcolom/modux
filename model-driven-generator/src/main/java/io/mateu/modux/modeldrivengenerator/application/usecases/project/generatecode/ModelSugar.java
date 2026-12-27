package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.aggregate.vo.AggregateIdType;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.aggregate.vo.AggregatePersistenceType;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.ModelFieldValidationType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.application.usecases.workflow.Fusion;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CodeTableEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EntityEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldValidationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainPolicyEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProcessEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SagaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScheduledTriggerEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compact model elements desugared, for generation only, into the pieces the generator already knows
 * (the same doctrine as the flows: transient in the store, rolled back by the store's reload):
 * <ul>
 *   <li>a code table (X-03) becomes an aggregate with the code table's id, its model (code,
 *   description, active, sequence, the scope and its extra fields) and a unique key on the code
 *   (per scope), registered in its bounded context;</li>
 *   <li>a model with mixins (X-04) gets their fields merged in, in order, before its own;</li>
 *   <li>a {@code money} field whose {@code currencyField} the model does not have (X-07) gets that
 *   field, a three-letter text, right after it;</li>
 *   <li>a bounded context with feature switches (X-06) gets the FeatureSetting aggregate: one row
 *   per value set for a switch at a level (feature, level, owner, value), unique per
 *   (feature, level, owner), with its admin screen.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ModelSugar {

    final ModelStore repository;

    /** The fields every code table has, before its own. */
    public static final List<String> CODE_TABLE_FIELDS = List.of("code", "description", "active", "sequence");

    public void materialize() {
        materializeCodeTables();
        materializeMixins();
        materializeCurrencies();
        materializeFeatureSettings();
        materializeWorkflows();
        materializeRolePermissions();
    }

    /**
     * A process, and a saga made only of use cases, are workflows, and the engine runs them: the event
     * starts the workflow itself, so the subscription that started the saga has nothing left to do. A
     * saga with steps written by hand stays one, and its subscription runs it.
     */
    private void materializeWorkflows() {
        var known = new HashSet<String>();
        repository.findAllOfType(WorkflowEntity.class).forEach(w -> known.add(w.id()));
        repository.findAllOfType(ProcessEntity.class).stream().filter(p -> !known.contains(p.id()) && p.steps() != null && !p.steps().isEmpty())
                .forEach(p -> repository.putTransient(Fusion.workflowOf(p)));
        var fused = new HashSet<String>();
        for (var saga : repository.findAllOfType(SagaEntity.class)) {
            if (known.contains(saga.id()) || !Fusion.runs(saga)) continue;
            var workflow = Fusion.workflowOf(saga, repository);
            // the subscription names the event; the saga, by an id that may be of the one a flow would have made
            if (eventNamed(workflow.triggerEvent()).isEmpty()) {
                workflow = workflow.toBuilder().triggerEvent(repository.findAllOfType(SubscriptionEntity.class).stream()
                        .filter(x -> starts(x, saga.id())).map(SubscriptionEntity::eventName).findFirst().orElse(workflow.triggerEvent())).build();
            }
            if (workflow.triggerEvent() == null) continue;
            repository.putTransient(workflow);
            fused.add(saga.id());
        }
        if (fused.isEmpty()) return;
        var idle = new HashSet<String>();
        for (var x : repository.findAllOfType(SubscriptionEntity.class)) {
            if (fused.stream().noneMatch(id -> starts(x, id))) continue;
            var left = x.actions().stream().filter(a -> a.sagaId() == null || !fused.contains(a.sagaId())).toList();
            if (left.isEmpty()) idle.add(x.id());
            else repository.putTransient(x.toBuilder().actions(left).build());
        }
        for (var context : repository.findAllOfType(BoundedContextEntity.class)) {
            repository.putTransient(context.toBuilder().sagaIds(without(context.sagaIds(), fused))
                    .subscriptionIds(without(context.subscriptionIds(), idle)).build());
        }
    }

    private java.util.Optional<DomainEventEntity> eventNamed(String name) {
        return repository.findAllOfType(DomainEventEntity.class).stream().filter(e -> e.name() != null && e.name().equals(name)).findFirst();
    }

    private static boolean starts(SubscriptionEntity subscription, String sagaId) {
        return subscription.actions() != null && subscription.actions().stream().anyMatch(a -> sagaId.equals(a.sagaId()));
    }

    private static List<String> without(List<String> ids, Set<String> gone) {
        return ids == null ? null : ids.stream().filter(id -> !gone.contains(id)).toList();
    }

    /**
     * What a role says it may run ({@code allowedUseCaseIds}, drawn from the actor to the use case)
     * is the same permission as naming the role in the use case ({@code allowedRoles}): both end up
     * there. A use case that only roles named and that also runs on its own (a workflow, a schedule,
     * a subscription, a policy, an agent) keeps letting the system in. A role named by its id is its name.
     * An actor who does not sign in is no role: what only they use is public.
     */
    private void materializeRolePermissions() {
        var actors = repository.findAllOfType(RoleEntity.class);
        if (actors.isEmpty()) return;
        var roles = actors.stream().filter(r -> !r.anonymous()).toList();
        var onItsOwn = ranByTheSystem();
        for (var useCase : repository.findAllOfType(UseCaseEntity.class)) {
            var said = useCase.allowedRoles() == null ? List.<String>of() : useCase.allowedRoles();
            var allowed = new LinkedHashSet<String>();
            for (var name : said) {
                var byId = roles.stream().noneMatch(r -> name.equals(r.name()))
                        ? roles.stream().filter(r -> r.id().equals(name) && r.name() != null && !r.name().isBlank()).findFirst() : java.util.Optional.<RoleEntity>empty();
                allowed.add(byId.map(RoleEntity::name).orElse(name));
            }
            roles.stream().filter(r -> r.allowedUseCaseIds().contains(useCase.id()) && r.name() != null && !r.name().isBlank())
                    .forEach(r -> allowed.add(r.name()));
            if (said.isEmpty() && !allowed.isEmpty() && onItsOwn.contains(useCase.id())) allowed.add("SYSTEM");
            // used by who does not sign in, and kept for nobody: it is public. One kept for a role stays so.
            if (allowed.isEmpty() && !useCase.publicAccess()
                    && actors.stream().anyMatch(a -> a.anonymous() && a.allowedUseCaseIds().contains(useCase.id()))) {
                repository.putTransient(useCase.toBuilder().publicAccess(true).build());
            }
            if (!List.copyOf(allowed).equals(said)) {
                repository.putTransient(useCase.toBuilder().allowedRoles(List.copyOf(allowed)).build());
            }
        }
    }

    /** The use cases nobody signed in runs, and those they run in turn. */
    private Set<String> ranByTheSystem() {
        var ids = new LinkedHashSet<String>();
        repository.findAllOfType(WorkflowEntity.class).stream().flatMap(w -> w.steps().stream()).forEach(st -> {
            ids.add(st.targetUseCaseId());
            ids.add(st.compensationUseCaseId());
        });
        repository.findAllOfType(ScheduledTriggerEntity.class).forEach(t -> ids.add(t.useCaseId()));
        // an agent calls them as the system
        repository.findAllOfType(AiAgentEntity.class).stream().filter(a -> a.allowedUseCaseIds() != null)
                .forEach(a -> ids.addAll(a.allowedUseCaseIds()));
        repository.findAllOfType(DomainPolicyEntity.class).forEach(d -> ids.add(d.useCaseId()));
        repository.findAllOfType(SubscriptionEntity.class).stream().filter(x -> x.actions() != null)
                .flatMap(x -> x.actions().stream()).forEach(a -> ids.add(a.useCaseId()));
        var useCases = repository.findAllOfType(UseCaseEntity.class);
        useCases.stream().filter(UseCaseEntity::exposedAsAsync).forEach(u -> ids.add(u.id()));
        for (var grown = true; grown; ) {
            grown = false;
            for (var u : useCases) {
                if (!ids.contains(u.id()) || u.steps() == null) continue;
                for (var step : u.steps()) if (step.useCaseId() != null) grown |= ids.add(step.useCaseId());
            }
        }
        return ids;
    }

    /** The id of the FeatureSetting aggregate of a bounded context (X-06). */
    public static String featureSettingsIdOf(String boundedContextId) {
        return "feature-settings-" + boundedContextId;
    }

    /** Whether this aggregate id is a context's FeatureSetting table. */
    public boolean isFeatureSettings(String aggregateId) {
        return aggregateId != null && aggregateId.startsWith("feature-settings-")
                && repository.findById(aggregateId.substring("feature-settings-".length()), BoundedContextEntity.class).isPresent();
    }

    /** The feature switches a bounded context owns. */
    public List<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FeatureSwitchEntity> featuresOf(String boundedContextId) {
        return repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FeatureSwitchEntity.class).stream()
                .filter(f -> f.name() != null && !f.name().isBlank() && boundedContextId != null
                        && boundedContextId.equals(f.boundedContextId()))
                .toList();
    }

    private void materializeFeatureSettings() {
        for (var bc : repository.findAllOfType(BoundedContextEntity.class)) {
            if (featuresOf(bc.id()).isEmpty()) continue;
            var id = featureSettingsIdOf(bc.id());
            if (repository.findById(id, AggregateEntity.class).isPresent()) continue;
            var modelId = "model-" + id;
            var required = (java.util.function.Function<String, List<ModelFieldValidationEntity>>) name ->
                    List.of(new ModelFieldValidationEntity("v-" + id + "-" + name, ModelFieldValidationType.NotEmpty, null));
            var fields = List.of(
                    setting(id, "feature", "Feature", 1, required.apply("feature")),
                    setting(id, "level", "Level (GLOBAL, GROUP, UNIT, USER)", 2, List.of(
                            new ModelFieldValidationEntity("v-" + id + "-level", ModelFieldValidationType.NotEmpty, null),
                            new ModelFieldValidationEntity("v-" + id + "-level-p", ModelFieldValidationType.Pattern, "GLOBAL|GROUP|UNIT|USER"))),
                    setting(id, "owner", "Group, unit or user", 3, List.of()),
                    setting(id, "value", "Value", 4, List.of()));
            repository.putTransient(new ModelEntity(modelId, "FeatureSetting", fields, List.of(), bc.projectId()));
            var slug = bc.name() == null ? "context" : bc.name().toLowerCase().replaceAll("[^a-z0-9]", "");
            repository.putTransient(AggregateEntity.builder()
                    .id(id)
                    .name("FeatureSetting")
                    .modelId(modelId)
                    .tableName(slug + "_feature_setting")
                    .persistenceType(AggregatePersistenceType.JPA)
                    .idType(AggregateIdType.LONG)
                    .title("Feature settings")
                    .description("The values feature switches take per level: the most specific one wins (user, unit, group, global).")
                    .projectId(bc.projectId())
                    .operations(List.of())
                    .invariants(List.of())
                    .valueObjectIds(List.of())
                    .decisionIds(List.of())
                    .uniqueKeys(List.of(List.of("feature", "level", "owner")))
                    .build());
            var aggregateIds = new ArrayList<>(bc.aggregateIds() != null ? bc.aggregateIds() : List.<String>of());
            if (!aggregateIds.contains(id)) aggregateIds.add(id);
            repository.putTransient(bc.toBuilder().aggregateIds(aggregateIds).build());
        }
    }

    private static ModelFieldEntity setting(String id, String name, String label, int priority,
                                            List<ModelFieldValidationEntity> validations) {
        return new ModelFieldEntity("f-" + id + "-" + name, name, true, FieldDataType.string, null, false, null,
                validations, null, null, label, priority, "feature".equals(name) ? Boolean.TRUE : null,
                null, null, null, null, null, null, null);
    }

    /** Whether this aggregate id is a code table's (it has a list-of-values endpoint). */
    public boolean isCodeTable(String aggregateId) {
        return aggregateId != null && repository.findById(aggregateId, CodeTableEntity.class).isPresent();
    }

    /** The code tables of a bounded context. */
    public List<CodeTableEntity> codeTablesOf(String boundedContextId) {
        return repository.findAllOfType(CodeTableEntity.class).stream()
                .filter(ct -> boundedContextId != null && boundedContextId.equals(ct.boundedContextId()))
                .toList();
    }

    public static String modelIdOf(CodeTableEntity codeTable) {
        return "model-" + codeTable.id();
    }

    private void materializeCodeTables() {
        var byContext = new LinkedHashMap<String, List<String>>();
        var translationsByContext = new LinkedHashMap<String, List<String>>();
        for (var ct : repository.findAllOfType(CodeTableEntity.class)) {
            if (ct.name() == null || ct.name().isBlank()) continue;
            if (repository.findById(ct.id(), AggregateEntity.class).isPresent()) {
                log.warn("Code table {}: an aggregate already has its id; skipped", ct.id());
                continue;
            }
            var scoped = Boolean.TRUE.equals(ct.scoped());
            var fields = new ArrayList<ModelFieldEntity>();
            if (scoped) fields.add(field(ct, "scopeId", FieldDataType.string, "Scope", null, true));
            fields.add(field(ct, "code", FieldDataType.string, "Code", 1, true).withReadOnly(null));
            fields.add(field(ct, "description", FieldDataType.string, "Description", 2, true));
            fields.add(field(ct, "active", FieldDataType.bool, "Active", 3, false));
            fields.add(field(ct, "sequence", FieldDataType.integer, "Sequence", 4, false));
            var own = new HashSet<String>();
            fields.forEach(f -> own.add(f.name()));
            for (var extra : ct.fields()) {
                if (extra != null && extra.name() != null && own.add(extra.name())) fields.add(extra);
            }
            if (Boolean.TRUE.equals(ct.translatable()) && own.add("translations")) {
                // translatable description (X-20): its translations are child rows of each code
                var entityId = translationsEntityIdOf(ct);
                var translationModelId = "model-" + entityId;
                repository.putTransient(new ModelEntity(translationModelId, ct.name() + "Translation", List.of(
                        new ModelFieldEntity("f-" + entityId + "-locale", "locale", true, FieldDataType.string, null, false, null,
                                List.of(new ModelFieldValidationEntity("v-" + entityId + "-locale", ModelFieldValidationType.NotEmpty, null)),
                                null, null, "Language", 1, null, null, null, null, null, null, null, null),
                        new ModelFieldEntity("f-" + entityId + "-description", "description", true, FieldDataType.string, null, false, null,
                                List.of(new ModelFieldValidationEntity("v-" + entityId + "-description", ModelFieldValidationType.NotEmpty, null)),
                                null, null, "Description", 2, null, null, null, null, null, null, null, null)),
                        List.of(), ct.projectId()));
                repository.putTransient(new EntityEntity(entityId, ct.name() + "Translation", translationModelId, ct.id(), true,
                        ct.projectId(), "The descriptions of a " + ct.name() + " code in other languages."));
                fields.add(new ModelFieldEntity("f-" + ct.id() + "-translations", "translations", false, null, null, false, null,
                        List.of(), null, null, "Translations", 5, null, null, entityId, Boolean.TRUE, null, null, null, null));
                if (ct.boundedContextId() != null) {
                    translationsByContext.computeIfAbsent(ct.boundedContextId(), k -> new ArrayList<>()).add(entityId);
                }
            }
            repository.putTransient(new ModelEntity(modelIdOf(ct), ct.name(), fields, List.of(), ct.projectId(),
                    ct.mixinModelIds()));
            repository.putTransient(AggregateEntity.builder()
                    .id(ct.id())
                    .name(ct.name())
                    .modelId(modelIdOf(ct))
                    .persistenceType(AggregatePersistenceType.JPA)
                    .idType(AggregateIdType.LONG)
                    .title(ct.title())
                    .description(ct.description())
                    .projectId(ct.projectId())
                    .operations(List.of())
                    .invariants(List.of())
                    .valueObjectIds(List.of())
                    .decisionIds(List.of())
                    .uniqueKeys(List.of(scoped ? List.of("scopeId", "code") : List.of("code")))
                    .build());
            if (ct.boundedContextId() != null) {
                byContext.computeIfAbsent(ct.boundedContextId(), k -> new ArrayList<>()).add(ct.id());
            } else {
                log.warn("Code table {} has no boundedContextId: nothing generates it", ct.id());
            }
        }
        byContext.forEach((bcId, ids) -> repository.findById(bcId, BoundedContextEntity.class).ifPresent(bc -> {
            var aggregateIds = new ArrayList<>(bc.aggregateIds() != null ? bc.aggregateIds() : List.<String>of());
            ids.stream().filter(id -> !aggregateIds.contains(id)).forEach(aggregateIds::add);
            var entityIds = new ArrayList<>(bc.entityIds() != null ? bc.entityIds() : List.<String>of());
            translationsByContext.getOrDefault(bcId, List.of()).stream().filter(id -> !entityIds.contains(id)).forEach(entityIds::add);
            repository.putTransient(bc.toBuilder().aggregateIds(aggregateIds).entityIds(entityIds).build());
        }));
    }

    /** The id of the child entity holding a translatable code table's translations (X-20). */
    public static String translationsEntityIdOf(CodeTableEntity codeTable) {
        return "ent-" + codeTable.id() + "-translation";
    }

    private static ModelFieldEntity field(CodeTableEntity ct, String name, FieldDataType type, String label,
                                          Integer priority, boolean required) {
        var validations = required
                ? List.of(new ModelFieldValidationEntity("v-" + ct.id() + "-" + name,
                        type == FieldDataType.string ? ModelFieldValidationType.NotEmpty : ModelFieldValidationType.NotNull, null))
                : List.<ModelFieldValidationEntity>of();
        return new ModelFieldEntity("f-" + ct.id() + "-" + name, name, true, type, null, false, null, validations,
                null, null, label, priority, "code".equals(name) && !Boolean.TRUE.equals(ct.scoped()) ? Boolean.TRUE : null,
                null, null, null, null, null, null, null);
    }

    private void materializeMixins() {
        var models = repository.findAllOfType(ModelEntity.class);
        var byId = new LinkedHashMap<String, ModelEntity>();
        models.forEach(m -> byId.put(m.id(), m));
        for (var model : models) {
            if (model.mixinModelIds().isEmpty()) continue;
            var merged = mergedFields(model, byId, new HashSet<>());
            repository.putTransient(new ModelEntity(model.id(), model.name(), merged, model.validations(),
                    model.projectId(), model.mixinModelIds()));
        }
    }

    private void materializeCurrencies() {
        for (var model : repository.findAllOfType(ModelEntity.class)) {
            if (model.fields() == null || model.fields().stream().noneMatch(MoneyFields::needsCompanion)) continue;
            var names = new HashSet<String>();
            model.fields().forEach(f -> names.add(f.name()));
            var fields = new ArrayList<ModelFieldEntity>();
            for (var f : model.fields()) {
                fields.add(f);
                if (MoneyFields.needsCompanion(f) && names.add(f.currencyField().trim())) {
                    fields.add(MoneyFields.companion(f));
                }
            }
            repository.putTransient(new ModelEntity(model.id(), model.name(), fields, model.validations(),
                    model.projectId(), model.mixinModelIds()));
        }
    }

    /** The mixins' fields (recursively, in order) then the model's own; a name repeated later wins. */
    public static List<ModelFieldEntity> mergedFields(ModelEntity model, Map<String, ModelEntity> byId, Set<String> visiting) {
        if (!visiting.add(model.id())) {
            log.warn("Model {}: its mixins form a cycle; the repeated one is ignored", model.id());
            return List.of();
        }
        var fields = new LinkedHashMap<String, ModelFieldEntity>();
        for (var mixinId : model.mixinModelIds()) {
            var mixin = byId.get(mixinId);
            if (mixin == null) {
                log.warn("Model {}: mixin {} does not exist", model.id(), mixinId);
                continue;
            }
            for (var f : mergedFields(mixin, byId, visiting)) fields.put(f.name(), f);
        }
        for (var f : model.fields() != null ? model.fields() : List.<ModelFieldEntity>of()) {
            // a field of its own replaces the mixin's in place
            fields.put(f.name(), f);
        }
        visiting.remove(model.id());
        return new ArrayList<>(fields.values());
    }
}
