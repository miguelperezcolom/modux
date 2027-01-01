package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.WireEvent;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton.BatonCatalogue;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton.BatonPolicy;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas;
import com.google.googlejavaformat.java.Formatter;
import io.mateu.modux.modeldrivengenerator.application.out.query.dtos.FieldValueSettingDto;
import io.mateu.modux.modeldrivengenerator.application.out.query.dtos.OperationDto;
import io.mateu.modux.modeldrivengenerator.application.usecases.flow.expand.AggregateStateProjections;
import io.mateu.modux.modeldrivengenerator.application.usecases.flow.expand.FlowStoreMaterializer;
import io.mateu.modux.modeldrivengenerator.application.usecases.page.PageBinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ModuleTopology;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ServiceTarget;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProxyApiEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.ci.GeneratedCi;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.LifecycleTransitionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModuleEntity;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.operation.vo.OperationType;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.page.vo.PageType;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.DbMigrationTool;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationBodyDesugar;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BusinessRuleEntity;
import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.usecase.vo.UseCaseStepType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ComponentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EntityEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemUseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.IntegrationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryOperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReadModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EnumEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.PageEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SagaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowGatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SagaStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScheduledTriggerEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.IdentityProviderEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiAdapterEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UrlEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEnvironmentConfigEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiMenuItemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiShellEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiComponentNodeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ValueObjectEntity;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.StringWriter;
import java.nio.file.StandardCopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.mateu.modux.modeldrivengenerator.domain.shared.Json;
import static io.mateu.modux.modeldrivengenerator.domain.shared.Json.*;

@Service
@Repository
@RequiredArgsConstructor
@Slf4j
public class GenerateCodeUseCase {

    /** The model as stored. */
    final ModelStore store;
    /** The model as the generator sees it: a dateRange field is its two dates (X-09). */
    private final ModelStore repository = DateRanges.expanding(this::rawStore);

    private ModelStore rawStore() {
        return store;
    }
    final io.mateu.modux.modeldrivengenerator.application.usecases.project.registry.ImageRegistryResolver imageRegistryResolver;
    final FlowStoreMaterializer flowStoreMaterializer;
    final io.mateu.modux.modeldrivengenerator.application.usecases.model.view.ResolveViewClosureUseCase resolveViewClosureUseCase;
    /** Which workflow a loose gateway belongs to — a gateway becomes a step of that definition. */
    final io.mateu.modux.modeldrivengenerator.infra.out.persistence.WorkflowGatewayGraph workflowGraph;
    /** Code tables and model mixins, desugared for generation (X-03, X-04). */
    final ModelSugar modelSugar;
    /** Contents (files, images, videos) kept in a content store. */
    final ContentSupport contentSupport;
    /** The model's lint: the IDP catalogue's governance scorecards (idp-catalog.md, v3). */
    final io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService modelLintService;

    // when generating a view slice, only element ids in this set are emitted (null = full project)
    private java.util.Set<String> generationScope;

    // generated-zone integrity: hashes of files generated this run vs. the previous run's manifest
    private Path generationRoot;
    private Map<String, String> previousManifest = Map.of();
    private final Map<String, String> currentManifest = new HashMap<>();

    public void handle(GenerateCodeCommand command) {
        // Desugar high-level flow intents into structural pieces in the store so the rest of the
        // generator picks them up like hand-declared ones; rolled back afterwards (flows stay the
        // single source of truth on disk).
        try {
            derived = true;
            flowStoreMaterializer.materialize();
            modelSugar.materialize();
            materializeWorkflowEvents();
            deprecatedIds = null;
            currentManifest.clear();
            try {
                generate(command);
            } catch (Exception failure) {
                recoverManifest(failure);
                throw failure;
            }
        } finally {
            derived = false;
            flowStoreMaterializer.restore();
        }
    }

    /** Whether the store holds what a generation derives from the model: the lint runs inside one too. */
    private boolean derived;

    /**
     * Fields the generated code would leave empty because nothing gives them a value.
     *
     * @param target what they belong to, in words: «the event BookingConfirmed»
     * @param required whether somebody misses them for sure: a field its owner declares optional is not
     * @param near what is at hand under a similar name, by field: most likely the one that was meant
     * @param fixes the models that could bring each one: the command, the message, an event it hears
     */
    public record FieldGap(String elementType, String elementId, String elementName, String target,
                           List<String> fields, boolean required, Map<String, String> near,
                           List<io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding.Fix> fixes) {}

    /**
     * What has no origin in the whole model, by the same resolution the code is written with: what an
     * event, an answer or a call to another system says, what a message brings a use case, and what the
     * events leave in a read model. An element that cannot be resolved (a broken reference, which has
     * its own finding) is left out.
     */
    public List<FieldGap> fieldGaps() {
        return resolved(this::collectFieldGaps);
    }

    /** A guard that is not in the language of comparisons: its transition would always be taken. */
    public record UnreadableGuard(String aggregateId, String aggregateName, String transitionId, String guard) {}

    public List<UnreadableGuard> unreadableGuards() {
        return resolved(() -> {
            var out = new ArrayList<UnreadableGuard>();
            for (var a : repository.findAllOfType(AggregateEntity.class)) {
                if (a.lifecycle() == null) continue;
                for (var t : a.lifecycle().transitions()) {
                    if (blank(t.guard()) || blank(t.operationId())) continue;
                    if (InvariantExpression.toJava(t.guard().trim(), guardTypesOf(a, t.operationId())).isEmpty()) {
                        out.add(new UnreadableGuard(a.id(), a.name(), t.id(), t.guard()));
                    }
                }
            }
            return out;
        });
    }

    /** With the flows and the sugar derived into the store, and taken out again. */
    private <T> List<T> resolved(java.util.function.Supplier<List<T>> what) {
        if (derived) return what.get();
        var project = currentProject;
        try {
            flowStoreMaterializer.materialize();
            modelSugar.materialize();
            materializeWorkflowEvents();
            currentProject = repository.findAllOfType(ProjectEntity.class).stream().findFirst().orElse(null);
            return currentProject == null ? List.of() : what.get();
        } finally {
            currentProject = project;
            flowStoreMaterializer.restore();
        }
    }

    private List<FieldGap> collectFieldGaps() {
        var gaps = new ArrayList<FieldGap>();
        // what the events leave in each read model, whichever projection hears them
        var fed = new java.util.LinkedHashMap<String, Set<String>>();
        var fedBy = new HashMap<String, ProjectionEntity>();
        var hears = new HashMap<String, Set<String>>();
        for (var context : repository.findAllOfType(BoundedContextEntity.class)) {
            each(context.useCaseIds(), UseCaseEntity.class, useCase -> useCaseGaps(context, useCase, gaps));
            each(context.subscriptionIds(), SubscriptionEntity.class, subscription -> subscriptionGaps(context, subscription, gaps));
            each(context.projectionIds(), ProjectionEntity.class, projection -> {
                if (projection.readModelId() == null) return;
                var brought = broughtBy(context, projection);
                fedBy.putIfAbsent(projection.readModelId(), projection);
                hears.computeIfAbsent(projection.readModelId(), k -> new java.util.LinkedHashSet<>()).addAll(modelsHeardBy(projection));
                // null: filled in another way, or by something the model does not describe
                if (brought == null) fed.put(projection.readModelId(), null);
                else if (!fed.containsKey(projection.readModelId())) fed.put(projection.readModelId(), new HashSet<>(brought));
                else if (fed.get(projection.readModelId()) != null) fed.get(projection.readModelId()).addAll(brought);
            });
        }
        fed.forEach((readModelId, brought) -> {
            var readModel = repository.findById(readModelId, ReadModelEntity.class).orElse(null);
            if (brought == null || readModel == null || blank(readModel.modelId())) return;
            var fields = rowModelOf(readModel.modelId()).map(ModelEntity::fields).orElse(List.of());
            var missing = fields.stream()
                    .map(ModelFieldEntity::name).filter(n -> !"id".equals(n) && !brought.contains(n)).toList();
            var projection = fedBy.get(readModelId);
            addGap(gaps, "ProjectionEntity", projection.id(), projection.name(), "the read model " + readModel.name(), missing, true, brought,
                    fields, hears.get(readModelId));
        });
        return gaps;
    }

    private <T> void each(List<String> ids, Class<T> type, java.util.function.Consumer<T> what) {
        for (var id : ids == null ? List.<String>of() : ids) {
            try {
                repository.findById(id, type).ifPresent(what);
            } catch (RuntimeException e) {
                log.debug("{} '{}' cannot be resolved: its fields are not checked ({})", type.getSimpleName(), id, e.toString());
            }
        }
    }

    private void useCaseGaps(BoundedContextEntity context, UseCaseEntity useCase, List<FieldGap> gaps) {
        var trio = crudTrioOf(context, useCase);
        if (trio != null) {
            var event = trioEventOf(useCase);
            if (event == null) return;
            var brings = trioBrings(trio, aggregateToMap(trio.aggregate()));
            useCaseGaps(useCase, "the event " + event.name(), trioEventArgs(event, brings), true, brings, fieldsOf(payloadModelOf(event)),
                    // its command is made of the aggregate's fields; one that deletes brings only the id
                    "delete".equals(trio.role()) ? null : trio.aggregate().modelId(), gaps);
            return;
        }
        // nothing says yet what it does
        if (useCase.steps() == null || useCase.steps().isEmpty()) return;
        var resolved = enrichUseCaseMap(useCase);
        for (var s : asList(resolved.get("steps"))) {
            var step = (Map<?, ?>) s;
            var type = String.valueOf(step.get("type"));
            if ("PublishDomainEvent".equals(type) && step.get("domainEvent") instanceof Map<?, ?> event) {
                useCaseGaps(useCase, "the event " + event.get("name"), asList(step.get("argFields")), true, namesIn(step.get("atHand")),
                        repository.findById(String.valueOf(event.get("id")), DomainEventEntity.class).map(e -> fieldsOf(payloadModelOf(e))).orElse(List.of()),
                        useCase.inputModelId(), gaps);
            } else if ("CallGateway".equals(type) && step.get("gatewayOperation") instanceof Map<?, ?> operation) {
                useCaseGaps(useCase, "the call to " + operation.get("name"), asList(step.get("argFields")), false, namesIn(step.get("atHand")),
                        fieldsOf((String) operation.get("inputModelId")), useCase.inputModelId(), gaps);
            } else if ("CallRemoteUseCase".equals(type) && step.get("remote") instanceof Map<?, ?> remote) {
                useCaseGaps(useCase, "the call to " + remote.get("className"), asList(remote.get("request")), false,
                        fieldsOf(useCase.inputModelId()).stream().map(ModelFieldEntity::name).collect(java.util.stream.Collectors.toSet()),
                        step.get("useCase") instanceof Map<?, ?> callee && callee.get("id") != null
                                ? repository.findById(String.valueOf(callee.get("id")), UseCaseEntity.class).map(c -> fieldsOf(c.inputModelId())).orElse(List.of()) : List.of(),
                        useCase.inputModelId(), gaps);
            }
        }
        // The PostgreSQL command protocol supplies the receipt, unlike a field mapping.
        if (useCase.idempotencyEnabled() && hasDurableReceipt(context, useCase)) return;
        addGap(gaps, "UseCaseEntity", useCase.id(), useCase.name(), "its answer", namesIn(resolved.get("resultMissing")).stream().toList(),
                true, namesIn(resolved.get("atHand")), fieldsOf(useCase.outputModelId()), java.util.Collections.singleton(useCase.inputModelId()));
    }

    private boolean hasDurableReceipt(BoundedContextEntity context, UseCaseEntity command) {
        boolean supplied = false;
        for (var service : repository.findAllOfType(ServiceEntity.class)) {
            try {
                var units = deployedUnits(service);
                if (units.stream().noneMatch(u -> context.id().equals(u.id()) && u.useCaseIds() != null
                        && u.useCaseIds().contains(command.id()))) continue;
                if (!PortableDurability.enabled(service)
                        || ServiceTarget.of(service).status() != ServiceTarget.Status.EXPERIMENTAL) return false;
                PortableService.plan(store, service, serviceName(service), units);
                supplied = true;
            } catch (IllegalArgumentException incomplete) {
                return false;
            }
        }
        return supplied;
    }

    /** The arguments nothing gives a value to; of a call, the required ones apart from the optional. */
    private void useCaseGaps(UseCaseEntity useCase, String target, List<?> args, boolean allRequired, Set<String> atHand,
                             List<ModelFieldEntity> fields, String commandModelId, List<FieldGap> gaps) {
        for (var required : List.of(true, false)) {
            var missing = args.stream().map(a -> (Map<?, ?>) a)
                    .filter(a -> !Boolean.TRUE.equals(a.get("matched")) && (a.get("expr") == null || "null".equals(a.get("expr"))))
                    .filter(a -> (allRequired || Boolean.TRUE.equals(a.get("required"))) == required)
                    .map(a -> String.valueOf(a.get("name"))).toList();
            addGap(gaps, "UseCaseEntity", useCase.id(), useCase.name(), target, missing, required, atHand, fields,
                    java.util.Collections.singleton(commandModelId));
        }
    }

    private void subscriptionGaps(BoundedContextEntity context, SubscriptionEntity subscription, List<FieldGap> gaps) {
        var payloadModelId = payloadModelIdOf(subscription, capturedTable(subscription.externalTableId()));
        var payload = fieldsOf(payloadModelId).stream()
                .map(ModelFieldEntity::name).collect(java.util.stream.Collectors.toSet());
        if (payload.isEmpty() || subscription.actions() == null) return;
        for (var action : subscription.actions()) {
            if (action.type() == null || !"CallUseCase".equals(action.type().name()) || action.useCaseId() == null) continue;
            var useCase = repository.findById(action.useCaseId(), UseCaseEntity.class).orElse(null);
            if (useCase == null) continue;
            var translated = arriving(currentProject, context, action.modelMappingId());
            for (var required : List.of(true, false)) {
                var missing = fieldsOf(useCase.inputModelId()).stream()
                        .filter(f -> !arrives(f.name(), payload, translated) && mandatory(f) == required)
                        .map(ModelFieldEntity::name).toList();
                addGap(gaps, "SubscriptionEntity", subscription.id(), subscription.name(), "the use case " + useCase.name(), missing, required, payload,
                        fieldsOf(useCase.inputModelId()), Set.of(payloadModelId));
            }
        }
    }

    /** The fields its events bring a projection, or null when it is not (only) events that fill it. */
    private Set<String> broughtBy(BoundedContextEntity context, ProjectionEntity projection) {
        if (projection.counter() != null || pollSourceOf(projection) != null || projection.handlers() == null) return null;
        var brought = new HashSet<String>();
        for (var handler : projection.handlers()) {
            if (handler.type() != null && "Delete".equals(handler.type().name())) continue;
            var payload = handler.domainEventId() == null ? List.<ModelFieldEntity>of()
                    : repository.findById(handler.domainEventId(), DomainEventEntity.class).map(e -> fieldsOf(e.modelId())).orElse(List.of());
            if (payload.isEmpty()) return null;
            payload.forEach(f -> brought.add(f.name()));
            var translated = arriving(currentProject, context, handler.modelMappingId());
            if (translated.isEmpty()) continue;
            if (((ModelMappingEntity) translated.get().get("mapping")).hasCustomPart()) return null;
            brought.addAll(namesIn(translated.get().get("filled")));
        }
        return brought.isEmpty() ? null : brought;
    }

    /** The models of the events a projection hears, but the ones that only delete. */
    private List<String> modelsHeardBy(ProjectionEntity projection) {
        return (projection.handlers() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectionEventHandlerEntity>of() : projection.handlers()).stream()
                .filter(h -> h.domainEventId() != null && (h.type() == null || !"Delete".equals(h.type().name())))
                .map(h -> repository.findById(h.domainEventId(), DomainEventEntity.class).map(DomainEventEntity::modelId).orElse(null))
                .filter(java.util.Objects::nonNull).toList();
    }

    private void addGap(List<FieldGap> gaps, String type, String id, String name, String target, List<String> missing,
                        boolean required, Set<String> atHand, List<ModelFieldEntity> fields, java.util.Collection<String> sources) {
        if (missing.isEmpty()) return;
        var near = new java.util.LinkedHashMap<String, String>();
        for (var field : missing) {
            var wanted = normalizedName(field);
            atHand.stream().sorted().filter(n -> {
                var has = normalizedName(n);
                return has.equals(wanted) || Math.min(has.length(), wanted.length()) >= 4
                        && (has.endsWith(wanted) || wanted.endsWith(has) || has.startsWith(wanted) || wanted.startsWith(has));
            }).findFirst().ifPresent(n -> near.put(field, n));
        }
        // a plain value can be added as it is; what holds other things (a list, an enum) is for a person to say
        var fixes = missing.stream().flatMap(n -> fields.stream().filter(f -> n.equals(f.name()) && f.basicType() && !f.isEnum()
                        && f.type() != null && f.type() != FieldDataType.array).limit(1))
                .flatMap(f -> sources.stream().filter(java.util.Objects::nonNull)
                        .map(s -> repository.findById(s, ModelEntity.class).orElse(null)).filter(java.util.Objects::nonNull)
                        .filter(m -> m.fields() == null || m.fields().stream().noneMatch(x -> f.name().equals(x.name())))
                        .map(m -> new io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding.Fix(f.name(), f.type().name(), m.id(), m.name())))
                .toList();
        gaps.add(new FieldGap(type, id, name, target, missing, required, near, fixes));
    }

    private static Set<String> namesIn(Object names) {
        return names instanceof java.util.Collection<?> c ? c.stream().map(String::valueOf).collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new)) : Set.of();
    }

    private static Set<String> namesAtHand(List<PipelineValue> values) {
        return values.stream().flatMap(v -> v.fields().stream()).collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    /** Whether what arrives fills that field: it brings one of that name, or its mapping gives it. */
    private static boolean arrives(String field, Set<String> payload, java.util.Optional<Map<String, Object>> translated) {
        return payload.contains(field) || translated.isPresent() && (((Set<?>) translated.get().get("filled")).contains(field)
                || ((ModelMappingEntity) translated.get().get("mapping")).hasCustomPart());
    }

    private static boolean mandatory(ModelFieldEntity f) {
        return f.validations() != null && f.validations().stream()
                .anyMatch(v -> List.of("NotNull", "NotEmpty", "NotBlank").contains(String.valueOf(v.type())));
    }

    /** The model of what a subscription hears: the one it says or, of a table, what a row of it is. */
    private static String payloadModelIdOf(SubscriptionEntity subscription, Map<String, Object> table) {
        return subscription.inputModelId() != null && !subscription.inputModelId().isBlank() ? subscription.inputModelId()
                : table == null ? null : (String) table.get("modelId");
    }

    /** Whether an element should be generated: always when not scoped, else only if in the view closure. */
    private boolean inScope(String id) {
        return generationScope == null || generationScope.contains(id);
    }

    /** The project being generated: what aggregate-level decisions (its scope) read. */
    private ProjectEntity currentProject;

    /**
     * The browsable IDP catalogue (docs/design/idp-catalog.md): its folder, compose service, image
     * and gateway route. Not {@code catalog}: a service of that name is common and would share it.
     */
    static final String CATALOG_APP = "idp-catalog";
    static final int CATALOG_APP_PORT = 8099;

    /** Whether this run writes the catalogue app: the shell's menu, compose, k8s and up.sh include it. */
    private boolean catalogApp;

    private void generate(GenerateCodeCommand command) {

        var stored = repository.findById(command.projectId(), ProjectEntity.class).orElseThrow();
        // honor an explicit output path from the command (e.g. CLI), overriding the stored one;
        // a leading ~ is the user's home (Path.of would create a LITERAL «~» directory)
        var rawOutput = command.outputPath() != null && !command.outputPath().isBlank()
                ? command.outputPath()
                : stored.outputPath();
        var project = withOutputPath(stored, expandTilde(rawOutput));
        currentProject = project;

        // view scope: when a view id is given, restrict generation to its dependency closure
        generationScope = (command.viewId() != null && !command.viewId().isBlank())
                ? new java.util.HashSet<>(resolveViewClosureUseCase.resolve(command.viewId()).closureIds())
                : null;
        if (generationScope != null) {
            log.info("Generating view '{}' — scoped to {} element(s)", command.viewId(), generationScope.size());
        }
        warnAboutHomelessWorkflows();

        // names that become file names must be identifiers: refused before anything is written
        var unsafeNames = io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.CatalogRules
                .unsafeNames(repository.allElements());
        if (!unsafeNames.isEmpty()) {
            throw new IllegalArgumentException("The model cannot be generated: " + unsafeNames.stream()
                    .map(f -> f.elementType() + " '" + f.elementName() + "' (" + f.elementId() + ")")
                    .collect(java.util.stream.Collectors.joining(", "))
                    + " — " + unsafeNames.get(0).message());
        }

        // Resolve every target before the first write, including the root pom. Direct callers
        // and source-only builds must never silently get Spring code for a different runtime.
        var services = effectiveServices(project);
        ServiceTarget.requireSupported(services);
        // Reject unrenderable pages before creating any files, even when called without validate.
        services.stream().flatMap(service -> deployedUnits(service).stream())
                .flatMap(context -> pagesOf(context).stream())
                .forEach(page -> PageBinding.resolve(page, repository));

        var portable = new java.util.LinkedHashMap<String, PortableService>();
        var slugs = new HashSet<String>();
        for (var service : services) {
            var slug = serviceName(service);
            slugs.add(slug);
            if (ServiceTarget.of(service).status() == ServiceTarget.Status.EXPERIMENTAL) {
                portable.put(slug, PortableService.plan(store, service, slug, deployedUnits(service)));
            } else {
                PortableService.rejectPortableAccess(store, deployedUnits(service));
            }
        }
        if (!portable.isEmpty()) {
            if (slugs.size() != services.size()) throw new IllegalArgumentException("Duplicate service directory");
            if (generationScope != null) throw new IllegalArgumentException("Portable targets require a whole-project generation");
            if (repository.findAllOfType(UiShellEntity.class).stream().anyMatch(shell -> inProject(shell.projectId(), project))) {
                throw new IllegalArgumentException("Portable targets do not support UI shells");
            }
            if (services.size() != portable.size() && !command.sourceOnly()) {
                throw new IllegalArgumentException("Mixed Spring and portable projects require -Dmodux.sourceOnly=true");
            }
        }

        // integrity: load the previous run's manifest, start a fresh one for this run
        generationRoot = Path.of(project.outputPath()).toAbsolutePath().normalize();
        previousManifest = loadManifest();

        if (!portable.isEmpty()) {
            catalogApp = false;
            var descriptions = new ArrayList<Map<String, Object>>();
            var references = PortableReferences.compile(portable.values());
            for (var service : services) {
                var plan = portable.get(serviceName(service));
                if (plan != null) descriptions.add(generatePortable(plan, references));
                else generateService(project, service, true);
            }
            var data = Map.<String, Object>of("services", descriptions);
            createFile(project.outputPath(), data, "portable/readme.ftl", "README.md");
            createFile(project.outputPath(), data, "portable/ignore.ftl", ".gitignore");
            // Portable projects need the same release baseline, without the Spring catalogue app.
            if (!command.sourceOnly()) generateCatalog(project, services, true);
            reportOrphanedGeneratedFiles();
            saveManifest();
            return;
        }

        if (project.gitRepository() != null && !project.gitRepository().isBlank()) {
            generateRootPom(project);
        }

        // The README and the .gitignore are what EVERY project gets — an empty project generates
        // its folder with just these files (plus the manifest); the .gitignore keeps the build
        // output of the generated system out of git.
        generateReadme(project, services);
        generateGitignore(project);
        assignPermissionBits(project);

        // the catalogue app is written with the infrastructure, whenever there is something to deploy
        catalogApp = !command.sourceOnly() && !services.isEmpty();

        services.forEach(service -> generateService(project, service, command.sourceOnly()));

        // DevOps / infrastructure-as-code at project root (skipped when generating sources
        // only, and pointless while the project has nothing to deploy)
        if (!command.sourceOnly() && !services.isEmpty()) {
            generateCatalog(project, services, false);
            generateGlossary(project);
            generateDockerCompose(project);
            generateBatonCatalogue(project, services);
            generateTestDoubles(project, services);
            generateCiWorkflow(project);
            generateTerraform(project);
            generateUpSh(project);
            generateDeployment(project);
            generateE2e(project);
        }

        // UI Shells — standalone Spring Boot apps (no JPA/Kafka, OAuth2 only)
        repository.findAllOfType(UiShellEntity.class).stream()
                .filter(shell -> inProject(shell.projectId(), project))
                .forEach(shell -> generateUiShell(project, shell));

        // The API gateway the shell's remote menus (and external channels) enter through —
        // only meaningful when a uiShell exists.
        if (!command.sourceOnly()) {
            repository.findAllOfType(UiShellEntity.class).stream()
                    .filter(shell -> inProject(shell.projectId(), project))
                    .findAny()
                    .ifPresent(shell -> generateApiGateway(project));
            // with locally managed permissions it is also what checks the provider's token and signs the inner one
            if (localPermissions() && blank(project.authorization().externalGatewayJwksUrl()) && !services.isEmpty()
                    && repository.findAllOfType(UiShellEntity.class).stream().noneMatch(shell -> inProject(shell.projectId(), project))) {
                generateApiGateway(project);
            }
        }

        // The manifest tracks the full project; a partial (view-scoped) run must not overwrite it or
        // it would report every non-slice file as orphaned.
        if (generationScope == null) {
            reportOrphanedGeneratedFiles();
            saveManifest();
        }
    }

    // ─── Root pom (monorepo) ──────────────────────────────────────────────────

    /** Does the element belong to the project? Unstamped (legacy) elements count as everyone's. */
    private boolean inProject(String elementProjectId, ProjectEntity project) {
        return elementProjectId == null || elementProjectId.equals(project.id());
    }

    /** The project's contexts, by their projectId stamp. */
    private List<BoundedContextEntity> projectContexts(ProjectEntity project) {
        return repository.findAllOfType(BoundedContextEntity.class).stream()
                .filter(m -> inProject(m.projectId(), project))
                .toList();
    }

    /**
     * The services generation (and deployment) actually works with: the declared ones,
     * or the synthesized default when the project has content but no deployment yet.
     */
    public List<ServiceEntity> effectiveServices(ProjectEntity project) {
        var services = projectServices(project);
        // The RESOLVED registry lands ON the service (project default, instance property
        // or the detected local registry), so the generated manifests reference the same
        // image the deploy pipeline pushes.
        return services.stream()
                .map(sv -> sv.dockerImageRegistry() == null || sv.dockerImageRegistry().isBlank()
                        ? imageRegistryResolver.resolve(sv, project)
                                .map(registry -> sv.toBuilder().dockerImageRegistry(registry).build())
                                .orElse(sv)
                        : sv)
                .toList();
    }

    /** Same deployments as generation, without looking up image registries or writing project files. */
    public List<ServiceTarget> targetPlan(String projectId) {
        var project = repository.findById(projectId, ProjectEntity.class)
                .orElseThrow(() -> new IllegalArgumentException("Unknown project " + projectId));
        return projectServices(project).stream().map(ServiceTarget::of).toList();
    }

    /** Check uses the same module boundaries and HTTP plan as generation. */
    public List<LintFinding> portableReadiness(ServiceEntity service) {
        if (blank(service.name())) throw new IllegalArgumentException("A portable service needs a name.");
        return PortableReadiness.describe(store, service, deployedUnits(service));
    }

    private List<ServiceEntity> projectServices(ProjectEntity project) {
        var declared = (project.serviceIds() == null ? List.<String>of() : project.serviceIds()).stream()
                .map(id -> repository.findById(id, ServiceEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList();
        return !declared.isEmpty()
                ? declared
                : java.util.stream.Stream.ofNullable(defaultServiceFor(project)).toList();
    }

    /**
     * A service named after the project that deploys the project's contexts (their main
     * modules) — synthesized IN MEMORY when the project declares content but no services,
     * never persisted. Null when there is nothing to deploy.
     */
    private ServiceEntity defaultServiceFor(ProjectEntity project) {
        var allModules = repository.findAllOfType(ModuleEntity.class);
        var mainModuleIds = projectContexts(project).stream()
                .map(m -> io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ModuleTopology
                        .mainModuleOf(allModules, m.id()))
                .filter(java.util.Objects::nonNull)
                .map(ModuleEntity::id)
                .toList();
        if (mainModuleIds.isEmpty()) return null;
        return ServiceEntity.builder()
                .id(project.id() + "-service")
                .name(project.name())
                .moduleIds(mainModuleIds)
                .projectId(project.id())
                .build();
    }

    private void generateReadme(ProjectEntity project, List<ServiceEntity> services) {
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("services", services.stream()
                .map(sv -> Map.of(
                        "name", sv.name(),
                        "slug", serviceName(sv),
                        "modules", deployedUnits(sv).stream().map(BoundedContextEntity::name).toList()))
                .toList());
        model.put("contexts", projectContexts(project).stream().map(BoundedContextEntity::name).toList());
        createFile(project.outputPath(), model, "readme.ftl", "README.md");
    }

    /** Generated zone like the README: rewritten each run, tracked in the manifest. */
    private void generateGitignore(ProjectEntity project) {
        createFile(project.outputPath(), new HashMap<>(), "gitignore.ftl", ".gitignore");
    }

    private static String expandTilde(String path) {
        var trimmed = path == null ? "" : path.trim();
        if (trimmed.equals("~") || trimmed.startsWith("~/")) {
            return System.getProperty("user.home") + trimmed.substring(1);
        }
        return trimmed;
    }

    private void generateRootPom(ProjectEntity project) {
        createDir(project.outputPath(), "");
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        createFile(project.outputPath(), model, "root-pom.ftl", "pom.xml");
    }

    // ─── Service level ────────────────────────────────────────────────────────

    @SneakyThrows
    private Map<String, Object> generatePortable(PortableService plan, PortableReferences references) {
        var backend = PortableBackend.of(plan.profile());
        var base = generationRoot.resolve(plan.slug()).toString();
        var templates = "portable/" + backend.folder() + "/";
        var data = Map.<String, Object>of("slug", plan.slug(), "profile", plan.profile(),
                "port", Integer.toString(plan.port()), "ops", plan.operations(), "command", backend.command());
        var templateData = new HashMap<>(data);
        var durable = plan.operations().getFirst().get("durable");
        if (durable != null) {
            templateData.put("durable", durable);
            if (references.publishers().contains(((Map<?, ?>) durable).get("namespace")))
                templateData.put("publishReferences", true);
            var subscriptions = references.subscriptions().get(plan.slug());
            if (subscriptions != null) {
                templateData.put("referenceSources", subscriptions);
                createFile(base, templateData, "portable/sync_references.py.ftl", "sync_references.py");
            }
            createFile(base, templateData, "portable/durable.sql.ftl", "durable.sql");
        }
        boolean protectedApi = plan.operations().stream().anyMatch(op -> op.containsKey("access"));
        templateData.put("protectedApi", protectedApi);
        if (protectedApi) {
            var file = "modux_access." + backend.extension();
            createFile(base, data, templates + file + ".ftl", backend.accessFile());
        }
        backend.files().forEach((template, file) -> createFile(base, templateData, templates + template + ".ftl", file));
        for (var operation : plan.operations()) {
            boolean rule = Boolean.TRUE.equals(operation.get("rule"));
            if (!rule && !Boolean.TRUE.equals(operation.get("custom"))) continue;
            var name = (String) operation.get("name");
            var path = rule ? backend.ruleHook(plan.slug(), plan.profile(), name)
                    : backend.hook(plan.slug(), plan.profile(), name);
            var hook = contained(new File(base, path)).toPath();
            var stub = ".modux/scaffolds/" + name + (rule ? ".rules.txt" : ".txt");
            var context = new HashMap<>(data);
            context.put("op", operation);
            createFile(base, context, templates + (rule ? "rule." : "hook.") + backend.extension() + ".ftl", stub);
            // Only ordinary Custom hooks use the tracked scaffold for AI proposal eligibility.
            if (!Files.exists(hook)) {
                Files.createDirectories(hook.getParent());
                Files.copy(Path.of(base, stub), hook);
            }
        }
        var manifest = new com.fasterxml.jackson.databind.ObjectMapper()
                .enable(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .writerWithDefaultPrettyPrinter().writeValueAsString(data);
        createFile(base, Map.of("manifest", manifest), "portable/manifest.ftl", ".modux/portable.json");
        createFile(base, Map.of("document", PortableOpenApi.render(plan)), "portable/openapi.ftl", "openapi.json");
        return data;
    }

    private Map<String,String> approvalRoles(ProjectEntity project, BoundedContextEntity unit) {
        var roles = new java.util.TreeMap<String,String>();
        if (unit.useCaseIds() == null) return roles;
        for (var id : unit.useCaseIds()) {
            var command = repository.findById(id, UseCaseEntity.class).orElseThrow();
            if (command.approvalRoleId() == null) continue;
            if (command.aiOperationType() != UseCaseEntity.AiOperationType.COMMAND || localPermissions())
                throw new IllegalArgumentException("Second approval requires an OIDC command: " + id);
            var role = repository.findById(command.approvalRoleId(), RoleEntity.class)
                    .filter(r -> !r.anonymous() && inProject(r.projectId(), project) && !blank(r.name()) && !blank(r.id()))
                    .orElseThrow(() -> new IllegalArgumentException("Invalid second approver role: " + id));
            roles.put(id,role.name());
        }
        return roles;
    }

    private List<UseCaseEntity> batonCommands(BoundedContextEntity unit) {
        if (unit.useCaseIds() == null) return List.of();
        return unit.useCaseIds().stream()
                .map(id -> repository.findById(id, UseCaseEntity.class).orElseThrow())
                .filter(uc -> uc.aiOperationType() == UseCaseEntity.AiOperationType.COMMAND)
                .toList();
    }

    private void generateService(ProjectEntity project, ServiceEntity service, boolean sourceOnly) {
        if (service.outboxEncryptionEnabled() && !service.outboxEnabled()) {
            throw new IllegalArgumentException("outboxEncryptionEnabled requires outboxEnabled for " + service.name());
        }
        for (var unit : deployedUnits(service)) {
            approvalRoles(project, unit);
            for (var command : batonCommands(unit)) {
                if (!command.exposedAsRest() || command.publicAccess() || command.cacheable()
                        || crudTrioOf(unit, command) != null
                        || (!blank(command.restHttpMethod()) && !List.of("POST", "PUT", "DELETE", "PATCH")
                                .contains(command.restHttpMethod().toUpperCase(java.util.Locale.ROOT)))) {
                    throw new IllegalArgumentException("AI command requires a private, uncached REST mutation: " + command.id());
                }
                var roles = effectiveAllowedRoles(command);
                if ((!localPermissions() && idpFor(project).isEmpty()) || roles.isEmpty()
                        || roles.stream().anyMatch(role -> blank(role) || role.equals("-") || role.equals("-@*"))) {
                    throw new IllegalArgumentException("AI command requires a trusted identity provider and an explicit grant: " + command.id());
                }
                var migration = repository.findById(DeploymentEntity.idFor(project.id()), DeploymentEntity.class)
                        .map(DeploymentEntity::dbMigrationTool).orElse(DbMigrationTool.Flyway);
                if (migration != DbMigrationTool.Flyway) {
                    throw new IllegalArgumentException("AI command ledger requires Flyway: " + command.id());
                }
            }
        }
        var serviceName = serviceName(service);
        var serviceDir = project.outputPath() + "/" + serviceName;

        createDir(serviceDir, "");

        // service parent pom
        Map<String, Object> serviceModel = new HashMap<>();
        serviceModel.put("project", projectToMap(project));
        serviceModel.put("service", serviceToMap(service));
        createFile(serviceDir, serviceModel, "service-parent-pom.ftl", "pom.xml");

        if (!sourceOnly) {
            // containerization: a multi-stage Dockerfile that builds the service reactor
            createFile(serviceDir, serviceModel, "dockerfile.ftl", "Dockerfile");
            // Kubernetes manifests (Deployment + Service + optional HPA + Ingress per declared URL)
            serviceModel.put("ingressUrls", ingressUrls(service));
            idpFor(project).ifPresent(idp -> serviceModel.put("idp", idp));
            // the system's login (ModuxAuthCookie) needs its signing key wherever the service runs
            serviceModel.put("authSecret", idpFor(project).isPresent() || whoSignsIn().stream()
                    .anyMatch(r -> inProject(r.projectId(), project)));
            if (localPermissions()) serviceModel.put("authorization", authorizationMap(project));
            createFile(serviceDir, serviceModel, "k8s.ftl", "k8s/" + serviceName + ".yaml");
        }

        // generate each deployed module: the module lends its name, its bounded context lends the meaning
        deployedUnits(service)
                .forEach(unit -> generateBoundedContext(project, service, serviceDir, unit));

        // generate gateways (outbound adapters at service level)
        if (service.gatewayIds() != null) {
            service.gatewayIds().stream()
                    .map(id -> repository.findById(id, GatewayEntity.class).orElseThrow())
                    .filter(gateway -> inScope(gateway.id()))
                    .forEach(gateway -> generateGateway(project, service, serviceDir, gateway));
        }

        // developer-owned custom boundedContext (hook implementations); the boundedContext structure is generated,
        // but files inside are scaffolded once and never overwritten on regeneration
        generateCustomBoundedContext(project, service, serviceDir, serviceName);

        // generate the Spring Boot app boundedContext
        generateServiceApp(project, service, serviceDir);

        // database schema migrations (Flyway baseline) for the service datasource
        generateDatabaseMigrations(project, service, serviceDir);

        // Roles (all project roles, once per service in app boundedContext)
        generateRolesConfig(project, service, serviceDir);

        appsOf(service).forEach(adapter -> generateUiAdapter(project, service, serviceDir, adapter));
    }

    /**
     * The apps (UIAdapters) a service serves: assigned to it by id, or realizing the declared UI of
     * a context it deploys (the App is how that UI materializes).
     */
    private List<UiAdapterEntity> appsOf(ServiceEntity service) {
        var deployedIds = deployedUnits(service).stream()
                .map(BoundedContextEntity::id)
                .collect(java.util.stream.Collectors.toSet());
        var realizingAppIds = repository.findAllOfType(UiEntity.class).stream()
                .filter(u -> u.boundedContextId() != null && deployedIds.contains(u.boundedContextId()))
                .flatMap(u -> u.appIds().stream())
                .collect(java.util.stream.Collectors.toSet());
        return repository.findAllOfType(UiAdapterEntity.class).stream()
                .filter(a -> service.id().equals(a.serviceId()) || realizingAppIds.contains(a.id())
                        // an app drawn with no service lives where the aggregates it manages are deployed
                        || ((a.serviceId() == null || a.serviceId().isBlank()) && flattenMenu(a.menuItems()).stream()
                                .anyMatch(it -> it.aggregateId() != null && deployedUnits(service).stream()
                                        .anyMatch(unit -> unit.aggregateIds() != null && unit.aggregateIds().contains(it.aggregateId())))))
                .toList();
    }

    /** Where an app answers inside its service: the realized UI's path, else the app's own (as its @UI does). */
    private String uiPathOf(UiAdapterEntity adapter) {
        var path = repository.findAllOfType(UiEntity.class).stream()
                .filter(u -> u.appIds() != null && u.appIds().contains(adapter.id()))
                .map(UiEntity::path)
                .filter(p -> p != null && !p.isBlank())
                .findFirst()
                .orElse(adapter.path());
        if (path == null || path.isBlank() || path.equals("/")) return "";
        return "/" + path.replaceAll("^/+|/+$", "");
    }

    /** Where the UIs of a service are mounted, as route entries name them: {@code ""} the root, else {@code backoffice/}. */
    private List<String> mountsOf(ServiceEntity service) {
        var deployed = deployedUnits(service).stream().map(BoundedContextEntity::id).toList();
        var mounts = java.util.stream.Stream.concat(
                        appsOf(service).stream().map(this::uiPathOf),
                        repository.findAllOfType(UiEntity.class).stream()
                                .filter(u -> deployed.contains(u.boundedContextId()) && u.appIds().isEmpty())
                                .map(u -> u.path() == null ? "" : u.path()))
                .map(path -> path.replaceAll("^/+|/+$", ""))
                .map(path -> path.isEmpty() ? "" : path + "/")
                .distinct().sorted().toList();
        return mounts.isEmpty() ? List.of("") : mounts;
    }

    /**
     * What the local compose exposes to the browser: the API gateway (the shell's front door) when
     * there is a shell; otherwise each service on its own port, at the path of each app it serves
     * (its root — UI home or REST — when it serves none).
     */
    private List<String> localUrls(List<ServiceEntity> services, boolean hasShells) {
        if (hasShells) return List.of("http://localhost:8088");
        var urls = new java.util.LinkedHashSet<String>();
        for (var sv : services) {
            var base = "http://localhost:" + (sv.port() != null ? sv.port() : 8080);
            var apps = appsOf(sv);
            if (apps.isEmpty()) urls.add(base);
            apps.forEach(a -> urls.add(base + uiPathOf(a)));
        }
        if (catalogApp) urls.add("http://localhost:" + CATALOG_APP_PORT + "/" + CATALOG_APP);
        return new ArrayList<>(urls);
    }

    /**
     * The Docker Compose project name of the generated system, from the project id. Compose would
     * otherwise name it after the output folder, and every system generated into {@code system/}
     * would be the same project, sharing containers and (worse) volumes. Compose's rules:
     * lowercase letters, digits, {@code -} and {@code _}, starting with a letter or a digit.
     */
    static String composeProjectName(String projectId) {
        var name = (projectId == null ? "" : projectId).toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "-")
                .replaceAll("^[^a-z0-9]+", "")
                .replaceAll("-+$", "");
        return name.isEmpty() ? "modux-system" : name;
    }

    // ─── BoundedContext level ─────────────────────────────────────────────────────────

    private void generateBoundedContext(ProjectEntity project, ServiceEntity service,
                                String serviceDir, BoundedContextEntity boundedContext) {
        var boundedContextSlug = boundedContextSlug(boundedContext.name());
        var boundedContextDir = serviceDir + "/" + boundedContextSlug;
        var packageDir = project.packageName().replace(".", "/");
        var boundedContextPackageDir = packageDir + "/" + boundedContextSlug;

        createDir(boundedContextDir, "");

        // boundedContext pom
        Map<String, Object> boundedContextModel = new HashMap<>();
        boundedContextModel.put("project", projectToMap(project));
        boundedContextModel.put("service", serviceToMap(service));
        boundedContextModel.put("module", boundedContextToMap(boundedContext));
        boundedContextModel.put("batonCommands", !batonCommands(boundedContext).isEmpty());
        boundedContextModel.put("mail", mailEnabled(project));
        boundedContextModel.put("contents", contentSupport.modelOf(boundedContext, needsScopeContext(boundedContext)));
        boundedContextModel.put("avro", usesAvro(project));
        boundedContextModel.put("waits", waits(boundedContext));
        boundedContextModel.put("grpc", !grpcUseCases(boundedContext).isEmpty());
        boundedContextModel.put("soap", !soapUseCases(boundedContext).isEmpty());
        boundedContextModel.put("gatewayContracts", hostsGatewayAdapters(service, boundedContext));
        boundedContextModel.put("siblingModules", wiredSiblingModules(service, boundedContext));
        boundedContextModel.put("renderer", rendererOf(service));
        createFile(boundedContextDir, boundedContextModel, "module-pom.ftl", "pom.xml");
        for (var n : emailNotifications(project, service)) {
            if (!boundedContext.id().equals(n.get("ownerBoundedContextId"))) continue;
            var nModel = buildBaseModel(project, service, boundedContext);
            nModel.put("notification", n);
            nModel.put("busIdentity", signsMessages(project));
            var nDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug(boundedContext.name()) + "/infra/in/async";
            createDir(boundedContextDir, "src/main/java/" + nDir);
            if (signsMessages(project)) {
                createFile(boundedContextDir, nModel, "message-identity.ftl", "src/main/java/" + nDir + "/MessageIdentity.java");
            }
            createFile(boundedContextDir, nModel, "notification-email.ftl",
                    "src/main/java/" + nDir + "/" + n.get("className") + ".java");
        }
        {
            // who is running the use case (four-eyes rules, «recorded by»…), over Spring Security
            var bcPackageDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug(boundedContext.name());
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/application/out");
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/infra/out/security");
            createFile(boundedContextDir, boundedContextModel, "current-user.ftl",
                    "src/main/java/" + bcPackageDir + "/application/out/CurrentUser.java");
            createFile(boundedContextDir, boundedContextModel, "current-user-security.ftl",
                    "src/main/java/" + bcPackageDir + "/infra/out/security/SpringSecurityCurrentUser.java");
            // the scopes the caller works in (tenancy) and its claims (access policies)
            if (needsScopeContext(boundedContext)) {
                var scopeModel = new HashMap<String, Object>(boundedContextModel);
                scopeModel.put("scope", scopeMap(scopeOf(project)));
                createFile(boundedContextDir, scopeModel, "scope-context.ftl",
                        "src/main/java/" + bcPackageDir + "/application/out/ScopeContext.java");
                createFile(boundedContextDir, scopeModel, localPermissions() ? "scope-context-permissions.ftl" : "scope-context-request.ftl",
                        "src/main/java/" + bcPackageDir + "/infra/out/security/RequestScopeContext.java");
                if (triggersOf(boundedContext).anyMatch(t -> perScope(t, boundedContext))) {
                    var values = scopeOf(project).values();
                    if (values != null && boundedContext.aggregateIds().contains(values.aggregateId())) {
                        var holder = repository.findById(values.aggregateId(), AggregateEntity.class).orElseThrow();
                        scopeModel.put("scopeTable", holder.name().toLowerCase() + "_entity");
                        scopeModel.put("scopeColumn", "id".equals(values.field()) ? "id" : snakeCase("col_" + values.field()));
                    }
                    createFile(boundedContextDir, scopeModel, "scopes.ftl", "src/main/java/" + bcPackageDir + "/application/out/Scopes.java");
                    createFile(boundedContextDir, scopeModel, "scopes-kept.ftl", "src/main/java/" + bcPackageDir + "/infra/out/security/KeptScopes.java");
                }
            }
        }
        if (usesBusinessDate(boundedContext) || usesDateRanges(boundedContext)) {
            var bcPackageDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug(boundedContext.name());
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/domain/shared");
            if (usesDateRanges(boundedContext)) {
                createFile(boundedContextDir, boundedContextModel, "date-range.ftl",
                        "src/main/java/" + bcPackageDir + "/domain/shared/DateRange.java");
            }
            if (usesBusinessDate(boundedContext)) {
                // the date the business is on, per scope: TODAY, BUSINESS_DATE and «today» in rules (X-08)
                var bdModel = new HashMap<String, Object>(boundedContextModel);
                bdModel.put("scoped", needsScopeContext(boundedContext));
                var prefix = capitalize(boundedContextSlug(boundedContext.name()));
                bdModel.put("prefix", prefix);
                createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/application/out");
                createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/infra/out/persistence");
                createFile(boundedContextDir, bdModel, "business-calendar.ftl",
                        "src/main/java/" + bcPackageDir + "/domain/shared/BusinessCalendar.java");
                createFile(boundedContextDir, bdModel, "business-date.ftl",
                        "src/main/java/" + bcPackageDir + "/domain/shared/BusinessDate.java");
                createFile(boundedContextDir, bdModel, "business-dates.ftl",
                        "src/main/java/" + bcPackageDir + "/application/out/BusinessDates.java");
                createFile(boundedContextDir, bdModel, "business-date-rolled.ftl",
                        "src/main/java/" + bcPackageDir + "/application/out/BusinessDateRolled.java");
                createFile(boundedContextDir, bdModel, "business-dates-stored.ftl",
                        "src/main/java/" + bcPackageDir + "/infra/out/persistence/" + prefix + "StoredBusinessDates.java");
                createFile(boundedContextDir, bdModel, "business-date-entity.ftl",
                        "src/main/java/" + bcPackageDir + "/infra/out/persistence/" + prefix + "BusinessDateEntity.java");
                createFile(boundedContextDir, bdModel, "business-date-repository.ftl",
                        "src/main/java/" + bcPackageDir + "/infra/out/persistence/" + prefix + "BusinessDateRepository.java");
            }
        }
        if (usesMoney(boundedContext)) {
            // money with currency (X-07): the Money value, the currencies' rules, the default currency per scope
            var bcPackageDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug(boundedContext.name());
            var moneyModel = new HashMap<String, Object>(boundedContextModel);
            moneyModel.put("money", moneyMap(project));
            moneyModel.put("scoped", needsScopeContext(boundedContext));
            var prefix = capitalize(boundedContextSlug(boundedContext.name()));
            moneyModel.put("prefix", prefix);
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/domain/shared");
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/infra/out/money");
            createFile(boundedContextDir, moneyModel, "money.ftl",
                    "src/main/java/" + bcPackageDir + "/domain/shared/Money.java");
            createFile(boundedContextDir, moneyModel, "currencies.ftl",
                    "src/main/java/" + bcPackageDir + "/domain/shared/Currencies.java");
            createFile(boundedContextDir, moneyModel, "money-settings.ftl",
                    "src/main/java/" + bcPackageDir + "/infra/out/money/" + prefix + "MoneySettings.java");
        }
        if (!modelSugar.featuresOf(boundedContext.id()).isEmpty()) {
            // feature switches (X-06): the domain's access and the resolver over the settings table
            var bcPackageDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug(boundedContext.name());
            var featureModel = new HashMap<String, Object>(boundedContextModel);
            featureModel.put("features", featuresModel(boundedContext));
            featureModel.put("scoped", needsScopeContext(boundedContext));
            var prefix = capitalize(boundedContextSlug(boundedContext.name()));
            featureModel.put("prefix", prefix);
            featureModel.put("settingsTable", boundedContextSlug(boundedContext.name()) + "_feature_setting");
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/domain/shared");
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/infra/out/features");
            createFile(boundedContextDir, featureModel, "features.ftl",
                    "src/main/java/" + bcPackageDir + "/domain/shared/Features.java");
            createFile(boundedContextDir, featureModel, "feature-settings.ftl",
                    "src/main/java/" + bcPackageDir + "/infra/out/features/" + prefix + "FeatureSettings.java");
        }
        if (usesSequences(boundedContext)) {
            // correlative numbers kept by the system (fields with systemValue SEQUENCE)
            var bcPackageDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug(boundedContext.name());
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/infra/out/persistence");
            createFile(boundedContextDir, boundedContextModel, "sequences.ftl",
                    "src/main/java/" + bcPackageDir + "/application/out/Sequences.java");
            var seqPrefix = capitalize(boundedContext.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
            createFile(boundedContextDir, boundedContextModel, "sequences-jpa.ftl",
                    "src/main/java/" + bcPackageDir + "/infra/out/persistence/" + seqPrefix + "JpaSequences.java");
            createFile(boundedContextDir, boundedContextModel, "sequence-entity.ftl",
                    "src/main/java/" + bcPackageDir + "/infra/out/persistence/" + seqPrefix + "SequenceEntity.java");
            createFile(boundedContextDir, boundedContextModel, "sequence-repository.ftl",
                    "src/main/java/" + bcPackageDir + "/infra/out/persistence/" + seqPrefix + "SequenceRepository.java");
        }
        if (contentSupport.usedBy(boundedContext)) {
            generateContents(boundedContext, boundedContextDir, boundedContextPackageDir, boundedContextModel);
        }
        if (mailEnabled(project)) {
            // the email port (for the custom zone and the notifications) and its SMTP adapter
            var bcPackageDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug(boundedContext.name());
            createDir(boundedContextDir, "src/main/java/" + bcPackageDir + "/infra/out/mail");
            createFile(boundedContextDir, boundedContextModel, "mail-sender.ftl",
                    "src/main/java/" + bcPackageDir + "/application/out/MailSender.java");
            createFile(boundedContextDir, boundedContextModel, "mail-sender-smtp.ftl",
                    "src/main/java/" + bcPackageDir + "/infra/out/mail/SmtpMailSender.java");
        }

        // source directories
        createDir(boundedContextDir, "src/main/java/" + packageDir + "/application/out");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/usecases");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/out");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/query/dto");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/shared/vo");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/suppliers");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence");
        createDir(boundedContextDir, "src/main/resources");
        createDir(boundedContextDir, "src/test/java");
        createDir(boundedContextDir, "src/test/resources");

        // Base interfaces at project package level, shared by all aggregate repositories and query services
        createFile(boundedContextDir, boundedContextModel, "repository.ftl",
                "src/main/java/" + packageDir + "/application/out/Repository.java");
        createFile(boundedContextDir, boundedContextModel, "business-rule-exception.ftl",
                "src/main/java/" + packageDir + "/application/BusinessRuleException.java");
        createFile(boundedContextDir, boundedContextModel, "access-denied.ftl",
                "src/main/java/" + packageDir + "/application/Forbidden.java");
        createFile(boundedContextDir, boundedContextModel, "row-names.ftl",
                "src/main/java/" + packageDir + "/application/RowNames.java");
        createDir(boundedContextDir, "src/main/java/" + packageDir + "/application/query");
        createFile(boundedContextDir, boundedContextModel, "queryservice.ftl",
                "src/main/java/" + packageDir + "/application/query/QueryService.java");

        // E2E base class (once per boundedContext)
        createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/e2e");
        Map<String, Object> e2eBaseModel = buildBaseModel(project, service, boundedContext);
        createFile(boundedContextDir, e2eBaseModel, "e2e-base.ftl",
                "src/test/java/" + boundedContextPackageDir + "/e2e/BaseE2ETest.java");

        (boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of()).stream()
                .map(aggregateId -> repository.findById(aggregateId, AggregateEntity.class).orElseThrow())
                .filter(aggregate -> inScope(aggregate.id()))
                .forEach(aggregate -> generateAggregate(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, aggregate));

        // Domain services owned by this bounded context (operation-body.md Phase 4): a stateless
        // coordinator interface + a developer-owned default impl scaffolding each operation body.
        (boundedContext.domainServiceIds() != null ? boundedContext.domainServiceIds() : List.<String>of()).stream()
                .map(id -> repository.findById(id, DomainServiceEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .filter(ds -> inScope(ds.id()))
                .forEach(ds -> generateDomainService(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, ds));

        // Per-boundedContext menu: groups this boundedContext's operation pages (exposedAsUi
        // use cases) and CRUDs under a single entry in the app Home
        var uiUseCases = (boundedContext.useCaseIds() != null ? boundedContext.useCaseIds() : List.<String>of()).stream()
                .map(id -> repository.findById(id, UseCaseEntity.class).orElseThrow())
                .filter(UseCaseEntity::exposedAsUi)
                // a scaffolded create/update/delete has no page of its own: the aggregate's CRUD is its page
                .filter(uc -> crudTrioOf(boundedContext, uc) == null)
                .map(uc -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("className", toTypeName(uc.name()) + "Page");
                    m.put("slug", uc.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                    m.put("fieldName", uncapitalize(toTypeName(uc.name())));
                    m.put("title", uc.title() != null && !uc.title().isBlank() ? uc.title() : uc.name());
                    return m;
                })
                .toList();
        var crudAggregateNames = (boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of()).stream()
                .map(id -> repository.findById(id, AggregateEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .filter(aggregate -> inScope(aggregate.id()) && hasCrudPages(service, aggregate))
                .map(AggregateEntity::name)
                .toList();
        if (!crudAggregateNames.isEmpty() || !uiUseCases.isEmpty()) {
            boundedContextModel.put("crudAggregateNames", crudAggregateNames);
            boundedContextModel.put("moduleMenuClassName", toTypeName(boundedContext.name()) + "Menu");
            boundedContextModel.put("uiUseCases", uiUseCases);
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/menu");
            createFile(boundedContextDir, boundedContextModel, "module-menu.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/menu/"
                            + toTypeName(boundedContext.name()) + "Menu.java");
        }

        // the scenarios of the context: pending tests of the custom zone, as those of its use cases
        for (var scenario : boundedContext.bddScenarios() == null
                ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BddScenarioEntity>of() : boundedContext.bddScenarios()) {
            generateScenarioTest(project, service, boundedContext.id(), boundedContext.name(), toTypeName(boundedContext.name()),
                    scenario.id(), scenario.name(), scenario.steps());
        }

        // Domain events
        if (boundedContext.domainEventIds() != null) {
            boundedContext.domainEventIds().stream()
                    .map(id -> repository.findById(id, DomainEventEntity.class).orElseThrow())
                    .filter(event -> inScope(event.id()))
                    .forEach(event -> generateDomainEvent(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, event));
        }

        // Subscriptions (idempotent ones lean on the generated inbox)
        if (boundedContext.subscriptionIds() != null && !boundedContext.subscriptionIds().isEmpty()) {
            var subscriptions = boundedContext.subscriptionIds().stream()
                    .map(id -> repository.findById(id, SubscriptionEntity.class).orElseThrow())
                    .filter(subscription -> inScope(subscription.id()))
                    .toList();
            subscriptions.forEach(subscription -> generateSubscription(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, subscription));
            if (subscriptions.stream().anyMatch(GenerateCodeUseCase::usesInbox)) {
                createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/inbox");
                createFile(boundedContextDir, buildBaseModel(project, service, boundedContext), "inbox.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/infra/out/inbox/Inbox.java");
                createFile(boundedContextDir, buildBaseModel(project, service, boundedContext), "inbox-protection.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/infra/out/inbox/InboxProtection.java");
                createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/infra/out/inbox");
                createFile(boundedContextDir, buildBaseModel(project, service, boundedContext), "inbox-protection-test.ftl",
                        "src/test/java/" + boundedContextPackageDir + "/infra/out/inbox/InboxProtectionTest.java");
            }
        }

        // What happened to each row of the audited aggregates
        if (contextAudits(boundedContext)) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/history");
            createFile(boundedContextDir, buildBaseModel(project, service, boundedContext), "history.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/history/History.java");
        }

        // What is taken over from a system that was already there
        var takenOver = keeping(boundedContext);
        if (!takenOver.isEmpty()) {
            var takeoverModel = buildBaseModel(project, service, boundedContext);
            takeoverModel.put("es", speaksSpanish(project));
            takeoverModel.put("takeoverRoles", takenOver.stream().map(Map.Entry::getValue).flatMap(a -> a.roles() == null ? java.util.stream.Stream.empty() : a.roles().stream())
                    .map(id -> repository.findById(id, RoleEntity.class).map(RoleEntity::name).orElse(id)).distinct().toList());
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/takeover");
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/rest");
            createFile(boundedContextDir, takeoverModel, "takeover.ftl", "src/main/java/" + boundedContextPackageDir + "/infra/out/takeover/TakeoverRegister.java");
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/out");
            createFile(boundedContextDir, takeoverModel, "takeover-port.ftl", "src/main/java/" + boundedContextPackageDir + "/application/out/Takeover.java");
            createFile(boundedContextDir, takeoverModel, "takeover-controller.ftl", "src/main/java/" + boundedContextPackageDir + "/infra/in/rest/TakeoverController.java");
        }

        // Scheduled triggers
        if (boundedContext.scheduledTriggerIds() != null) {
            boundedContext.scheduledTriggerIds().stream()
                    .map(id -> repository.findById(id, ScheduledTriggerEntity.class).orElseThrow())
                    .filter(trigger -> inScope(trigger.id()))
                    .forEach(trigger -> generateScheduledTrigger(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, trigger));
        }

        if (!batonCommands(boundedContext).isEmpty()) {
            var model = buildBaseModel(project, service, boundedContext);
            String base = "src/main/java/" + boundedContextPackageDir;
            createDir(boundedContextDir, base + "/application/out");
            createDir(boundedContextDir, base + "/infra/in/rest");
            model.put("approvalRoles", approvalRoles(project, boundedContext));
            createFile(boundedContextDir, model, "baton-commands.ftl", base + "/application/out/BatonCommands.java");
            createFile(boundedContextDir, model, "baton-command-guard.ftl", base + "/infra/in/rest/BatonCommandGuard.java");
            if (!localPermissions()) {
                createFile(boundedContextDir, model, "baton-review.ftl", base + "/infra/in/rest/BatonReview.java");
            }
            String tests = "src/test/java/" + boundedContextPackageDir + "/infra/in/rest";
            createDir(boundedContextDir, tests);
            createFile(boundedContextDir, model, "baton-command-guard-test.ftl", tests + "/BatonCommandGuardTest.java");
        }

        // Use cases
        if (boundedContext.useCaseIds() != null) {
            boundedContext.useCaseIds().stream()
                    .map(id -> repository.findById(id, UseCaseEntity.class).orElseThrow())
                    .filter(useCase -> inScope(useCase.id()))
                    .forEach(useCase -> generateUseCase(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, useCase));
        }

        // gRPC: the exposedAsGrpc use cases of the context as one service (contract in src/main/proto)
        generateGrpc(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);
        // SOAP: the exposedAsSoap use cases of the context as one WSDL (schema in src/main/resources/soap)
        generateSoap(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);

        // MCP server: one tool per exposedAsMcp use case of the context (JSON-RPC at /mcp)
        var mcpUseCases = new java.util.ArrayList<Map<String, Object>>();
        if (boundedContext.useCaseIds() != null) {
            boundedContext.useCaseIds().stream()
                    .map(id -> repository.findById(id, UseCaseEntity.class).orElseThrow())
                    .filter(UseCaseEntity::exposedAsMcp)
                    .filter(uc -> inScope(uc.id()))
                    .forEach(uc -> {
                        var item = new HashMap<String, Object>();
                        item.put("usecase", enrichUseCaseMap(uc));
                        item.put("slug", uc.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                        item.put("className", toTypeName(uc.name()));
                        item.put("fieldName", uncapitalize(toTypeName(uc.name())) + "UseCase");
                        if (uc.inputModelId() != null && !uc.inputModelId().isBlank()) {
                            repository.findById(uc.inputModelId(), ModelEntity.class)
                                    .ifPresent(im -> item.put("inputModel", fromJson(toJson(im))));
                        }
                        if (uc.outputModelId() != null && !uc.outputModelId().isBlank()) {
                            repository.findById(uc.outputModelId(), ModelEntity.class)
                                    .ifPresent(om -> item.put("outputModel", fromJson(toJson(om))));
                        }
                        mcpUseCases.add(item);
                    });
        }
        if (!mcpUseCases.isEmpty()) {
            Map<String, Object> mcpModel = buildBaseModel(project, service, boundedContext);
            mcpModel.put("mcpUseCases", mcpUseCases);
            mcpModel.put("serviceSlug", serviceName(service));
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/mcp");
            createFile(boundedContextDir, mcpModel, "mcp-server.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/mcp/McpServer.java");
        }

        // Sagas
        if (boundedContext.sagaIds() != null) {
            boundedContext.sagaIds().stream()
                    .map(id -> repository.findById(id, SagaEntity.class).orElseThrow())
                    .filter(saga -> inScope(saga.id()))
                    .forEach(saga -> generateSaga(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, saga));
        }

        // Workflows started from this context. A workflow has no owning context (unlike a saga),
        // so its home is where it BEGINS — and that is also the service that will be running when
        // its trigger fires. See generateWorkflow.
        repository.findAllOfType(WorkflowEntity.class).stream()
                .filter(workflow -> inScope(workflow.id()))
                .filter(workflow -> boundedContext.id().equals(homeContextOf(workflow)))
                .forEach(workflow -> generateWorkflow(project, boundedContextDir, workflow));

        // Projections
        if (boundedContext.projectionIds() != null) {
            boundedContext.projectionIds().stream()
                    .map(id -> repository.findById(id, ProjectionEntity.class).orElseThrow())
                    .filter(projection -> inScope(projection.id()))
                    .forEach(projection -> generateProjection(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, projection));
        }

        // What joins several changes or events into one
        if (waits(boundedContext)) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/arrival");
            createFile(boundedContextDir, buildBaseModel(project, service, boundedContext), "arrivals.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/arrival/Arrivals.java");
        }
        var aggregations = aggregationsOf(boundedContext);
        if (!aggregations.isEmpty()) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/aggregation");
            createFile(boundedContextDir, buildBaseModel(project, service, boundedContext), "aggregations.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/aggregation/Aggregations.java");
            aggregations.forEach(a -> generateEventAggregation(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, a));
        }

        // Read models (boundedContext-level, by boundedContextId)
        repository.findAllOfType(ReadModelEntity.class).stream()
                .filter(rm -> boundedContext.id().equals(rm.boundedContextId()))
                .filter(rm -> inScope(rm.id()))
                .forEach(rm -> generateReadModel(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, rm));

        // Integration events (boundedContext-level, by boundedContextId)
        repository.findAllOfType(IntegrationEventEntity.class).stream()
                .filter(ie -> boundedContext.id().equals(ie.boundedContextId()))
                .filter(ie -> inScope(ie.id()))
                .forEach(ie -> generateIntegrationEvent(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, ie));

        // Integration events derived from domain events flagged publishAsIntegrationEvent:
        // the domain event already carries the full wire config (topic, format, DLQ), so it
        // IS the integration event — no separate integrationEvents entry needed in the model.
        if (boundedContext.domainEventIds() != null) {
            boundedContext.domainEventIds().stream()
                    .map(id -> repository.findById(id, DomainEventEntity.class).orElseThrow())
                    .filter(DomainEventEntity::publishAsIntegrationEvent)
                    .filter(ev -> ev.topicName() != null && !ev.topicName().isBlank())
                    .filter(ev -> inScope(ev.id()))
                    .forEach(ev -> generateIntegrationEventFromDomainEvent(project, service, boundedContext,
                            boundedContextDir, boundedContextPackageDir, ev));
        }

        // Query services (boundedContext-level, by boundedContextId)
        repository.findAllOfType(QueryServiceEntity.class).stream()
                .filter(qs -> boundedContext.id().equals(qs.boundedContextId()))
                .filter(qs -> inScope(qs.id()))
                .forEach(qs -> generateQueryService(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, qs));

        // First-class CRUD APIs implemented here: a REST controller whose write operations call the
        // CRUD use cases and whose listing reads the aggregate's query service.
        generateApiControllers(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);

        // Code tables (X-03): one list-of-values endpoint for all of the context's
        var codeTables = modelSugar.codeTablesOf(boundedContext.id()).stream()
                .filter(ct -> boundedContext.aggregateIds() != null && boundedContext.aggregateIds().contains(ct.id()))
                .filter(ct -> inScope(ct.id()))
                .map(ct -> {
                    var t = new HashMap<String, Object>();
                    t.put("name", ct.name());
                    t.put("slug", ct.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                    t.put("scoped", Boolean.TRUE.equals(ct.scoped()));
                    t.put("translatable", Boolean.TRUE.equals(ct.translatable()));
                    return (Object) t;
                })
                .toList();
        if (!codeTables.isEmpty()) {
            Map<String, Object> lovModel = buildBaseModel(project, service, boundedContext);
            lovModel.put("codeTables", codeTables);
            lovModel.put("lovClassName", toTypeName(boundedContext.name()) + "LovController");
            lovModel.put("translations", codeTables.stream().anyMatch(t -> Boolean.TRUE.equals(((Map<?, ?>) t).get("translatable"))));
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/rest");
            createFile(boundedContextDir, lovModel, "code-table-lov.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/rest/"
                            + toTypeName(boundedContext.name()) + "LovController.java");
        }

        // Entities (embedded/child entities within aggregates)
        if (boundedContext.entityIds() != null) {
            boundedContext.entityIds().stream()
                    .map(id -> repository.findById(id, EntityEntity.class).orElseThrow())
                    .filter(entity -> inScope(entity.id()))
                    .forEach(entity -> generateEntity(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, entity));
        }

        // Value objects
        if (boundedContext.valueObjectIds() != null) {
            boundedContext.valueObjectIds().stream()
                    .map(id -> repository.findById(id, ValueObjectEntity.class).orElseThrow())
                    .filter(vo -> inScope(vo.id()))
                    .forEach(vo -> generateValueObject(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, vo));
        }

        // Model mappings (discovered by scanning use case and saga steps)
        generateModelMappingsForBoundedContext(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);

        // Business rules (associated to an owned aggregate via its fact model)
        generateBusinessRulesForBoundedContext(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);

        // Pages: the context's aggregates' pages and those its declared UIs realize
        pagesOf(boundedContext).forEach(page -> generatePage(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, page));
    }

    /**
     * The pages a context generates: those of its aggregates, and those REALIZED by its declared UIs
     * (no aggregate behind them) — whether the UI lists them directly or through a realizing App's menu.
     */
    private List<PageEntity> pagesOf(BoundedContextEntity boundedContext) {
        var pages = new java.util.ArrayList<PageEntity>();
        var boundedContextAggregateIds = boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.of();
        repository.findAllOfType(PageEntity.class).stream()
                .filter(p -> p.aggregateId() != null && boundedContextAggregateIds.contains(p.aggregateId()))
                .filter(this::pageInScope)
                .forEach(pages::add);
        java.util.stream.Stream.concat(
                        repository.findAllOfType(UiEntity.class).stream()
                                .filter(u -> boundedContext.id().equals(u.boundedContextId()))
                                .flatMap(u -> java.util.stream.Stream.concat(
                                        u.pageIds().stream(),
                                        u.appIds().stream()
                                                .map(aid -> repository.findById(aid, UiAdapterEntity.class).orElse(null))
                                                .filter(java.util.Objects::nonNull)
                                                .flatMap(this::appPageIds))),
                        // an app of a service that no UI declares: its pages are still its pages
                        repository.findAllOfType(UiAdapterEntity.class).stream()
                                .filter(a -> undeclaredAppUnit(a).filter(u -> u.id().equals(boundedContext.id())
                                        && java.util.Objects.equals(u.name(), boundedContext.name())).isPresent())
                                .flatMap(this::appPageIds))
                .filter(java.util.Objects::nonNull)
                .distinct()
                .map(pid -> repository.findById(pid, PageEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .filter(p -> p.aggregateId() == null || p.aggregateId().isBlank())
                .filter(this::pageInScope)
                .forEach(pages::add);
        // and the ones the rows of those pages open, which no menu has to name
        for (int i = 0; i < pages.size(); i++) {
            flattenContent(pages.get(i).content()).map(UiComponentNodeEntity::detailPageId)
                    .filter(id -> !blank(id) && pages.stream().noneMatch(p -> id.equals(p.id())))
                    .distinct().toList().stream()
                    .map(id -> repository.findById(id, PageEntity.class).orElse(null))
                    .filter(p -> p != null && blank(p.aggregateId()) && pageInScope(p))
                    .forEach(pages::add);
        }
        return pages;
    }

    // Aggregate pages travel with their aggregate. Standalone pages must belong to the view closure.
    private boolean pageInScope(PageEntity page) {
        return inScope(blank(page.aggregateId()) ? page.id() : page.aggregateId());
    }

    /** Every page an app opens: from its menu, and the ones with a role (home, header, view, edit). */
    private java.util.stream.Stream<String> appPageIds(UiAdapterEntity app) {
        return java.util.stream.Stream.concat(menuPageIds(app.menuItems()),
                java.util.stream.Stream.of(java.util.Optional.ofNullable(app.homePageId()), java.util.Optional.ofNullable(app.headerPageId()),
                                java.util.Optional.ofNullable(app.viewPageId()), java.util.Optional.ofNullable(app.editPageId()))
                        .flatMap(java.util.Optional::stream));
    }

    /**
     * The unit that packages the pages of an app no UI declares: the one with the use cases or query
     * services they wire, else the first the app's service deploys. Empty when a UI declares it.
     */
    private java.util.Optional<BoundedContextEntity> undeclaredAppUnit(UiAdapterEntity app) {
        if (app.serviceId() == null || appPageIds(app).findAny().isEmpty()) return java.util.Optional.empty();
        if (repository.findAllOfType(UiEntity.class).stream().anyMatch(u -> u.appIds() != null && u.appIds().contains(app.id()))) {
            return java.util.Optional.empty();
        }
        var units = repository.findById(app.serviceId(), ServiceEntity.class).map(this::deployedUnits).orElse(List.of());
        return appPageIds(app)
                .map(id -> repository.findById(id, PageEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .flatMap(p -> flattenContent(p.content()))
                .map(n -> ownerUnit(units, n.useCaseId(), n.queryServiceId()))
                .flatMap(java.util.Optional::stream)
                .findFirst()
                .or(() -> units.stream().findFirst());
    }

    /**
     * The sibling modules of the service whose use cases or query services the context's designed
     * pages wire (a button that runs another context's use case): the module needs them on its
     * classpath, or the page does not compile. Not one that wires this module back (Maven refuses a
     * cycle): the lint reports it.
     */
    private List<String> wiredSiblingModules(ServiceEntity service, BoundedContextEntity unit) {
        var units = deployedUnits(service);
        return wiredUnits(units, unit).stream()
                .filter(other -> wiredUnits(units, other).stream().noneMatch(u -> u.name().equals(unit.name())))
                .map(other -> other.name().toLowerCase().replaceAll("[^a-z0-9]", ""))
                .distinct().sorted().toList();
    }

    private List<BoundedContextEntity> wiredUnits(List<BoundedContextEntity> units, BoundedContextEntity unit) {
        var result = new java.util.ArrayList<BoundedContextEntity>();
        pagesOf(unit).stream().flatMap(p -> flattenContent(p.content())).forEach(node ->
                ownerUnit(units, node.useCaseId(), node.queryServiceId())
                        .filter(o -> !o.name().equals(unit.name()))
                        .filter(o -> result.stream().noneMatch(r -> r.name().equals(o.name())))
                        .ifPresent(result::add));
        return result;
    }

    /** The deployed unit of the service that packages a use case (or a query service), if any. */
    private java.util.Optional<BoundedContextEntity> ownerUnit(List<BoundedContextEntity> units, String useCaseId, String queryServiceId) {
        if (useCaseId != null && !useCaseId.isBlank()) {
            return units.stream().filter(u -> u.useCaseIds() != null && u.useCaseIds().contains(useCaseId)).findFirst();
        }
        if (queryServiceId != null && !queryServiceId.isBlank()) {
            var qs = repository.findById(queryServiceId, QueryServiceEntity.class).orElse(null);
            if (qs == null) return java.util.Optional.empty();
            return units.stream().filter(u -> u.id().equals(qs.boundedContextId())).findFirst();
        }
        return java.util.Optional.empty();
    }

    /** The test that verifies a service against the pacts of those who call it, when the model says where they are. */
    private boolean generatePactVerification(ProjectEntity project, ServiceEntity service, String appDir) {
        var from = service.consumerPactsFrom();
        if (from == null || from.isBlank()) return false;
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));
        model.put("roles", whoSignsIn().stream().map(r -> fromJson(toJson(r))).toList());
        var states = new java.util.TreeSet<String>();
        if (from.trim().matches("https?://.*")) {
            model.put("broker", from.trim());
        } else {
            var store = repository.storePath();
            var folder = (Files.isDirectory(store) ? store : store.toAbsolutePath().getParent()).resolve(from.trim());
            if (!Files.isDirectory(folder) && folder.getParent() != null && Files.isDirectory(store) && store.toAbsolutePath().getParent() != null)
                folder = store.toAbsolutePath().getParent().resolve(from.trim());   // next to modux/, not inside it
            if (!Files.isDirectory(folder)) throw new IllegalArgumentException("Service " + service.name() + ": there is no folder '" + from + "' with the pacts of its consumers");
            var json = new com.fasterxml.jackson.databind.ObjectMapper();
            var matched = new java.util.LinkedHashMap<String, String>();
            try (var files = Files.list(folder)) {
                for (var file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                    var definition = Files.readString(file);
                    var pact = json.readTree(definition);
                    if (!service.name().equals(pact.at("/provider/name").textValue())) continue;
                    var source = "Service " + service.name() + ", pact " + file.getFileName();
                    if (onlyMessages(pact)) {
                        log.warn("{}: it holds messages, which the HTTP verification does not cover; left out", source);
                        continue;
                    }
                    var consumer = pact.at("/consumer/name");
                    if (!consumer.isTextual() || consumer.textValue().isBlank())
                        throw new IllegalArgumentException(source + ": expected a consumer name");
                    var interactions = pact.path("interactions");
                    if (!interactions.isArray() || interactions.isEmpty())
                        throw new IllegalArgumentException(source + ": expected at least one HTTP interaction");
                    for (int i = 0; i < interactions.size(); i++) {
                        var call = interactions.get(i);
                        var method = call.at("/request/method");
                        var path = call.at("/request/path");
                        var status = call.at("/response/status");
                        if (!method.isTextual() || method.textValue().isBlank() || !path.isTextual() || path.textValue().isBlank()
                                || !status.isIntegralNumber() || !status.canConvertToInt() || status.intValue() < 100 || status.intValue() > 599)
                            throw new IllegalArgumentException(source + ", interaction " + (i + 1)
                                    + ": expected HTTP request method, path and response status (100–599)");
                        for (var state : call.path("providerStates")) states.add(state.path("name").asText());
                        if (call.hasNonNull("providerState")) states.add(call.get("providerState").asText());
                    }
                    matched.put(file.getFileName().toString(), definition);
                }
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            if (matched.isEmpty()) throw new IllegalArgumentException("Service " + service.name()
                    + ": no consumer pacts in '" + from + "' name this provider");
            // Copy only after every matching pact has passed the structural checks.
            createDir(appDir, "src/test/resources/pacts");
            matched.forEach((name, definition) -> createFile(appDir, new HashMap<>(Map.of("definition", definition)),
                    "workflow-definition-json.ftl", "src/test/resources/pacts/" + name));
        }
        var methods = new HashSet<String>();
        model.put("states", states.stream().filter(s -> !s.isBlank()).map(s -> {
            var method = uncapitalize(toTypeName(s));
            for (int i = 2; !methods.add(method); i++) method = uncapitalize(toTypeName(s)) + i;
            return Map.of("name", s, "method", method);
        }).toList());
        var dir = "src/test/java/" + project.packageName().replace(".", "/") + "/pact";
        createDir(appDir, dir);
        createFile(appDir, model, "pact-provider-test.ftl", dir + "/PactProviderTest.java");
        createCustomFile(appDir, model, "pact-states.ftl", dir + "/PactStates.java");
        return true;
    }

    /** A pact of messages and no HTTP call: "messages" up to version 3, interactions of a message type in version 4. */
    private static boolean onlyMessages(com.fasterxml.jackson.databind.JsonNode pact) {
        var interactions = pact.path("interactions");
        if (interactions.isEmpty()) return pact.path("messages").isArray() && !pact.path("messages").isEmpty();
        for (var call : interactions) if (!call.path("type").asText().endsWith("/Messages")) return false;
        return true;
    }

    // ─── Service app ─────────────────────────────────────────────────────────

    private void generateServiceApp(ProjectEntity project, ServiceEntity service, String serviceDir) {
        var serviceName = serviceName(service);
        var appDir = serviceDir + "/" + serviceName + "-app";
        var packageDir = project.packageName().replace(".", "/");

        createDir(appDir, "");
        createDir(appDir, "src/main/java/" + packageDir);
        createDir(appDir, "src/main/java/" + packageDir + "/infra/in/ui");
        createDir(appDir, "src/main/resources");
        createDir(appDir, "src/test/java");
        createDir(appDir, "src/test/resources");

        Map<String, Object> appModel = new HashMap<>();
        appModel.put("project", projectToMap(project));
        appModel.put("service", serviceToMap(service));

        // The declared UI (the context's human interface) lends the @UI annotation its
        // parameters: path (= mateu's value), indexHtmlPath and frontendComponentPath.
        var deployedContextIds = deployedUnits(service).stream()
                .map(BoundedContextEntity::id)
                .collect(java.util.stream.Collectors.toSet());
        var declaredUi = repository.findAllOfType(UiEntity.class).stream()
                .filter(u -> u.boundedContextId() != null && deployedContextIds.contains(u.boundedContextId()))
                .findFirst()
                .orElse(null);
        // A UI realized DIRECTLY by pages needs no Home wrapper: the page itself
        // carries @UI (see generatePage) — generating a Home too would fight it
        // for the same path.
        var uiCarriedByPage = declaredUi != null
                && !declaredUi.pageIds().isEmpty() && declaredUi.appIds().isEmpty();
        java.util.Optional.ofNullable(declaredUi)
                .filter(u -> !uiCarriedByPage)
                .ifPresent(u -> {
                    appModel.put("ui", fromJson(toJson(u)));
                    // The pages the UI realizes hang from the Home menu.
                    var unitName = deployedUnits(service).stream()
                            .filter(unit -> unit.id().equals(u.boundedContextId()))
                            .map(BoundedContextEntity::name)
                            .findFirst().orElse(null);
                    if (unitName == null) return;
                    var moduleSlug = boundedContextSlug(unitName);
                    appModel.put("uiPages", u.pageIds().stream()
                            .map(pid -> repository.findById(pid, PageEntity.class).orElse(null))
                            .filter(java.util.Objects::nonNull)
                            .filter(this::pageInScope)
                            .map(pg -> Map.of(
                                    "label", pg.title() != null && !pg.title().isBlank() ? pg.title() : pg.name(),
                                    "className", pageClassName(pg),
                                    "field", fieldNameFromLabel(
                                            pg.title() != null && !pg.title().isBlank() ? pg.title() : pg.name(),
                                            pageSlug(pg) + "Page"),
                                    "moduleSlug", moduleSlug,
                                    "pageSlug", pageSlug(pg)))
                            .toList());
                });

        // One Home menu entry per deployed module (each pointing to that module's menu class).
        // A module produces a menu if a UI consumes one of its aggregates (CRUDs) or it has
        // exposedAsUi use cases (operation pages).
        var menuBoundedContexts = new java.util.ArrayList<Map<String, Object>>();
        deployedUnits(service).stream()
                .filter(m -> (m.aggregateIds() != null && m.aggregateIds().stream()
                                .map(id -> repository.findById(id, AggregateEntity.class).orElse(null))
                                .anyMatch(a -> a != null && hasCrudPages(service, a)))
                        || (m.useCaseIds() != null && m.useCaseIds().stream()
                                .map(id -> repository.findById(id, UseCaseEntity.class).orElseThrow())
                                .anyMatch(UseCaseEntity::exposedAsUi)))
                .forEach(m -> {
                    var entry = new HashMap<String, Object>();
                    entry.put("className", toTypeName(m.name()) + "Menu");
                    entry.put("slug", boundedContextSlug(m.name()));
                    entry.put("field", boundedContextSlug(m.name()) + "Menu");
                    menuBoundedContexts.add(entry);
                });
        appModel.put("menuModules", menuBoundedContexts);

        // Messaging bindings: every async consumer the service's contexts declare (async use
        // cases and subscriptions) must be listed in spring.cloud.function.definition and bound
        // to its topic — otherwise the consumer beans exist but never receive a message.
        var consumers = new java.util.ArrayList<Map<String, Object>>();
        for (var bc : deployedUnits(service)) {
            if (bc.useCaseIds() != null) {
                bc.useCaseIds().stream()
                        .map(id -> repository.findById(id, UseCaseEntity.class).orElseThrow())
                        .filter(UseCaseEntity::exposedAsAsync)
                        .forEach(uc -> {
                            Map<String, Object> c = new HashMap<>();
                            c.put("function", uncapitalize(capitalize(uc.name())));
                            c.put("topic", serviceName + "." + uc.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                            c.put("group", serviceName);
                            consumers.add(c);
                        });
            }
            if (bc.subscriptionIds() != null) {
                bc.subscriptionIds().stream()
                        .map(id -> repository.findById(id, SubscriptionEntity.class).orElseThrow())
                        .forEach(sub -> {
                            Map<String, Object> c = new HashMap<>();
                            c.put("function", uncapitalize(capitalize(sub.name())));
                            var table = capturedTable(sub.externalTableId());
                            c.put("topic", table != null ? table.get("topic") : sub.topicName() != null && !sub.topicName().isBlank()
                                    ? sub.topicName()
                                    : serviceName + "." + sub.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                            c.put("group", sub.consumerGroup() != null && !sub.consumerGroup().isBlank()
                                    ? sub.consumerGroup() : table == null ? serviceName : serviceName + "-" + sub.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                            if (sub.deadLetterTopic() != null && !sub.deadLetterTopic().isBlank()) c.put("dlq", sub.deadLetterTopic());
                            else if (table != null) c.put("dlq", c.get("topic") + ".dlq." + c.get("group"));
                            consumers.add(c);
                        });
            }
        }
        // the email notifications its contexts own: each one listens for its event
        for (var n : emailNotifications(project, service)) {
            Map<String, Object> c = new HashMap<>();
            c.put("function", n.get("function"));
            c.put("topic", n.get("topic"));
            c.put("group", serviceName + "-notifications");
            consumers.add(c);
        }
        for (var bc : deployedUnits(service)) {
            for (var projectionId : bc.projectionIds() != null ? bc.projectionIds() : List.<String>of()) {
                var projection = repository.findById(projectionId, ProjectionEntity.class).orElseThrow();
                var source = pollSourceOf(projection);
                if (source != null && "cdc".equals(source.get("kind"))) {
                    consumers.add(new HashMap<>(Map.of("function", uncapitalize(projectionClassName(projection)) + "Changes", "topic", source.get("topic"),
                            "dlq", source.get("topic") + ".dlq." + serviceName, "group", serviceName + "-" + projection.name().toLowerCase().replaceAll("[^a-z0-9]", ""))));
                    continue;
                }
                if (projection.handlers() == null) continue;
                for (var handler : projection.handlers()) {
                    var event = handler.domainEventId() == null ? null
                            : repository.findById(handler.domainEventId(), DomainEventEntity.class).orElse(null);
                    if (event == null) continue;
                    Map<String, Object> c = new HashMap<>();
                    c.put("function", uncapitalize(projectionClassName(projection))
                            + capitalize(handler.name()).replaceAll("[^a-zA-Z0-9]", ""));
                    c.put("topic", topicWrittenFor(event));
                    c.put("group", serviceName + "-" + projection.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                    consumers.add(c);
                }
            }
        }
        for (var bc : deployedUnits(service)) {
            for (var aggregation : aggregationsOf(bc)) {
                for (var source : aggregationSources(aggregation)) {
                    var group = serviceName + "-" + aggregation.name().toLowerCase().replaceAll("[^a-z0-9]", "");
                    consumers.add(new HashMap<>(Map.of("function", source.get("function"), "topic", source.get("topic"),
                            "dlq", source.get("topic") + ".dlq." + group, "group", group)));
                }
            }
        }
        appModel.put("consumers", consumers);

        idpFor(project).ifPresent(idp -> {
            appModel.put("idp", idp);
            // the keycloak client a person opening this service directly signs in with
            keycloakAppClients(effectiveServices(project)).stream()
                    .filter(c -> service.id().equals(c.get("serviceId"))).findFirst()
                    .ifPresent(c -> appModel.put("oidcClientId", c.get("clientId")));
        });
        appModel.put("mail", mailEnabled(project));
        appModel.put("contentStores", contentSupport.localStores(contentSupport.storesOf(deployedUnits(service)), projectSlug(project)));
        if (servesGrpc(service)) appModel.put("grpcPort", grpcPortOf(service));
        appModel.put("soap", servesSoap(service));
        appModel.put("pacts", generatePactVerification(project, service, appDir));
        createFile(appDir, appModel, "service-app-pom.ftl", "pom.xml");
        appModel.put("busIdentity", signsMessages(project));
        if (service.kafkaEncryptionEnabled()) {
            var wire = packageDir + "/infra/wire/";
            createDir(appDir, "src/main/java/" + wire);
            createDir(appDir, "src/test/java/" + wire);
            createFile(appDir, appModel, "protected-kafka.ftl", "src/main/java/" + wire + "ProtectedKafka.java");
            createFile(appDir, appModel, "protected-kafka-test.ftl", "src/test/java/" + wire + "ProtectedKafkaTest.java");
        }
        createFile(appDir, appModel, "application-yaml.ftl", "src/main/resources/application.yaml");
        createFile(appDir, appModel, "application.ftl",
                "src/main/java/" + packageDir + "/" + toClassName(service.name()) + "Application.java");
        if (service.outboxEnabled()) {
            // Transactional outbox: every send is stored with the state change, the relay delivers it
            createDir(appDir, "src/main/java/" + packageDir + "/infra/out/outbox");
            if (service.outboxEncryptionEnabled()) {
                createFile(appDir, appModel, "outbox-protection.ftl",
                        "src/main/java/" + packageDir + "/infra/out/outbox/OutboxProtection.java");
            }
            createFile(appDir, appModel, "outbox.ftl", "src/main/java/" + packageDir + "/infra/out/outbox/Outbox.java");
            createFile(appDir, appModel, "outbox-relay.ftl", "src/main/java/" + packageDir + "/infra/out/outbox/OutboxRelay.java");
            createFile(appDir, appModel, "outbox-monitor.ftl", "src/main/java/" + packageDir + "/infra/out/outbox/OutboxMonitor.java");
            createDir(appDir, "src/test/java/" + packageDir + "/infra/out/outbox");
            createFile(appDir, appModel, "outbox-recovery-test.ftl", "src/test/java/" + packageDir + "/infra/out/outbox/OutboxRecoveryTest.java");
        }
        createDir(appDir, "src/main/java/" + packageDir + "/infra/in/rest");
        createFile(appDir, appModel, "business-rule-handler.ftl",
                "src/main/java/" + packageDir + "/infra/in/rest/BusinessRuleExceptionHandler.java");
        // A Home is a UI: with nothing to show there is none (the service is reached by its APIs).
        if (!uiCarriedByPage && (declaredUi != null || !menuBoundedContexts.isEmpty())) {
            createFile(appDir, appModel, "home.ftl",
                    "src/main/java/" + packageDir + "/infra/in/ui/Home.java");
        }
    }

    // ─── Aggregate level ─────────────────────────────────────────────────────

    private void generateAggregate(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                   String boundedContextDir, String boundedContextPackageDir, AggregateEntity aggregate) {

        var aggregatePackageName = aggregate.name().toLowerCase();

        createDir(boundedContextDir,
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName + "/create");

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate-repository.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/out/" + aggregate.name() + "Repository.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate-queryservice.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/query/" + aggregate.name() + "QueryService.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "row.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/query/dto/" + aggregate.name() + "Row.java");
        // what its listing can be narrowed to: the fields with a closed list of values
        if (fieldsOf(aggregate.modelId()).stream().anyMatch(f -> !f.basicType() && f.enumId() != null && !f.enumId().isBlank() && !"id".equals(f.name()))) {
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "query-filters.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/query/dto/" + aggregate.name() + "Filters.java");
        }
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "dto.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/query/dto/" + aggregate.name() + "Dto.java");

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "create-command.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/create/Create" + aggregate.name() + "Command.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "create-usecase.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/create/Create" + aggregate.name() + "UseCase.java");

        // invariants hook: port + context generated here, default implementation scaffolded once in the custom boundedContext
        if (aggregate.invariants() != null && !aggregate.invariants().isEmpty()) {
            var aggDir = "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregate.name().toLowerCase();
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate-invariants.ftl",
                    aggDir + "/" + aggregate.name() + "Invariants.java");
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate-context.ftl",
                    aggDir + "/" + aggregate.name() + "Context.java");
            var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
            var hook = "src/main/java/" + project.packageName().replace(".", "/")
                    + "/custom/Default" + aggregate.name() + "Invariants.java";
            // said once, when the hook is scaffolded: from then on it is the developer's
            if (!java.nio.file.Files.exists(java.nio.file.Path.of(customDir, hook))) {
                for (var pending : pendingInvariants(aggregate, modeledChecks(aggregate, aggregateToMap(aggregate), "today"))) {
                    log.warn("Invariant '{}' of {}: '{}' is not enforced until it is written in Default{}Invariants",
                            pending.get("name"), aggregate.name(), pending.get("text"), aggregate.name());
                }
            }
            createCustomFile(customDir, project, service, boundedContext, aggregate, "aggregate-invariants-default.ftl", hook);
        }

        createDir(boundedContextDir,
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName + "/update");

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "update-command.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/update/Update" + aggregate.name() + "Command.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "update-usecase.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/update/Update" + aggregate.name() + "UseCase.java");

        createDir(boundedContextDir,
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName + "/delete");

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "delete-command.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/delete/Delete" + aggregate.name() + "Command.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "delete-usecase.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/delete/Delete" + aggregate.name() + "UseCase.java");

        createDir(boundedContextDir,
                "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName);
        createDir(boundedContextDir,
                "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName + "/vo");

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "vo-id.ftl",
                "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                        + "/vo/" + aggregate.name() + "Id.java");

        // Value-object enums referenced by the aggregate fields (one class per enum field)
        if (aggregate.modelId() != null && !aggregate.modelId().isBlank()) {
            var modelEntity = repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
            if (modelEntity != null && modelEntity.fields() != null) {
                modelEntity.fields().stream()
                        .filter(f -> !f.basicType() && f.enumId() != null && !f.enumId().isBlank())
                        .forEach(f -> generateAggregateEnum(
                                project, service, boundedContext, boundedContextDir, boundedContextPackageDir, aggregate, f.name(), f.enumId()));
            }
        }

        boolean hasValueObjectFields = false;
        if (hasValueObjectFields) {
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "vo-name.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                            + "/vo/" + aggregate.name() + "Name.java");
        }

        boolean hasOperations = aggregate.operations() != null && !aggregate.operations().isEmpty();
        if (hasOperations) {
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "operation-context.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                            + "/" + aggregate.name() + "OperationContext.java");
        }

        if (aggregate.operations() != null) {
            for (var operationEntity : aggregate.operations()) {
                if (operationEntity.type() == null || !"CUSTOM".equals(operationEntity.type())) {
                    continue;
                }
                // a pure lifecycle transition is the aggregate's own method: no operation class, no hook
                if (isPureTransition(operationEntity, aggregate)) continue;
                var operation = new OperationDto(
                        operationEntity.id(),
                        operationEntity.name(),
                        operationEntity.inputModelId(),
                        operationEntity.outputModelId(),
                        splitCsv(operationEntity.preconditions()),
                        listFromJson(operationEntity.sets(), FieldValueSettingDto.class),
                        splitCsv(operationEntity.emits()),
                        OperationType.valueOf(operationEntity.type()),
                        operationEntity.paginated(),
                        operationEntity.defaultPageSize(),
                        operationEntity.intent());

                Map<String, Object> model = new HashMap<>();
                model.put("project", projectToMap(project));
                model.put("service", serviceToMap(service));
                model.put("module", boundedContextToMap(boundedContext));
                model.put("aggregate", aggregateToMap(aggregate));
                model.put("operation", fromJson(toJson(operation)));
                model.put("operationInput", operationInputOf(operationEntity.inputModelId()));
                // the generic change of status (X-15): the aggregate moves the state, the hook has nothing to do
                model.put("flowChange", flowChangeTarget(aggregate, operationEntity.id()) != null);
                // The modeled body (operation-body.md), legacy fields desugared, drives the scaffold.
                model.put("steps", operationStepsModel(operationEntity));
                // An explicit modeled body generates executable control-flow structure with typed
                // two-zone leaf hooks (§5); legacy free-text bodies stay as the guided scaffold.
                boolean executable = OperationBodyDesugar.hasModeledBody(operationEntity);
                model.put("executable", executable);
                if (executable) {
                    var body = executableBodyModel(operationEntity, aggregate, boundedContext, packageOf(project, boundedContext));
                    model.put("executableBody", body);
                    if (Boolean.TRUE.equals(body.get("readsLists"))) {
                        createFile(boundedContextDir, model, "list-item.ftl",
                                "src/main/java/" + boundedContextPackageDir + "/domain/ListItem.java");
                    }
                }

                createFile(boundedContextDir, model, "custom-operation.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                                + "/" + capitalize(operation.name()) + aggregate.name() + "Operation.java");

                // developer-owned default implementation of the operation (custom boundedContext, write-once)
                var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
                createCustomFile(customDir, model, "aggregate-operation-default.ftl",
                        "src/main/java/" + project.packageName().replace(".", "/")
                                + "/custom/Default" + capitalize(operation.name()) + aggregate.name() + "Operation.java");
            }
        }

        // a status flow defined by data (X-15): its domain access and the adapter over the code tables
        var statusFlow = statusFlowOf(aggregate);
        if (statusFlow != null) {
            var flowModel = aggregateModel(project, service, boundedContext, aggregate);
            flowModel.put("flow", statusFlow);
            createFile(boundedContextDir, flowModel, "status-flow.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                            + "/" + statusFlow.get("className") + ".java");
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence");
            createFile(boundedContextDir, flowModel, "status-flow-tables.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + statusFlow.get("className") + "Tables.java");
        }

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate.ftl",
                "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                        + "/" + aggregate.name() + ".java");

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "dbentity.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "Entity.java");
        if (isAudited(aggregate)) {
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate-history.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "History.java");
        }
        // The repository port has a single implementation: JPA for a normal aggregate, event-sourced
        // (events as the source of truth, with a state snapshot for reads) for an event-sourced one.
        if (!isEventSourced(aggregate)) {
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "dbrepository.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "DBRepository.java");
        }
        // while it is still kept in the system it is taken over from
        generateCopy(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, aggregate);
        // which rows the caller may reach: its scope (tenancy) and the aggregate's access policies
        // (an event-sourced one through its current-state snapshot)
        if (isScoped(aggregate) || !accessPoliciesOf(aggregate).isEmpty()) {
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate-access.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "Access.java");
        }
        var queryModel = aggregateModel(project, service, boundedContext, aggregate);
        queryModel.put("rowLookups", rowLookupsOf(project, boundedContext, aggregate));
        // a row that names a restricted aggregate shows its name only to whoever may read it
        var rowLookupRoles = new HashMap<String, List<String>>();
        for (var id : boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of()) {
            if (id.equals(aggregate.id())) continue;
            repository.findById(id, AggregateEntity.class).ifPresent(other -> rowLookupRoles.put(uncapitalize(other.name()) + "Id", rolesOfRows(other)));
        }
        for (var f : fieldsOf(aggregate.modelId())) {
            referencedAggregateOf(f).ifPresent(target -> rowLookupRoles.put(f.name(), rolesOfRows(target)));
        }
        queryModel.put("rowLookupRoles", rowLookupRoles);
        searchOf(aggregate, boundedContext).ifPresent(op -> {
            queryModel.put("search", searchModel(project, aggregateTableName(aggregate), op));
            createTextSearch(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);
        });
        createFile(boundedContextDir, queryModel, "dbqueryservice.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "DBQueryService.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "entityrepository.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EntityRepository.java");
        generateChildCollections(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, aggregate);

        // Event-sourced aggregates also get an append-only event store (entity + repository + appender).
        // The aggregate's current-state JPA persistence above stays for now; making the event store the
        // source of truth (reconstitution) is the next step — see docs/design/event-sourcing.md.
        if (isEventSourced(aggregate)) {
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "es-event-entity.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EventEntity.java");
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "es-event-store.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EventStore.java");
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "es-event-protection.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EventProtection.java");
            createFile(boundedContextDir, project, service, boundedContext, aggregate, "es-event-appender.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EventAppender.java");

            // decode stored payloads to typed domain events, so the fold hook works with real events
            var esModel = aggregateModel(project, service, boundedContext, aggregate);
            var boundedContextEventNames = (boundedContext.domainEventIds() != null ? boundedContext.domainEventIds() : List.<String>of()).stream()
                    .map(eid -> repository.findById(eid, DomainEventEntity.class).orElse(null))
                    .filter(java.util.Objects::nonNull)
                    .map(DomainEventEntity::name)
                    .toList();
            esModel.put("domainEvents", boundedContextEventNames);

            createFile(boundedContextDir, esModel, "es-codec.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EventCodec.java");
            // event-sourced port implementation (appends events + keeps a state snapshot; folds on read)
            createFile(boundedContextDir, esModel, "es-repository.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EventSourcedRepository.java");
            // two-zone hook: how operations produce events and how the typed event stream folds into state
            createFile(boundedContextDir, esModel, "es-handler.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "EventSourcing.java");
            var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
            createCustomFile(customDir, esModel, "es-handler-default.ftl",
                    "src/main/java/" + project.packageName().replace(".", "/")
                            + "/custom/Default" + aggregate.name() + "EventSourcing.java");
        }

        var crudPages = hasCrudPages(service, aggregate);
        if (crudPages) {
        createDir(boundedContextDir,
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + aggregatePackageName);

        createFile(boundedContextDir, project, service, boundedContext, aggregate, "crud-adapter.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + aggregatePackageName
                        + "/" + aggregate.name() + "CrudAdapter.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "crud-orchestrator.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + aggregatePackageName
                        + "/" + aggregate.name() + "CrudOrchestrator.java");
        var viewModel = aggregateModel(project, service, boundedContext, aggregate);
        viewModel.put("lookups", lookupsOf(project, service, boundedContext, aggregate.modelId()));
        // a whole model inside is typed part by part (one shown by a feature switch stays one field)
        var parts = heldParts(aggregate.modelId());
        for (var f : (List<?>) ((Map<?, ?>) viewModel.get("aggregate")).get("fields")) {
            if (f instanceof Map<?, ?> fm && (fm.containsKey("visibleWhenJava") || fm.containsKey("requiredWhenJava"))) parts.remove(fm.get("name"));
        }
        viewModel.put("heldParts", parts);
        // a list of value objects is edited as an inline grid: one row class per listed model
        for (var f : (List<?>) ((Map<?, ?>) viewModel.get("aggregate")).get("fields")) {
            if (f instanceof Map<?, ?> fm && fm.get("gridClass") instanceof String gridClass) {
                repository.findById((String) fm.get("modelId"), ModelEntity.class).ifPresent(gm -> {
                    Map<String, Object> filaModel = buildBaseModel(project, service, boundedContext);
                    filaModel.put("rowPackage", project.packageName() + "." + boundedContext.name().toLowerCase()
                            .replaceAll("[^a-z0-9]", "") + ".infra.in.ui.pages." + aggregatePackageName);
                    filaModel.put("rowOwner", aggregate.name() + "ViewModel");
                    filaModel.put("pageRoles", rolesOfRows(aggregate));
                    filaModel.put("gridModel", fromJson(toJson(gm)));
                    filaModel.put("gridClassName", gridClass);
                    createFile(boundedContextDir, filaModel, "usecase-page-fila.ftl",
                            "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + aggregatePackageName
                                    + "/" + gridClass + ".java");
                });
            }
        }
        createFile(boundedContextDir, viewModel, "crud-viewmodel.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + aggregatePackageName
                        + "/" + aggregate.name() + "ViewModel.java");
        createFile(boundedContextDir, queryModel, "options-supplier.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/suppliers/"
                        + aggregate.name() + "IdOptionsSupplier.java");
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "label-supplier.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/suppliers/"
                        + aggregate.name() + "IdLabelSupplier.java");
        }

        // ─── Tests ────────────────────────────────────────────────────────────────
        createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName);
        createFile(boundedContextDir, project, service, boundedContext, aggregate, "aggregate-test.ftl",
                "src/test/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                        + "/" + aggregate.name() + "Test.java");

        createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName + "/create");
        // its rules refuse empty fields and no values are known that keep them: nothing true to test
        var ruled = aggregateModel(project, service, boundedContext, aggregate);
        var testable = ruled.containsKey("samples") || ((List<?>) ruled.get("modeledChecks")).isEmpty();
        if (testable && !Boolean.FALSE.equals(aggregate.creatable())) createFile(boundedContextDir, project, service, boundedContext, aggregate, "create-usecase-test.ftl",
                "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/create/Create" + aggregate.name() + "UseCaseTest.java");

        createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName + "/update");
        if (testable) createFile(boundedContextDir, project, service, boundedContext, aggregate, "update-usecase-test.ftl",
                "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/update/Update" + aggregate.name() + "UseCaseTest.java");

        createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName + "/delete");
        if (!Boolean.FALSE.equals(aggregate.deletable())) createFile(boundedContextDir, project, service, boundedContext, aggregate, "delete-usecase-test.ftl",
                "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + aggregatePackageName
                        + "/delete/Delete" + aggregate.name() + "UseCaseTest.java");

        // E2E test (it drives the aggregate's CRUD pages)
        if (crudPages) {
            var e2eModel = aggregateModel(project, service, boundedContext, aggregate);
            e2eModel.put("lookups", lookupsOf(project, service, boundedContext, aggregate.modelId()));
            e2eModel.put("e2eListUrl", crudRouteOf(aggregate));
            createFile(boundedContextDir, e2eModel, "e2e-aggregate.ftl",
                    "src/test/java/" + boundedContextPackageDir + "/e2e/" + aggregate.name() + "E2ETest.java");
        }
    }

    // ─── Use Cases ────────────────────────────────────────────────────────────

    /** Where a use case answers over REST, if anybody calls it there. */
    private void generateRestController(ProjectEntity project, BoundedContextEntity boundedContext, String boundedContextDir,
                                        String boundedContextPackageDir, UseCaseEntity useCase, Map<String, Object> model) {
        if (useCase.exposedAsRest() || calledThroughInboundAcl(boundedContext, useCase) || calledRemotely(useCase)
                || targetOfAWorkflow(useCase)) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/rest");
            model.put("sunset", sunsetOf("use case " + useCase.name(), useCase.sunsetDate()));
            createFile(boundedContextDir, model, "usecase-rest-controller.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/rest/"
                            + toTypeName(useCase.name()) + "Controller.java");
            if (useCase.aiOperationType() == UseCaseEntity.AiOperationType.COMMAND && !localPermissions()) {
                model.put("reviewPath", restPathOf(useCase));
                model.put("proposals", BatonCatalogue.Tool.proposals(useCase.restHttpMethod()));
                model.put("approvalRole", approvalRoles(project, boundedContext).get(useCase.id()));
                createFile(boundedContextDir, model, "baton-review-controller.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/infra/in/rest/" + toTypeName(useCase.name()) + "ReviewController.java");
            }
        }
    }

    private void generateUseCase(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                 String boundedContextDir, String boundedContextPackageDir, UseCaseEntity useCase) {
        var trio = crudTrioOf(boundedContext, useCase);
        if (trio != null) {
            generateCrudTrioUseCase(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, useCase, trio);
            return;
        }
        var ucSlug = useCase.name().toLowerCase().replaceAll("[^a-z0-9]", "");
        // File/class names go through the safe type name: display names may contain spaces.
        var ucClass = toTypeName(useCase.name());
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug);

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        var usecaseMap = enrichUseCaseMap(useCase);
        // the record a mapper call builds its source with: the gateway's, when the model is one of its
        var gatewayTypes = gatewayDtoTypes(project, boundedContext);
        var mappers = project.packageName() + "." + boundedContextSlug(boundedContext.name()) + ".application.mappers";
        if (usecaseMap.get("steps") instanceof List<?> ucSteps) {
            for (var st : ucSteps) {
                if (st instanceof Map<?, ?> stMap && stMap.get("mapper") instanceof Map<?, ?> mapperMap) {
                    @SuppressWarnings("unchecked") var call = (Map<String, Object>) mapperMap;
                    call.put("sourceTypeFqn", gatewayTypes.getOrDefault((String) call.get("sourceModelId"),
                            mappers + ".dto." + call.get("sourceType")));
                    // what its mapper goes into is at hand as a value of its own, or as JSON: read as the record it is
                    if (!gatewayTypes.containsKey((String) call.get("sourceModelId")) && call.get("args") instanceof List<?> args) {
                        @SuppressWarnings("unchecked") var values = (List<String>) args;
                        ((Map<?, ?>) call.get("nested")).forEach((i, f) -> {
                            var field = (ModelFieldEntity) f;
                            var type = gatewayTypes.getOrDefault(field.modelId(), mappers + ".dto."
                                    + repository.findById(field.modelId(), ModelEntity.class).map(m -> typeName(m.name())).orElse("Object"));
                            values.set((Integer) i, mappers + ".Payloads." + (isList(field) ? "list" : "read") + "(" + values.get((Integer) i) + ", " + type + ".class)");
                        });
                    }
                }
            }
        }
        model.put("usecase", usecaseMap);
        if (useCase.inputModelId() != null && !useCase.inputModelId().isBlank()) {
            var inputModel = repository.findById(useCase.inputModelId(), ModelEntity.class).orElse(null);
            model.put("inputModel", inputModel != null ? withConstraints(inputModel) : null);
        }
        if (useCase.outputModelId() != null && !useCase.outputModelId().isBlank()) {
            var outputModel = repository.findById(useCase.outputModelId(), ModelEntity.class).orElse(null);
            model.put("outputModel", outputModel != null ? fromJson(toJson(outputModel)) : null);
        }

        if (fieldsOf(useCase.inputModelId()).stream().anyMatch(f -> f.type() == FieldDataType.array || holds(f))) {
            generateLenientJsonText(project, boundedContext, boundedContextDir, boundedContextPackageDir);
        }
        createFile(boundedContextDir, model, "usecase-command.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug
                        + "/" + ucClass + "Command.java");
        if (model.get("outputModel") != null) {
            createFile(boundedContextDir, model, "usecase-result.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug
                            + "/" + ucClass + "Result.java");
        }
        if (model.get("usecase") instanceof Map<?, ?> ucMap && ucMap.get("outcome") != null) {
            createFile(boundedContextDir, model, "usecase-outcome.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug
                            + "/" + ucClass + "Outcome.java");
        }
        createFile(boundedContextDir, model, "usecase.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug
                        + "/" + ucClass + "UseCase.java");

        // custom-steps hook: port in the generated boundedContext, default implementation in the custom boundedContext
        // from the enriched steps: a step the template could not write became a Custom hook too
        @SuppressWarnings("unchecked")
        var enriched = (List<Map<String, Object>>) ((Map<String, Object>) model.get("usecase")).get("steps");
        var hasCustomStep = enriched != null && enriched.stream().anyMatch(st -> "Custom".equals(st.get("type")));
        if (enriched != null) {
            for (var st : enriched) {
                if (!"CallRemoteUseCase".equals(st.get("type")) || !(st.get("remote") instanceof Map<?, ?> remote)) continue;
                Map<String, Object> clientModel = buildBaseModel(project, service, boundedContext);
                clientModel.put("remote", remote);
                if (remote.get("response") instanceof List<?> answered
                        && answered.stream().anyMatch(f -> Boolean.TRUE.equals(((Map<?, ?>) f).get("structured")))) {
                    generateLenientJsonText(project, boundedContext, boundedContextDir, boundedContextPackageDir);
                }
                // the caller's identity travels to sibling services when the system has a login
                var propagateIdentity = idpFor(project).isPresent() || whoSignsIn().stream()
                        .anyMatch(r -> inProject(r.projectId(), project));
                clientModel.put("propagateIdentity", propagateIdentity);
                if (scopeOf(project) != null) clientModel.put("scopeHeader", scopeMap(scopeOf(project)).get("header"));
                if (propagateIdentity && !Boolean.TRUE.equals(remote.get("external"))) {
                    createFile(boundedContextDir, clientModel, "identity-propagation.ftl",
                            "src/main/java/" + boundedContextPackageDir + "/infra/out/remote/IdentityPropagation.java");
                }
                createFile(boundedContextDir, clientModel, "remote-usecase-client.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/application/out/remote/" + remote.get("className") + "Client.java");
                createFile(boundedContextDir, clientModel, "remote-usecase-rest-client.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/infra/out/remote/" + remote.get("className") + "RestClient.java");
            }
        }
        if (hasCustomStep) {
            createFile(boundedContextDir, model, "usecase-steps.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug
                            + "/" + ucClass + "Steps.java");
            var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
            createCustomFile(customDir, model, "usecase-steps-default.ftl",
                    "src/main/java/" + project.packageName().replace(".", "/")
                            + "/custom/Default" + ucClass + "Steps.java");
        }

        generateRestController(project, boundedContext, boundedContextDir, boundedContextPackageDir, useCase, model);

        // exposedAsUi: a Mateu page whose fields are the command and whose primary action
        // executes the use case (view model only; menu wiring happens with the module menu).
        if (useCase.exposedAsUi()) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + ucSlug);

            // Array fields backed by a model become inline-editable grids: resolve each
            // referenced model to a generated row class (one per model, next to the page).
            // The output's lists get the same row classes, shown as read-only grids.
            var gridClasses = new HashMap<String, String>();
            for (var modelId : java.util.stream.Stream.of(useCase.inputModelId(), useCase.outputModelId())
                    .filter(id -> id != null && !id.isBlank()).distinct().toList()) {
                repository.findById(modelId, ModelEntity.class).ifPresent(im -> {
                    for (var f : im.fields() != null ? im.fields() : List.<ModelFieldEntity>of()) {
                        if (!f.basicType() && f.modelId() != null && !f.modelId().isBlank()
                                && f.type() != null && "array".equals(f.type().name())) {
                            repository.findById(f.modelId(), ModelEntity.class).ifPresent(gm -> {
                                var className = toTypeName(gm.name()) + "Fila";
                                gridClasses.put(f.modelId(), className);
                                Map<String, Object> filaModel = buildBaseModel(project, service, boundedContext);
                                filaModel.put("usecase", enrichUseCaseMap(useCase));
                                filaModel.put("pageRoles", effectiveAllowedRoles(useCase));
                                filaModel.put("gridModel", fromJson(toJson(gm)));
                                filaModel.put("gridClassName", className);
                                createFile(boundedContextDir, filaModel, "usecase-page-fila.ftl",
                                        "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/"
                                                + ucSlug + "/" + className + ".java");
                            });
                        }
                    }
                });
            }
            model.put("gridClasses", gridClasses);
            var lookups = lookupsOf(project, service, boundedContext, useCase.inputModelId());
            readModelLookupsOf(project, boundedContext, useCase, boundedContextDir, boundedContextPackageDir)
                    .forEach(lookups::putIfAbsent);
            model.put("lookups", lookups);
            model.put("enumOptions", enumOptionsOf(useCase));
            model.put("heldParts", heldParts(useCase.inputModelId()));

            // who may open the page: the roles of its use case (also checked when it runs)
            model.put("pageRoles", effectiveAllowedRoles(useCase));
            var templateFile = pageTemplateFile(useCase);
            if (templateFile != null) {
                model.put("template", pageTemplateModel(project, boundedContext, useCase, gridClasses));
            }
            createFile(boundedContextDir, model, templateFile != null ? templateFile : "usecase-page.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + ucSlug
                            + "/" + ucClass + "Page.java");
        }

        if (useCase.exposedAsAsync()) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/async");
            model.put("busIdentity", signsMessages(project));
            if (signsMessages(project)) {
                createFile(boundedContextDir, model, "message-identity.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/infra/in/async/MessageIdentity.java");
            }
            createFile(boundedContextDir, model, "usecase-async-consumer.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/async/"
                            + ucClass + "Consumer.java");
        }

        // Unit test for custom use case
        createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug);
        Map<String, Object> testModel = buildBaseModel(project, service, boundedContext);
        testModel.put("usecase", enrichUseCaseMap(useCase));
        if (useCase.inputModelId() != null && !useCase.inputModelId().isBlank()) {
            var inputModel = repository.findById(useCase.inputModelId(), ModelEntity.class).orElse(null);
            testModel.put("inputModel", inputModel != null ? fromJson(toJson(inputModel)) : null);
        }
        if (model.get("outputModel") != null) {
            testModel.put("outputModel", model.get("outputModel"));
        }
        createFile(boundedContextDir, testModel, "usecase-test.ftl",
                "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug
                        + "/" + ucClass + "UseCaseTest.java");
        if (useCase.scenarios() == null || useCase.scenarios().isEmpty()) return;
        var testRoot = customTestRoot(project, service);
        var exampleIndex = 0;
        for (var scenario : useCase.scenarios()) {
            if (scenario.id() == null || scenario.id().isBlank()) continue;
            var key = useCase.id() + "/" + scenario.id();
            var example = ScenarioExample.of(scenario, usecaseMap, fieldsOf(useCase.inputModelId()), fieldsOf(useCase.outputModelId()),
                    id -> repository.findById(id, DomainEventEntity.class).map(e -> fieldsOf(payloadModelOf(e))).orElse(List.of()));
            // The marker is the contract with test-report and af. An existing developer test always wins.
            if (example.isPresent() && ScenarioTests.find(testRoot, key).isEmpty()) {
                var exampleClass = ucClass + "Example" + ++exampleIndex + "Test";
                var data = new HashMap<>(testModel);
                data.put("exampleClass", exampleClass);
                data.put("example", example.get());
                data.put("key", key);
                data.put("title", scenario.name() == null || scenario.name().isBlank() ? scenario.id() : scenario.name());
                createFile(boundedContextDir, data, "scenario-example.ftl",
                        "src/test/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug + "/" + exampleClass + ".java");
                continue;
            }
            generateScenarioTest(project, service, useCase.id(), useCase.name(), ucClass, scenario.id(), scenario.name(),
                    new io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ScenarioElements(repository.allElements())
                            .text(useCase, scenario));
        }
    }

    private java.nio.file.Path customTestRoot(ProjectEntity project, ServiceEntity service) {
        return java.nio.file.Path.of(project.outputPath(), serviceName(service), serviceName(service) + "-custom", "src", "test", "java");
    }

    /**
     * A scenario becomes a red test in the custom zone, once: from then on it is the developer's.
     * When the scenario changes later the test is not touched; the generation says they differ.
     */
    private void generateScenarioTest(ProjectEntity project, ServiceEntity service, String ownerId, String owner, String ownerClass,
                                      String id, String name, String text) {
        if (id == null || id.isBlank() || text == null || text.isBlank()) return; // modux:validate says so
        var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
        var testRoot = customTestRoot(project, service);
        var title = name == null || name.isBlank() ? id : name;
        var key = ownerId + "/" + id;
        var written = ScenarioTests.find(testRoot, key);
        if (written.isPresent()) {
            if (!ScenarioTests.quotes(written.get(), text)) {
                log.warn("The scenario «{}» of {} says something else now; its test was left as it is, review it: {}",
                        title, owner, written.get());
            }
            return;
        }
        var packageDir = "src/test/java/" + project.packageName().replace(".", "/") + "/custom/";
        var base = ownerClass + toTypeName(title);
        var className = base + "Test";
        for (var n = 2; new File(customDir + "/" + packageDir + className + ".java").exists(); n++) className = base + n + "Test";
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("scenario", Map.of("owner", owner, "key", key, "name", title, "text", text.strip(),
                "lines", ScenarioTests.lines(text), "className", className,
                "method", JavaNames.safe(java.beans.Introspector.decapitalize(toTypeName(title)))));
        createCustomFile(customDir, model, "scenario-test.ftl", packageDir + className + ".java");
    }

    /**
     * An external system calls this use case through the context's inbound ACL (the editor's
     * «external system → use case» gesture). The call has to arrive somewhere: that is the use
     * case's REST endpoint, whether or not it was also flagged exposedAsRest.
     */
    private static boolean calledThroughInboundAcl(BoundedContextEntity boundedContext, UseCaseEntity useCase) {
        return boundedContext.acls() != null && boundedContext.acls().stream()
                .filter(a -> a.direction() != null && "INBOUND".equalsIgnoreCase(String.valueOf(a.direction())))
                .anyMatch(a -> a.translatedUseCaseIds() != null && a.translatedUseCaseIds().contains(useCase.id()));
    }

    /**
     * The Mateu renderer a service's own screens are drawn with: the design system of the UI shell
     * that federates it, so a screen looks the same opened in the shell or on its own. A service in
     * no shell (or in shells that disagree: the first one wins) gets the default renderer.
     */
    private String rendererOf(ServiceEntity service) {
        return repository.findAllOfType(UiShellEntity.class).stream()
                .filter(sh -> sh.serviceIds() != null && sh.serviceIds().contains(service.id()))
                .map(UiShellEntity::designSystem)
                .filter(d -> d != null && !d.isBlank())
                .findFirst()
                .map(GeneratedDependencies::rendererFor)
                .orElse(GeneratedDependencies.DEFAULT_RENDERER);
    }

    /** The shell's density as Mateu's enum constant ({@code COMPACT}); null = Mateu's default. */
    private static String densityOf(UiShellEntity shell) {
        var d = shell.density();
        if (d == null || d.isBlank()) return null;
        return switch (d.trim().toUpperCase()) {
            case "COMPACT", "DENSE" -> "COMPACT";
            default -> null;
        };
    }

    /**
     * Whether a UI consumes this aggregate's CRUD, which is what its pages are the surface of (an
     * actor only gets permissions, an external system or another context the REST API): an app
     * that has it in its menu, a page bound to it, or a UI shell federating its service.
     */
    private boolean hasCrudPages(ServiceEntity service, AggregateEntity aggregate) {
        var slug = aggregate.name().toLowerCase().replaceAll("[^a-z0-9]", "");
        // a code table always has its admin screen
        return modelSugar.isCodeTable(aggregate.id()) || modelSugar.isFeatureSettings(aggregate.id())
                || repository.findAllOfType(UiShellEntity.class).stream()
                        .anyMatch(sh -> sh.serviceIds() != null && sh.serviceIds().contains(service.id()))
                || repository.findAllOfType(PageEntity.class).stream()
                        .anyMatch(p -> aggregate.id().equals(p.aggregateId()))
                || repository.findAllOfType(UiAdapterEntity.class).stream()
                        .flatMap(a -> flattenMenu(a.menuItems()).stream())
                        .anyMatch(it -> aggregate.id().equals(it.aggregateId())
                                || (it.route() != null && it.route().toLowerCase().replaceAll("[^a-z0-9]", "").equals(slug)));
    }

    /**
     * The fields that pick an instance of an aggregate, by name: {@code libroId} is a Libro. Only
     * the aggregates of this context with CRUD pages count, since those are the ones that get the
     * option and label suppliers a lookup needs. Field name → the suppliers' package and prefix.
     */
    /**
     * The context's lookups (by field name) plus the explicit references of one model's fields
     * ({@code referenceAggregateId}, X-11): {@code companyProfileId} picks a Profile whatever its name.
     * An explicit reference wins over the name.
     */
    private Map<String, Map<String, String>> lookupsOf(ProjectEntity project, ServiceEntity service,
                                                       BoundedContextEntity boundedContext, String modelId) {
        var lookups = lookupsOf(project, service, boundedContext);
        for (var f : fieldsOf(modelId)) {
            referencedAggregateOf(f)
                    .filter(target -> boundedContext.aggregateIds() != null && boundedContext.aggregateIds().contains(target.id()))
                    .filter(target -> hasCrudPages(service, target))
                    .ifPresent(target -> lookups.put(f.name(), Map.of(
                            "suppliers", project.packageName() + "." + boundedContext.name().toLowerCase().replaceAll("[^a-z0-9]", "")
                                    + ".infra.in.ui.suppliers." + target.name())));
        }
        return lookups;
    }

    /** The aggregate a field explicitly references ({@code referenceAggregateId}), if any. */
    private java.util.Optional<AggregateEntity> referencedAggregateOf(ModelFieldEntity field) {
        if (field == null || field.referenceAggregateId() == null || field.referenceAggregateId().isBlank()) {
            return java.util.Optional.empty();
        }
        return repository.findById(field.referenceAggregateId(), AggregateEntity.class);
    }

    private Map<String, Map<String, String>> lookupsOf(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext) {
        var lookups = new HashMap<String, Map<String, String>>();
        for (var id : boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of()) {
            repository.findById(id, AggregateEntity.class)
                    .filter(aggregate -> hasCrudPages(service, aggregate))
                    .ifPresent(aggregate -> lookups.put(uncapitalize(aggregate.name()) + "Id", Map.of(
                            "suppliers", project.packageName() + "." + boundedContext.name().toLowerCase().replaceAll("[^a-z0-9]", "")
                                    + ".infra.in.ui.suppliers." + aggregate.name())));
        }
        return lookups;
    }

    /**
     * The input fields of a use case that name an aggregate of ANOTHER context ({@code concertId} in
     * Sales, Concert living in Catalog) which this context keeps a read model of: the form picks one
     * from that read model, shown by its first text field, instead of asking for an id. The
     * suppliers are generated here, next to the page; a name clash with an aggregate of the context
     * itself is left to that aggregate's own lookup ({@link #lookupsOf}).
     */
    private Map<String, Map<String, String>> readModelLookupsOf(ProjectEntity project, BoundedContextEntity boundedContext,
                                                               UseCaseEntity useCase, String boundedContextDir,
                                                               String boundedContextPackageDir) {
        var lookups = new HashMap<String, Map<String, String>>();
        if (useCase.inputModelId() == null || useCase.inputModelId().isBlank()) return lookups;
        var input = repository.findById(useCase.inputModelId(), ModelEntity.class).orElse(null);
        if (input == null || input.fields() == null) return lookups;
        var contextSlug = boundedContext.name().toLowerCase().replaceAll("[^a-z0-9]", "");
        var basePackage = project.packageName() + "." + contextSlug;
        for (var field : input.fields()) {
            if (!field.basicType() || field.name() == null || !field.name().endsWith("Id") || field.name().equals("id")) continue;
            var referenced = field.name().substring(0, field.name().length() - 2);
            for (var rmId : boundedContext.readModelIds() != null ? boundedContext.readModelIds() : List.<String>of()) {
                var rm = repository.findById(rmId, ReadModelEntity.class).orElse(null);
                if (rm == null || rm.aggregateId() == null) continue;
                var aggregate = repository.findById(rm.aggregateId(), AggregateEntity.class).orElse(null);
                if (aggregate == null || !aggregate.name().equalsIgnoreCase(referenced)) continue;
                var labelAccessor = repository.findById(rm.modelId(), ModelEntity.class)
                        .map(m -> m.fields() == null ? List.<ModelFieldEntity>of() : m.fields()).orElse(List.of()).stream()
                        .filter(f -> f.basicType() && f.type() != null && "string".equals(f.type().name()) && !"id".equals(f.name()))
                        .map(ModelFieldEntity::name)
                        .findFirst().orElse("id");
                var className = toTypeName(rm.name()).replaceAll("ReadModel$", "") + "ReadModel";
                var supplierPackage = basePackage + ".infra.in.ui.suppliers";
                var supplierModel = new HashMap<String, Object>();
                supplierModel.put("supplierPackage", supplierPackage);
                supplierModel.put("className", className);
                // two contexts of one service may keep a view of the same name: the bean name says whose
                supplierModel.put("beanPrefix", contextSlug + className);
                supplierModel.put("queryService", basePackage + ".application.query." + className + "QueryService");
                supplierModel.put("queryServiceSimple", className + "QueryService");
                supplierModel.put("labelAccessor", labelAccessor);
                supplierModel.put("aggregateName", aggregate.name());
                supplierModel.put("readModelName", rm.name());
                // the names of restricted rows follow their restriction
                supplierModel.put("rowRoles", rolesOfReadModelRows(rm, aggregate));
                supplierModel.put("rowNames", project.packageName() + ".application.RowNames");
                supplierModel.put("fieldName", field.name());
                var dir = "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/suppliers/";
                createDir(boundedContextDir, dir);
                createFile(boundedContextDir, supplierModel, "readmodel-options-supplier.ftl", dir + className + "IdOptionsSupplier.java");
                createFile(boundedContextDir, supplierModel, "readmodel-label-supplier.ftl", dir + className + "IdLabelSupplier.java");
                lookups.put(field.name(), Map.of("suppliers", supplierPackage + "." + className));
                break;
            }
        }
        return lookups;
    }

    /** What the screens call it: a reference is called as what it refers to ({@code toolId} is «Tool»), unless the model says. */
    private String labelOf(ModelFieldEntity f) {
        if (f.label() != null && !f.label().isBlank() || f.name() == null || !f.name().matches(".+Id")) return f.label();
        var other = f.name().substring(0, f.name().length() - 2);
        var refers = f.referenceAggregateId() != null && !f.referenceAggregateId().isBlank()
                || repository.findAllOfType(AggregateEntity.class).stream().anyMatch(a -> other.equalsIgnoreCase(a.name()));
        return refers ? humanize(other) : f.label();
    }

    /**
     * The fields of an aggregate's listing that name another aggregate of its context
     * ({@code salaId} is a Sala): the listing shows that one's label, not its id. Field name →
     * the query service that knows the label.
     */
    private Map<String, String> rowLookupsOf(ProjectEntity project, BoundedContextEntity boundedContext, AggregateEntity aggregate) {
        var lookups = new HashMap<String, String>();
        for (var id : boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of()) {
            if (id.equals(aggregate.id())) continue;
            repository.findById(id, AggregateEntity.class).ifPresent(other -> lookups.put(
                    uncapitalize(other.name()) + "Id",
                    project.packageName() + "." + boundedContext.name().toLowerCase().replaceAll("[^a-z0-9]", "")
                            + ".application.query." + other.name() + "QueryService"));
        }
        // explicit references (X-11), self references included: the label is read lazily
        for (var f : fieldsOf(aggregate.modelId())) {
            referencedAggregateOf(f)
                    .filter(target -> boundedContext.aggregateIds() != null && boundedContext.aggregateIds().contains(target.id()))
                    .ifPresent(target -> lookups.put(f.name(),
                            project.packageName() + "." + boundedContext.name().toLowerCase().replaceAll("[^a-z0-9]", "")
                                    + ".application.query." + target.name() + "QueryService"));
        }
        return lookups;
    }

    /**
     * The modelled delete of this aggregate when someone added rules to it. A screen has to run
     * that one: the plain delete behind the CRUD pages knows nothing about those rules.
     */
    private java.util.Optional<UseCaseEntity> customDeleteOf(AggregateEntity aggregate) {
        var deleteId = io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudUseCases
                .idsOf(aggregate.id()).get(2);
        return repository.findAllOfType(BoundedContextEntity.class).stream()
                .filter(bc -> bc.useCaseIds() != null && bc.useCaseIds().contains(deleteId))
                .findFirst()
                .flatMap(bc -> repository.findById(deleteId, UseCaseEntity.class)
                        .filter(useCase -> crudTrioOf(bc, useCase) == null));
    }

    /** The input fields with fixed values: field name → the constants its select offers. */
    private Map<String, List<String>> enumOptionsOf(UseCaseEntity useCase) {
        var options = new HashMap<String, List<String>>();
        if (useCase.inputModelId() == null || useCase.inputModelId().isBlank()) return options;
        repository.findById(useCase.inputModelId(), ModelEntity.class).ifPresent(input -> {
            for (var field : input.fields() != null ? input.fields() : List.<ModelFieldEntity>of()) {
                if (field.enumId() == null || field.enumId().isBlank()) continue;
                repository.findById(field.enumId(), EnumEntity.class).ifPresent(e ->
                        options.put(field.name(), e.values().stream().map(v -> toEnumConstant(v.id())).toList()));
            }
        });
        return options;
    }

    private String projectionClassName(ProjectionEntity projection) {
        var rawName = capitalize(projection.name());
        return rawName.endsWith("Projection") ? rawName : rawName + "Projection";
    }

    /** The query operation a menu entry points at (its first one when it names none). */
    private java.util.Optional<QueryOperationEntity> queryOperationOfMenuItem(UiMenuItemEntity item) {
        if (item.queryServiceId() == null || item.queryServiceId().isBlank()) return java.util.Optional.empty();
        return repository.findById(item.queryServiceId(), QueryServiceEntity.class)
                .flatMap(qs -> qs.operations() == null ? java.util.Optional.empty() : qs.operations().stream()
                        .filter(op -> item.queryOperationId() == null || item.queryOperationId().equals(op.id()))
                        .findFirst());
    }

    private static boolean searches(QueryOperationEntity op) {
        return op.searchFields() != null && !op.searchFields().isEmpty();
    }

    /** The name of the method of a read model's query service that runs this query's text search. */
    private String searchMethodOf(QueryOperationEntity op) {
        return "search" + toTypeName(op.name() == null || op.name().isBlank() ? op.id() : op.name());
    }

    /** The queries of a context that search text in the rows of a read model. */
    private List<QueryOperationEntity> searchesOf(ReadModelEntity readModel) {
        return searchesOf(readModel.boundedContextId()).filter(op -> readModelOf(op).filter(rm -> rm.id().equals(readModel.id())).isPresent()).toList();
    }

    /** The query that says how an aggregate's rows are searched (its listing has one search box). */
    private java.util.Optional<QueryOperationEntity> searchOf(AggregateEntity aggregate, BoundedContextEntity context) {
        return searchesOf(context.id()).filter(op -> aggregate.modelId() != null && aggregate.modelId().equals(op.outputModelId()))
                .filter(op -> readModelOf(op).isEmpty()).findFirst();
    }

    private java.util.stream.Stream<QueryOperationEntity> searchesOf(String contextId) {
        return repository.findAllOfType(QueryServiceEntity.class).stream()
                .filter(qs -> contextId != null && contextId.equals(qs.boundedContextId()) && qs.operations() != null)
                .flatMap(qs -> qs.operations().stream()).filter(GenerateCodeUseCase::searches);
    }

    /** What the templates need of a text search: its method, its fields, and the document Postgres indexes. */
    private Map<String, Object> searchModel(ProjectEntity project, String table, QueryOperationEntity op) {
        var fields = fieldsOf(op.outputModelId());
        var language = op.searchLanguage() != null ? op.searchLanguage()
                : io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SearchLanguage.of(
                        project.defaultLocale() != null && !project.defaultLocale().isBlank() ? project.defaultLocale()
                                : project.locales() != null && !project.locales().isEmpty() ? project.locales().get(0) : "");
        var columns = op.searchFields().stream().map(s -> {
            fields.stream().filter(f -> f.name().equals(s.field()) && isText(f)).findFirst().orElseThrow(() -> new IllegalArgumentException(
                    "Query '" + op.name() + "': it searches in '" + s.field() + "', which is not a text field of its rows"));
            var weight = s.weight() == null ? "B" : switch (s.weight()) { case HIGH -> "A"; case MEDIUM -> "B"; case LOW -> "C"; };
            return new TextSearchSql.Column(snakeCase("col_" + s.field()), weight);
        }).toList();
        var name = language.name().toLowerCase();
        return Map.of("method", searchMethodOf(op), "language", name, "table", table,
                "document", TextSearchSql.vector(name, columns),
                "index", TextSearchSql.indexName(table, snakeCase(toTypeName(op.name() == null || op.name().isBlank() ? op.id() : op.name()))),
                "fields", columns.stream().map(c -> Map.of("column", c.name(),
                        "weight", switch (c.weight()) { case "A" -> "1.0"; case "B" -> "0.4"; default -> "0.2"; })).toList());
    }

    /** A field a text search can look in: kept in its row, as text. */
    public static boolean isText(ModelFieldEntity f) {
        return f.basicType() && (f.type() == null || switch (f.type()) {
            case integer, number, money, date, time, dateTime, bool, file, array -> false;
            default -> true;
        });
    }

    private void createTextSearch(ProjectEntity project, ServiceEntity service, BoundedContextEntity context, String dir, String packageDir) {
        var model = buildBaseModel(project, service, context);
        model.put("marked", TextSearchSql.MARKED);
        model.put("plain", TextSearchSql.PLAIN);
        createDir(dir, "src/main/java/" + packageDir + "/infra/out/persistence");
        createFile(dir, model, "text-search.ftl", "src/main/java/" + packageDir + "/infra/out/persistence/TextSearch.java");
    }

    /** {@code estado=CONFIRMADA,tipo=X}: the read model's accessor and the text it has to equal. */
    private List<Map<String, Object>> filtersOf(String filter, List<ModelFieldEntity> fields) {
        var out = new java.util.ArrayList<Map<String, Object>>();
        for (var part : filter.split(",")) {
            var eq = part.indexOf('=');
            if (eq <= 0) throw new IllegalArgumentException("Query filter '" + filter + "': expected field=value");
            var name = part.substring(0, eq).trim();
            var field = fields.stream().filter(f -> name.equals(f.name())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Query filter '" + filter + "': the read model has no field " + name));
            out.add(Map.of("accessor", field.basicType() ? field.name() : field.name() + "Id",
                    "value", part.substring(eq + 1).trim()));
        }
        return out;
    }

    /**
     * A listing grouped by one field: the key, how many rows it stands for, and the sum of every
     * numeric field. When the key names another aggregate ({@code conciertoId}) and this service
     * holds a view of it, the row shows that view's name instead of the bare id.
     */
    /**
     * The roles that may read the rows a read model keeps of an aggregate: those of the aggregate's
     * own rows, plus those of every query that answers with the read model. Empty: open.
     */
    private List<String> rolesOfReadModelRows(ReadModelEntity rm, AggregateEntity aggregate) {
        var rowRoles = new java.util.LinkedHashSet<>(rolesOfRows(aggregate));
        repository.findAllOfType(QueryServiceEntity.class).stream()
                .filter(qs -> qs.operations() != null && qs.operations().stream()
                        .anyMatch(op -> readModelOf(op).map(r -> r.id().equals(rm.id())).orElse(false)))
                .forEach(qs -> rowRoles.addAll(rolesOfQuery(qs.id())));
        return List.copyOf(rowRoles);
    }

    private Map<String, Object> groupingOf(ProjectEntity project, ServiceEntity service, ReadModelEntity rm, String groupBy, List<ModelFieldEntity> fields) {
        var key = fields.stream().filter(f -> groupBy.equals(f.name())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Query groupBy '" + groupBy + "': the read model " + rm.name() + " has no such field"));
        Map<String, Object> g = new HashMap<>();
        g.put("keyName", key.name());
        g.put("keyAccessor", key.basicType() ? key.name() : key.name() + "Id");
        g.put("keyLabel", key.label() != null && !key.label().isBlank() ? key.label() : humanize(key.name()));
        var countLabel = rm.aggregateId() == null ? "Total" : repository.findById(rm.aggregateId(), AggregateEntity.class)
                .map(a -> humanize(a.name()) + "s").orElse("Total");
        g.put("countLabel", countLabel);
        g.put("sums", fields.stream()
                .filter(f -> f.basicType() && f.type() != null && !f.name().equals(key.name()))
                .filter(f -> switch (f.type().name()) { case "integer", "number", "money" -> true; default -> false; })
                .map(f -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("name", f.name());
                    m.put("label", f.label() != null && !f.label().isBlank() ? f.label() : humanize(f.name()));
                    m.put("integer", "integer".equals(f.type().name()));
                    return m;
                }).toList());
        // conciertoId → a view of Concierto in this service: show what it calls itself
        var referenced = key.name().replaceAll("Id$", "");
        deployedUnits(service).stream()
                .filter(u -> u.readModelIds() != null)
                .flatMap(u -> u.readModelIds().stream()
                        .map(id -> repository.findById(id, ReadModelEntity.class).orElse(null))
                        .filter(java.util.Objects::nonNull)
                        .filter(other -> !other.id().equals(rm.id()) && other.aggregateId() != null)
                        .filter(other -> repository.findById(other.aggregateId(), AggregateEntity.class)
                                .map(a -> a.name().equalsIgnoreCase(referenced)).orElse(false))
                        .map(other -> Map.entry(u, other)))
                .findFirst()
                .ifPresent(e -> {
                    var other = e.getValue();
                    var otherFields = repository.findById(other.aggregateId(), AggregateEntity.class)
                            .flatMap(a -> repository.findById(a.modelId(), ModelEntity.class))
                            .map(m -> m.fields() == null ? List.<ModelFieldEntity>of() : m.fields()).orElse(List.of());
                    otherFields.stream()
                            .filter(f -> f.basicType() && f.type() != null && "string".equals(f.type().name()) && !"id".equals(f.name()))
                            .findFirst()
                            .ifPresent(nameField -> {
                                var otherClass = toTypeName(other.name()).replaceAll("ReadModel$", "");
                                g.put("lookupQueryService", project.packageName() + "." + boundedContextSlug(e.getKey().name())
                                        + ".application.query." + otherClass + "ReadModelQueryService");
                                g.put("lookupAccessor", nameField.name());
                                // the group's name follows the restriction of the rows it names
                                g.put("lookupRoles", repository.findById(other.aggregateId(), AggregateEntity.class)
                                        .map(a -> rolesOfReadModelRows(other, a)).orElse(List.of()));
                                g.put("rowNames", project.packageName() + ".application.RowNames");
                            });
                });
        return g;
    }

    /** The read model a menu entry's query answers with, if it answers with one. */
    private java.util.Optional<ReadModelEntity> readModelOfMenuItem(UiMenuItemEntity item) {
        if (item.queryServiceId() == null || item.queryServiceId().isBlank()) return java.util.Optional.empty();
        return repository.findById(item.queryServiceId(), QueryServiceEntity.class)
                .flatMap(qs -> qs.operations() == null ? java.util.Optional.empty() : qs.operations().stream()
                        .filter(op -> item.queryOperationId() == null || item.queryOperationId().equals(op.id()))
                        .findFirst())
                .flatMap(this::readModelOf);
    }

    /** The read model with the shape of a query's rows, if any. */
    private java.util.Optional<ReadModelEntity> readModelOf(QueryOperationEntity op) {
        return repository.findAllOfType(ReadModelEntity.class).stream()
                        .filter(rm -> rm.modelId() != null && rm.modelId().equals(op.outputModelId())
                                // a view of an aggregate answers to the aggregate's model too (its own
                                // shape may be derived from it, see AggregateStateProjections)
                                || rm.aggregateId() != null && repository.findById(rm.aggregateId(), AggregateEntity.class)
                                        .map(a -> op.outputModelId() != null && op.outputModelId().equals(a.modelId())).orElse(false))
                        .findFirst();
    }

    /** One of an aggregate's derived CRUD use cases, and which of the three it is. */
    private record CrudTrio(AggregateEntity aggregate, String role) {}

    /**
     * The use case is one of an aggregate's derived CRUD trio ({@code uc-crear/actualizar/eliminar
     * {aggId}}) still in the shape the scaffold gave it. Those get a body that rests on the
     * aggregate's built-in CRUD: generated as plain steps they would build nothing (a null
     * aggregate on create, an update without the id). A trio someone has since extended with
     * steps of their own is left to the general template, which honours them.
     */
    private CrudTrio crudTrioOf(BoundedContextEntity boundedContext, UseCaseEntity useCase) {
        var aggregateIds = boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of();
        for (var aggregateId : aggregateIds) {
            var role = io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudUseCases
                    .idsOf(aggregateId).indexOf(useCase.id());
            if (role < 0) continue;
            var steps = useCase.steps() != null ? useCase.steps() : List.<UseCaseStepEntity>of();
            var scaffoldShape = steps.stream().allMatch(st -> switch (st.type()) {
                case ReadAggregate, SaveAggregate, PublishDomainEvent -> true;
                case Custom -> role == 2 && st.name() != null && st.name().startsWith("delete");
                default -> false;
            });
            if (!scaffoldShape) return null;
            return repository.findById(aggregateId, AggregateEntity.class)
                    .map(a -> new CrudTrio(a, List.of("create", "update", "delete").get(role)))
                    .orElse(null);
        }
        return null;
    }

    /** The event a CRUD use case announces, if any. */
    private DomainEventEntity trioEventOf(UseCaseEntity useCase) {
        return (useCase.steps() != null ? useCase.steps() : List.<UseCaseStepEntity>of()).stream()
                .filter(st -> st.type() == UseCaseStepType.PublishDomainEvent && st.domainEventId() != null)
                .map(st -> repository.findById(st.domainEventId(), DomainEventEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);
    }

    /** What the command of a CRUD use case brings: the id and, unless it deletes, the aggregate's fields. */
    private static Set<String> trioBrings(CrudTrio trio, Map<?, ?> aggregate) {
        var brings = new HashSet<String>(Set.of("id"));
        if (!"delete".equals(trio.role()) && aggregate.get("fields") instanceof List<?> fields) {
            for (var f : fields) if (f instanceof Map<?, ?> fm) brings.add(fm.get("name") + ("Entity".equals(fm.get("type")) ? "Id" : ""));
        }
        return brings;
    }

    private List<Map<String, Object>> trioEventArgs(DomainEventEntity event, Set<String> brings) {
        var payloadModelId = payloadModelOf(event);
        var payload = payloadModelId == null ? null : repository.findById(payloadModelId, ModelEntity.class).orElse(null);
        return payload == null || payload.fields() == null ? List.of() : buildArgs(payload.fields(), brings);
    }

    private void generateCrudTrioUseCase(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                         String boundedContextDir, String boundedContextPackageDir,
                                         UseCaseEntity useCase, CrudTrio trio) {
        var ucSlug = useCase.name().toLowerCase().replaceAll("[^a-z0-9]", "");
        var ucClass = toTypeName(useCase.name());
        var event = trioEventOf(useCase);
        var model = aggregateModel(project, service, boundedContext, trio.aggregate());
        var trioMap = new HashMap<String, Object>();
        trioMap.put("id", useCase.id());
        trioMap.put("role", trio.role());
        trioMap.put("slug", ucSlug);
        trioMap.put("className", ucClass);
        if (event != null) {
            trioMap.put("event", event.name());
            trioMap.put("topic", topicWrittenFor(event));
            // through its publisher, as in any use case, when what that one sends says whose it is (or it
            // has to be Avro); if not, the domain event goes there, which always carries the id
            if (hasPublisher(event) && (fieldsOf(payloadModelOf(event)).stream().anyMatch(f -> "id".equals(f.name()))
                    || io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas.AVRO.equals(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas.formatOf(event, project)))) trioMap.put("integrationClass", toTypeName(event.name()));
            // what the event carries besides the id, from what the command brings
            trioMap.put("eventArgs", trioEventArgs(event, trioBrings(trio, (Map<?, ?>) model.get("aggregate"))));
        }
        model.put("trio", trioMap);
        var dir = "src/main/java/" + boundedContextPackageDir + "/application/usecases/" + ucSlug;
        createDir(boundedContextDir, dir);
        if (((Map<?, ?>) model.get("aggregate")).get("fields") instanceof List<?> fields
                && fields.stream().anyMatch(f -> f instanceof Map<?, ?> fm && "json".equals(fm.get("primitiveType")))) {
            generateLenientJsonText(project, boundedContext, boundedContextDir, boundedContextPackageDir);
        }
        createFile(boundedContextDir, model, "crud-trio-command.ftl", dir + "/" + ucClass + "Command.java");
        createFile(boundedContextDir, model, "crud-trio-usecase.ftl", dir + "/" + ucClass + "UseCase.java");
        // it is as callable as any other: the catalogue and the OpenAPI document tell of it
        model.put("usecase", enrichUseCaseMap(useCase));
        generateRestController(project, boundedContext, boundedContextDir, boundedContextPackageDir, useCase, model);
    }

    /** What reads, in a command, a list that comes as a list or as its text. */
    private void generateLenientJsonText(ProjectEntity project, BoundedContextEntity boundedContext,
                                         String boundedContextDir, String boundedContextPackageDir) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/usecases");
        createFile(boundedContextDir, new HashMap<>(Map.of("dtoPackage",
                        project.packageName() + "." + boundedContextSlug(boundedContext.name()) + ".application.usecases")),
                "gateway-lenient-json-text.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/usecases/LenientJsonText.java");
    }

    /**
     * The roles that may run a use case: its {@code allowedRoles}, which already hold the roles whose
     * {@code allowedUseCaseIds} list it (ModelSugar materializes both ways of granting a use case,
     * and lets the system in where it runs the use case on its own). Empty: any signed-in caller (or
     * anyone, in a model with no login).
     */
    List<String> effectiveAllowedRoles(UseCaseEntity useCase) {
        if (localPermissions()) return permissionOf(useCase);
        return useCase.allowedRoles() == null ? List.of() : useCase.allowedRoles();
    }

    private Map<String, Object> enrichUseCaseMap(UseCaseEntity useCase) {
        var map = new HashMap<String, Object>();
        map.putAll(fromJson(toJson(useCase)));
        if (useCase.aiOperationType() == UseCaseEntity.AiOperationType.COMMAND) {
            map.put("guardedVersion", apiVersionOf(useCase).orElseThrow());
        }
        map.put("allowedRoles", effectiveAllowedRoles(useCase));
        // A safe Java type name for the templates: display names may contain spaces.
        map.put("className", toTypeName(useCase.name()));

        // without an input model the command is the row's id (see usecase-command.ftl): a row action
        Set<String> commandFieldNames = Set.of("id");
        if (useCase.inputModelId() != null && !useCase.inputModelId().isBlank()) {
            var inputModel = repository.findById(useCase.inputModelId(), ModelEntity.class).orElse(null);
            if (inputModel != null && inputModel.fields() != null) {
                commandFieldNames = inputModel.fields().stream()
                        .map(ModelFieldEntity::name)
                        .collect(java.util.stream.Collectors.toSet());
            }
        }

        // The result the last Custom step returns (see usecase.ftl): what a later step can read.
        List<String> resultFieldNames = List.of();
        if (useCase.outputModelId() != null && !useCase.outputModelId().isBlank()) {
            resultFieldNames = repository.findById(useCase.outputModelId(), ModelEntity.class)
                    .map(m -> m.fields() == null ? List.<String>of() : m.fields().stream().map(ModelFieldEntity::name).toList())
                    .orElse(List.of());
        }
        var lastCustom = -1;
        if (useCase.steps() != null) {
            for (int i = 0; i < useCase.steps().size(); i++) {
                if (useCase.steps().get(i).type() == UseCaseStepType.Custom) lastCustom = i;
            }
        }

        // What an event published after the last Custom step needs and neither the result nor the
        // command has (a confirmation link, a token): the step hands it over in an Outcome next to
        // the result, so the event gets it and the caller does not.
        var outcomeExtras = new java.util.LinkedHashMap<String, String>();

        var enrichedSteps = new java.util.ArrayList<Map<String, Object>>();
        var needsStreamBridge = false;
        var usesCurrentUser = false;
        var usesSequences = false;
        var loadedAggregates = new java.util.HashSet<String>();
        // calls to a use case another service deploys: what each returned, for the hooks after it
        var remoteResponses = new java.util.ArrayList<Map<String, Object>>();
        // What the pipeline has at hand, newest last: the command, then what each mapping, gateway
        // call or remote call produced. A later step takes its inputs from here, by model and name.
        var values = new java.util.ArrayList<PipelineValue>();
        values.add(new PipelineValue("command", useCase.inputModelId(), List.copyOf(commandFieldNames),
                referenceReads("command", useCase.inputModelId())));
        var command = values.getFirst();
        var result = new PipelineValue("result", useCase.outputModelId(), resultFieldNames, referenceReads("result", useCase.outputModelId()));
        // events are resolved once every step's final shape is known (which ones became hooks)
        var publishSteps = new java.util.ArrayList<PendingPublish>();
        // The domain events an aggregate operation registered (its PublishDomainEvent steps), by
        // aggregate: the use case dispatches them once that aggregate is saved (DEC-02).
        var registeredEvents = new java.util.LinkedHashMap<String, java.util.Map<String, Boolean>>();
        // the aggregates this use case creates: their id exists only once saved
        var createdAggregates = new java.util.HashSet<String>();

        if (useCase.steps() != null) {
            var stepIndex = -1;
            for (var step : useCase.steps()) {
                stepIndex++;
                var stepMap = enrichStep(step.id(), step.name(),
                        step.type() != null ? step.type().name() : "Custom",
                        step.aggregateId(), step.operationId(),
                        step.gatewayId(), step.gatewayOperationId(),
                        step.domainEventId(), step.useCaseId(), step.modelMappingId());
                if (step.intent() != null && !step.intent().isBlank()) {
                    stepMap.put("intent", step.intent());
                }
                var declared = declaredBy(step);
                if (!declared.isEmpty()) stepMap.put("declared", declared);

                String stepType = (String) stepMap.get("type");
                // which one it is about: called like its aggregate, unless there are two of a kind
                var kind = stepMap.get("aggregate") instanceof Map<?, ?> a ? (String) a.get("name") : null;
                var at = kind == null ? null : instanceName(step.as(), kind);
                if (at != null) stepMap.put("at", at);
                // The aggregate to load: the command's id, or its {aggregate}Id (a lookup on screen)
                if ("ReadAggregate".equals(stepType) && stepMap.get("aggregate") instanceof Map<?, ?> readAgg) {
                    var ref = uncapitalize(at) + "Id";
                    var explicitRef = step.aggregateId() == null ? null : fieldsOf(useCase.inputModelId()).stream()
                            .filter(f -> step.aggregateId().equals(f.referenceAggregateId()))
                            .map(ModelFieldEntity::name).findFirst().orElse(null);
                    if (!at.equals(kind)) {
                        // one of two: only its own id says which
                        if (commandFieldNames.contains(ref)) stepMap.put("idField", ref);
                    } else if (commandFieldNames.contains("id")) stepMap.put("idField", "id");
                    else if (commandFieldNames.contains(ref)) stepMap.put("idField", ref);
                    else if (explicitRef != null) stepMap.put("idField", explicitRef);
                    else if (step.aggregateId() != null) {
                        // no id, but a natural key of the aggregate (a locator): find by it
                        var readAggregate = repository.findById(step.aggregateId(), AggregateEntity.class).orElse(null);
                        for (var key : naturalKeysOf(readAggregate)) {
                            if (commandFieldNames.contains((String) key.get("name"))) {
                                stepMap.put("keyField", key.get("name"));
                                stepMap.put("keyMethod", key.get("method"));
                                break;
                            }
                        }
                    }
                    if (!stepMap.containsKey("idField") && !stepMap.containsKey("keyField") && step.aggregateId() != null) {
                        // the command does not say which, but something already loaded refers to it (a loan's tool)
                        var held = heldReference(values, loadedAggregates, step.aggregateId(), ref, at.equals(kind));
                        if (held != null) stepMap.put("idExpr", held);
                    }
                    if ((stepMap.containsKey("idField") || stepMap.containsKey("keyField") || stepMap.containsKey("idExpr")) && step.aggregateId() != null) {
                        // what it holds is at hand for the steps after it and for the result
                        repository.findById(step.aggregateId(), AggregateEntity.class)
                                .ifPresent(a -> values.add(aggregateValue(a, uncapitalize(at))));
                    }
                }
                // An operation on an aggregate the use case loaded, with everything it needs in the
                // command, is a real call: its rules live in the operation, not in a use-case hook.
                if ("CallAggregateOperation".equals(stepType)
                        && stepMap.get("aggregate") instanceof Map<?, ?> callAgg
                        && loadedAggregates.contains(at)
                        && stepMap.get("operation") instanceof Map<?, ?> callOp
                        && "CUSTOM".equals(callOp.get("type"))) {
                    var input = operationInputOf((String) callOp.get("inputModelId"));
                    var inputArgs = new java.util.ArrayList<String>();
                    var complete = true;
                    if (input != null) {
                        for (var f : asList(input.get("fields"))) {
                            @SuppressWarnings("unchecked") var fm = (Map<String, Object>) f;
                            var name = (String) fm.get("name");
                            // a value the system supplies (who runs it, when): not the caller's to give
                            var systemValue = fm.get("systemValue") instanceof String sv ? sv : null;
                            if (systemValue != null) {
                                switch (systemValue) {
                                    case "CURRENT_USER" -> { inputArgs.add("currentUser.username()"); usesCurrentUser = true; }
                                    case "CURRENT_USER_NAME" -> { inputArgs.add("currentUser.displayName()"); usesCurrentUser = true; }
                                    case "NOW" -> inputArgs.add("java.time.LocalDateTime.now()");
                                    case "TODAY", "BUSINESS_DATE" -> inputArgs.add(businessDateCall(contextOfAggregate(step.aggregateId()), "today"));
                                    case "BUSINESS_NOW" -> inputArgs.add(businessDateCall(contextOfAggregate(step.aggregateId()), "now"));
                                    case "SEQUENCE" -> {
                                        // one series per aggregate and field: «Numero.numero»
                                        var next = "sequences.next(\"" + callAgg.get("name") + "." + name + "\")";
                                        inputArgs.add("integer".equals(String.valueOf(fm.get("type"))) ? "Math.toIntExact(" + next + ")" : next);
                                        usesSequences = true;
                                    }
                                    default -> complete = false;
                                }
                                if (!complete) break;
                                continue;
                            }
                            if (!commandFieldNames.contains(name)) { complete = false; break; }
                            inputArgs.add(command.read(name));
                        }
                    }
                    if (complete) {
                        stepMap.put("operationCall", true);
                        stepMap.put("operationClass", capitalize((String) callOp.get("name")) + callAgg.get("name") + "Operation");
                        stepMap.put("operationInputArgs", input == null ? null : String.join(", ", inputArgs));
                    }
                }
                // An operation of a domain service, with the aggregates it works on, already loaded, and
                // what the command brings. What those aggregates announce goes out when each one is saved.
                if ("CallDomainService".equals(stepType)) {
                    var domainService = step.domainServiceId() == null ? null : repository.findById(step.domainServiceId(), DomainServiceEntity.class).orElse(null);
                    var operation = domainService == null ? null : domainService.operations().stream()
                            .filter(o -> step.operationId() == null ? domainService.operations().size() == 1 : step.operationId().equals(o.id())).findFirst().orElse(null);
                    var needs = operation == null ? List.<Participant>of() : participantsOf(operation);
                    var brings = commandFieldNames;
                    var receives = operation == null || operationInputOf(operation.inputModelId()) == null ? List.<ModelFieldEntity>of() : fieldsOf(operation.inputModelId());
                    if (operation != null && needs.stream().allMatch(p -> loadedAggregates.contains(p.name()))
                            && receives.stream().allMatch(f -> brings.contains(f.name()) && blank(f.systemValue()))) {
                        var serviceClass = toTypeName(domainService.name());
                        var method = sanitizeIdentifier(operation.name());
                        var arguments = new ArrayList<>(needs.stream().map(Participant::var).toList());
                        if (!receives.isEmpty()) arguments.add("new " + packageOf(currentProject, contextOfDomainService(domainService.id())) + ".domain.services." + serviceClass + "."
                                + capitalize(method) + "Input(" + receives.stream().map(f -> command.read(f.name())).collect(java.util.stream.Collectors.joining(", ")) + ")");
                        stepMap.put("serviceClass", serviceClass);
                        stepMap.put("serviceCall", method + "(" + String.join(", ", arguments) + ")");
                        eachStep(operation.steps(), inner -> {
                            if (inner.type() != UseCaseStepType.CallAggregateOperation || inner.aggregateId() == null) return;
                            var registered = needs.stream().filter(p -> p.aggregate().id().equals(inner.aggregateId()) && p.name().equals(instanceName(inner.as(), p.aggregate().name()))).findFirst()
                                    .map(p -> registeredEvents.computeIfAbsent(p.name(), k -> new java.util.LinkedHashMap<>())).orElse(new java.util.LinkedHashMap<>());
                            eventsRegisteredBy(inner.aggregateId(), inner.operationId()).keySet().forEach(event -> registered.putIfAbsent(event, true));
                        });
                    } else {
                        stepMap.put("type", "Custom");
                        if (!stepMap.containsKey("intent")) stepMap.put("intent", domainService == null ? "Llama a un servicio de dominio (elige cuál)"
                                : "Llama a " + domainService.name() + (operation == null ? " (elige la operación)" : "." + operation.name()) + " con los agregados y los datos que necesita");
                        stepType = "Custom";
                    }
                }
                // A pure lifecycle transition on an aggregate the use case loaded: a plain call, no hook
                if ("CallAggregateOperation".equals(stepType)
                        && stepMap.get("aggregate") instanceof Map<?, ?> trAgg
                        && loadedAggregates.contains(at)
                        && step.aggregateId() != null && step.operationId() != null) {
                    var trAggregate = repository.findById(step.aggregateId(), AggregateEntity.class).orElse(null);
                    var trOp = trAggregate == null || trAggregate.operations() == null ? null
                            : trAggregate.operations().stream().filter(o -> step.operationId().equals(o.id())).findFirst().orElse(null);
                    if (isPureTransition(trOp, trAggregate)) {
                        stepMap.put("plainCall", true);
                        // no operation class exists for it: not an injected operation call
                        stepMap.remove("operationCall");
                        stepMap.remove("operationClass");
                        stepMap.remove("operationInputArgs");
                    }
                }
                // A use case of ANOTHER service is not a bean here: the call goes over HTTP, through a
                // client generated next to the caller and the callee's REST endpoint (one line in the
                // editor: use case → use case). What it answers is handed to the hooks after it.
                if ("CallUseCase".equals(stepType) && step.useCaseId() != null) {
                    var remote = remoteCallOf(useCase.id(), step.useCaseId(), commandFieldNames);
                    if (remote != null) {
                        stepMap.put("type", "CallRemoteUseCase");
                        stepMap.put("remote", remote);
                        stepType = "CallRemoteUseCase";
                        remoteResponses.add(remote);
                        var callee = repository.findById(step.useCaseId(), UseCaseEntity.class).orElse(null);
                        addRemoteValue(values, remote, callee == null ? null : callee.outputModelId());
                    }
                }
                // A use case of an EXTERNAL system (one line in the editor: use case → the partner's
                // use case) is the same kind of call: a client over HTTP to {SYSTEM}_URL, its answer
                // handed to the hooks after it. The partner is a real process, not a hook.
                if ("CallExternalUseCase".equals(stepType) && step.externalUseCaseId() != null) {
                    var remote = externalCallOf(useCase, step.externalUseCaseId(), commandFieldNames);
                    if (remote != null) {
                        stepMap.put("type", "CallRemoteUseCase");
                        stepMap.put("remote", remote);
                        stepType = "CallRemoteUseCase";
                        remoteResponses.add(remote);
                        addRemoteValue(values, remote, null);
                    }
                }
                if ("Custom".equals(stepType) && !remoteResponses.isEmpty()) {
                    stepMap.put("remoteParams", new java.util.ArrayList<>(remoteResponses));
                }
                // A mapping whose source the pipeline can build is a call to its generated mapper;
                // what it produces is at hand for the steps after it (a gateway call, the result).
                if ("ApplyModelMapping".equals(stepType) && step.modelMappingId() != null) {
                    mappingCall(step.modelMappingId(), values).ifPresent(call -> {
                        stepMap.put("mapper", call);
                        values.add(new PipelineValue((String) call.get("var"), (String) call.get("targetModelId"),
                                fieldsOf((String) call.get("targetModelId")).stream().map(ModelFieldEntity::name).toList()));
                    });
                }
                // A new aggregate, born from what is at hand: a CREATE operation is its factory (its
                // own rules run next), and a SaveAggregate of an aggregate nothing loaded builds it alike.
                if (("CallAggregateOperation".equals(stepType) || "SaveAggregate".equals(stepType))
                        && step.aggregateId() != null
                        && stepMap.get("aggregate") instanceof Map<?, ?> newAgg
                        && !loadedAggregates.contains(at)
                        && ("SaveAggregate".equals(stepType) || isCreate(stepMap.get("operation")))) {
                    var aggregate = repository.findById(step.aggregateId(), AggregateEntity.class).orElse(null);
                    var creation = aggregateCreation(aggregate, "CallAggregateOperation".equals(stepType) ? step.operationId() : null, values);
                    if (creation != null) {
                        stepMap.put("create", creation);
                        creation.put("var", uncapitalize(at));
                        loadedAggregates.add(at);
                        createdAggregates.add(at);
                        values.add(aggregateValue(aggregate, uncapitalize(at)));
                    }
                }
                // What an operation the use case runs registers, dispatched after the aggregate's save
                if ("CallAggregateOperation".equals(stepType) && stepMap.get("aggregate") instanceof Map<?, ?> opAgg
                        && (stepMap.containsKey("create") || Boolean.TRUE.equals(stepMap.get("operationCall")))) {
                    var registered = registeredEvents.computeIfAbsent(at, k -> new java.util.LinkedHashMap<>());
                    // one that is only announced in a branch goes out when the operation went through it
                    eventsRegisteredBy(step.aggregateId(), step.operationId()).forEach((event, sometimes) ->
                            registered.merge(event, sometimes && !stepMap.containsKey("create"), Boolean::logicalAnd));
                }
                // A step this template cannot write for real becomes a hook (two-zone rule: no TODO
                // business logic in the generated zone). Its intent says what it has to do.
                var hookIntent = hookIntentFor(stepType, stepMap, commandFieldNames, loadedAggregates);
                if (hookIntent != null) {
                    stepMap.put("type", "Custom");
                    if (!stepMap.containsKey("intent")) stepMap.put("intent", hookIntent);
                    stepType = "Custom";
                    if (!remoteResponses.isEmpty()) stepMap.put("remoteParams", new java.util.ArrayList<>(remoteResponses));
                }
                // a gateway call's path, query and header parameters, from what is at hand; a required
                // one that is not makes the step a hook (no null with a TODO in the generated zone)
                if ("CallGateway".equals(stepType) && stepMap.get("gatewayOperation") instanceof Map<?, ?> gwOp
                        && gwOp.get("parameters") instanceof List<?> gwParams && !gwParams.isEmpty()) {
                    var paramArgs = new java.util.ArrayList<Map<String, Object>>();
                    var missing = new java.util.ArrayList<String>();
                    for (var o : gwParams) {
                        if (!(o instanceof Map<?, ?> pm)) continue;
                        var pname = String.valueOf(pm.get("name"));
                        var expr = parameterExpr(values, pname);
                        if (expr == null && Boolean.TRUE.equals(pm.get("required"))) missing.add(pname);
                        paramArgs.add(new HashMap<>(Map.of("name", pname, "expr", expr == null ? "null" : expr)));
                    }
                    if (missing.isEmpty()) {
                        stepMap.put("paramArgs", paramArgs);
                    } else {
                        stepMap.put("type", "Custom");
                        if (!stepMap.containsKey("intent")) stepMap.put("intent", "Llama a " + gwOp.get("name")
                                + ": nada de lo que hay a mano da " + String.join(", ", missing));
                        stepType = "Custom";
                    }
                }
                if ("CallGateway".equals(stepType) && stepMap.get("gatewayOperation") instanceof Map<?, ?> opMap) {
                    var inModelId = (String) opMap.get("inputModelId");
                    if (inModelId != null) {
                        var inModel = repository.findById(inModelId, ModelEntity.class).orElse(null);
                        if (inModel != null && inModel.fields() != null) {
                            var args = buildArgs(inModel.fields(), commandFieldNames);
                            for (var a : args) {
                                var expr = exprFor(values, inModelId, (String) a.get("name"));
                                if (expr != null) {
                                    a.put("matched", true);
                                    a.put("expr", expr);
                                }
                            }
                            stepMap.put("argFields", args);
                            stepMap.put("atHand", namesAtHand(values));
                        }
                    }
                    var outModelId = (String) opMap.get("outputModelId");
                    if (outModelId != null && !outModelId.isBlank() && !fieldsOf(outModelId).isEmpty()) {
                        var responseVar = uncapitalize(String.valueOf(opMap.get("name")).replaceAll("[^A-Za-z0-9]", ""));
                        stepMap.put("responseVar", responseVar);
                        values.add(new PipelineValue(responseVar, outModelId,
                                fieldsOf(outModelId).stream().map(ModelFieldEntity::name).toList()));
                    }
                } else if ("PublishDomainEvent".equals(stepType) && stepMap.get("domainEvent") instanceof Map<?, ?>) {
                    publishSteps.add(new PendingPublish(stepMap, enrichedSteps.size(), List.copyOf(values)));
                } else if ("ReadAggregate".equals(stepType) && stepMap.get("aggregate") instanceof Map<?, ?> aggMap) {
                    if (at != null) {
                        // two of a kind have to be two: each is saved whole, and the second would undo the first
                        // (compared once loaded: however the command spells the ids, by id or by natural key)
                        enrichedSteps.stream().filter(s -> "ReadAggregate".equals(s.get("type")) && s.get("at") != null
                                && s.get("aggregate") instanceof Map<?, ?> other && kind.equals(other.get("name")) && !at.equals(s.get("at")))
                                .findFirst().ifPresent(s -> stepMap.put("notThe", Map.of("at", uncapitalize((String) s.get("at")))));
                        loadedAggregates.add(at);
                    }
                } else if ("SaveAggregate".equals(stepType) && stepMap.get("aggregate") instanceof Map<?, ?> aggMap) {
                    stepMap.put("aggregateLoaded", at != null && loadedAggregates.contains(at));
                }

                enrichedSteps.add(stepMap);
                if ("PublishDomainEvent".equals(stepMap.get("type")) && !stepMap.containsKey("integrationClass")) {
                    needsStreamBridge = true;
                }
                if ("SaveAggregate".equals(stepType) && stepMap.get("aggregate") instanceof Map<?, ?> savedAgg) {
                    var aggName = at;
                    // a new aggregate's id exists once saved: at hand for the events and the result
                    if (createdAggregates.remove(aggName)) {
                        var idVar = uncapitalize(toTypeName(aggName)) + "Id";
                        stepMap.put("savedIdVar", idVar);
                        var idExpr = "String.valueOf(" + idVar + ".value())";
                        values.add(new PipelineValue(idVar, null, List.of(idVar, "id"), Map.of(idVar, idExpr, "id", idExpr)));
                    }
                    for (var registered : registeredEvents.getOrDefault(aggName, Map.of()).entrySet()) {
                        var eventId = registered.getKey();
                        var dispatch = enrichStep(step.id() + "-" + eventId, "Dispatch " + eventId, "PublishDomainEvent",
                                null, null, null, null, eventId, null, null);
                        if (!(dispatch.get("domainEvent") instanceof Map<?, ?>)) continue;
                        if (registered.getValue()) dispatch.put("onlyIf", uncapitalize(aggName) + ".announced(\"" + eventNameOf(eventId) + "\")");
                        if (stepMap.get("savedIdVar") instanceof String idVar) dispatch.put("aggregateIdExpr", idVar + ".value()");
                        var said = new ArrayList<>(values);
                        if (!at.equals(kind)) {
                            // of two of a kind, what the event says is of the one that announced it
                            var id = uncapitalize(at) + ".getId().value()";
                            dispatch.putIfAbsent("aggregateIdExpr", id);
                            repository.findById(step.aggregateId(), AggregateEntity.class).ifPresent(a -> said.add(aggregateValue(a, uncapitalize(at))));
                            said.add(new PipelineValue(uncapitalize(at), null, List.of(uncapitalize(kind) + "Id"),
                                    Map.of(uncapitalize(kind) + "Id", "String.valueOf(" + id + ")")));
                        }
                        publishSteps.add(new PendingPublish(dispatch, enrichedSteps.size(), List.copyOf(said)));
                        enrichedSteps.add(dispatch);
                        if (!dispatch.containsKey("integrationClass")) needsStreamBridge = true;
                    }
                    registeredEvents.remove(aggName);
                }
            }
        }

        // The events, now that every step's final shape is known: a step the generator turned into a
        // hook (a SaveAggregate nothing loaded, a CallUseCase) returns the result like a Custom one.
        lastCustom = -1;
        for (int i = 0; i < enrichedSteps.size(); i++) {
            if ("Custom".equals(enrichedSteps.get(i).get("type"))) lastCustom = i;
        }
        for (var pending : publishSteps) {
            var stepMap = pending.stepMap();
            var stepIndex = pending.index();
            var evMap = (Map<?, ?>) stepMap.get("domainEvent");
            var modelId = repository.findById(String.valueOf(evMap.get("id")), DomainEventEntity.class).map(this::payloadModelOf).orElse(null);
            if (modelId != null) {
                var payloadModel = repository.findById(modelId, ModelEntity.class).orElse(null);
                if (payloadModel != null && payloadModel.fields() != null) {
                    stepMap.put("argFields", buildArgs(payloadModel.fields(), commandFieldNames));
                    stepMap.put("atHand", namesAtHand(pending.values()));
                }
            }
            // After the step that produced the result, the event is built from it first:
            // that is where a Custom step leaves what it decided (ids, dates, flags).
            var afterLastCustom = stepIndex > lastCustom && lastCustom >= 0;
            var fromResult = afterLastCustom && !resultFieldNames.isEmpty();
            var available = new java.util.ArrayList<String>();
            if (fromResult) available.addAll(resultFieldNames);
            commandFieldNames.stream().sorted().forEach(available::add);
            if (stepMap.get("argFields") instanceof List<?> args) {
                for (var a : args) {
                    @SuppressWarnings("unchecked") var am = (Map<String, Object>) a;
                    var n = (String) am.get("name");
                    if (fromResult && resultFieldNames.contains(n)) {
                        am.put("matched", true);
                        am.put("expr", result.read(n));
                    } else if (commandFieldNames.contains(n)) {
                        am.put("expr", command.read(n));
                    } else if (exprFor(pending.values(), null, n) != null) {
                        am.put("matched", true);
                        am.put("expr", exprFor(pending.values(), null, n));
                    } else if (afterLastCustom) {
                        am.put("matched", true);
                        am.put("expr", "outcome." + n + "()");
                        outcomeExtras.putIfAbsent(n, javaTypeOf(am));
                    }
                }
            }
            // the event's aggregateId: the first id the use case has at hand
            var idField = available.stream().filter(n -> n.equals("id") || n.endsWith("Id")).findFirst();
            if (idField.isPresent() && !stepMap.containsKey("aggregateIdExpr")) {
                var n = idField.get();
                stepMap.put("aggregateIdExpr",
                        (fromResult && resultFieldNames.contains(n) ? result : command).read(n));
            }
        }

        if (!outcomeExtras.isEmpty()) {
            var fields = new java.util.ArrayList<Map<String, Object>>();
            outcomeExtras.forEach((n, t) -> fields.add(Map.of("name", n, "javaType", t)));
            map.put("outcome", Map.of("className", toTypeName(useCase.name()) + "Outcome", "fields", fields));
        }
        // No hook returns the result (a pure pipeline: map → call → map): build it from what is at hand.
        if (!resultFieldNames.isEmpty() && lastCustom < 0) {
            var resultArgs = new java.util.ArrayList<String>();
            var missing = new java.util.ArrayList<String>();
            for (var n : resultFieldNames) {
                var expr = exprFor(values, useCase.outputModelId(), n);
                if (expr == null) missing.add(n);
                else resultArgs.add(expr);
            }
            if (missing.isEmpty()) map.put("resultArgs", resultArgs);
            else {
                map.put("resultMissing", missing);
                map.put("atHand", namesAtHand(values));
            }
        }
        map.put("steps", enrichedSteps);
        map.put("needsStreamBridge", needsStreamBridge);
        var systemInputs = systemInputsOf(useCase);
        map.put("systemInputs", systemInputs);
        map.put("usesCurrentUser", usesCurrentUser || systemInputs.values().stream().anyMatch(v -> v.startsWith("currentUser.")));
        map.put("usesSequences", usesSequences);
        return map;
    }

    /** What the system gives a use case's input, by field: who runs it and when are never the caller's to say. */
    private Map<String, String> systemInputsOf(UseCaseEntity useCase) {
        var out = new java.util.LinkedHashMap<String, String>();
        for (var f : fieldsOf(useCase.inputModelId())) {
            if (f.systemValue() == null) continue;
            var context = repository.findAllOfType(BoundedContextEntity.class).stream()
                    .filter(b -> b.useCaseIds() != null && b.useCaseIds().contains(useCase.id())).findFirst();
            switch (f.systemValue()) {
                case "CURRENT_USER" -> out.put(f.name(), "currentUser.username()");
                case "CURRENT_USER_NAME" -> out.put(f.name(), "currentUser.displayName()");
                case "NOW" -> out.put(f.name(), "java.time.LocalDateTime.now()");
                case "TODAY", "BUSINESS_DATE" -> context.ifPresent(b -> out.put(f.name(), businessDateCall(b, "today")));
                case "BUSINESS_NOW" -> context.ifPresent(b -> out.put(f.name(), businessDateCall(b, "now")));
                default -> { } // a change's kind, a number: given by whoever starts it
            }
        }
        return out;
    }

    /**
     * Why a step has to be a hook, or null when the template writes it for real: an aggregate
     * operation (its arguments are business decisions), saving an aggregate nothing loaded (it
     * has to be built from the command), or loading one when the command carries no id.
     */
    private static String hookIntentFor(String stepType, Map<String, Object> stepMap,
                                        Set<String> commandFieldNames, Set<String> loadedAggregates) {
        var agg = stepMap.get("aggregate") instanceof Map<?, ?> a ? (String) a.get("name") : null;
        switch (stepType) {
            case "CallUseCase":
                var uc = stepMap.get("useCase") instanceof Map<?, ?> u ? (String) u.get("className") : null;
                return uc != null ? "Invoca el caso de uso " + uc + " con un comando construido a partir de este" : null;
            case "ApplyModelMapping":
                if (stepMap.containsKey("mapper")) return null;
                return "Aplica el mapeo de modelos" + (stepMap.get("modelMapping") instanceof Map<?, ?> mm ? " «" + mm.get("name") + "»" : "");
            case "CallGateway":
                return stepMap.get("gateway") instanceof Map<?, ?> g && !(stepMap.get("gatewayOperation") instanceof Map<?, ?>)
                        ? "Llama al gateway " + g.get("className") + " (elige la operación)" : null;
            default:
                break;
        }
        if (agg == null) return null;
        return switch (stepType) {
            case "CallAggregateOperation" -> {
                if (Boolean.TRUE.equals(stepMap.get("operationCall")) || Boolean.TRUE.equals(stepMap.get("plainCall"))
                        || stepMap.containsKey("create")) yield null;
                var op = stepMap.get("operation") instanceof Map<?, ?> o ? (String) o.get("name") : null;
                yield op != null ? "Invoca la operación «" + op + "» de " + agg + " con los datos del comando"
                        : "Opera sobre " + agg + " (carga el agregado, aplica el cambio y guárdalo)";
            }
            case "SaveAggregate" -> loadedAggregates.contains((String) stepMap.get("at")) ? null
                    : "Construye " + agg + " a partir del comando y guárdalo";
            case "ReadAggregate" -> stepMap.containsKey("idField") || stepMap.containsKey("keyField") || stepMap.containsKey("idExpr") ? null
                    : "Carga " + agg + " a partir de los datos del comando";
            default -> null;
        };
    }

    /** "conciertoId" → "Concierto id": a column header when the model gives no label. */
    private static String humanize(String name) {
        var spaced = name.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase();
        return spaced.isEmpty() ? spaced : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    /** The service that deploys a use case (through the module of its context), or null. */
    private ServiceEntity serviceOfUseCase(String useCaseId) {
        for (var sv : repository.findAllOfType(ServiceEntity.class)) {
            for (var bc : deployedUnits(sv)) {
                if (bc.useCaseIds() != null && bc.useCaseIds().contains(useCaseId)) return sv;
            }
        }
        return null;
    }

    /**
     * The model's EMAIL notifications a service sends (its contexts own them), as what their
     * consumer is generated from. None without an email provider: there is nothing to send with.
     */
    private List<Map<String, Object>> emailNotifications(ProjectEntity project, ServiceEntity service) {
        if (!mailEnabled(project)) return List.of();
        var owned = deployedUnits(service).stream().map(BoundedContextEntity::id).collect(java.util.stream.Collectors.toSet());
        var out = new ArrayList<Map<String, Object>>();
        for (var n : repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.NotificationEntity.class)) {
            if (n.ownerBoundedContextId() == null || !owned.contains(n.ownerBoundedContextId())) continue;
            if (n.channels() == null || !n.channels().contains("EMAIL")) continue;
            var event = n.eventId() == null ? null : repository.findById(n.eventId(), DomainEventEntity.class).orElse(null);
            if (event == null) {
                log.warn("notification '{}' does not say which event sends it (eventId)", n.name());
                continue;
            }
            var topic = topicWrittenFor(event);
            var className = toTypeName(n.name()) + "Notification";
            var m = new HashMap<String, Object>();
            m.put("name", n.name());
            m.put("className", className);
            m.put("function", uncapitalize(className));
            m.put("topic", topic);
            m.put("eventName", event.name());
            m.put("trustUnsigned", eventFromOutside(project, event));
            m.put("ownerBoundedContextId", n.ownerBoundedContextId());
            m.put("subject", n.subject());
            m.put("body", n.body());
            var expression = n.recipientExpression();
            if (expression != null && !expression.isBlank()) {
                m.put("recipientField", expression.substring(expression.lastIndexOf('.') + 1).trim());
            }
            m.put("roles", (n.recipientRoleIds() == null ? List.<String>of() : n.recipientRoleIds()).stream()
                    .map(id -> repository.findById(id, RoleEntity.class).map(RoleEntity::name).orElse(id)).toList());
            out.add(m);
        }
        return out;
    }

    /**
     * Whether the context takes correlative numbers: an operation of one of its aggregates has an
     * input field with systemValue SEQUENCE.
     */
    private boolean usesSequences(BoundedContextEntity boundedContext) {
        if (aggregatesOf(boundedContext).anyMatch(a -> !numbersOf(a).isEmpty())) return true;
        return (boundedContext.aggregateIds() == null ? List.<String>of() : boundedContext.aggregateIds()).stream()
                .flatMap(id -> repository.findById(id, AggregateEntity.class).stream())
                .flatMap(a -> a.operations() == null ? java.util.stream.Stream.empty() : a.operations().stream())
                .map(OperationEntity::inputModelId).filter(java.util.Objects::nonNull)
                .flatMap(id -> repository.findById(id, ModelEntity.class).stream())
                .flatMap(m -> m.fields() == null ? java.util.stream.Stream.empty() : m.fields().stream())
                .anyMatch(f -> "SEQUENCE".equals(f.systemValue()));
    }

    private java.util.stream.Stream<ScheduledTriggerEntity> triggersOf(BoundedContextEntity context) {
        return (context.scheduledTriggerIds() == null ? List.<String>of() : context.scheduledTriggerIds()).stream()
                .flatMap(id -> repository.findById(id, ScheduledTriggerEntity.class).stream());
    }

    /** Whether it runs in one scope at a time: it says so, or it follows the business date, which each scope has. */
    private boolean perScope(ScheduledTriggerEntity trigger, BoundedContextEntity context) {
        return (Boolean.TRUE.equals(trigger.perScope()) || trigger.afterBusinessDate()) && scopeOf(currentProject) != null && needsScopeContext(context);
    }

    private java.util.stream.Stream<AggregateEntity> aggregatesOf(BoundedContextEntity context) {
        return (context.aggregateIds() == null ? List.<String>of() : context.aggregateIds()).stream()
                .flatMap(id -> repository.findById(id, AggregateEntity.class).stream());
    }

    /** The fields of its rows that take a number when they are new. */
    private List<Numbering.Numbered> numbersOf(AggregateEntity aggregate) {
        var fields = fieldsOf(aggregate.modelId());
        if (fields.stream().noneMatch(ModelFieldEntity::numbered)) return List.of();
        if (isEventSourced(aggregate)) throw new IllegalStateException(aggregate.name() + " is event-sourced: its fields cannot take a number from the system when it is saved. Give it to the operation that creates it.");
        return fields.stream().filter(ModelFieldEntity::numbered).map(f -> Numbering.of(aggregate.name(), isScoped(aggregate), fields, f)).toList();
    }

    private static final java.util.regex.Pattern TODAY_WORD = java.util.regex.Pattern.compile("(?i)\\b(today|businessDate)\\b");
    private static final java.util.Set<String> BUSINESS_DATE_VALUES = java.util.Set.of("TODAY", "BUSINESS_DATE", "BUSINESS_NOW");

    /**
     * Whether the context needs the business date (X-08): an operation input with systemValue TODAY,
     * BUSINESS_DATE or BUSINESS_NOW, or an invariant or precondition that says {@code today}.
     */
    private boolean usesBusinessDate(BoundedContextEntity boundedContext) {
        var aggregates = (boundedContext.aggregateIds() == null ? List.<String>of() : boundedContext.aggregateIds()).stream()
                .flatMap(id -> repository.findById(id, AggregateEntity.class).stream()).toList();
        var inRules = aggregates.stream().anyMatch(a ->
                (a.invariants() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity>of() : a.invariants()).stream()
                        .flatMap(i -> i.conditions() == null ? java.util.stream.Stream.empty() : i.conditions().stream())
                        .anyMatch(c -> !c.custom() && c.expression() != null && TODAY_WORD.matcher(c.expression()).find())
                || (a.operations() == null ? List.<OperationEntity>of() : a.operations()).stream()
                        .anyMatch(o -> (o.preconditions() != null && TODAY_WORD.matcher(o.preconditions()).find()) || saysToday(o.steps())));
        var inUseCases = (boundedContext.useCaseIds() == null ? List.<String>of() : boundedContext.useCaseIds()).stream()
                .flatMap(id -> repository.findById(id, UseCaseEntity.class).stream())
                .flatMap(uc -> fieldsOf(uc.inputModelId()).stream())
                .anyMatch(f -> f.systemValue() != null && BUSINESS_DATE_VALUES.contains(f.systemValue()));
        return inRules || inUseCases || triggersOf(boundedContext).anyMatch(ScheduledTriggerEntity::afterBusinessDate) || aggregates.stream().anyMatch(a -> numbersOf(a).stream().anyMatch(Numbering.Numbered::dated)) || aggregates.stream()
                .flatMap(a -> a.operations() == null ? java.util.stream.Stream.empty() : a.operations().stream())
                .map(OperationEntity::inputModelId).filter(java.util.Objects::nonNull)
                .flatMap(id -> repository.findById(id, ModelEntity.class).stream())
                .flatMap(m -> m.fields() == null ? java.util.stream.Stream.empty() : m.fields().stream())
                .anyMatch(f -> f.systemValue() != null && BUSINESS_DATE_VALUES.contains(f.systemValue()));
    }

    private static boolean saysToday(List<OperationStepEntity> steps) {
        return steps != null && steps.stream().anyMatch(s -> java.util.stream.Stream.of(s.condition(), s.value())
                .anyMatch(x -> x != null && TODAY_WORD.matcher(x).find()) || saysToday(s.then()) || saysToday(s.elseSteps()) || saysToday(s.body()));
    }

    /** The bounded context that owns the aggregate. */
    private BoundedContextEntity contextOfAggregate(String aggregateId) {
        return repository.findAllOfType(BoundedContextEntity.class).stream()
                .filter(bc -> bc.aggregateIds() != null && bc.aggregateIds().contains(aggregateId))
                .findFirst().orElseThrow(() -> new IllegalStateException("No bounded context lists " + aggregateId));
    }

    private BoundedContextEntity contextOfDomainService(String domainServiceId) {
        return repository.findAllOfType(BoundedContextEntity.class).stream()
                .filter(bc -> bc.domainServiceIds() != null && bc.domainServiceIds().contains(domainServiceId))
                .findFirst().orElseThrow(() -> new IllegalStateException("No bounded context lists " + domainServiceId));
    }

    /** {@code pkg.ctx.domain.shared.BusinessDate.today()} (or {@code now()}) of the context. */
    private String businessDateCall(BoundedContextEntity boundedContext, String method) {
        var project = currentProject;
        var pkg = project == null ? "" : project.packageName() + ".";
        return pkg + boundedContextSlug(boundedContext.name()) + ".domain.shared.BusinessDate." + method + "()";
    }

    // ─── Money with currency (X-07) ──────────────────────────────────────────

    /** Whether the context has amounts the domain rounds: money fields with a currency, or the project's money rules. */
    private boolean usesMoney(BoundedContextEntity boundedContext) {
        return (boundedContext.aggregateIds() == null ? List.<String>of() : boundedContext.aggregateIds()).stream()
                .flatMap(id -> repository.findById(id, AggregateEntity.class).stream())
                .anyMatch(a -> !moneyFieldsOf(a).isEmpty());
    }

    /**
     * The aggregate's amounts the domain keeps rounded ({@code name}, {@code Name}, {@code label},
     * {@code currency}: the field with the code, empty for the default currency). Without the
     * project's {@code money}, only the amounts with a currency field: the rest stay plain decimals.
     */
    private List<Map<String, Object>> moneyFieldsOf(AggregateEntity aggregate) {
        if (aggregate == null || aggregate.modelId() == null) return List.of();
        var model = repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
        if (model == null) return List.of();
        var settings = currentProject == null ? null : currentProject.money();
        var out = new ArrayList<Map<String, Object>>();
        for (var f : MoneyFields.amountsOf(model)) {
            var currency = "";
            if (MoneyFields.hasCurrency(f)) {
                var name = f.currencyField().trim();
                var holder = model.fields().stream().filter(x -> name.equals(x.name())).findFirst().orElse(null);
                if (holder != null && holder.basicType() && holder.type() == FieldDataType.string) {
                    currency = name;
                } else {
                    log.warn("{}.{}: its currencyField '{}' is not a text field; the amount is in the default currency",
                            aggregate.name(), f.name(), name);
                }
            }
            if (currency.isEmpty() && settings == null) continue;
            var m = new HashMap<String, Object>();
            m.put("name", f.name());
            m.put("Name", capitalize(f.name()));
            m.put("label", (f.label() == null || f.label().isBlank() ? f.name() : f.label()));
            m.put("currency", currency);
            out.add(m);
        }
        return out;
    }

    /** The project's money rules as the templates read them (codes upper-cased, unknown rounding modes dropped). */
    private Map<String, Object> moneyMap(ProjectEntity project) {
        var settings = project == null ? null : project.money();
        var map = new HashMap<String, Object>();
        if (settings == null) return map;
        if (settings.defaultCurrency() != null && !settings.defaultCurrency().isBlank()) {
            map.put("defaultCurrency", settings.defaultCurrency().trim().toUpperCase());
        }
        var rounding = roundingModeOrNull(settings.rounding(), "money.rounding");
        if (rounding != null) map.put("rounding", rounding);
        var currencies = new ArrayList<Map<String, Object>>();
        for (var c : settings.currencies()) {
            if (c == null || c.code() == null || c.code().isBlank()) continue;
            var cm = new HashMap<String, Object>();
            cm.put("code", c.code().trim().toUpperCase());
            if (c.scale() != null && c.scale() >= 0) cm.put("scale", c.scale());
            var r = roundingModeOrNull(c.rounding(), "money.currencies." + c.code());
            if (r != null) cm.put("rounding", r);
            currencies.add(cm);
        }
        map.put("currencies", currencies);
        return map;
    }

    private String roundingModeOrNull(String value, String where) {
        if (value == null || value.isBlank()) return null;
        try {
            return java.math.RoundingMode.valueOf(value.trim().toUpperCase()).name();
        } catch (IllegalArgumentException e) {
            log.warn("{}: '{}' is not a rounding mode (HALF_UP, HALF_EVEN, UP, DOWN, CEILING, FLOOR…); ignored", where, value);
            return null;
        }
    }

    // ─── Derived counters (X-21) ─────────────────────────────────────────────

    /** The counters this aggregate feeds, each ready for the templates. */
    private List<Map<String, Object>> countersOf(AggregateEntity aggregate) {
        if (aggregate == null) return List.of();
        return repository.findAllOfType(ProjectionEntity.class).stream()
                .filter(p -> p.counter() != null && aggregate.id().equals(p.sourceAggregateId()))
                .filter(p -> inScope(p.id()))
                .map(this::counterModel).filter(java.util.Objects::nonNull).toList();
    }

    /**
     * A counter projection checked and planned (null, with a warning, when it cannot be generated):
     * its source aggregate and its read model live in the same bounded context (one database, one
     * transaction), the aggregate is not event-sourced, and its fields fit ({@link DerivedCounters}).
     */
    private Map<String, Object> counterModel(ProjectionEntity projection) {
        var aggregate = projection.sourceAggregateId() == null ? null
                : repository.findById(projection.sourceAggregateId(), AggregateEntity.class).orElse(null);
        var readModel = projection.readModelId() == null ? null
                : repository.findById(projection.readModelId(), ReadModelEntity.class).orElse(null);
        if (aggregate == null || readModel == null) {
            log.warn("Counter of projection {}: it needs a sourceAggregateId and a readModelId; not generated", projection.name());
            return null;
        }
        if (isEventSourced(aggregate)) {
            log.warn("Counter of projection {}: {} is event-sourced; not generated", projection.name(), aggregate.name());
            return null;
        }
        var context = repository.findAllOfType(BoundedContextEntity.class).stream()
                .filter(bc -> bc.aggregateIds() != null && bc.aggregateIds().contains(aggregate.id()))
                .findFirst().orElse(null);
        if (context == null || !context.id().equals(readModel.boundedContextId())) {
            log.warn("Counter of projection {}: the read model {} is not in the context of {} (one transaction needs one database); not generated",
                    projection.name(), readModel.name(), aggregate.name());
            return null;
        }
        var aggregateModel = aggregate.modelId() == null ? null : repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
        var rmModel = readModel.modelId() == null ? null : repository.findById(readModel.modelId(), ModelEntity.class).orElse(null);
        if (aggregateModel == null || rmModel == null) {
            log.warn("Counter of projection {}: the aggregate or the read model has no model; not generated", projection.name());
            return null;
        }
        var types = new HashMap<String, String>();
        for (var f : aggregateModel.fields() == null ? List.<ModelFieldEntity>of() : aggregateModel.fields()) {
            if (f.basicType()) types.put(f.name(), mapFieldDataType(f.type()));
        }
        var when = projection.counter().when();
        var whenJava = when == null || when.isBlank() ? java.util.Optional.<String>empty()
                : InvariantExpression.toJava(when, types, businessDateCall(context, "today"));
        var plan = DerivedCounters.plan(projection.name(), projection.counter(), aggregateModel, rmModel, whenJava, log::warn).orElse(null);
        if (plan == null) return null;
        var className = projectionClassName(projection);
        var rmType = toTypeName(readModel.name());
        plan.put("className", className);
        plan.put("beanName", Character.toLowerCase(className.charAt(0)) + className.substring(1));
        plan.put("countsMethod", "countsIn" + (className.endsWith("Projection") && className.length() > "Projection".length()
                ? className.substring(0, className.length() - "Projection".length()) : className));
        plan.put("projectionName", projection.name());
        plan.put("aggregateName", aggregate.name());
        plan.put("rmClassName", rmType.endsWith("ReadModel") ? rmType : rmType + "ReadModel");
        plan.put("rebuildProperty", "modux.rebuild." + projection.name().replaceAll("[^A-Za-z0-9]", "").toLowerCase());
        return plan;
    }

    // ─── Lifecycle guards (X-16) and status flows defined by data (X-15) ─────

    /** The aggregate's plain field types for its rules, plus {@code state.<attribute>} of a flow's states. */
    private Map<String, String> expressionTypesOf(AggregateEntity aggregate) {
        var types = new HashMap<String, String>();
        var model = aggregate.modelId() == null ? null : repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
        if (model != null && model.fields() != null) {
            for (var f : model.fields()) if (f.basicType() && f.type() != FieldDataType.array) types.put(f.name(), mapFieldDataType(f.type()));
        }
        return withStateAttributes(aggregate, types);
    }

    /** What a guard can name: the aggregate's fields, and what the operation receives ({@code input.<field>}). */
    private Map<String, String> guardTypesOf(AggregateEntity aggregate, String operationId) {
        var types = new HashMap<>(expressionTypesOf(aggregate));
        operationOf(aggregate.id(), operationId).ifPresent(op -> {
            var received = new HashMap<String, String>();
            inputScope(op, received, new HashMap<>(), new HashMap<>());
            received.forEach((name, type) -> {
                if (name.startsWith("input.")) types.put(name, type);
            });
        });
        return types;
    }

    /** {@code state.<field>} for every extra field of the code table the states come from (X-15). */
    private Map<String, String> withStateAttributes(AggregateEntity aggregate, Map<String, String> types) {
        var withFeatures = withFeatures(aggregate, types);
        var flow = statusFlowOf(aggregate);
        if (flow == null || !(flow.get("attributes") instanceof List<?> attributes)) return withFeatures;
        var out = new HashMap<>(withFeatures);
        for (var a : attributes) {
            var attr = (Map<?, ?>) a;
            out.put("state." + attr.get("name"), attr.get("primitive") + "|" + attr.get("read"));
        }
        return out;
    }

    // ─── Feature switches (X-06) ─────────────────────────────────────────────

    /** {@code feature:<key>} for every switch of the aggregate's context, as the expression parser reads them. */
    private Map<String, String> withFeatures(AggregateEntity aggregate, Map<String, String> types) {
        BoundedContextEntity context;
        try {
            context = contextOfAggregate(aggregate.id());
        } catch (IllegalStateException e) {
            return types;
        }
        var features = featureOperands(context);
        if (features.isEmpty()) return types;
        var out = new HashMap<>(types);
        out.putAll(features);
        return out;
    }

    /** The context's feature switches as derived operands: {@code feature:<key>} → {@code type|java}. */
    private Map<String, String> featureOperands(BoundedContextEntity context) {
        var out = new HashMap<String, String>();
        var project = currentProject;
        var facade = (project == null ? "" : project.packageName() + ".") + boundedContextSlug(context.name()) + ".domain.shared.Features";
        for (var f : modelSugar.featuresOf(context.id())) {
            var key = f.name().trim().replace("\\", "\\\\").replace("\"", "\\\"");
            out.put("feature:" + f.name().trim(), switch (f.typeOrDefault()) {
                case "integer" -> "integer|" + facade + ".integer(\"" + key + "\")";
                case "string", "choice" -> "string|" + facade + ".text(\"" + key + "\")";
                default -> "bool|" + facade + ".on(\"" + key + "\")";
            });
        }
        return out;
    }

    /** A field's visibleWhen / requiredWhen in Java (features only: they are evaluated for the caller), or null. */
    private String fieldCondition(AggregateEntity aggregate, String condition, String fieldName, String what) {
        if (condition == null || condition.isBlank()) return null;
        BoundedContextEntity context;
        try {
            context = contextOfAggregate(aggregate.id());
        } catch (IllegalStateException e) {
            return null;
        }
        var java = InvariantExpression.toJava(condition, featureOperands(context), "java.time.LocalDate.now()").orElse(null);
        if (java == null) {
            log.warn("{}.{}: {} '{}' is not a condition over feature switches; not generated", aggregate.name(), fieldName, what, condition);
        }
        return java;
    }

    /** The context's switches as the templates read them. */
    private List<Map<String, Object>> featuresModel(BoundedContextEntity context) {
        var out = new ArrayList<Map<String, Object>>();
        for (var f : modelSugar.featuresOf(context.id())) {
            var m = new HashMap<String, Object>();
            m.put("key", f.name().trim());
            m.put("type", f.typeOrDefault());
            m.put("defaultValue", f.defaultValue() == null ? "" : f.defaultValue());
            m.put("values", f.values());
            m.put("levels", f.levels());
            m.put("description", f.description() == null ? "" : f.description().replace("\n", " "));
            out.add(m);
        }
        return out;
    }

    /**
     * The transitions an operation makes, grouped by origin in declaration order: each origin with
     * its targets ({@code to}, {@code guardJava} or empty, {@code guard}) and, when every target is
     * guarded, the message of the refusal.
     */
    private List<Map<String, Object>> transitionsOf(AggregateEntity aggregate, String operationId, String operationName) {
        if (aggregate.lifecycle() == null || operationId == null) return List.of();
        var byOrigin = new java.util.LinkedHashMap<String, List<LifecycleTransitionEntity>>();
        for (var t : aggregate.lifecycle().transitions()) {
            if (!operationId.equals(t.operationId()) || t.toState() == null || t.toState().isBlank()
                    || t.fromState() == null || t.fromState().isBlank()) continue;
            byOrigin.computeIfAbsent(t.fromState(), k -> new ArrayList<>()).add(t);
        }
        if (byOrigin.isEmpty()) return List.of();
        var types = guardTypesOf(aggregate, operationId);
        String today;
        try {
            today = businessDateCall(contextOfAggregate(aggregate.id()), "today");
        } catch (IllegalStateException e) {
            today = "java.time.LocalDate.now()";
        }
        var out = new ArrayList<Map<String, Object>>();
        for (var entry : byOrigin.entrySet()) {
            var targets = new ArrayList<Map<String, Object>>();
            var reasons = new ArrayList<String>();
            var open = false;
            for (var t : entry.getValue()) {
                var guard = t.guard() == null ? "" : t.guard().trim();
                var java = "";
                if (!guard.isEmpty()) {
                    var translated = InvariantExpression.toJava(guard, types, today);
                    if (translated.isPresent()) {
                        java = translated.get();
                        reasons.add(t.description() != null && !t.description().isBlank() ? t.description() : guard);
                    } else {
                        // without it the transition would always hold: a part payment would settle the invoice
                        throw new IllegalStateException(aggregate.name() + ": the guard '" + guard + "' of " + t.fromState() + " → " + t.toState()
                                + " (" + operationName + ") is not in the comparison language of invariants");
                    }
                }
                targets.add(Map.of("to", t.toState(), "guardJava", java, "guard", guard.replace("\n", " ")));
                if (java.isEmpty()) {
                    open = true;
                    break; // an unguarded target always wins: the ones after it are never reached
                }
            }
            var row = new HashMap<String, Object>();
            row.put("from", entry.getKey());
            // the first target: what a pure single transition used to read
            row.put("to", targets.get(0).get("to"));
            row.put("targets", targets);
            row.put("open", open);
            row.put("message", String.join("; ", reasons).replace("\\", "\\\\").replace("\"", "\\\""));
            out.add(row);
        }
        return out;
    }

    /**
     * The status flow of an aggregate defined by data (X-15): the code table of its states (codes,
     * attributes) and of its allowed moves, as the templates read them; null without one, or (with a
     * warning) when a table does not exist or lacks the fields it needs.
     */
    private Map<String, Object> statusFlowOf(AggregateEntity aggregate) {
        var lc = aggregate == null ? null : aggregate.lifecycle();
        if (lc == null || (blank(lc.statesFrom()) && blank(lc.transitionsFrom()))) return null;
        var flow = new HashMap<String, Object>();
        flow.put("className", aggregate.name() + "StatusFlow");
        var stateField = blank(lc.stateField()) ? "status" : lc.stateField();
        flow.put("stateField", stateField);
        if (!blank(lc.statesFrom())) {
            var table = codeTableTable(aggregate, lc.statesFrom());
            if (table == null) return null;
            flow.put("states", table);
            var attributes = new ArrayList<Map<String, Object>>();
            for (var f : codeTableExtraFields(lc.statesFrom())) {
                var primitive = mapFieldDataType(f.type());
                var javaType = switch (primitive) {
                    case "bool" -> "Boolean";
                    case "integer" -> "Integer";
                    case "decimal" -> "java.math.BigDecimal";
                    case "date" -> "java.time.LocalDate";
                    default -> "String";
                };
                var cls = aggregate.name() + "StatusFlow";
                var read = "bool".equals(primitive)
                        ? cls + ".flag(this." + stateField + ", \"" + f.name() + "\")"
                        : "((" + javaType + ") " + cls + ".attribute(this." + stateField + ", \"" + f.name() + "\"))";
                attributes.add(Map.of("name", f.name(), "column", snakeCase("col_" + f.name()), "javaType", javaType,
                        "primitive", primitive, "read", read));
            }
            flow.put("attributes", attributes);
        }
        if (!blank(lc.transitionsFrom())) {
            var table = codeTableTable(aggregate, lc.transitionsFrom());
            if (table == null) return null;
            var names = codeTableExtraFields(lc.transitionsFrom()).stream().map(ModelFieldEntity::name).toList();
            if (!names.contains("fromState") || !names.contains("toState")) {
                log.warn("{}: the flow table {} needs the fields fromState and toState; the flow is not generated",
                        aggregate.name(), lc.transitionsFrom());
                return null;
            }
            table.put("fromColumn", snakeCase("col_fromState"));
            table.put("toColumn", snakeCase("col_toState"));
            flow.put("transitions", table);
        }
        return flow;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** A code table of the aggregate's context, as a table to read: name, code and active columns. */
    private Map<String, Object> codeTableTable(AggregateEntity owner, String codeTableId) {
        var table = repository.findById(codeTableId, AggregateEntity.class).orElse(null);
        if (table == null || !modelSugar.isCodeTable(codeTableId)) {
            log.warn("{}: {} is not a code table; the status flow is not generated", owner.name(), codeTableId);
            return null;
        }
        var out = new HashMap<String, Object>();
        out.put("table", aggregateTableName(table));
        out.put("codeColumn", snakeCase("col_code"));
        out.put("activeColumn", snakeCase("col_active"));
        out.put("name", table.name());
        return out;
    }

    private List<ModelFieldEntity> codeTableExtraFields(String codeTableId) {
        var table = repository.findById(codeTableId, AggregateEntity.class).orElse(null);
        var model = table == null || table.modelId() == null ? null : repository.findById(table.modelId(), ModelEntity.class).orElse(null);
        if (model == null || model.fields() == null) return List.of();
        return model.fields().stream()
                .filter(f -> f.basicType() && !ModelSugar.CODE_TABLE_FIELDS.contains(f.name()) && !"scopeId".equals(f.name()))
                .toList();
    }

    /** For the lifecycle's change operation (X-15): the input field naming the target state. */
    private String flowChangeTarget(AggregateEntity aggregate, String operationId) {
        var lc = aggregate.lifecycle();
        if (lc == null || blank(lc.changeOperationId()) || !lc.changeOperationId().equals(operationId)) return null;
        var op = aggregate.operations() == null ? null
                : aggregate.operations().stream().filter(o -> operationId.equals(o.id())).findFirst().orElse(null);
        var input = op == null || blank(op.inputModelId()) ? null : repository.findById(op.inputModelId(), ModelEntity.class).orElse(null);
        if (input == null || input.fields() == null || input.fields().isEmpty()) {
            log.warn("{}: the change operation {} needs an input with the target state; not generated", aggregate.name(), operationId);
            return null;
        }
        return input.fields().stream().filter(f -> "target".equals(f.name())).findFirst()
                .orElse(input.fields().get(0)).name();
    }

    /** Whether one of the context's aggregates has a dateRange field (X-09). */
    private boolean usesDateRanges(BoundedContextEntity boundedContext) {
        return (boundedContext.aggregateIds() == null ? List.<String>of() : boundedContext.aggregateIds()).stream()
                .flatMap(id -> store.findById(id, AggregateEntity.class).stream())
                .anyMatch(a -> !rangesOf(a).isEmpty());
    }

    /** The aggregate's dateRange fields, as its model declares them. */
    private List<ModelFieldEntity> rangesOf(AggregateEntity aggregate) {
        if (aggregate == null || aggregate.modelId() == null) return List.of();
        return DateRanges.rangesOf(store.findById(aggregate.modelId(), ModelEntity.class).orElse(null));
    }

    /**
     * The aggregate's date ranges ({@code dateRanges}: name, Name, label) and the no-overlap rules
     * among its invariants ({@code noOverlaps}: range, Range, within [{name, Name}], message).
     */
    private void putDateRanges(AggregateEntity aggregate, Map<String, Object> map) {
        var ranges = new ArrayList<Map<String, Object>>();
        for (var r : rangesOf(aggregate)) {
            ranges.add(Map.of("name", r.name(), "Name", capitalize(r.name()),
                    "label", r.label() == null || r.label().isBlank() ? r.name() : r.label()));
        }
        map.put("dateRanges", ranges);
        // the overlap queries and rules live in the persistence adapter: not for an event-sourced one
        map.put("rangeQueries", isEventSourced(aggregate) ? List.of() : ranges);
        var names = ranges.stream().map(r -> (String) r.get("name")).collect(java.util.stream.Collectors.toSet());
        var fieldNames = new java.util.HashSet<String>();
        if (map.get("fields") instanceof List<?> fields) {
            for (var f : fields) if (f instanceof Map<?, ?> fm) fieldNames.add(String.valueOf(fm.get("name")));
        }
        var rules = new ArrayList<Map<String, Object>>();
        for (var inv : aggregate.invariants() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity>of() : aggregate.invariants()) {
            for (var c : inv.conditions() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantConditionEntity>of() : inv.conditions()) {
                if (c.custom()) continue;
                var rule = DateRanges.noOverlap(c.expression()).orElse(null);
                if (rule == null) continue;
                if (!names.contains(rule.range()) || !fieldNames.containsAll(rule.within())) {
                    log.warn("Invariant '{}' of {}: '{}' names a range or a field the aggregate does not have; not generated",
                            inv.name(), aggregate.name(), c.expression());
                    continue;
                }
                var message = c.errorMessage() != null && !c.errorMessage().isBlank() ? c.errorMessage() : inv.name() + ": " + c.expression();
                rules.add(Map.of("range", rule.range(), "Range", capitalize(rule.range()),
                        "within", rule.within().stream().map(w -> Map.of("name", w, "Name", capitalize(w))).toList(),
                        "message", message));
            }
        }
        if (isEventSourced(aggregate) && !rules.isEmpty()) {
            log.warn("{} is event-sourced: its no-overlap rules are not generated", aggregate.name());
            rules.clear();
        }
        map.put("noOverlaps", rules);
    }

    /** The contents of a context: their records, who sees them, their links, and how they are uploaded and served. */
    private void generateContents(BoundedContextEntity boundedContext, String boundedContextDir, String packageDir,
                                  Map<String, Object> model) {
        var prefix = capitalize(boundedContextSlug(boundedContext.name()));
        var base = "src/main/java/" + packageDir + "/";
        var files = new java.util.LinkedHashMap<String, String>();
        files.put("content-store.ftl", "application/out/ContentStore.java");
        files.put("content-store-s3.ftl", "infra/out/content/S3ContentStore.java");
        files.put("content-types.ftl", "infra/out/content/" + prefix + "ContentTypes.java");
        files.put("contents.ftl", "infra/out/content/" + prefix + "Contents.java");
        files.put("content-caller.ftl", "infra/out/content/" + prefix + "ContentCaller.java");
        files.put("content-access.ftl", "infra/out/content/" + prefix + "ContentAccess.java");
        files.put("content-entity.ftl", "infra/out/persistence/" + prefix + "ContentEntity.java");
        files.put("content-repository.ftl", "infra/out/persistence/" + prefix + "ContentRepository.java");
        files.put("content-grant-entity.ftl", "infra/out/persistence/" + prefix + "ContentGrantEntity.java");
        files.put("content-grant-repository.ftl", "infra/out/persistence/" + prefix + "ContentGrantRepository.java");
        files.put("content-link-entity.ftl", "infra/out/persistence/" + prefix + "ContentLinkEntity.java");
        files.put("content-link-repository.ftl", "infra/out/persistence/" + prefix + "ContentLinkRepository.java");
        files.put("content-controller.ftl", "infra/in/rest/" + prefix + "ContentController.java");
        files.put("content-uploads.ftl", "infra/in/ui/" + prefix + "ContentUploads.java");
        files.values().stream().map(f -> base + f.substring(0, f.lastIndexOf('/'))).distinct()
                .forEach(dir -> createDir(boundedContextDir, dir));
        files.forEach((template, file) -> createFile(boundedContextDir, model, "content/" + template, base + file));
    }

    /** The content stores the project's services use, by name. */
    private List<String> contentStoresOf(ProjectEntity project) {
        return contentSupport.storesOf(effectiveServices(project).stream().flatMap(s -> deployedUnits(s).stream()).toList());
    }

    private static String projectSlug(ProjectEntity project) {
        return project.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
    }

    private List<Map<String, Object>> contentTables(BoundedContextEntity boundedContext) {
        var slug = boundedContextSlug(boundedContext.name());
        var text = "varchar(255)";
        return List.of(
                contentTable(slug + "_content", List.of(column("id", text, true), column("content_type_id", text, false),
                        column("file_name", text, false), column("media_type", text, false), column("size_bytes", "bigint", false),
                        column("status", text, false), column("uploaded_by", text, false), column("uploaded_at", "timestamp", false),
                        column("owner_type", text, false), column("owner_field", text, false), column("owner_id", "bigint", false),
                        column("owner_scope", text, false), column("own_access", "boolean", false)),
                        "INDEX", "owner_type, owner_id"),
                contentTable(slug + "_content_grant", List.of(column("id", text, true), column("content_id", text, false),
                        column("kind", text, false), column("grantee", text, false)), "INDEX", "content_id"),
                contentTable(slug + "_content_link", List.of(column("id", text, true), column("token_hash", text, false),
                        column("content_id", text, false), column("created_by", text, false), column("created_at", "timestamp", false),
                        column("expires_at", "timestamp", false), column("max_uses", "integer", false), column("uses", "integer", false),
                        column("last_used_at", "timestamp", false), column("revoked_at", "timestamp", false)),
                        "UNIQUE INDEX", "token_hash"));
    }

    private static Map<String, Object> contentTable(String name, List<Map<String, Object>> columns, String kind, String indexed) {
        var table = new HashMap<String, Object>();
        table.put("name", name);
        table.put("columns", columns);
        table.put("indexes", List.of(index("ix_" + name,
                 "CREATE " + kind + " IF NOT EXISTS ix_" + name + " ON " + name + " (" + indexed + ")")));
        return table;
    }

    /** Whether the deployment declares an email provider: then the services can send email (MailSender). */
    private boolean mailEnabled(ProjectEntity project) {
        return repository.findById(DeploymentEntity.idFor(project.id()), DeploymentEntity.class)
                .map(DeploymentEntity::emailProvider).isPresent();
    }

    /** The Mateu page template a use case's screen is drawn with; null = the plain form that runs it. */
    private static String pageTemplateFile(UseCaseEntity useCase) {
        if (useCase.pageTemplate() == null || useCase.pageTemplate().isBlank()) return null;
        return switch (useCase.pageTemplate().trim().toUpperCase()) {
            case "DASHBOARD" -> "pagetemplates/dashboard.ftl";
            case "TODO_LIST" -> "pagetemplates/todo.ftl";
            case "CALENDAR" -> "pagetemplates/calendar.ftl";
            case "SMART_SEARCH" -> "pagetemplates/search.ftl";
            case "ITEM_OVERVIEW" -> "pagetemplates/overview.ftl";
            case "FORM" -> null;
            default -> throw new IllegalArgumentException("Use case " + useCase.name() + ": unknown pageTemplate '"
                    + useCase.pageTemplate() + "' (DASHBOARD, TODO_LIST, CALENDAR, SMART_SEARCH, ITEM_OVERVIEW or FORM)");
        };
    }

    /**
     * What a page template needs beyond the use case: which output fields play each part
     * (templateFields), the list it shows (items: that field, its row class, its model) and the
     * page an item opens (itemUseCaseId: an ITEM_OVERVIEW of the same context).
     */
    private Map<String, Object> pageTemplateModel(ProjectEntity project, BoundedContextEntity boundedContext,
                                                  UseCaseEntity useCase, Map<String, String> gridClasses) {
        var template = new HashMap<String, Object>();
        var fields = useCase.templateFields() != null ? new HashMap<>(useCase.templateFields()) : new HashMap<String, String>();
        template.put("fields", fields);
        var output = useCase.outputModelId() == null ? List.<ModelFieldEntity>of() : fieldsOf(useCase.outputModelId());
        var rowModels = new HashMap<String, Object>();
        ModelFieldEntity items = null;
        for (var f : output) {
            if (!f.basicType() && f.modelId() != null && f.type() == FieldDataType.array) {
                repository.findById(f.modelId(), ModelEntity.class).ifPresent(m -> rowModels.put(f.modelId(), fromJson(toJson(m))));
                if (items == null && (fields.get("items") == null || fields.get("items").equals(f.name()))) items = f;
            }
        }
        template.put("rowModels", rowModels);
        if (items != null) {
            fields.putIfAbsent("items", items.name());
            template.put("itemsField", items.name());
            template.put("itemsModelId", items.modelId());
            template.put("rowClass", gridClasses.get(items.modelId()));
        } else if (List.of("TODO_LIST", "CALENDAR", "SMART_SEARCH").contains(useCase.pageTemplate().trim().toUpperCase())) {
            throw new IllegalArgumentException("Use case " + useCase.name() + ": a " + useCase.pageTemplate()
                    + " page shows a list — its output needs an array of a model (templateFields.items names which)");
        }
        if (useCase.itemUseCaseId() != null && !useCase.itemUseCaseId().isBlank()) {
            var itemUseCase = repository.findById(useCase.itemUseCaseId(), UseCaseEntity.class)
                    .orElseThrow(() -> new IllegalArgumentException("Use case " + useCase.name()
                            + ": itemUseCaseId " + useCase.itemUseCaseId() + " does not exist"));
            if (!"ITEM_OVERVIEW".equalsIgnoreCase(String.valueOf(itemUseCase.pageTemplate()))
                    || boundedContext.useCaseIds() == null || !boundedContext.useCaseIds().contains(itemUseCase.id())) {
                throw new IllegalArgumentException("Use case " + useCase.name() + ": the item opens " + itemUseCase.name()
                        + ", which has to be an ITEM_OVERVIEW of the same context");
            }
            var itemClass = toTypeName(itemUseCase.name());
            var itemSlug = itemUseCase.name().toLowerCase().replaceAll("[^a-z0-9]", "");
            template.put("item", Map.of(
                    "className", itemClass + "Page",
                    "pageFqn", project.packageName() + "." + boundedContextSlug(boundedContext.name())
                            + ".infra.in.ui.pages." + itemSlug + "." + itemClass + "Page"));
        }
        return template;
    }

    /** Whether a workflow step runs this use case, or undoes another with it: the engine reaches it over REST (HTTP_CALL). */
    private boolean targetOfAWorkflow(UseCaseEntity useCase) {
        return repository.findAllOfType(WorkflowEntity.class).stream()
                .flatMap(wf -> wf.steps() == null ? java.util.stream.Stream.<WorkflowStepEntity>empty() : wf.steps().stream())
                .anyMatch(st -> useCase.id().equals(st.targetUseCaseId()) || useCase.id().equals(st.compensationUseCaseId()));
    }

    /** Whether a use case of another service calls this one: then it answers over REST. */
    private boolean calledRemotely(UseCaseEntity callee) {
        var calleeService = serviceOfUseCase(callee.id());
        if (calleeService == null) return false;
        return repository.findAllOfType(UseCaseEntity.class).stream()
                .filter(uc -> uc.steps() != null && uc.steps().stream().anyMatch(st ->
                        st.type() == UseCaseStepType.CallUseCase && callee.id().equals(st.useCaseId())))
                .map(uc -> serviceOfUseCase(uc.id()))
                .anyMatch(sv -> sv != null && !sv.id().equals(calleeService.id()));
    }

    /**
     * A call from one service's use case to another's: the client the caller needs (its request
     * built from the command, its response typed after the callee's output) and where the callee
     * answers. Null when both run in the same service — then it is a plain bean call.
     */
    /**
     * What a list travels as, for whoever reads it on the other side: «a JSON array; each row:
     * {id, name, area…}». Empty for a field that is not a list of a model.
     */
    private String jsonListShape(ModelFieldEntity f) {
        if (f.basicType() || f.modelId() == null || f.modelId().isBlank() || f.type() != FieldDataType.array) return "";
        var fields = fieldsOf(f.modelId()).stream()
                .map(x -> x.name() + " (" + (x.enumId() != null ? "enum" : x.type() != null ? x.type().name() : "string") + ")")
                .toList();
        return "a JSON array; each row: {" + String.join(", ", fields) + "}";
    }

    private Map<String, Object> remoteCallOf(String callerId, String calleeId, Set<String> commandFieldNames) {
        var callee = repository.findById(calleeId, UseCaseEntity.class).orElse(null);
        var callerService = serviceOfUseCase(callerId);
        var calleeService = serviceOfUseCase(calleeId);
        if (callee == null || callerService == null || calleeService == null || callerService.id().equals(calleeService.id())) {
            return null;
        }
        var className = toTypeName(callee.name());
        var request = new java.util.ArrayList<Map<String, Object>>();
        var commandReads = repository.findById(callerId, UseCaseEntity.class)
                .map(caller -> referenceReads("command", caller.inputModelId())).orElse(Map.of());
        fieldsOf(callee.inputModelId()).forEach(f -> request.add(Map.of(
                "name", wireName(f), "javaType", javaTypeOf(f), "raw", holds(f), "required", mandatory(f),
                "expr", commandFieldNames.contains(f.name()) ? commandReads.getOrDefault(f.name(), "command." + JavaNames.safe(f.name()) + "()") : "null")));
        var response = new java.util.ArrayList<Map<String, Object>>();
        fieldsOf(callee.outputModelId()).forEach(f -> response.add(Map.of("name", wireName(f), "javaType", javaTypeOf(f),
                "shape", jsonListShape(f), "structured", isStructured(f))));
        var apiVersion = callee.apiVersion() != null && !callee.apiVersion().isBlank() ? callee.apiVersion() : "v1";
        if (!apiVersion.startsWith("v")) apiVersion = "v" + apiVersion;
        var svcSlug = serviceName(calleeService).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
        Map<String, Object> remote = new HashMap<>();
        remote.put("className", className);
        remote.put("var", uncapitalize(className));
        remote.put("service", serviceName(calleeService));
        remote.put("urlProperty", svcSlug.toUpperCase().replace("-", "_") + "_URL");
        remote.put("defaultUrl", "http://localhost:" + (calleeService.port() != null ? calleeService.port() : 8080));
        remote.put("path", "/" + apiVersion + "/" + callee.name().toLowerCase().replaceAll("[^a-z0-9]", "-"));
        remote.put("request", request);
        remote.put("response", response);
        remote.put("hasResponse", !response.isEmpty());
        return remote;
    }

    /** The external system offering that use case, and the use case itself. */
    private java.util.Optional<Map.Entry<ExternalSystemEntity, ExternalSystemUseCaseEntity>> externalUseCase(String externalUseCaseId) {
        return repository.findAllOfType(ExternalSystemEntity.class).stream()
                .flatMap(x -> (x.useCases() == null ? List.<ExternalSystemUseCaseEntity>of() : x.useCases()).stream()
                        .filter(u -> externalUseCaseId.equals(u.id()))
                        .map(u -> Map.entry(x, u)))
                .findFirst();
    }

    /**
     * Where a projection fed from outside reads: GET on an external system's use case (its path,
     * default {@code /{name}}) at {@code {SYSTEM}_URL}, or every row of one of its tables over JDBC
     * at {@code {SYSTEM}_JDBC_URL}. Null for the projections fed by events or by an aggregate.
     */
    private Map<String, Object> pollSourceOf(ProjectionEntity projection) {
        if (projection.sourceExternalUseCaseId() != null && !projection.sourceExternalUseCaseId().isBlank()) {
            return externalUseCase(projection.sourceExternalUseCaseId()).map(e -> {
                Map<String, Object> m = new HashMap<>();
                m.put("kind", "api");
                m.put("system", e.getKey().name());
                m.put("source", e.getValue().name());
                m.put("urlProperty", externalUrlProperty(e.getKey()));
                m.put("defaultUrl", e.getKey().baseUrl() != null && !e.getKey().baseUrl().isBlank() ? e.getKey().baseUrl() : "http://localhost:8080");
                m.put("path", e.getValue().path() != null && !e.getValue().path().isBlank() ? e.getValue().path()
                        : "/" + e.getValue().name().toLowerCase().replaceAll("[^a-z0-9]", "-"));
                return m;
            }).orElse(null);
        }
        if (projection.sourceExternalTableId() != null && !projection.sourceExternalTableId().isBlank()) {
            return repository.findAllOfType(ExternalSystemEntity.class).stream()
                    .flatMap(x -> (x.tables() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity>of() : x.tables()).stream()
                            .filter(t -> projection.sourceExternalTableId().equals(t.id()))
                            .map(t -> {
                                var prefix = externalUrlProperty(x).replaceAll("_URL$", "");
                                Map<String, Object> m = new HashMap<>();
                                m.put("kind", "table");
                                m.put("system", x.name());
                                m.put("source", t.name());
                                if (t.changeCapture() != null) {
                                    m.put("kind", "cdc");
                                    m.put("topic", ChangeCaptureConnector.topic(x.name(), t));
                                    changeFields(t.modelId(), m);
                                    return m;
                                }
                                m.put("jdbcProperty", prefix + "_JDBC_URL");
                                m.put("userProperty", prefix + "_JDBC_USER");
                                m.put("passwordProperty", prefix + "_JDBC_PASSWORD");
                                return m;
                            }))
                    .findFirst().orElse(null);
        }
        return null;
    }

    /** Whether a subscription notes down what it has done. */
    private static boolean usesInbox(SubscriptionEntity subscription) {
        return subscription.idempotencyEnabled() || subscription.ordering() != null;
    }

    /** A table whose changes are captured, and where they are told; null when there is none. */
    private Map<String, Object> capturedTable(String tableId) {
        if (tableId == null || tableId.isBlank()) return null;
        for (var system : repository.findAllOfType(ExternalSystemEntity.class)) {
            for (var table : system.tables() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity>of() : system.tables()) {
                if (!tableId.equals(table.id()) || table.changeCapture() == null) continue;
                var m = new HashMap<String, Object>(Map.of("name", table.name(), "system", system.name(), "topic", ChangeCaptureConnector.topic(system.name(), table)));
                if (table.modelId() != null) m.put("modelId", table.modelId());
                return m;
            }
        }
        return null;
    }

    /** The fields of a row's model that say of a change what its columns do not. */
    private void changeFields(String modelId, Map<String, Object> into) {
        for (var f : fieldsOf(modelId)) {
            if ("CHANGE_KIND".equals(f.systemValue())) into.put("kindField", javaStringLiteral(f.name()));
            if ("CHANGED_AT".equals(f.systemValue())) into.put("atField", javaStringLiteral(f.name()));
        }
    }

    /**
     * The connectors that capture the changes of the external tables some projection reads, in
     * {@code cdc/}: one per external system and kind of database. What the compose needs to run them.
     */
    private Map<String, Object> generateChangeCapture(ProjectEntity project) {
        var read = repository.findAllOfType(ProjectionEntity.class).stream().map(ProjectionEntity::sourceExternalTableId)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toCollection(java.util.HashSet::new));
        repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity.class).stream().filter(a -> a.sources() != null).flatMap(a -> a.sources().stream())
                .map(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationSourceEntity::externalTableId).filter(java.util.Objects::nonNull).forEach(read::add);
        repository.findAllOfType(SubscriptionEntity.class).stream().map(SubscriptionEntity::externalTableId).filter(java.util.Objects::nonNull).forEach(read::add);
        var connectors = new ArrayList<String>();
        var envs = new java.util.LinkedHashSet<String>();
        for (var system : repository.findAllOfType(ExternalSystemEntity.class)) {
            var captured = (system.tables() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity>of() : system.tables()).stream()
                    .filter(t -> t.changeCapture() != null && read.contains(t.id()))
                    .collect(java.util.stream.Collectors.groupingBy(t -> t.changeCapture(), java.util.TreeMap::new, java.util.stream.Collectors.toList()));
            var prefix = externalUrlProperty(system).replaceAll("_URL$", "");
            captured.forEach((engine, tables) -> {
                var name = ChangeCaptureConnector.name(system.name(), engine);
                createDir(project.outputPath(), "cdc");
                try {
                    createFile(project.outputPath(), new HashMap<>(Map.of("json", new com.fasterxml.jackson.databind.ObjectMapper().writerWithDefaultPrettyPrinter()
                            .writeValueAsString(ChangeCaptureConnector.config(system.name(), prefix, engine, tables)))), "cdc-connector.ftl", "cdc/" + name + ".json");
                } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                    throw new IllegalStateException(e);
                }
                connectors.add(name);
                envs.addAll(ChangeCaptureConnector.environment(prefix));
            });
        }
        return connectors.isEmpty() ? null : Map.of("connectors", connectors, "envs", List.copyOf(envs));
    }

    /** {@code LEGADO_JDBC_URL/_USER/_PASSWORD}: what the projections polling a legacy table need. */
    private List<String> externalJdbcEnvs() {
        var polled = repository.findAllOfType(ProjectionEntity.class).stream()
                .map(this::pollSourceOf).filter(java.util.Objects::nonNull)
                .filter(m -> "table".equals(m.get("kind")))
                .flatMap(m -> java.util.stream.Stream.of((String) m.get("jdbcProperty"), (String) m.get("userProperty"), (String) m.get("passwordProperty")));
        // and what is taken over is compared with
        var takenOver = repository.findAllOfType(BoundedContextEntity.class).stream().flatMap(c -> keeping(c).stream())
                .map(e -> e.getKey().externalTableId()).filter(id -> capturedTable(id) != null)
                .flatMap(id -> java.util.stream.Stream.of("_JDBC_URL", "_JDBC_USER", "_JDBC_PASSWORD").map(x -> jdbcPrefix(id) + x));
        return java.util.stream.Stream.concat(polled, takenOver).distinct().toList();
    }

    /** {@code PASARELA_URL → its baseUrl}, for every external system some use case calls or a projection polls. */
    private List<Map.Entry<String, String>> externalUrls(ProjectEntity project) {
        var called = repository.findAllOfType(UseCaseEntity.class).stream()
                .flatMap(uc -> uc.steps() == null ? java.util.stream.Stream.empty() : uc.steps().stream())
                .map(UseCaseStepEntity::externalUseCaseId).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toCollection(java.util.HashSet::new));
        // and the ones a projection polls
        repository.findAllOfType(ProjectionEntity.class).stream()
                .map(ProjectionEntity::sourceExternalUseCaseId).filter(java.util.Objects::nonNull).forEach(called::add);
        return repository.findAllOfType(ExternalSystemEntity.class).stream()
                .filter(x -> x.useCases() != null && x.useCases().stream().anyMatch(u -> called.contains(u.id())))
                .map(x -> Map.entry(externalUrlProperty(x),
                        x.baseUrl() != null && !x.baseUrl().isBlank() ? x.baseUrl() : "http://localhost:8080"))
                .toList();
    }

    /** The environment variable that says where an external system answers: {@code PASARELA_URL}. */
    static String externalUrlProperty(ExternalSystemEntity system) {
        return system.name().toUpperCase().replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "") + "_URL";
    }

    /**
     * A call to an external system's use case: POST {@code {path}} (default {@code /{name}}) at
     * {@code {SYSTEM}_URL}, sending its input model (or, when it declares none, the caller's
     * input) and reading its output model.
     */
    private Map<String, Object> externalCallOf(UseCaseEntity caller, String externalUseCaseId, Set<String> commandFieldNames) {
        var found = externalUseCase(externalUseCaseId).orElse(null);
        if (found == null) return null;
        var system = found.getKey();
        var target = found.getValue();
        var className = toTypeName(system.name()) + capitalize(toTypeName(target.name()));
        var request = new java.util.ArrayList<Map<String, Object>>();
        var inputModelId = target.inputModelId() != null && !target.inputModelId().isBlank() ? target.inputModelId() : caller.inputModelId();
        var commandReads = referenceReads("command", caller.inputModelId());
        fieldsOf(inputModelId).forEach(f -> request.add(Map.of(
                "name", wireName(f), "javaType", javaTypeOf(f), "raw", isStructured(f),
                "expr", commandFieldNames.contains(f.name()) ? commandReads.getOrDefault(f.name(), "command." + JavaNames.safe(f.name()) + "()") : "null")));
        var response = new java.util.ArrayList<Map<String, Object>>();
        fieldsOf(target.outputModelId()).forEach(f -> response.add(Map.of("name", wireName(f), "javaType", javaTypeOf(f),
                "structured", isStructured(f))));
        Map<String, Object> remote = new HashMap<>();
        remote.put("className", className);
        remote.put("var", uncapitalize(className));
        remote.put("service", system.name());
        remote.put("external", true);
        remote.put("urlProperty", externalUrlProperty(system));
        remote.put("defaultUrl", system.baseUrl() != null && !system.baseUrl().isBlank() ? system.baseUrl() : "http://localhost:8080");
        remote.put("path", target.path() != null && !target.path().isBlank() ? target.path()
                : "/" + target.name().toLowerCase().replaceAll("[^a-z0-9]", "-"));
        remote.put("request", request);
        remote.put("response", response);
        remote.put("hasResponse", !response.isEmpty());
        return remote;
    }

    private List<ModelFieldEntity> fieldsOf(String modelId) {
        if (modelId == null || modelId.isBlank()) return List.of();
        return repository.findById(modelId, ModelEntity.class)
                .map(m -> m.fields() == null ? List.<ModelFieldEntity>of() : m.fields()).orElse(List.of());
    }

    /**
     * The words modux adds on its own (a menu, a link in the generated UI; the HLA document's
     * headings) follow the project's language: English unless it says Spanish.
     */
    public static boolean speaksSpanish(ProjectEntity project) {
        var locale = project.defaultLocale() != null && !project.defaultLocale().isBlank() ? project.defaultLocale()
                : project.locales() != null && !project.locales().isEmpty() ? project.locales().get(0) : "";
        return locale.toLowerCase().startsWith("es");
    }

    /** The Java type a field travels as between services (enums and references as text). */
    private static String javaTypeOf(ModelFieldEntity f) {
        if (!f.basicType() || f.type() == null) return "String";
        return switch (f.type().name()) {
            case "integer" -> "Integer";
            case "number", "money" -> "java.math.BigDecimal";
            case "bool" -> "Boolean";
            case "date" -> "java.time.LocalDate";
            case "time" -> "java.time.LocalTime";
            case "dateTime" -> "java.time.LocalDateTime";
            default -> "String";
        };
    }

    /** The Java type an event's record gives a payload field (see integration-event.ftl). */
    private static String javaTypeOf(Map<String, Object> arg) {
        if (!Boolean.TRUE.equals(arg.get("basicType"))) return "String";
        var t = String.valueOf(arg.get("type"));
        return switch (t) {
            case "integer" -> "Integer";
            case "number", "money" -> "java.math.BigDecimal";
            case "bool" -> "Boolean";
            case "date" -> "java.time.LocalDate";
            case "time" -> "java.time.LocalTime";
            case "dateTime" -> "java.time.LocalDateTime";
            default -> "String";
        };
    }

    /** Something a use case has at hand while its steps run: a variable, the model it holds and its fields. */
    record PipelineValue(String var, String modelId, List<String> fields, Map<String, String> exprs) {
        PipelineValue(String var, String modelId, List<String> fields) {
            this(var, modelId, fields, Map.of());
        }

        /** How a field of this value is read: its own expression, or the record accessor. */
        String read(String field) {
            return exprs.getOrDefault(field, var + "." + JavaNames.safe(field) + "()");
        }
    }

    private static boolean isCreate(Object operation) {
        return operation instanceof Map<?, ?> op && "CREATE".equals(op.get("type"));
    }

    /**
     * How a new aggregate is built from what the pipeline has at hand: its factory's arguments, in
     * the order of its model's fields. Null when a field is not at hand (the lifecycle's state field
     * may be: the factory sets it) or is not a plain value (value objects, lists): a hook builds it.
     * What its CREATE operation sets is how it is born (nothing paid yet, due {@code today + 7}),
     * whatever is at hand; a value it cannot write here is for the hook, never left out. A read-only
     * field nobody gives and nobody asks for is born empty ({@code returnedOn}).
     */
    private Map<String, Object> aggregateCreation(AggregateEntity aggregate, String operationId, List<PipelineValue> values) {
        if (aggregate == null) return null;
        var birth = operationId == null ? null : operationOf(aggregate.id(), operationId).orElse(null);
        var born = new HashMap<String, String>();
        var asked = new HashSet<String>();
        for (var step : birth == null || birth.steps() == null ? List.<OperationStepEntity>of() : birth.steps()) {
            if (step.type() != UseCaseStepType.SetField) continue;
            var field = fieldsOf(aggregate.modelId()).stream().filter(f -> f.name().equals(step.fieldName())).findFirst().orElse(null);
            if (field == null) return null;
            asked.add(field.name());
            if (blank(step.value())) continue; // as it comes: it has to be at hand
            var literal = literalOf(field, step.value());
            if (literal == null) literal = workedOut(aggregate, birth, field, step.value().trim(), values);
            if (literal == null) return null;
            born.put(field.name(), literal);
        }
        var stateField = aggregate.lifecycle() != null ? aggregate.lifecycle().stateField() : null;
        var args = new java.util.ArrayList<String>();
        for (var f : fieldsOf(aggregate.modelId())) {
            if ("id".equals(f.name())) continue;
            var enumerated = !f.basicType() && !blank(f.enumId()) && f.type() != FieldDataType.array && !Boolean.TRUE.equals(f.collection());
            var expr = f.basicType() || enumerated ? exprFor(values, null, f.name()) : same(aggregate, f, values);
            if (enumerated && expr != null) expr = oneOf(aggregate, f, expr);
            if (born.containsKey(f.name())) expr = born.get(f.name());
            if (expr == null && birth != null && f.basicType() && Boolean.TRUE.equals(f.readOnly()) && !mandatory(f) && !asked.contains(f.name())) expr = "null";
            if (f.workedOut() || f.numbered() || expr == null && f.name().equals(stateField)) expr = "null";
            if (expr == null) return null;
            args.add(expr);
        }
        if (args.isEmpty()) return null;
        Map<String, Object> creation = new HashMap<>();
        creation.put("var", uncapitalize(aggregate.name()));
        creation.put("args", args);
        return creation;
    }

    /** A number, true or false as the field keeps it; null when it is anything else. */
    private static String literalOf(ModelFieldEntity field, String value) {
        var text = value == null ? "" : value.trim();
        if (!field.basicType() || field.type() == null) return null;
        return switch (field.type()) {
            case bool -> text.matches("true|false") ? text : null;
            case integer -> text.matches("-?\\d{1,9}") ? String.valueOf(Integer.parseInt(text)) : null;
            case number, money -> text.matches("-?\\d+(\\.\\d+)?") ? "new java.math.BigDecimal(\"" + text + "\")" : null;
            default -> null;
        };
    }

    /** What came as text, as the enumeration the aggregate keeps it in; what is not one of its values is refused. */
    private String oneOf(AggregateEntity aggregate, ModelFieldEntity f, String expr) {
        // the template knows the packages
        return "{package}.application.BusinessRuleException.oneOf({context}.domain.aggregates." + aggregate.name().toLowerCase() + ".vo." + capitalize(f.name())
                + ".class, \"" + f.name() + "\", " + expr + ")";
    }

    /** What a CREATE operation works out for a field ({@code today + 7}, {@code input.amount * 2}); null when it cannot be written. */
    private String workedOut(AggregateEntity aggregate, OperationEntity birth, ModelFieldEntity field, String value, List<PipelineValue> values) {
        if (!field.basicType() || field.type() == null || field.type() == FieldDataType.array) return null;
        var operands = new HashMap<String, String>();
        for (var f : fieldsOf(birth.inputModelId())) {
            var expr = f.basicType() && f.type() != FieldDataType.array ? exprFor(values, null, f.name()) : null;
            if (expr != null) operands.put("input." + f.name(), mapFieldDataType(f.type()) + "|" + expr);
        }
        String today;
        try {
            today = businessDateCall(contextOfAggregate(aggregate.id()), "today");
        } catch (IllegalStateException e) {
            today = "java.time.LocalDate.now()";
        }
        return ValueExpression.toJava(value, mapFieldDataType(field.type()), operands, today).orElse(null);
    }

    /** A list of the same things, or the same thing held, in the command, when the aggregate keeps it as it comes (as JSON, not as rows of its own). */
    private String same(AggregateEntity aggregate, ModelFieldEntity f, List<PipelineValue> values) {
        if (f.type() != FieldDataType.array && !holds(f) || f.modelId() == null || childEntityOf(aggregate, f).isPresent()) return null;
        return values.stream().filter(v -> "command".equals(v.var()) && fieldsOf(v.modelId()).stream().anyMatch(c -> f.name().equals(c.name())
                && c.type() == f.type() && f.modelId().equals(c.modelId()))).findFirst().map(v -> v.read(f.name())).orElse(null);
    }

    /**
     * The natural keys of an aggregate: the basic string fields its model marks {@code identifier}
     * (a booking's locator, an invoice's number), not the generated id. The repository port finds by
     * each one, so a use case whose command carries the key, not the id, can load the aggregate.
     * Event-sourced aggregates have none (their store is keyed by id).
     */
    private List<Map<String, Object>> naturalKeysOf(AggregateEntity aggregate) {
        if (aggregate == null || isEventSourced(aggregate)) return List.of();
        var keys = new java.util.ArrayList<Map<String, Object>>();
        for (var f : fieldsOf(aggregate.modelId())) {
            if ("id".equals(f.name()) || !f.basicType() || !Boolean.TRUE.equals(f.identifier())) continue;
            if (f.type() != null && f.type() != FieldDataType.string) continue;
            keys.add(Map.of("name", f.name(), "method", "findBy" + capitalize(f.name())));
        }
        return keys;
    }

    /**
     * The aggregate's composite natural keys (X-12), as the templates need them: the finder's name,
     * each field with its Java type and column, and the unique index. A key naming a field that is
     * not a plain value of the model (a list, a value object) is left out; an event-sourced aggregate
     * has none (its snapshot is not the source of truth).
     *
     * <p>The rows of a scoped aggregate are unique within their scope: the index starts with the scope's
     * column, whether or not the key names it, so one tenant's values neither stop nor reveal another's.
     */
    private List<Map<String, Object>> uniqueKeysOf(AggregateEntity aggregate) {
        if (aggregate == null || isEventSourced(aggregate)) return List.of();
        var fields = fieldsOf(aggregate.modelId());
        var scopeField = isScoped(aggregate) && !foundByKeyInATakeover(aggregate) ? scopeOf(currentProject).fieldOrDefault() : null;
        var keys = new ArrayList<Map<String, Object>>();
        for (var key : aggregate.uniqueKeys()) {
            if (key == null || key.isEmpty()) continue;
            var keyFields = new ArrayList<Map<String, Object>>();
            for (var name : key) {
                var f = fields.stream().filter(x -> x.name().equals(name)).findFirst().orElse(null);
                if (f == null || !f.basicType() || f.type() == FieldDataType.array || childEntityOf(aggregate, f).isPresent()) {
                    keyFields = null;
                    break;
                }
                var kf = new HashMap<String, Object>();
                kf.put("name", f.name());
                kf.put("javaType", javaTypeOfPrimitive(mapFieldDataType(f.type())));
                kf.put("columnName", snakeCase("col_" + f.name()));
                keyFields.add(kf);
            }
            if (keyFields == null) {
                log.warn("Unique key {} of {} skipped: every field must be a plain value of its model", key, aggregate.name());
                continue;
            }
            var suffix = String.join("And", key.stream().map(this::capitalize).toList());
            var table = aggregateTableName(aggregate);
            var k = new HashMap<String, Object>();
            k.put("fields", keyFields);
            k.put("method", "findBy" + suffix);
            k.put("entityMethod", "findFirstBy" + suffix);
            var perScope = scopeField != null && !key.contains(scopeField);
            var name = "ux_" + table + "_" + String.join("_", key.stream().map(this::snakeCase).toList());
            var columns = new ArrayList<>(keyFields.stream().map(x -> String.valueOf(x.get("columnName"))).toList());
            if (perScope) {
                columns.add(0, snakeCase("col_" + scopeField));
                name = indexName("ux_" + table + "_" + snakeCase(scopeField) + "_" + String.join("_", key.stream().map(this::snakeCase).toList()));
            }
            k.put("perScope", perScope);
            k.put("entityMethodAll", "findAllBy" + suffix);
            k.put("indexName", name);
            k.put("columns", columns);
            // a one-field key on an identifier already has its finder (naturalKeysOf): not declared twice
            k.put("declareFinder", !(key.size() == 1 && naturalKeysOf(aggregate).stream()
                    .anyMatch(n -> key.get(0).equals(n.get("name")))));
            keys.add(k);
        }
        return keys;
    }

    /** A name Postgres keeps whole (63 characters): a longer one ends in its hash, so that two do not become the same. */
    public static String indexName(String name) {
        return name.length() <= 63 ? name : name.substring(0, 54) + "_" + String.format("%08x", name.hashCode());
    }

    /**
     * Whether a takeover finds these rows by their key: it is the copy another system's rows are kept in, or that copy
     * points to it. What arrives is looked up by the key alone, so the key has to name one row in the whole table.
     */
    private boolean foundByKeyInATakeover(AggregateEntity aggregate) {
        return repository.findAllOfType(BoundedContextEntity.class).stream().flatMap(c -> keeping(c).stream())
                .map(e -> e.getValue().aggregateId())
                .anyMatch(kept -> aggregate.id().equals(kept) || repository.findById(kept, AggregateEntity.class).stream()
                        .flatMap(k -> fieldsOf(k.modelId()).stream()).anyMatch(f -> aggregate.id().equals(f.referenceAggregateId())));
    }

    /**
     * An operation whose whole behaviour is a lifecycle transition (annul a stay: Activa → Anulada):
     * CUSTOM, no input, no modeled body, no sets, preconditions, events or intent, and at least one
     * transition of the aggregate's lifecycle runs it. The aggregate's method guards the state and
     * moves it; there is nothing left for a hook, so none is generated (no file in the custom zone).
     */
    static boolean isPureTransition(OperationEntity op, AggregateEntity aggregate) {
        if (op == null || aggregate == null || !"CUSTOM".equals(op.type())) return false;
        if (op.inputModelId() != null && !op.inputModelId().isBlank()) return false;
        if (op.outputModelId() != null && !op.outputModelId().isBlank()) return false;
        if (op.steps() != null && !op.steps().isEmpty()) return false;
        for (var text : new String[] {op.preconditions(), op.emits(), op.intent()}) {
            if (text != null && !text.isBlank()) return false;
        }
        if (op.sets() != null && !op.sets().isBlank() && !"[]".equals(op.sets().trim())) return false;
        var lc = aggregate.lifecycle();
        if (lc == null || lc.stateField() == null || lc.transitions() == null) return false;
        return lc.transitions().stream().anyMatch(t -> op.id() != null && op.id().equals(t.operationId())
                && t.fromState() != null && !t.fromState().isBlank() && t.toState() != null && !t.toState().isBlank());
    }

    /** A loaded or new aggregate as a pipeline value: its fields are read through its getters. */
    private PipelineValue aggregateValue(AggregateEntity aggregate, String var) {
        var names = new java.util.ArrayList<String>();
        var exprs = new HashMap<String, String>();
        for (var f : fieldsOf(aggregate.modelId())) {
            if ("id".equals(f.name()) || !f.basicType()) continue;
            names.add(f.name());
            exprs.put(f.name(), var + ".get" + capitalize(f.name()) + "()");
        }
        return new PipelineValue(var, aggregate.modelId(), names, exprs);
    }

    /**
     * How the id of an aggregate is read from one the use case has already loaded: its field called
     * {@code ref} ({@code toolId}) or, when there is only one of the kind, the one that refers to it.
     * Newest first; null when none does.
     */
    private String heldReference(List<PipelineValue> values, Set<String> loaded, String aggregateId, String ref, boolean only) {
        for (int i = values.size() - 1; i >= 0; i--) {
            var v = values.get(i);
            if (!loaded.contains(capitalize(v.var()))) continue;
            if (v.fields().contains(ref)) return v.read(ref);
            if (!only) continue;
            var referring = fieldsOf(v.modelId()).stream().filter(f -> aggregateId.equals(f.referenceAggregateId())
                    && v.fields().contains(f.name())).findFirst();
            if (referring.isPresent()) return v.read(referring.get().name());
        }
        return null;
    }

    private String eventNameOf(String eventId) {
        return repository.findById(eventId, DomainEventEntity.class).map(DomainEventEntity::name).orElse(eventId);
    }

    /**
     * The domain events an aggregate operation registers: its PublishDomainEvent steps, nested ones
     * included, and whether it only does so sometimes (inside a decision or a loop).
     */
    private Map<String, Boolean> eventsRegisteredBy(String aggregateId, String operationId) {
        if (aggregateId == null || operationId == null) return Map.of();
        var operation = operationOf(aggregateId, operationId).orElse(null);
        var out = new java.util.LinkedHashMap<String, Boolean>();
        if (operation != null) collectEvents(aggregateId, operation.steps(), false, out, new HashSet<>(java.util.Set.of(operationId)));
        return out;
    }

    private void collectEvents(String aggregateId, List<OperationStepEntity> steps, boolean sometimes, Map<String, Boolean> out, java.util.Set<String> seen) {
        if (steps == null) return;
        for (var st : steps) {
            // what another operation of the aggregate announces, when this one goes through it
            if (st.type() == UseCaseStepType.CallAggregateOperation && st.operationId() != null
                    && (st.aggregateId() == null || st.aggregateId().equals(aggregateId)) && seen.add(st.operationId())) {
                operationOf(aggregateId, st.operationId()).ifPresent(called -> collectEvents(aggregateId, called.steps(), true, out, seen));
            }
            if (st.type() == UseCaseStepType.PublishDomainEvent && st.domainEventId() != null) out.merge(st.domainEventId(), sometimes, Boolean::logicalAnd);
            collectEvents(aggregateId, st.then(), true, out, seen);
            collectEvents(aggregateId, st.elseSteps(), true, out, seen);
            collectEvents(aggregateId, st.body(), true, out, seen);
        }
    }

    private java.util.Optional<OperationEntity> operationOf(String aggregateId, String operationId) {
        return repository.findById(aggregateId, AggregateEntity.class)
                .flatMap(a -> (a.operations() == null ? List.<OperationEntity>of() : a.operations()).stream()
                        .filter(op -> operationId.equals(op.id())).findFirst());
    }

    /** A PublishDomainEvent step waiting for the whole pipeline to be known, and what it had at hand. */
    record PendingPublish(Map<String, Object> stepMap, int index, List<PipelineValue> values) {}

    /**
     * Where {@code field} comes from: the newest value holding {@code modelId} that has it, else the
     * newest value with a field of that name. Null when nothing at hand has it.
     */
    /**
     * A gateway parameter's value: a value at hand with a field of that name, or of the same name
     * once case, separators and a leading {@code x-} are set aside ({@code x-hotelid} ← {@code hotelId}).
     */
    static String parameterExpr(List<PipelineValue> values, String parameter) {
        var direct = exprFor(values, null, parameter);
        if (direct != null) return direct;
        var wanted = normalizedName(parameter);
        for (int i = values.size() - 1; i >= 0; i--) {
            var v = values.get(i);
            for (var f : v.fields()) {
                if (normalizedName(f).equals(wanted)) return v.read(f);
            }
        }
        return null;
    }

    private static String normalizedName(String name) {
        return name.toLowerCase().replaceFirst("^x-", "").replaceAll("[^a-z0-9]", "");
    }

    static String exprFor(List<PipelineValue> values, String modelId, String field) {
        if (field == null) return null;
        for (int i = values.size() - 1; i >= 0; i--) {
            var v = values.get(i);
            if (modelId != null && modelId.equals(v.modelId()) && v.fields().contains(field)) return v.read(field);
        }
        for (int i = values.size() - 1; i >= 0; i--) {
            var v = values.get(i);
            if (v.fields().contains(field)) return v.read(field);
        }
        return null;
    }

    private void addRemoteValue(List<PipelineValue> values, Map<String, Object> remote, String outputModelId) {
        if (!Boolean.TRUE.equals(remote.get("hasResponse")) || !(remote.get("response") instanceof List<?> response)) return;
        var var = (String) remote.get("var");
        var reads = referenceReads(var, outputModelId);
        var names = new ArrayList<>(response.stream().map(r -> String.valueOf(((Map<?, ?>) r).get("name"))).toList());
        names.addAll(reads.keySet());
        values.add(new PipelineValue(var, outputModelId, names, reads));
    }

    /**
     * The call to a mapping's generated mapper, when every field of its source model is at hand:
     * {@code var bloqueoAHotel = bloqueoAHotelMapper.map(new Bloqueo(command.localizador(), …))}.
     */
    private java.util.Optional<Map<String, Object>> mappingCall(String mappingId, List<PipelineValue> values) {
        var mapping = repository.findById(mappingId, ModelMappingEntity.class).orElse(null);
        if (mapping == null || mapping.sourceModelId() == null || mapping.targetModelId() == null) return java.util.Optional.empty();
        var source = repository.findById(mapping.sourceModelId(), ModelEntity.class).orElse(null);
        var target = repository.findById(mapping.targetModelId(), ModelEntity.class).orElse(null);
        if (source == null || target == null || source.fields() == null || source.fields().isEmpty()) return java.util.Optional.empty();
        // a value at hand that already is the source (what a gateway answered) goes in as is
        String sourceVar = null;
        for (int i = values.size() - 1; i >= 0 && sourceVar == null; i--) {
            var v = values.get(i);
            if (source.id().equals(v.modelId()) && v.exprs().isEmpty() && !"command".equals(v.var())) sourceVar = v.var();
        }
        var args = new java.util.ArrayList<String>();
        var entered = enteredFields(modelsById());
        var nested = new java.util.LinkedHashMap<Integer, ModelFieldEntity>();
        if (sourceVar == null) {
            for (var f : source.fields()) {
                var expr = exprFor(values, source.id(), f.name());
                if (expr == null) return java.util.Optional.empty();
                args.add(expr);
                if (entered.contains(source.id() + "." + f.name())) nested.put(args.size() - 1, f);
            }
        }
        var mapperClass = capitalize(mapping.name()).replaceAll("[^a-zA-Z0-9]", "");
        Map<String, Object> call = new HashMap<>();
        call.put("nested", nested);
        call.put("mapperClass", mapperClass);
        // its mapper then has a dependency (the hook of the custom zone): the generated unit test builds it
        call.put("hasCustomPart", mapping.hasCustomPart());
        call.put("sourceType", typeName(source.name()));
        call.put("sourceModelId", source.id());
        if (sourceVar != null) call.put("sourceVar", sourceVar);
        call.put("targetType", typeName(target.name()));
        call.put("args", args);
        call.put("var", uncapitalize(mapperClass));
        call.put("targetModelId", target.id());
        return java.util.Optional.of(call);
    }

    private List<Map<String, Object>> buildArgs(List<ModelFieldEntity> fields, Set<String> commandFieldNames) {
        var args = new java.util.ArrayList<Map<String, Object>>();
        for (var f : fields) {
            Map<String, Object> m = new HashMap<>();
            m.put("name", f.name());
            m.put("basicType", f.basicType());
            m.put("type", f.type() != null ? f.type().name() : null);
            m.put("matched", commandFieldNames.contains(f.name()));
            m.put("required", mandatory(f));
            args.add(m);
        }
        return args;
    }

    // ─── Gateways ─────────────────────────────────────────────────────────────

    private void generateGateway(ProjectEntity project, ServiceEntity service, String serviceDir, GatewayEntity gateway) {
        // A gateway goes where its callers are: each deployed module whose use cases call it gets its
        // own port and adapter (modules are separate Maven modules, they cannot see each other's
        // classes). One nobody calls yet goes to the first module, as a shared infra area.
        var units = deployedUnits(service);
        if (units.isEmpty()) return;
        var callers = units.stream().filter(unit -> callsGateway(unit, gateway.id())).toList();
        var targets = callers.isEmpty() ? List.of(units.get(0)) : callers;
        for (var unit : targets) {
            // two adapters of the same gateway in one application: their bean names must differ
            var beanName = targets.size() > 1
                    ? uncapitalize(toTypeName(unit.name())) + capitalize(gateway.name()).replaceAll("[^a-zA-Z0-9]", "") + "GatewayImpl"
                    : null;
            generateGatewayIn(project, service, serviceDir, gateway, unit, beanName);
        }
    }

    /** Whether the unit gets the adapter of some gateway with operations (then it gets its contract tests). */
    private boolean hostsGatewayAdapters(ServiceEntity service, BoundedContextEntity unit) {
        if (service.gatewayIds() == null) return false;
        var units = deployedUnits(service);
        return service.gatewayIds().stream()
                .map(id -> repository.findById(id, GatewayEntity.class).orElse(null))
                .filter(g -> g != null && inScope(g.id()) && g.operations() != null && !g.operations().isEmpty())
                .anyMatch(g -> {
                    var callers = units.stream().filter(u -> callsGateway(u, g.id())).toList();
                    return callers.isEmpty() ? !units.isEmpty() && units.get(0).id().equals(unit.id())
                            : callers.stream().anyMatch(u -> u.id().equals(unit.id()));
                });
    }

    /**
     * The consumer contract test of a gateway adapter: the adapter, as generated, calls each
     * operation against the gateway's double (generated from the same spec) — the request must
     * match what the double expects (path, method, auth) and the answer must read into the DTO.
     */
    private void generateGatewayContractTest(ProjectEntity project, ServiceEntity service, BoundedContextEntity unit,
                                             GatewayEntity gateway, Map<String, Object> model,
                                             Map<String, ModelEntity> allModels, String boundedContextDir,
                                             String boundedContextPackageDir) {
        if (gateway.operations() == null || gateway.operations().isEmpty()) return;
        var slug = gateway.name().toLowerCase().replaceAll("[^a-z0-9]", "");
        var mappings = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles.TestDoubles.mappings(gateway, id -> id == null ? null : allModels.get(id));
        createDir(boundedContextDir, "src/test/resources/contract/" + slug + "/mappings");
        createFile(boundedContextDir, Map.of("definition", toPrettyJson(mappings)), "workflow-definition-json.ftl",
                "src/test/resources/contract/" + slug + "/mappings/" + slug + ".json");
        var calls = new ArrayList<Map<String, Object>>();
        for (var op : gateway.operations()) {
            var args = new ArrayList<String>();
            if (op.parameters() != null) {
                for (var p : op.parameters()) args.add(sampleLiteral(simpleJavaType(p.type())));
            }
            var input = op.inputModelId() == null ? null : allModels.get(op.inputModelId());
            if (input != null && input.fields() != null) {
                for (var f : input.fields()) {
                    var nested = !f.basicType() && f.modelId() != null && allModels.containsKey(f.modelId());
                    args.add(nested ? (f.type() == FieldDataType.array ? "java.util.List.of()" : "null")
                            : sampleLiteral(gatewayJavaType(f, allModels)));
                }
            }
            calls.add(Map.of("name", op.name(), "args", String.join(", ", args),
                    "hasOutput", op.outputModelId() != null && allModels.containsKey(op.outputModelId())));
        }
        var testModel = new HashMap<String, Object>(model);
        testModel.put("contractSlug", slug);
        testModel.put("contractRoot", io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles.TestDoubles.rootOf(gateway));
        testModel.put("contractBasePath", io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles.TestDoubles.baseUrlAgainst(gateway, ""));
        var tokenPath = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles.TestDoubles.tokenUrlAgainst(gateway, "");
        if (tokenPath != null) testModel.put("contractTokenPath", tokenPath);
        testModel.put("contractCalls", calls);
        createDir(boundedContextDir, "src/test/java/" + boundedContextPackageDir + "/infra/out/gateway");
        createFile(boundedContextDir, testModel, "gateway-contract-test.ftl",
                "src/test/java/" + boundedContextPackageDir + "/infra/out/gateway/"
                        + capitalize(gateway.name()) + "GatewayContractTest.java");
    }

    private static String simpleJavaType(String type) {
        if (type == null) return "String";
        return switch (type) {
            case "integer" -> "Integer";
            case "number", "money" -> "java.math.BigDecimal";
            case "bool" -> "Boolean";
            case "date" -> "java.time.LocalDate";
            case "time" -> "java.time.LocalTime";
            case "dateTime" -> "java.time.LocalDateTime";
            default -> "String";
        };
    }

    /** A value of the type for a contract call: what the double's matchers accept. */
    private static String sampleLiteral(String javaType) {
        var type = javaType.substring(javaType.lastIndexOf('.') + 1);
        if (javaType.startsWith("java.util.List")) return "java.util.List.of()";
        return switch (type) {
            case "String" -> "\"sample\"";
            case "Integer" -> "1";
            case "BigDecimal" -> "java.math.BigDecimal.ONE";
            case "Boolean" -> "Boolean.TRUE";
            case "LocalDate" -> "java.time.LocalDate.of(2027, 1, 15)";
            case "LocalTime" -> "java.time.LocalTime.of(10, 0)";
            case "LocalDateTime" -> "java.time.LocalDateTime.of(2027, 1, 15, 10, 0)";
            default -> "null";
        };
    }

    /** Whether a use case of {@code unit} (in scope) has a step that calls the gateway. */
    private boolean callsGateway(BoundedContextEntity unit, String gatewayId) {
        return (unit.useCaseIds() == null ? List.<String>of() : unit.useCaseIds()).stream()
                .map(id -> repository.findById(id, UseCaseEntity.class).orElse(null))
                .filter(uc -> uc != null && inScope(uc.id()) && uc.steps() != null)
                .flatMap(uc -> uc.steps().stream())
                .anyMatch(step -> gatewayId.equals(step.gatewayId()));
    }

    private void generateGatewayIn(ProjectEntity project, ServiceEntity service, String serviceDir, GatewayEntity gateway,
                                   BoundedContextEntity firstBoundedContext, String beanName) {
        var boundedContextSlug = boundedContextSlug(firstBoundedContext.name());
        var boundedContextDir = serviceDir + "/" + boundedContextSlug;
        var boundedContextPackageDir = project.packageName().replace(".", "/") + "/" + boundedContextSlug;

        Map<String, Object> model = buildBaseModel(project, service, firstBoundedContext);
        if (beanName != null) model.put("beanName", beanName);
        var gwMap = new HashMap<String, Object>();
        gwMap.putAll(fromJson(toJson(gateway)));

        var allModels = new HashMap<String, ModelEntity>();
        repository.findAllOfType(ModelEntity.class).forEach(m -> allModels.put(m.id(), m));

        // collect models reachable from the operations (input/output + transitive $ref fields)
        var reachable = new java.util.LinkedHashMap<String, ModelEntity>();
        if (gateway.operations() != null) {
            for (var op : gateway.operations()) {
                collectGatewayModel(op.inputModelId(), allModels, reachable);
                collectGatewayModel(op.outputModelId(), allModels, reachable);
            }
        }

        var dtoPackage = project.packageName() + "." + boundedContextSlug + ".application.out.gateway.dto";
        model.put("dtoPackage", dtoPackage);

        // typed DTO descriptors (one record per reachable model)
        var dtos = new java.util.ArrayList<Map<String, Object>>();
        for (var m : reachable.values()) {
            var dto = new HashMap<String, Object>();
            dto.put("className", toTypeName(m.name()));
            var fields = new java.util.ArrayList<Map<String, Object>>();
            if (m.fields() != null) {
                for (var f : m.fields()) {
                    var fm = new HashMap<String, Object>();
                    fm.put("name", JavaNames.safe(f.name()));
                    if (!JavaNames.safe(f.name()).equals(f.name())) fm.put("wireName", f.name());
                    fm.put("javaType", gatewayJavaType(f, allModels));
                    fields.add(fm);
                }
            }
            dto.put("fields", fields);
            dtos.add(dto);
        }
        model.put("dtos", dtos);

        if (gateway.operations() != null) {
            var enrichedOps = new java.util.ArrayList<Map<String, Object>>();
            for (var op : gateway.operations()) {
                var opMap = new HashMap<String, Object>();
                opMap.putAll(fromJson(toJson(op)));
                if (op.inputModelId() != null && !op.inputModelId().isBlank()) {
                    var im = allModels.get(op.inputModelId());
                    if (im != null) {
                        var imMap = fromJson(toJson(im));
                        // each body field as the method takes it: its Java type (a nested record, a
                        // List of one) and its parameter name
                        if (imMap.get("fields") instanceof List<?> imFields && im.fields() != null) {
                            for (int i = 0; i < imFields.size() && i < im.fields().size(); i++) {
                                @SuppressWarnings("unchecked") var fm = (Map<String, Object>) imFields.get(i);
                                var f = im.fields().get(i);
                                var nested = !f.basicType() && f.modelId() != null && allModels.containsKey(f.modelId());
                                var dtoType = nested ? dtoPackage + "." + toTypeName(allModels.get(f.modelId()).name()) : null;
                                fm.put("javaType", !nested ? gatewayJavaType(f, allModels)
                                        : f.type() == FieldDataType.array ? "java.util.List<" + dtoType + ">" : dtoType);
                                fm.put("param", JavaNames.safe(nested || f.basicType() || f.type() == FieldDataType.array ? f.name() : f.name() + "Id"));
                            }
                        }
                        opMap.put("inputModel", imMap);
                    }
                }
                if (op.outputModelId() != null && !op.outputModelId().isBlank()) {
                    var om = allModels.get(op.outputModelId());
                    if (om != null) opMap.put("outputClass", toTypeName(om.name()));
                }
                // give each parameter a Java-safe argument name (header names often have hyphens)
                @SuppressWarnings("unchecked")
                var paramMaps = (List<Map<String, Object>>) opMap.get("parameters");
                if (paramMaps != null) {
                    for (var pm : paramMaps) {
                        pm.put("argName", uncapitalize(toTypeName(String.valueOf(pm.get("name")))));
                    }
                }
                enrichedOps.add(opMap);
            }
            gwMap.put("operations", enrichedOps);
        }
        model.put("gateway", gwMap);

        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/out");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/gateway");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/out/gateway/dto");

        if (!dtos.isEmpty()) {
            createFile(boundedContextDir, model, "gateway-lenient-json-text.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/out/gateway/dto/LenientJsonText.java");
        }
        for (var dto : dtos) {
            var dtoModel = new HashMap<>(model);
            dtoModel.put("dto", dto);
            createFile(boundedContextDir, dtoModel, "gateway-dto.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/out/gateway/dto/"
                            + dto.get("className") + ".java");
        }

        createFile(boundedContextDir, model, "gateway.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/out/"
                        + capitalize(gateway.name()) + "Gateway.java");
        var telemetryPath = "src/main/java/" + boundedContextPackageDir + "/infra/out/gateway/GatewayHubTelemetry.java";
        if (!currentManifest.containsKey(relPath(new File(boundedContextDir, telemetryPath)))) {
            createFile(boundedContextDir, model, "gateway-hub-telemetry.ftl", telemetryPath);
        }
        createFile(boundedContextDir, model, "gateway-impl.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/gateway/"
                        + capitalize(gateway.name()) + "GatewayImpl.java");
        generateGatewayContractTest(project, service, firstBoundedContext, gateway, model, allModels,
                boundedContextDir, boundedContextPackageDir);
    }

    private void collectGatewayModel(String modelId, Map<String, ModelEntity> all,
                                     Map<String, ModelEntity> out) {
        if (modelId == null || modelId.isBlank() || out.containsKey(modelId)) return;
        var m = all.get(modelId);
        if (m == null) return;
        out.put(modelId, m);
        if (m.fields() != null) {
            for (var f : m.fields()) {
                if (!f.basicType() && f.modelId() != null) {
                    collectGatewayModel(f.modelId(), all, out);
                }
            }
        }
    }

    private String gatewayJavaType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity f,
                                   Map<String, ModelEntity> all) {
        if (!f.basicType() && f.modelId() != null
                && (f.type() == null || !"array".equals(f.type().name()))) {
            var ref = all.get(f.modelId());
            return ref != null ? toTypeName(ref.name()) : "String";
        }
        // a list of another model travels as a JSON array of its records
        if (!f.basicType() && f.modelId() != null && all.containsKey(f.modelId())) {
            return "java.util.List<" + toTypeName(all.get(f.modelId()).name()) + ">";
        }
        if (f.type() == null) return "String";
        return switch (f.type()) {
            case integer -> "Integer";
            case number, money -> "java.math.BigDecimal";
            case bool -> "Boolean";
            case date -> "java.time.LocalDate";
            case time -> "java.time.LocalTime";
            case dateTime -> "java.time.LocalDateTime";
            // Arrays travel as JSON text end to end (commands, entities, REST): the dto must
            // match or deserialization breaks on the gateway's response.
            case array -> "String";
            default -> "String";
        };
    }

    // ─── ReadModels ───────────────────────────────────────────────────────────

    private void generateReadModel(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                   String boundedContextDir, String boundedContextPackageDir, ReadModelEntity readModel) {
        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        var typeName = toTypeName(readModel.name());
        var className = typeName.endsWith("ReadModel") ? typeName : typeName + "ReadModel";
        model.put("className", className);
        model.put("tableName", snakeCase(className + "Entity"));
        if (readModel.modelId() != null && !readModel.modelId().isBlank()) {
            var modelEntity = rowModelOf(readModel.modelId()).orElse(null);
            model.put("model", modelEntity != null ? fromJson(toJson(modelEntity)) : null);
            // JDBC read side: precomputed column names and primitive accessors per field.
            if (modelEntity != null && modelEntity.fields() != null) {
                model.put("jdbcFields", modelEntity.fields().stream()
                        .map(f -> {
                            var jf = new HashMap<String, Object>();
                            jf.put("name", f.name());
                            jf.put("basicType", f.basicType());
                            jf.put("columnName", "id".equals(f.name()) ? "id" : snakeCase("col_" + f.name() + (f.basicType() ? "" : "_id")));
                            jf.put("primitiveType", f.basicType() ? mapFieldDataType(f.type()) : null);
                            return (Object) jf;
                        })
                        .toList());
            }
        }
        model.put("dataAccess", dataAccessOf(project, null));
        // rows of one scope (X-01): the read model declares the scope field and is not global
        var rmScope = readModelScopeField(readModel);
        if (localPermissions()) model.put("readKeys", scopeKeys(permissionToRead(readModel)));
        if (rmScope != null) model.put("scopeField", rmScope);

        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/query/readmodel");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/query");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence");

        // Read-side DTO (record)
        createFile(boundedContextDir, model, "read-model.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/query/readmodel/" + className + ".java");

        var searches = searchesOf(readModel).stream().map(op -> searchModel(project, snakeCase(className + "Entity"), op)).toList();
        model.put("searches", searches);
        if (!searches.isEmpty()) createTextSearch(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);

        // JPA persistence
        createFile(boundedContextDir, model, "readmodel-entity.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + className + "Entity.java");

        // counted by a derived counter (X-21): locked updates and reads by key
        var counted = repository.findAllOfType(ProjectionEntity.class).stream()
                .filter(p -> p.counter() != null && readModel.id().equals(p.readModelId()))
                .map(this::counterModel).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (counted != null) {
            model.put("counter", counted);
            createFile(boundedContextDir, model, "readmodel-counts.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/query/" + className + "Counts.java");
            createFile(boundedContextDir, model, "readmodel-dbcounts.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + className + "DBCounts.java");
        }

        createFile(boundedContextDir, model, "readmodel-entityrepository.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + className + "EntityRepository.java");

        // QueryService interface + impl
        createFile(boundedContextDir, model, "readmodel-queryservice.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/query/" + className + "QueryService.java");
        createFile(boundedContextDir, model, "readmodel-dbqueryservice.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + className + "DBQueryService.java");
    }

    // ─── Aggregation: several changes or events into one ───────────────────────

    private List<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity> aggregationsOf(BoundedContextEntity context) {
        return repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity.class).stream()
                .filter(a -> context.id().equals(a.boundedContextId()) && inScope(a.id())).toList();
    }

    /** What an aggregation joins, with where each one arrives and the function that listens. */
    private List<Map<String, Object>> aggregationSources(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity aggregation) {
        var sources = new ArrayList<Map<String, Object>>();
        for (var source : aggregation.sources() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationSourceEntity>of() : aggregation.sources()) {
            var m = new HashMap<String, Object>();
            m.put("name", source.name());
            m.put("many", source.many());
            m.put("required", !source.optional());
            m.put("keyField", source.keyField());
            m.put("function", uncapitalize(toTypeName(aggregation.name())) + capitalize(toTypeName(source.name())));
            m.put("table", source.externalTableId() != null);
            m.put("modelMappingId", source.modelMappingId());
            m.put("idField", source.idField() != null && !source.idField().isBlank() ? source.idField() : source.externalTableId() != null ? "id" : null);
            if (source.externalTableId() != null) {
                for (var system : repository.findAllOfType(ExternalSystemEntity.class)) {
                    for (var table : system.tables() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity>of() : system.tables()) {
                        if (!source.externalTableId().equals(table.id()) || table.changeCapture() == null) continue;
                        m.put("topic", ChangeCaptureConnector.topic(system.name(), table));
                        m.put("what", "the table " + table.name() + " of " + system.name());
                    }
                }
            } else {
                var integration = repository.findById(source.eventId(), IntegrationEventEntity.class);
                var domain = repository.findById(source.eventId(), DomainEventEntity.class).filter(DomainEventEntity::publishAsIntegrationEvent);
                m.put("topic", integration.map(IntegrationEventEntity::topicName).orElseGet(() -> domain.map(DomainEventEntity::topicName).orElse(null)));
                m.put("what", "the event " + integration.map(IntegrationEventEntity::name).orElseGet(() -> domain.map(DomainEventEntity::name).orElse("?")));
            }
            if (m.get("topic") == null || String.valueOf(m.get("topic")).isBlank() || source.keyField() == null || source.keyField().isBlank()) {
                throw new IllegalStateException("Aggregation '" + aggregation.name() + "': its source '" + source.name()
                        + "' needs a keyField, and either a table with changeCapture or an event with a topic");
            }
            sources.add(m);
        }
        return sources;
    }

    /** Something that is missing is given up for lost when its time is over: how far has been read has to be known. */
    private boolean waits(BoundedContextEntity context) {
        return aggregationsOf(context).stream().anyMatch(GenerateCodeUseCase::waits)
                || (context.subscriptionIds() == null ? List.<String>of() : context.subscriptionIds()).stream()
                        .map(id -> repository.findById(id, SubscriptionEntity.class).orElse(null)).anyMatch(s -> s != null && waits(s));
    }

    private static boolean waits(SubscriptionEntity subscription) {
        return subscription.ordering() != null && subscription.ordering().waitSeconds() != null
                && subscription.ordering().mode() == io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionOrderingEntity.Mode.CONSECUTIVE;
    }

    /**
     * Whether an aggregation's source event comes from outside the system: an integration event whose
     * bounded context no service of this project deploys, or a domain event no module emits.
     */
    private boolean sourceFromOutside(ProjectEntity project, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity aggregation, String sourceName) {
        var source = aggregation.sources().stream().filter(x -> sourceName.equals(x.name())).findFirst().orElse(null);
        if (source == null || source.eventId() == null) return true;
        var integration = repository.findById(source.eventId(), IntegrationEventEntity.class).orElse(null);
        if (integration != null) {
            return integration.boundedContextId() == null || effectiveServices(project).stream()
                    .noneMatch(sv -> deployedUnits(sv).stream().anyMatch(bc -> bc.id().equals(integration.boundedContextId())));
        }
        var domain = repository.findById(source.eventId(), DomainEventEntity.class).orElse(null);
        return domain == null || eventFromOutside(project, domain);
    }

    private static boolean waits(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity aggregation) {
        return aggregation.quietSeconds() != null || aggregation.timeoutSeconds() != null;
    }

    private void generateEventAggregation(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                          String boundedContextDir, String boundedContextPackageDir, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity aggregation) {
        var model = buildBaseModel(project, service, boundedContext);
        var className = toTypeName(aggregation.name()) + "Aggregation";
        var sources = aggregationSources(aggregation);
        var events = new ArrayList<Map<String, Object>>();
        for (var id : java.util.stream.Stream.of(aggregation.integrationEventId(), aggregation.changedEventId())
                .filter(x -> x != null && !x.isBlank()).distinct().toList()) {
            var event = repository.findById(id, IntegrationEventEntity.class).orElseThrow(() ->
                    new IllegalStateException("Aggregation '" + aggregation.name() + "': '" + id + "' is not an integration event"));
            events.add(Map.of("id", id, "className", toTypeName(event.name()), "var", uncapitalize(toTypeName(event.name())),
                    "package", project.packageName() + "." + boundedContextSlug(boundedContext.name()) + ".application.out.integration",
                    "fields", aggregatedFields(aggregation, sources, event)));
        }
        if (events.isEmpty() || sources.isEmpty()) {
            throw new IllegalStateException("Aggregation '" + aggregation.name() + "' needs something to join and an integration event to publish");
        }
        model.put("className", className);
        model.put("waits", waits(aggregation));
        model.put("aggregation", fromJson(toJson(aggregation)));
        var mappers = new java.util.LinkedHashSet<Map<String, Object>>();
        sources.forEach(x -> arriving(project, boundedContext, (String) x.get("modelMappingId")).ifPresent(t -> {
            x.put("translate", t.get("translate"));
            mappers.add(mapperField(t));
        }));
        model.put("mappers", mappers);
        // a source a service of this system sends must carry its signature; a table's change feed and an
        // external system's event cannot, and are joined (and the combined event published) as such
        for (var x : sources) {
            x.put("external", Boolean.TRUE.equals(x.get("table")) || sourceFromOutside(project, aggregation, (String) x.get("name")));
        }
        model.put("busIdentity", signsMessages(project));
        if (signsMessages(project)) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/async");
            createFile(boundedContextDir, model, "message-identity.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/async/MessageIdentity.java");
        }
        model.put("sources", sources);
        model.put("events", events);
        model.put("completeWhen", aggregation.completeWhen() == null || aggregation.completeWhen().isBlank() ? "null" : javaStringLiteral(aggregation.completeWhen().strip()));
        events.stream().filter(e -> e.get("id").equals(aggregation.changedEventId())).findFirst().ifPresent(e -> model.put("laterEvent", e));
        model.put("laterComplete", aggregation.integrationEventId() != null && aggregation.integrationEventId().equals(aggregation.changedEventId()));
        model.put("literal", (freemarker.template.TemplateMethodModelEx) args -> javaStringLiteral(String.valueOf(args.get(0))));
        var avro = usesAvro(project);
        model.put("avro", avro);
        if (avro) generateEventPayloads(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);
        createFile(boundedContextDir, model, "event-aggregation.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/aggregation/" + className + ".java");
    }

    /** Each field of the event: what the aggregation says, else the column of its name, else (a list) the rows of its source. */
    private List<Map<String, Object>> aggregatedFields(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationEntity aggregation, List<Map<String, Object>> sources, IntegrationEventEntity event) {
        var many = sources.stream().filter(s -> Boolean.TRUE.equals(s.get("many"))).toList();
        return fieldsOf(event.payloadModelId()).stream().map(f -> {
            var said = (aggregation.values() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationValueEntity>of() : aggregation.values()).stream()
                    .filter(v -> f.name().equals(v.field()) && v.value() != null && !v.value().isBlank()).findFirst().orElse(null);
            String value;
            if (f.type() == FieldDataType.array) {
                var source = many.stream().filter(s -> f.name().equalsIgnoreCase(String.valueOf(s.get("name")))).findFirst()
                        .orElse(many.size() == 1 ? many.get(0) : null);
                var rows = said != null ? "Payloads.value(" + javaStringLiteral(said.value()) + ", joined)"
                        : source != null ? "joined.get(" + javaStringLiteral(String.valueOf(source.get("name"))) + ")" : "null";
                return Map.<String, Object>of("expr", "aggregations.rows(" + rows + ", List.of(" + fieldsOf(f.modelId()).stream()
                        .map(x -> javaStringLiteral(x.name() + ":" + aggregatedAs(x))).collect(java.util.stream.Collectors.joining(", ")) + "))");
            }
            value = said != null ? "Payloads.value(" + javaStringLiteral(said.value()) + ", joined)"
                    : "Aggregations.find(DEFINITION.name(), " + javaStringLiteral(f.name()) + ", joined)";
            return Map.<String, Object>of("expr", "Payloads." + aggregatedAs(f) + "(" + value + ")");
        }).toList();
    }

    /** The conversion of {@code Payloads} that gives a field its type. */
    private static String aggregatedAs(ModelFieldEntity f) {
        return !f.basicType() || f.type() == null ? "text" : switch (f.type()) {
            case integer -> "integer";
            case number, money -> "num";
            case bool -> "bool";
            case date -> "date";
            case time -> "time";
            case dateTime -> "dateTime";
            default -> "text";
        };
    }

    // ─── IntegrationEvents ────────────────────────────────────────────────────

    private void generateIntegrationEvent(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                          String boundedContextDir, String boundedContextPackageDir, IntegrationEventEntity integrationEvent) {
        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        var className = toTypeName(integrationEvent.name());
        model.put("className", className);
        model.put("integrationEvent", fromJson(toJson(integrationEvent)));
        if (integrationEvent.payloadModelId() != null && !integrationEvent.payloadModelId().isBlank()) {
            var payloadModel = repository.findById(integrationEvent.payloadModelId(), ModelEntity.class).orElse(null);
            model.put("payloadModel", payloadModel != null ? fromJson(toJson(payloadModel)) : null);
        }

        var schemaVersion = schemaVersionOf(integrationEvent.schemaVersion());
        model.put("schemaVersion", schemaVersion);

        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/out/integration");
        createFile(boundedContextDir, model, "integration-event.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/out/integration/" + className + ".java");
        if (schemaVersion > 1) {
            model.put("upcasterClass", className + "Upcaster");
            model.put("upcasterPackage", project.packageName() + "." + boundedContextSlug(boundedContext.name()) + ".application.out.integration");
            model.put("eventLabel", className);
            createFile(boundedContextDir, model, "event-upcaster.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/out/integration/" + className + "Upcaster.java");
            var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
            createCustomFile(customDir, model, "event-upcaster-default.ftl",
                    "src/main/java/" + project.packageName().replace(".", "/")
                            + "/custom/Default" + className + "Upcaster.java");
        }
        createFile(boundedContextDir, model, "integration-event-publisher.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/out/integration/" + className + "Publisher.java");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/integration");
        createFile(boundedContextDir, model, "integration-event-kafka-publisher.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/integration/" + className + "KafkaPublisher.java");
    }

    /**
     * A domain event flagged {@code publishAsIntegrationEvent} already carries its full wire
     * config (topic, serialization, DLQ), so it doubles as the integration event: this emits the
     * same artifacts as an explicit IntegrationEventEntity — payload record, publisher port and
     * Kafka implementation — from the domain event itself.
     */
    private void generateIntegrationEventFromDomainEvent(ProjectEntity project, ServiceEntity service,
                                                         BoundedContextEntity boundedContext, String boundedContextDir,
                                                         String boundedContextPackageDir, DomainEventEntity event) {
        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        var className = toTypeName(event.name());
        model.put("className", className);
        Map<String, Object> ieMap = new HashMap<>();
        ieMap.put("id", event.id());
        ieMap.put("topicName", event.topicName());
        model.put("integrationEvent", ieMap);
        var payloadModelId = event.integrationModelId() != null && !event.integrationModelId().isBlank()
                ? event.integrationModelId() : event.modelId();
        if (payloadModelId != null && !payloadModelId.isBlank()) {
            var payloadModel = repository.findById(payloadModelId, ModelEntity.class).orElse(null);
            model.put("payloadModel", payloadModel != null ? fromJson(toJson(payloadModel)) : null);
        }
        model.put("schemaVersion", schemaVersionOf(event.schemaVersion()));
        if (io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas.AVRO.equals(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas.formatOf(event, project)) && payloadModelId != null && !payloadModelId.isBlank()) {
            var schemaJson = avroSchemaJson(project, className, payloadModelId);
            model.put("avro", true);
            model.put("avroSchema", javaStringLiteral(schemaJson));
            createDir(boundedContextDir, "src/main/resources/avro");
            createFile(boundedContextDir, Map.of("definition", schemaJson), "workflow-definition-json.ftl",
                    "src/main/resources/avro/" + className + ".avsc");
            createDir(project.outputPath(), "docs/avro");
            createFile(project.outputPath(), Map.of("definition", schemaJson), "workflow-definition-json.ftl",
                    "docs/avro/" + className + ".avsc");
            generateEventPayloads(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);
        }

        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/out/integration");
        createFile(boundedContextDir, model, "integration-event.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/out/integration/" + className + ".java");
        createFile(boundedContextDir, model, "integration-event-publisher.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/out/integration/" + className + "Publisher.java");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/integration");
        createFile(boundedContextDir, model, "integration-event-kafka-publisher.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/integration/" + className + "KafkaPublisher.java");
    }

    // ─── QueryServices ────────────────────────────────────────────────────────

    private void generateQueryService(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                      String boundedContextDir, String boundedContextPackageDir, QueryServiceEntity queryService) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/query");
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/query/dto");

        // Resolve distinct referenced models → DTOs, mapping modelId -> TypeName
        var typeNameByModelId = new HashMap<String, String>();
        var dtosToGenerate = new LinkedHashSet<String>();
        var operations = queryService.operations() != null ? queryService.operations() : List.<QueryOperationEntity>of();

        for (var op : operations) {
            resolveQueryModelType(op.inputModelId(), typeNameByModelId, dtosToGenerate);
            resolveQueryModelType(op.outputModelId(), typeNameByModelId, dtosToGenerate);
        }

        // Generate each DTO once
        for (var modelId : dtosToGenerate) {
            var modelEntity = repository.findById(modelId, ModelEntity.class).orElse(null);
            if (modelEntity == null) continue;
            Map<String, Object> dtoModel = buildBaseModel(project, service, boundedContext);
            var dtoClassName = typeNameByModelId.get(modelId);
            dtoModel.put("className", dtoClassName);
            dtoModel.put("model", fromJson(toJson(rowModelOf(modelId).orElseThrow())));
            createFile(boundedContextDir, dtoModel, "query-dto.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/query/dto/" + dtoClassName + ".java");
        }

        // Build enriched operation list
        var enrichedOps = new ArrayList<Map<String, Object>>();
        for (var op : operations) {
            var opMap = new HashMap<String, Object>();
            opMap.put("opName", uncapitalize(op.name()));
            opMap.put("inType", queryTypeRef(op.inputModelId(), typeNameByModelId));
            opMap.put("outType", queryTypeRef(op.outputModelId(), typeNameByModelId));
            opMap.put("cardinality", op.cardinality() != null ? op.cardinality().name() : "Single");
            enrichedOps.add(opMap);
        }

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        var className = toTypeName(queryService.name());
        model.put("className", className);
        model.put("operations", enrichedOps);
        createFile(boundedContextDir, model, "query-service.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/query/" + className + ".java");
    }

    private void resolveQueryModelType(String modelId, Map<String, String> typeNameByModelId, Set<String> dtosToGenerate) {
        if (modelId == null || modelId.isBlank() || typeNameByModelId.containsKey(modelId)) return;
        var modelEntity = repository.findById(modelId, ModelEntity.class).orElse(null);
        if (modelEntity == null) return;
        typeNameByModelId.put(modelId, toTypeName(modelEntity.name()));
        dtosToGenerate.add(modelId);
    }

    private String queryTypeRef(String modelId, Map<String, String> typeNameByModelId) {
        if (modelId == null || modelId.isBlank()) return "Object";
        return typeNameByModelId.getOrDefault(modelId, "Object");
    }

    // ─── First-class CRUD API REST controllers ─────────────────────────────────

    /** Generate a REST controller for each CRUD API implemented in this bounded context. */
    private void generateApiControllers(ProjectEntity project, ServiceEntity service,
                                        BoundedContextEntity boundedContext, String boundedContextDir,
                                        String boundedContextPackageDir) {
        repository.findAllOfType(
                        io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity.class).stream()
                .filter(api -> api.id() != null && api.id().startsWith("api-crud-"))
                .filter(api -> api.implementedByBoundedContextIds().contains(boundedContext.id()))
                .filter(api -> inScope(api.id()))
                .forEach(api -> generateCrudApiController(project, service, boundedContext,
                        boundedContextDir, boundedContextPackageDir, api));
        repository.findAllOfType(
                        io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity.class).stream()
                .filter(api -> api.id() != null && !api.id().startsWith("api-crud-"))
                .filter(api -> api.publishedByExternalSystemId() == null || api.publishedByExternalSystemId().isBlank())
                .filter(api -> inScope(api.id()))
                .forEach(api -> generateDrawnApiController(project, service, boundedContext,
                        boundedContextDir, boundedContextPackageDir, api));
    }

    /**
     * An API of our own, operation by operation: each one runs the use case or answers with the query
     * it points at. Every context serves the operations whose target it owns.
     */
    private void generateDrawnApiController(ProjectEntity project, ServiceEntity service,
                                            BoundedContextEntity boundedContext, String boundedContextDir,
                                            String boundedContextPackageDir,
                                            io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity api) {
        var version = pathVersionOf(api);
        // PedidosV2, unless its name says it already
        var suffix = version.isEmpty() ? "" : "V" + version.substring(1).replaceAll("[^a-z0-9]", "_");
        var apiClass = toTypeName(api.name()).endsWith(suffix) ? toTypeName(api.name()) : toTypeName(api.name()) + suffix;
        var operations = servedOperations(project, boundedContext, api, true);
        if (operations.isEmpty()) return;
        var services = new java.util.LinkedHashMap<String, String>();
        operations.forEach(op -> services.put((String) op.get("service"), (String) op.get("field")));
        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        // a context may serve part of an API and another one the rest, in the same service
        model.put("api", Map.of("id", api.id(), "className", apiClass, "name", api.name(),
                "bean", boundedContextSlug(boundedContext.name()) + apiClass + "Controller", "sunset", sunsetOf(api)));
        model.put("operations", operations);
        model.put("services", services);
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/rest");
        createFile(boundedContextDir, model, "drawn-api-controller.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/rest/" + apiClass + "Controller.java");
    }

    /** What goes before the paths of an API: {@code v2}, or nothing when it says no version. */
    private static String pathVersionOf(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity api) {
        return api.version() == null || api.version().isBlank() ? ""
                : "v" + api.version().trim().toLowerCase().replaceFirst("^v", "").replaceAll("[^a-z0-9.-]", "");
    }

    /** The operations of an API a context serves: those whose use case or query is its own. */
    private List<Map<String, Object>> servedOperations(ProjectEntity project, BoundedContextEntity boundedContext,
                                                       io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity api, boolean tell) {
        var pkg = project.packageName() + "." + boundedContextSlug(boundedContext.name());
        var version = pathVersionOf(api);
        var operations = new ArrayList<Map<String, Object>>();
        var services = new java.util.LinkedHashMap<String, String>();
        var methods = new java.util.HashSet<String>();
        for (var op : api.operations() == null
                ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiOperationEntity>of() : api.operations()) {
            var map = new HashMap<String, Object>();
            var path = op.path() == null || op.path().isBlank() ? "/" + snakeCase(toTypeName(op.name())).replace('_', '-') : op.path();
            path = path.startsWith("/") ? path : "/" + path;
            map.put("path", version.isEmpty() || path.startsWith("/" + version + "/") ? path : "/" + version + path);
            if (op.targetQueryServiceId() != null && !op.targetQueryServiceId().isBlank()) {
                var qs = repository.findById(op.targetQueryServiceId(), QueryServiceEntity.class).orElse(null);
                if (qs == null || !boundedContext.id().equals(qs.boundedContextId())) continue;
                var query = qs.operations() == null ? null : qs.operations().stream()
                        .filter(q -> op.targetQueryOperationId() == null || op.targetQueryOperationId().equals(q.id())).findFirst().orElse(null);
                if (query == null || !describeQuery(pkg, boundedContext, query, map)) {
                    if (tell) log.warn("Operation '{}' of the API {}: nothing in {} has the shape its query answers with; no endpoint is generated",
                            op.name(), api.name(), boundedContext.name());
                    continue;
                }
                map.put("method", "GET");
                map.put("roles", rolesOfQuery(qs.id()));
            } else if (op.targetUseCaseId() != null && boundedContext.useCaseIds() != null
                    && boundedContext.useCaseIds().contains(op.targetUseCaseId())) {
                var uc = repository.findById(op.targetUseCaseId(), UseCaseEntity.class).orElse(null);
                if (uc == null) continue;
                var ucClass = toTypeName(uc.name());
                var ucPkg = pkg + ".application.usecases." + uc.name().toLowerCase().replaceAll("[^a-z0-9]", "") + ".";
                var trio = crudTrioOf(boundedContext, uc);
                map.put("kind", "useCase");
                map.put("trio", trio == null ? "" : trio.role());
                map.put("method", op.httpMethod() == null || op.httpMethod().isBlank() ? "POST" : op.httpMethod().toUpperCase());
                map.put("service", ucPkg + ucClass + "UseCase");
                map.put("command", ucPkg + ucClass + "Command");
                map.put("useCase", uc);
                if (uc.outputModelId() != null && !uc.outputModelId().isBlank()) map.put("result", ucPkg + ucClass + "Result");
            } else continue;
            var type = (String) map.get("service");
            map.put("field", services.computeIfAbsent(type, k -> uncapitalize(k.substring(k.lastIndexOf('.') + 1))));
            var name = uncapitalize(toTypeName(op.name()));
            for (int i = 2; !methods.add(name); i++) name = uncapitalize(toTypeName(op.name())) + i;
            map.put("name", name);
            map.put("operation", op);
            operations.add(map);
        }
        return operations;
    }

    /** What the APIs of the model answer in a context, as the contracts and the catalogue tell it. */
    private List<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Api> apisServed(
            ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext) {
        var out = new ArrayList<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Api>();
        for (var api : repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity.class)) {
            var crud = api.id() != null && api.id().startsWith("api-crud-");
            if (!inScope(api.id()) || !blank(api.publishedByExternalSystemId())
                    || crud && !api.implementedByBoundedContextIds().contains(boundedContext.id())) continue;
            for (var map : servedOperations(project, boundedContext, api, false)) {
                var op = (io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiOperationEntity) map.get("operation");
                var useCase = (UseCaseEntity) map.get("useCase");
                var trio = String.valueOf(map.get("trio"));
                // the listing of a CRUD API is always a page
                var kind = useCase == null ? crud ? "Page" : String.valueOf(map.get("cardinality")) : trio.isEmpty() ? "useCase" : trio;
                var row = useCase == null ? String.valueOf(map.get("Single".equals(kind) && map.get("dto") != null ? "dto" : "row")) : null;
                @SuppressWarnings("unchecked") var roles = useCase != null ? useCase.allowedRoles() : (List<String>) map.get("roles");
                out.add(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Api(
                        service.name(), op.name(), op.description(), String.valueOf(map.get("method")), String.valueOf(map.get("path")),
                        pathVersionOf(api), useCase == null ? null : useCase.inputModelId(),
                        useCase == null ? op.responseModelId() : useCase.outputModelId(), roles,
                        new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Served(
                                api.name(), kind, useCase != null ? toTypeName(useCase.name()) : row.substring(row.lastIndexOf('.') + 1),
                                row == null ? null : rowSchemaOf(map, "Single".equals(kind)), sunsetOf(api))));
            }
        }
        return out;
    }

    /** The JSON a row of a query is: the read model's, or the one the queries of an aggregate give (row.ftl, dto.ftl). */
    @SuppressWarnings("unchecked")
    private Map<String, Object> rowSchemaOf(Map<String, Object> query, boolean single) {
        if (query.get("rowModelId") instanceof String modelId) {
            return io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.rowSchema(
                    // a read model calls what is of an enumeration by its id
                    repository.findById(modelId, ModelEntity.class).map(m -> new ModelEntity(m.id(), m.name(), fieldsOf(modelId).stream()
                            .map(f -> f.basicType() || blank(f.enumId()) ? f : new ModelFieldEntity(f.id(), f.name() + "Id", true, FieldDataType.string, null, false, null,
                                    null, null, null, null, null, null, null, null, null, null, null, null, null, null)).toList(), null, null)).orElse(null),
                    id -> repository.findById(id, ModelEntity.class).orElse(null), this::holds);
        }
        var aggregate = (AggregateEntity) query.get("aggregate");
        var map = aggregate == null ? Map.<String, Object>of() : aggregateToMap(aggregate);
        var fields = new ArrayList<ModelFieldEntity>();
        for (var o : asList(map.get("fields"))) {
            var f = (Map<String, Object>) o;
            if ("id".equals(f.get("name")) || !single && !Boolean.TRUE.equals(f.get("searchable")) && !Boolean.TRUE.equals(f.get("visible"))) continue;
            var primitive = String.valueOf(f.get("primitiveType"));
            // a row is all text; the whole one has its types
            var type = "json".equals(primitive) ? FieldDataType.array : !single || !"Wrapper".equals(f.get("type")) ? FieldDataType.string : switch (primitive) {
                case "integer" -> FieldDataType.integer;
                case "decimal" -> FieldDataType.number;
                case "bool" -> FieldDataType.bool;
                case "date" -> FieldDataType.date;
                case "time" -> FieldDataType.time;
                case "datetime" -> FieldDataType.dateTime;
                default -> FieldDataType.string;
            };
            var name = f.get("name") + ("Entity".equals(f.get("type")) ? "Id" : "");
            fields.add(new ModelFieldEntity(null, name, true, type, null, false, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null));
        }
        var schema = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog
                .rowSchema(new ModelEntity(null, null, fields, null, null), id -> null, f -> false);
        if (single && Boolean.TRUE.equals(map.get("versioned"))) {
            ((Map<String, Object>) schema.get("properties")).put("version", new java.util.LinkedHashMap<>(Map.of("type", "integer", "nullable", true)));
        }
        return schema;
    }

    /** When the API is withdrawn, as the Sunset header says it (RFC 8594); empty when nobody said. */
    private String sunsetOf(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity api) {
        return sunsetOf("API " + api.name(), api.sunsetDate());
    }

    private static String sunsetOf(String what, String date) {
        if (date == null || date.isBlank()) return "";
        try {
            return io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.httpDate(date.trim());
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException(what + ": sunsetDate '" + date + "' is not a date (2027-06-30)");
        }
    }

    /** What answers a query: the read model of this context with the shape of its rows, or its aggregate. */
    private boolean describeQuery(String pkg, BoundedContextEntity boundedContext, QueryOperationEntity query, Map<String, Object> map) {
        map.put("kind", "query");
        map.put("cardinality", query.cardinality() == null ? "Page" : query.cardinality().name());
        var readModel = readModelOf(query)
                .filter(rm -> boundedContext.readModelIds() != null && boundedContext.readModelIds().contains(rm.id())).orElse(null);
        if (query.groupBy() != null && !query.groupBy().isBlank()) return false;
        if (readModel != null) {
            var className = toTypeName(readModel.name()).replaceAll("ReadModel$", "") + "ReadModel";
            var fields = readModel.modelId() == null ? List.<ModelFieldEntity>of()
                    : repository.findById(readModel.modelId(), ModelEntity.class).map(ModelEntity::fields).orElse(List.of());
            map.put("source", "readModel");
            map.put("rowModelId", readModel.modelId());
            if (searches(query)) map.put("search", searchMethodOf(query));
            map.put("service", pkg + ".application.query." + className + "QueryService");
            map.put("row", pkg + ".application.query.readmodel." + className);
            map.put("filters", query.filter() == null || query.filter().isBlank() ? List.of() : filtersOf(query.filter(), fields));
            return true;
        }
        var aggregate = boundedContext.aggregateIds() == null || query.outputModelId() == null ? null : boundedContext.aggregateIds().stream()
                .map(id -> repository.findById(id, AggregateEntity.class).orElse(null))
                .filter(a -> a != null && query.outputModelId().equals(a.modelId())).findFirst().orElse(null);
        if (aggregate == null || query.filter() != null && !query.filter().isBlank()) return false;
        var name = toTypeName(aggregate.name());
        map.put("source", "aggregate");
        map.put("aggregate", aggregate);
        map.put("service", pkg + ".application.query." + name + "QueryService");
        map.put("row", pkg + ".application.query.dto." + name + "Row");
        map.put("dto", pkg + ".application.query.dto." + name + "Dto");
        return true;
    }

    /**
     * Who may ask for a query through an API: the roles drawn to it (nobody: it is open), and the
     * system when an agent uses it too. It is checked at the door: a use case that reads the query on
     * its way asks for its own roles.
     */
    private List<String> rolesOfQuery(String queryServiceId) {
        if (localPermissions()) return permissionOfQuery(queryServiceId);
        var roles = new ArrayList<>(whoSignsIn().stream()
                .filter(r -> r.allowedQueryServiceIds().contains(queryServiceId) && r.name() != null && !r.name().isBlank())
                .map(RoleEntity::name).distinct().toList());
        if (!roles.isEmpty() && !roles.contains("SYSTEM")
                && repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity.class).stream()
                .anyMatch(a -> a.allowedQueryServiceIds().contains(queryServiceId))) roles.add("SYSTEM");
        return roles;
    }

    /**
     * Who may see an aggregate's rows on its screens: the roles of the queries that answer with them —
     * those whose operations return the aggregate's model, and its own CRUD query (qs-crud-&lt;id&gt;, or
     * the one its CRUD API lists with), whatever its operations declare.
     */
    private List<String> rolesOfRows(AggregateEntity aggregate) {
        if (localPermissions()) return permissionToRead(aggregate);
        var crudQueries = new HashSet<String>();
        crudQueries.add("qs-crud-" + aggregate.id());
        repository.findById("api-crud-" + aggregate.id(), io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity.class)
                .filter(api -> api.operations() != null)
                .ifPresent(api -> api.operations().stream()
                        .filter(op -> "GET".equalsIgnoreCase(op.httpMethod()) && op.targetQueryServiceId() != null)
                        .forEach(op -> crudQueries.add(op.targetQueryServiceId())));
        var contexts = repository.findAllOfType(BoundedContextEntity.class).stream()
                .filter(bc -> bc.aggregateIds() != null && bc.aggregateIds().contains(aggregate.id())).map(BoundedContextEntity::id).toList();
        // a grant of the aggregate's CRUD query counts whether or not the model spells that query out
        var queries = new java.util.LinkedHashSet<>(crudQueries);
        repository.findAllOfType(QueryServiceEntity.class).stream()
                .filter(qs -> aggregate.modelId() != null && contexts.contains(qs.boundedContextId()) && qs.operations() != null
                        && qs.operations().stream().anyMatch(op -> aggregate.modelId().equals(op.outputModelId()) && readModelOf(op).isEmpty()))
                .forEach(qs -> queries.add(qs.id()));
        return queries.stream().flatMap(id -> rolesOfQuery(id).stream()).distinct().toList();
    }

    /**
     * Who may open a drawn page: whoever may do something on it — read its rows (its aggregate, its
     * listings) or run its buttons' use cases. A page with anything open to every signed-in user is
     * open; one with nothing restricted names no role. Each read and each use case still asks for its
     * own roles: this only keeps the page from opening for whoever could do nothing on it.
     */
    private List<String> pageRoles(PageEntity page, String detailQueryServiceId) {
        var sources = new ArrayList<List<String>>();
        // a ficha: the record it opens on comes from the listing's query
        if (detailQueryServiceId != null) sources.add(rolesOfQuery(detailQueryServiceId));
        if (page.aggregateId() != null && !page.aggregateId().isBlank()) {
            repository.findById(page.aggregateId(), AggregateEntity.class).ifPresent(a -> sources.add(rolesOfRows(a)));
        }
        if (page.listingQueryServiceId() != null && !page.listingQueryServiceId().isBlank()) sources.add(rolesOfQuery(page.listingQueryServiceId()));
        flattenContent(page.content()).forEach(node -> {
            if (node.queryServiceId() != null && !node.queryServiceId().isBlank()) sources.add(rolesOfQuery(node.queryServiceId()));
            if (node.useCaseId() != null && !node.useCaseId().isBlank()) {
                repository.findById(node.useCaseId(), UseCaseEntity.class).ifPresent(uc -> sources.add(effectiveAllowedRoles(uc)));
            }
        });
        for (var buttons : java.util.Arrays.asList(page.toolbar(), page.bottomBar(), page.completionActions())) {
            if (buttons == null) continue;
            for (var b : buttons) {
                if (b.useCaseId() != null && !b.useCaseId().isBlank()) {
                    repository.findById(b.useCaseId(), UseCaseEntity.class).ifPresent(uc -> sources.add(effectiveAllowedRoles(uc)));
                }
            }
        }
        if (sources.isEmpty() || sources.stream().anyMatch(List::isEmpty)) return List.of();
        return sources.stream().flatMap(List::stream).distinct().toList();
    }

    private void generateCrudApiController(ProjectEntity project, ServiceEntity service,
                                           BoundedContextEntity boundedContext, String boundedContextDir,
                                           String boundedContextPackageDir,
                                           io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity api) {
        var aggregateId = api.id().substring("api-crud-".length());
        var aggregate = repository.findById(aggregateId, AggregateEntity.class).orElse(null);
        if (aggregate == null) return;

        var pkg = project.packageName();
        var bcSlug = boundedContextSlug(boundedContext.name());
        var imports = new LinkedHashSet<String>();
        var writeOps = new ArrayList<Map<String, Object>>();
        Map<String, Object> read = null;

        for (var op : api.operations()) {
            if ("GET".equalsIgnoreCase(op.httpMethod()) && op.targetQueryServiceId() != null) {
                var qsClass = toTypeName(aggregate.name()) + "QueryService";
                var rowType = toTypeName(aggregate.name()) + "Row";
                read = new HashMap<>();
                read.put("path", op.path() != null ? op.path() : "");
                read.put("method", "list");
                read.put("qsClass", qsClass);
                read.put("qsField", uncapitalize(qsClass));
                read.put("rowType", rowType);
                read.put("roles", rolesOfQuery(op.targetQueryServiceId()));
                imports.add(pkg + "." + bcSlug + ".application.query." + qsClass);
                imports.add(pkg + "." + bcSlug + ".application.query.dto." + rowType);
            } else if (op.targetUseCaseId() != null) {
                var uc = repository.findById(op.targetUseCaseId(), UseCaseEntity.class).orElse(null);
                if (uc == null) continue;
                var ucClass = toTypeName(uc.name());
                var ucSlug = uc.name().toLowerCase().replaceAll("[^a-z0-9]", "");
                var hasOutput = uc.outputModelId() != null && !uc.outputModelId().isBlank();
                var wm = new HashMap<String, Object>();
                var trio = crudTrioOf(boundedContext, uc);
                if (trio != null) {
                    // the trio's commands carry the id the path names (see crud-trio-command.ftl)
                    wm.put("trio", trio.role());
                }
                wm.put("mappingAnn", capitalize(op.httpMethod().toLowerCase()) + "Mapping");
                wm.put("path", op.path() != null ? op.path() : "");
                wm.put("ucClass", ucClass);
                wm.put("ucField", uncapitalize(ucClass));
                wm.put("method", uncapitalize(ucClass));
                wm.put("hasOutput", hasOutput);
                writeOps.add(wm);
                var ucPkg = pkg + "." + bcSlug + ".application.usecases." + ucSlug + ".";
                imports.add(ucPkg + ucClass + "UseCase");
                imports.add(ucPkg + ucClass + "Command");
                if (hasOutput) imports.add(ucPkg + ucClass + "Result");
            }
        }
        if (writeOps.isEmpty() && read == null) return;

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("api", Map.of("className", toTypeName(api.name()), "name", api.name()));
        model.put("writeOps", writeOps);
        if (read != null) model.put("read", read);
        model.put("imports", new ArrayList<>(imports));
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/rest");
        createFile(boundedContextDir, model, "api-controller.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/rest/"
                        + toTypeName(api.name()) + "Controller.java");
    }

    // ─── Sagas ────────────────────────────────────────────────────────────────

    private void generateSaga(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                              String boundedContextDir, String boundedContextPackageDir, SagaEntity saga) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/sagas");

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("saga", enrichSagaMap(saga));

        createFile(boundedContextDir, model, "saga.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/sagas/"
                        + capitalize(saga.name()) + "Saga.java");

        // custom-steps hook: a port in the generated boundedContext, default implementation in the custom boundedContext
        if (saga.steps() != null && !saga.steps().isEmpty()) {
            createFile(boundedContextDir, model, "saga-steps.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/sagas/"
                            + capitalize(saga.name()) + "Steps.java");
            var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
            createCustomFile(customDir, model, "saga-steps-default.ftl",
                    "src/main/java/" + project.packageName().replace(".", "/")
                            + "/custom/Default" + capitalize(saga.name()) + "Steps.java");
        }
    }

    /**
     * The EventConductor definition of a workflow.
     *
     * <p>Only the JSON: EventConductor OWNS the orchestration, so there is no class to generate —
     * a workflow is not code, it is a definition the engine loads from
     * {@code classpath:/workflows/*.json}. That is also why the file has to live inside a module:
     * a module is what becomes a jar on a running service's classpath.
     */
    private void generateWorkflow(ProjectEntity project, String boundedContextDir,
                                  WorkflowEntity workflow) {
        var gateways = repository.findAllOfType(WorkflowGatewayEntity.class).stream()
                .filter(g -> workflow.id().equals(workflowGraph.workflowOf(g.id()).orElse(null)))
                .toList();
        var definition = io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                .EventConductorWorkflowDefinition.of(
                        workflow, gateways, this::formIdOfPage,
                        io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                                .EventConductorWorkflowDefinition
                                .topicPrefix(project.name(), workflow.name()));

        Map<String, Object> model = new HashMap<>();
        model.put("definition", toPrettyJson(definition));
        createFile(boundedContextDir, model, "workflow-definition-json.ftl",
                "src/main/resources/workflows/" + capitalize(workflow.name()) + ".workflow.json");
    }

    /**
     * A workflow whose home cannot be worked out generates NOTHING — and the whole reason this
     * code exists is that generating nothing used to be silent. So it says so.
     */
    private void warnAboutHomelessWorkflows() {
        repository.findAllOfType(WorkflowEntity.class).stream()
                .filter(workflow -> inScope(workflow.id()))
                .filter(workflow -> homeContextOf(workflow) == null)
                .forEach(workflow -> log.warn("workflow '{}' generates no definition: it is unknown"
                        + " which context it starts from. Give it a trigger, or a step with a use case.",
                        workflow.name()));
    }

    /**
     * Where a workflow lives: the context that owns whatever STARTS it.
     *
     * <p>A workflow spans contexts by design, so no context owns it — but the file has to be on
     * somebody's classpath, and the one that will certainly be running when the trigger fires is
     * the one the trigger comes from. When nothing says how it starts, the first step's use case
     * decides instead; a workflow with neither has nothing to run and is skipped.
     */
    private String homeContextOf(WorkflowEntity workflow) {
        var trigger = workflow.triggerAggregateId() != null ? workflow.triggerAggregateId()
                : workflow.triggerDomainServiceId() != null ? workflow.triggerDomainServiceId()
                : workflow.triggerUseCaseId();
        if (trigger == null && workflow.steps() != null) {
            trigger = workflow.steps().stream()
                    .map(WorkflowStepEntity::targetUseCaseId)
                    .filter(java.util.Objects::nonNull)
                    .findFirst().orElse(null);
        }
        if (trigger == null && workflow.triggerEvent() != null && !workflow.triggerEvent().isBlank()) {
            // nothing to run but agents: the context that publishes the trigger event hosts it
            var eventId = eventNamed(workflow.triggerEvent()).map(DomainEventEntity::id).orElse(null);
            if (eventId != null) {
                return repository.findAllOfType(BoundedContextEntity.class).stream()
                        .filter(bc -> bc.domainEventIds() != null && bc.domainEventIds().contains(eventId))
                        .map(BoundedContextEntity::id)
                        .findFirst().orElse(null);
            }
            var integration = integrationEventNamed(workflow.triggerEvent()).map(IntegrationEventEntity::boundedContextId).orElse(null);
            if (integration != null) return integration;
        }
        if (trigger == null) return null;
        var owner = trigger;
        return repository.findAllOfType(BoundedContextEntity.class).stream()
                .filter(bc -> owns(bc, owner))
                .map(BoundedContextEntity::id)
                .findFirst().orElse(null);
    }

    private static boolean owns(BoundedContextEntity boundedContext, String elementId) {
        return java.util.stream.Stream.of(boundedContext.aggregateIds(),
                        boundedContext.useCaseIds(), boundedContext.domainServiceIds())
                .filter(java.util.Objects::nonNull)
                .anyMatch(ids -> ids.contains(elementId));
    }

    /** The EventConductor form a page's model becomes (a human task's form). */
    private Map<String, Object> formDefinitionOf(PageEntity page) {
        var fields = page.modelId() == null ? List.<ModelFieldEntity>of() : fieldsOf(page.modelId());
        return io.mateu.modux.modeldrivengenerator.application.usecases.workflow.EventConductorFormDefinition.of(
                page.name(), fields,
                enumId -> repository.findById(enumId, EnumEntity.class)
                        .map(e -> e.values() == null ? List.<String>of() : e.values().stream().map(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EnumValueEntity::name).toList())
                        .orElse(List.of()));
    }

    /** The id of the form generated from a page, or null when that page generates none. */
    private String formIdOfPage(String pageId) {
        return repository.findById(pageId, PageEntity.class)
                .map(page -> io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                        .EventConductorWorkflowDefinition.formId(page.name()))
                .orElse(null);
    }

    /**
     * JSON that comes out the same on every generation: a map's keys in a fixed order (a Map.of has
     * none, it changes from one JVM run to the next), so files and the hashes taken of them are stable.
     */
    private String toPrettyJson(Object value) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .configure(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
                    .writerWithDefaultPrettyPrinter().writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("could not serialize the workflow definition", e);
        }
    }

    private Map<String, Object> enrichSagaMap(SagaEntity saga) {
        var map = new HashMap<String, Object>();
        map.putAll(fromJson(toJson(saga)));

        var enrichedSteps = new java.util.ArrayList<>();
        var compensators = new java.util.HashSet<String>();
        if (saga.steps() != null) {
            var byId = new HashMap<String, SagaStepEntity>();
            for (var step : saga.steps()) {
                if (byId.put(step.id(), step) != null) {
                    throw new IllegalArgumentException("Duplicate step " + step.id() + " in saga " + saga.id());
                }
            }
            for (var step : saga.steps()) {
                var target = step.compensatingStepId();
                if (target == null || target.isBlank()) continue;
                var undo = byId.get(target);
                if (undo == null || (undo.compensatingStepId() != null && !undo.compensatingStepId().isBlank())) {
                    throw new IllegalArgumentException("Invalid compensation " + target + " for step " + step.id()
                            + " in saga " + saga.id() + ". Expected a dedicated compensation step.");
                }
                // shared by two steps it would run once per step: a payment refunded twice
                if (!compensators.add(target)) {
                    throw new IllegalArgumentException("Compensation " + target + " of step " + step.id() + " in saga " + saga.id()
                            + " already undoes another step. Give each step its own.");
                }
            }
            for (var step : saga.steps()) {
                var stepMap = enrichStep(step.id(), step.name(),
                        step.type() != null ? step.type().name() : "Custom",
                        step.aggregateId(), step.operationId(),
                        step.gatewayId(), step.gatewayOperationId(),
                        step.domainEventId(), step.useCaseId(), step.modelMappingId());
                stepMap.put("compensator", compensators.contains(step.id()));
                if (step.compensatingStepId() != null && !step.compensatingStepId().isBlank()) {
                    stepMap.put("undoName", byId.get(step.compensatingStepId()).name());
                }
                if (step.maxSuccessfulExecutions() != null) {
                    stepMap.put("maxSuccessfulExecutions", step.maxSuccessfulExecutions());
                }
                enrichedSteps.add(stepMap);
            }
        }
        map.put("steps", enrichedSteps);
        map.put("hasCompensation", !compensators.isEmpty());
        return map;
    }

    // ─── Child collections (X-10) ─────────────────────────────────────────────

    /**
     * Per child collection of the aggregate: the child table's JPA entity, its Spring Data
     * repository (queries by parent and by any column), and a query port with its DTO, so a use
     * case or a hook can ask for the rows of a date range across every aggregate.
     */
    private void generateChildCollections(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                          String boundedContextDir, String boundedContextPackageDir, AggregateEntity aggregate) {
        for (var child : childCollectionsOf(aggregate)) {
            var model = aggregateModel(project, service, boundedContext, aggregate);
            model.put("child", child);
            var name = String.valueOf(child.get("name"));
            createFile(boundedContextDir, model, "child-dbentity.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + name + "Entity.java");
            createFile(boundedContextDir, model, "child-entityrepository.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + name + "EntityRepository.java");
            createFile(boundedContextDir, model, "child-dto.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/query/dto/" + name + "Dto.java");
            createFile(boundedContextDir, model, "child-queryservice.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/query/" + name + "QueryService.java");
            createFile(boundedContextDir, model, "child-dbqueryservice.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + name + "DBQueryService.java");
        }
    }

    // ─── Entity (embedded/child) ──────────────────────────────────────────────

    private void generateEntity(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                String boundedContextDir, String boundedContextPackageDir, EntityEntity entity) {
        var parentAggregate = entity.parentAggregateId() != null
                ? repository.findById(entity.parentAggregateId(), AggregateEntity.class).orElse(null)
                : childOwnerOf(entity).orElse(null);

        var aggregatePackageName = parentAggregate != null
                ? parentAggregate.name().toLowerCase()
                : "shared";

        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName);

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("entity", fromJson(toJson(entity)));
        model.put("aggregate", parentAggregate != null ? aggregateToMap(parentAggregate) : Map.of("name", aggregatePackageName));
        // a child collection is persisted by the aggregate's child table: the domain gets a plain record
        model.put("childCollection", isChildCollection(entity));

        if (entity.modelId() != null && !entity.modelId().isBlank()) {
            var entityModel = repository.findById(entity.modelId(), ModelEntity.class).orElse(null);
            model.put("entityModel", entityModel != null ? fromJson(toJson(entityModel)) : null);
        }

        createFile(boundedContextDir, model, "entity-embedded.ftl",
                "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregatePackageName
                        + "/" + capitalize(entity.name()) + ".java");
    }

    // ─── Value Objects ────────────────────────────────────────────────────────

    private void generateValueObject(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                     String boundedContextDir, String boundedContextPackageDir, ValueObjectEntity vo) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/domain/vo");

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("vo", fromJson(toJson(vo)));

        var voType = vo.type() != null ? vo.type().toUpperCase() : "SIMPLE";

        switch (voType) {
            case "ENUM" -> createFile(boundedContextDir, model, "vo-enum.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/domain/vo/"
                            + capitalize(vo.name()) + ".java");
            case "COMPOSITE" -> {
                model.put("voFields", parseVoFields(vo.fieldsJson()));
                createFile(boundedContextDir, model, "vo-composite.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/domain/vo/"
                                + capitalize(vo.name()) + ".java");
            }
            default -> createFile(boundedContextDir, model, "vo-simple.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/domain/vo/"
                            + capitalize(vo.name()) + ".java");
        }
    }

    private void generateAggregateEnum(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                       String boundedContextDir, String boundedContextPackageDir, AggregateEntity aggregate,
                                       String fieldName, String enumId) {
        var enumEntity = repository.findById(enumId, EnumEntity.class).orElse(null);
        var values = (enumEntity != null && enumEntity.values() != null)
                ? enumEntity.values().stream().map(v -> toEnumConstant(v.id())).toList()
                : List.<String>of();

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("aggregate", aggregateToMap(aggregate));
        model.put("enumName", capitalize(fieldName));
        model.put("values", values);

        createFile(boundedContextDir, model, "aggregate-enum.ftl",
                "src/main/java/" + boundedContextPackageDir + "/domain/aggregates/" + aggregate.name().toLowerCase()
                        + "/vo/" + capitalize(fieldName) + ".java");
    }

    private List<String> enumConstantsOf(String enumId) {
        return repository.findById(enumId, EnumEntity.class).map(EnumEntity::values).orElse(List.of())
                .stream().map(v -> toEnumConstant(v.id())).toList();
    }

    /** Turns an enum value id (e.g. "B2C", "pago-front") into a valid Java enum constant. */
    private String toEnumConstant(String id) {
        var constant = id.toUpperCase().replaceAll("[^A-Z0-9_]", "_");
        return constant.matches("^[0-9].*") ? "_" + constant : constant;
    }

    private List<Map<String, String>> parseVoFields(String fieldsJson) {
        if (fieldsJson == null || fieldsJson.isBlank()) return List.of();
        // Try comma-separated "name:type" format
        var result = new ArrayList<Map<String, String>>();
        for (var part : fieldsJson.split(",")) {
            part = part.trim();
            var colonIdx = part.indexOf(':');
            if (colonIdx > 0) {
                var fieldName = part.substring(0, colonIdx).trim();
                var fieldType = part.substring(colonIdx + 1).trim().toLowerCase();
                result.add(Map.of("name", fieldName, "type", fieldType));
            } else if (!part.isBlank()) {
                result.add(Map.of("name", part, "type", "string"));
            }
        }
        return result;
    }

    // ─── Model Mappings (scanned from use-case and saga steps) ───────────────

    private void generateModelMappingsForBoundedContext(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                                String boundedContextDir, String boundedContextPackageDir) {
        Set<String> mappingIds = new LinkedHashSet<>();

        // Collect from use case steps
        if (boundedContext.useCaseIds() != null) {
            boundedContext.useCaseIds().stream()
                    .map(id -> repository.findById(id, UseCaseEntity.class).orElse(null))
                    .filter(uc -> uc != null && inScope(uc.id()) && uc.steps() != null)
                    .flatMap(uc -> uc.steps().stream())
                    .filter(step -> step.modelMappingId() != null && !step.modelMappingId().isBlank())
                    .map(UseCaseStepEntity::modelMappingId)
                    .forEach(mappingIds::add);
        }

        // Collect from saga steps
        if (boundedContext.sagaIds() != null) {
            boundedContext.sagaIds().stream()
                    .map(id -> repository.findById(id, SagaEntity.class).orElse(null))
                    .filter(saga -> saga != null && inScope(saga.id()) && saga.steps() != null)
                    .flatMap(saga -> saga.steps().stream())
                    .filter(step -> step.modelMappingId() != null && !step.modelMappingId().isBlank())
                    .map(SagaStepEntity::modelMappingId)
                    .forEach(mappingIds::add);
        }

        // and what arrives: messages, rows of somebody else, what is joined
        mappingIds.addAll(arrivingMappings(project, boundedContext));

        if (mappingIds.isEmpty() && aggregationsOf(boundedContext).isEmpty()
                && (boundedContext.subscriptionIds() == null || boundedContext.subscriptionIds().isEmpty())
                && (boundedContext.projectionIds() == null || boundedContext.projectionIds().isEmpty())) return;

        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/mappers");
        createFile(boundedContextDir, buildBaseModel(project, service, boundedContext), "payloads.ftl",
                "src/main/java/" + boundedContextPackageDir + "/application/mappers/Payloads.java");

        for (var mappingId : mappingIds) {
            var mapping = repository.findById(mappingId, ModelMappingEntity.class).orElse(null);
            if (mapping == null) continue;

            Map<String, Object> model = buildBaseModel(project, service, boundedContext);
            model.put("mapping", fromJson(toJson(mapping)));

            ModelEntity sourceModel = null;
            ModelEntity targetModel = null;
            if (mapping.sourceModelId() != null && !mapping.sourceModelId().isBlank()) {
                sourceModel = repository.findById(mapping.sourceModelId(), ModelEntity.class).orElse(null);
                model.put("sourceModel", sourceModel != null ? fromJson(toJson(sourceModel)) : null);
            }
            if (mapping.targetModelId() != null && !mapping.targetModelId().isBlank()) {
                targetModel = repository.findById(mapping.targetModelId(), ModelEntity.class).orElse(null);
                model.put("targetModel", targetModel != null ? fromJson(toJson(targetModel)) : null);
            }

            // A model one of this context's gateways speaks is mapped with the gateway's own records:
            // what the mapper produces goes into the call as is, what the call answers maps as is.
            var gatewayTypes = gatewayDtoTypes(project, boundedContext);
            var mapperDtoPackage = project.packageName() + "." + boundedContextSlug(boundedContext.name()) + ".application.mappers.dto";
            if (sourceModel != null) model.put("sourceTypeFqn", gatewayTypes.getOrDefault(sourceModel.id(), mapperDtoPackage + "." + typeName(sourceModel.name())));
            if (targetModel != null) model.put("targetTypeFqn", gatewayTypes.getOrDefault(targetModel.id(), mapperDtoPackage + "." + typeName(targetModel.name())));
            if (sourceModel != null) model.put("sourceTypeName", gatewayTypes.containsKey(sourceModel.id())
                    ? toTypeName(sourceModel.name()) : typeName(sourceModel.name()));
            if (targetModel != null) model.put("targetTypeName", gatewayTypes.containsKey(targetModel.id())
                    ? toTypeName(targetModel.name()) : typeName(targetModel.name()));
            // Self-contained mapping DTOs (colocated) so the mapper compiles regardless of how the
            // model is represented elsewhere; the type name is derived from the model name.
            var allModels = modelsById();
            var entered = enteredFields(allModels);
            var types = mapperTypes(List.of(java.util.Optional.ofNullable(sourceModel), java.util.Optional.ofNullable(targetModel)),
                    allModels, entered, gatewayTypes, mapperDtoPackage);
            for (var id : types.keySet()) {
                if (gatewayTypes.containsKey(id)) continue;
                createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/mappers/dto");
                Map<String, Object> dto = buildBaseModel(project, service, boundedContext);
                dto.put("model", fromJson(toJson(allModels.get(id))));
                dto.put("className", typeName(allModels.get(id).name()));
                dto.put("components", mapperComponents(allModels.get(id), entered, types));
                createFile(boundedContextDir, dto, "mapper-dto.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/application/mappers/dto/"
                                + typeName(allModels.get(id).name()) + ".java");
            }

            if (sourceModel != null && targetModel != null) {
                var rejection = project.packageName() + ".application.BusinessRuleException.invalid";
                model.put("assignments", mapperAssignments(mapping, sourceModel, targetModel, allModels, types, entered)
                        .stream().map(a -> MappingTransforms.rejectingWith(a, rejection)).toList());
            }
            createFile(boundedContextDir, model, "model-mapper.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/mappers/"
                            + capitalize(mapping.name()) + "Mapper.java");

            // custom part: a two-zone hook (port in the generated boundedContext, default impl in the custom boundedContext)
            var hasResolvedModels = model.get("sourceModel") != null && model.get("targetModel") != null;
            if (mapping.hasCustomPart() && hasResolvedModels) {
                createFile(boundedContextDir, model, "model-mapper-custom.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/application/mappers/"
                                + capitalize(mapping.name()) + "CustomMapping.java");
                var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
                createCustomFile(customDir, model, "model-mapper-custom-default.ftl",
                        "src/main/java/" + project.packageName().replace(".", "/")
                                + "/custom/Default" + capitalize(mapping.name()) + "CustomMapping.java");
            }
        }
    }

    /** The mappings that translate what this context is told: its subscriptions, projections and aggregations. */
    private Set<String> arrivingMappings(ProjectEntity project, BoundedContextEntity context) {
        var ids = new LinkedHashSet<String>();
        for (var id : context.subscriptionIds() == null ? List.<String>of() : context.subscriptionIds()) {
            repository.findById(id, SubscriptionEntity.class).filter(x -> inScope(x.id()) && x.actions() != null)
                    .ifPresent(x -> x.actions().forEach(a -> ids.add(a.modelMappingId())));
        }
        for (var id : context.projectionIds() == null ? List.<String>of() : context.projectionIds()) {
            repository.findById(id, ProjectionEntity.class).filter(x -> inScope(x.id())).ifPresent(x -> {
                ids.add(x.modelMappingId());
                if (x.handlers() != null) x.handlers().forEach(h -> ids.add(h.modelMappingId()));
            });
        }
        aggregationsOf(context).stream().filter(a -> a.sources() != null).flatMap(a -> a.sources().stream()).forEach(x -> ids.add(x.modelMappingId()));
        ids.removeIf(id -> id == null || id.isBlank() || arriving(project, context, id).isEmpty());
        return ids;
    }

    /**
     * How a mapping is applied to what arrives: its mapper, and the Java that translates {@code $}, a row
     * or a message by field. A field without a rule is the one called the same. Empty when it does not say
     * from what model to what model, or says nothing of how.
     */
    private java.util.Optional<Map<String, Object>> arriving(ProjectEntity project, BoundedContextEntity context, String mappingId) {
        if (mappingId == null || mappingId.isBlank()) return java.util.Optional.empty();
        var mapping = repository.findById(mappingId, ModelMappingEntity.class).orElse(null);
        if (mapping == null || (mapping.rules() == null || mapping.rules().isEmpty()) && !mapping.hasCustomPart()) return java.util.Optional.empty();
        var source = repository.findById(String.valueOf(mapping.sourceModelId()), ModelEntity.class).orElse(null);
        var target = repository.findById(String.valueOf(mapping.targetModelId()), ModelEntity.class).orElse(null);
        if (source == null || target == null || target.fields() == null) return java.util.Optional.empty();
        var base = project.packageName() + "." + boundedContextSlug(context.name()) + ".application.mappers";
        var mapper = capitalize(mapping.name()).replaceAll("[^a-zA-Z0-9]", "") + "Mapper";
        var filled = (mapping.rules() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity>of() : mapping.rules()).stream()
                .map(r -> targetNameOf(r, target)).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        java.util.function.Function<java.util.stream.Stream<ModelFieldEntity>, String> names = fields -> fields
                .map(f -> javaStringLiteral(f.name())).collect(java.util.stream.Collectors.joining(", "));
        var sourceType = gatewayDtoTypes(project, context).getOrDefault(source.id(), base + ".dto." + typeName(source.name()));
        return java.util.Optional.of(Map.of("mapper", mapper, "var", uncapitalize(mapper), "mapperType", base + "." + mapper,
                "targetModelId", target.id(), "filled", filled, "mapping", mapping, "source", source, "target", target,
                "translate", "Payloads.with($, " + uncapitalize(mapper) + ".map(Payloads.read($, " + sourceType + ".class)), java.util.List.of("
                        + names.apply(target.fields().stream()) + "), java.util.Set.of(" + names.apply(target.fields().stream().filter(f -> !filled.contains(f.name()))) + "))"));
    }

    private static Map<String, Object> mapperField(Map<String, Object> arriving) {
        return Map.of("var", arriving.get("var"), "mapperType", arriving.get("mapperType"));
    }

    /** The field of the target model a rule fills, or goes into. */
    private static String targetNameOf(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity rule, ModelEntity target) {
        if (rule.targetPath() != null && !rule.targetPath().isBlank()) return MappingPaths.parse(rule.targetPath()).get(0).name();
        var field = ruleField(target, rule.targetFieldId());
        return field == null ? null : field.name();
    }

    /** The field of a model a rule names: by its id, or by its name. */
    private static ModelFieldEntity ruleField(ModelEntity model, String field) {
        if (field == null || model.fields() == null) return null;
        return model.fields().stream().filter(f -> field.equals(f.id())).findFirst()
                .or(() -> model.fields().stream().filter(f -> field.equals(f.name())).findFirst()).orElse(null);
    }

    /**
     * What columns a field of what is translated comes from, as Java arguments; an empty text when they
     * cannot be told (code, a template): any of them.
     */
    private static String comesFrom(java.util.Optional<Map<String, Object>> arriving, String field) {
        if (arriving.isEmpty() || !((Set<?>) arriving.get().get("filled")).contains(field) && !((ModelMappingEntity) arriving.get().get("mapping")).hasCustomPart()) {
            return javaStringLiteral(field);
        }
        var mapping = (ModelMappingEntity) arriving.get().get("mapping");
        var source = (ModelEntity) arriving.get().get("source");
        var target = (ModelEntity) arriving.get().get("target");
        if (mapping.hasCustomPart()) return "";
        var columns = new LinkedHashSet<String>();
        for (var rule : mapping.rules()) {
            if (!field.equals(targetNameOf(rule, target))) continue;
            for (var e : rule.expressions() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingExpressionEntity>of() : rule.expressions()) {
                if (e.transform() == null || e.transform() == io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.MappingTransform.TEMPLATE || e.inputExpression() != null && !e.inputExpression().isBlank()) return "";
            }
            var from = rule.sourcePath() != null && !rule.sourcePath().isBlank() ? MappingPaths.parse(rule.sourcePath()).get(0).name()
                    : java.util.Optional.ofNullable(ruleField(source, rule.sourceFieldId())).map(ModelFieldEntity::name).orElse(null);
            if (from != null) columns.add(javaStringLiteral(from));
        }
        return String.join(", ", columns);
    }

    /**
     * The fields some mapping goes into ({@code modelId.field}): their mapper records have the record of
     * what is inside. The rest of what is not a plain value stays a reference, or its JSON, as text.
     */
    private Set<String> enteredFields(Map<String, ModelEntity> models) {
        var entered = new java.util.HashSet<String>();
        for (var mapping : repository.findAllOfType(ModelMappingEntity.class)) {
            for (var rule : mapping.rules() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity>of() : mapping.rules()) {
                enter(models.get(mapping.sourceModelId()), rule.sourcePath(), models, entered);
                enter(models.get(mapping.targetModelId()), rule.targetPath(), models, entered);
            }
        }
        return entered;
    }

    private static void enter(ModelEntity model, String path, Map<String, ModelEntity> models, Set<String> entered) {
        if (path == null || path.isBlank()) return;
        var segments = MappingPaths.parse(path);
        for (int i = 0; i < segments.size() - 1 && model != null && model.fields() != null; i++) {
            var name = segments.get(i).name();
            var field = model.fields().stream().filter(f -> name.equals(f.name())).findFirst().orElse(null);
            if (field == null || field.basicType() || field.modelId() == null) return;
            entered.add(model.id() + "." + name);
            model = models.get(field.modelId());
        }
    }

    private Map<String, ModelEntity> modelsById() {
        var models = new java.util.HashMap<String, ModelEntity>();
        repository.findAllOfType(ModelEntity.class).forEach(m -> models.put(m.id(), m));
        return models;
    }

    /** The record of each model a mapping goes through: its own, and those of the fields it goes into. */
    private Map<String, String> mapperTypes(List<java.util.Optional<ModelEntity>> roots, Map<String, ModelEntity> models, Set<String> entered,
                                            Map<String, String> gatewayTypes, String dtoPackage) {
        var types = new java.util.LinkedHashMap<String, String>();
        var pending = new java.util.ArrayDeque<ModelEntity>();
        roots.forEach(r -> r.ifPresent(pending::add));
        while (!pending.isEmpty()) {
            var model = pending.poll();
            if (types.putIfAbsent(model.id(), gatewayTypes.getOrDefault(model.id(), dtoPackage + "." + typeName(model.name()))) != null
                    || model.fields() == null || gatewayTypes.containsKey(model.id())) continue;
            model.fields().stream().filter(f -> entered.contains(model.id() + "." + f.name())).map(f -> models.get(f.modelId()))
                    .filter(java.util.Objects::nonNull).forEach(pending::add);
        }
        // what a gateway's own record has inside is the gateway's too
        gatewayTypes.forEach(types::putIfAbsent);
        return types;
    }

    private List<Map<String, Object>> mapperComponents(ModelEntity model, Set<String> entered, Map<String, String> types) {
        return (model.fields() == null ? List.<ModelFieldEntity>of() : model.fields()).stream().map(f -> {
            var nested = entered.contains(model.id() + "." + f.name()) ? types.get(f.modelId()) : null;
            var type = nested != null ? isList(f) ? "java.util.List<" + nested + ">" : nested
                    : !f.basicType() || f.type() == null ? "String" : switch (f.type()) {
                        case integer -> "Integer";
                        case number, money -> "java.math.BigDecimal";
                        case bool -> "Boolean";
                        case date -> "java.time.LocalDate";
                        case time -> "java.time.LocalTime";
                        case dateTime -> "java.time.LocalDateTime";
                        default -> "String";
                    };
            return Map.<String, Object>of("name", f.basicType() || nested != null || !blank(f.enumId()) ? JavaNames.safe(f.name()) : f.name() + "Id", "type", type);
        }).toList();
    }

    static boolean isList(ModelFieldEntity f) {
        return f.type() == FieldDataType.array || Boolean.TRUE.equals(f.collection());
    }

    /**
     * One Java expression per field of the target model, in its order (the target DTO is a record):
     * the rule that fills it — a direct read of its source field, or its expressions, evaluated in
     * order, the first whose input expression holds winning — or null when no rule fills it (the
     * custom part, if any, does). Expressions are Java over {@code source}, the source DTO.
     */
    static List<String> mapperAssignments(ModelMappingEntity mapping, ModelEntity source, ModelEntity target) {
        return mapperAssignments(mapping, source, target, Map.of(), Map.of());
    }

    /**
     * The same, with rules that read or write through nested models ({@code sourcePath},
     * {@code targetPath}): a nested target field becomes {@code new Child(...)} — a list one, a list
     * of one — built from the rules whose path goes through it. {@code types} names the record class
     * of each nested model (the gateway's DTOs); a nested field without one stays null.
     */
    static List<String> mapperAssignments(ModelMappingEntity mapping, ModelEntity source, ModelEntity target,
                                          Map<String, ModelEntity> models, Map<String, String> types) {
        return mapperAssignments(mapping, source, target, models, types, Set.of());
    }

    private static List<String> mapperAssignments(ModelMappingEntity mapping, ModelEntity source, ModelEntity target,
                                                  Map<String, ModelEntity> models, Map<String, String> types, Set<String> entered) {
        var rules = mapping.rules() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity>of() : mapping.rules();
        var targeted = new java.util.ArrayList<TargetedRule>();
        for (var rule : rules) {
            List<String> path;
            if (rule.targetPath() != null && !rule.targetPath().isBlank()) {
                path = MappingPaths.parse(rule.targetPath()).stream().map(MappingPaths.Segment::name).toList();
            } else {
                var tf = ruleField(target, rule.targetFieldId());
                if (tf == null) continue;
                path = List.of(tf.name());
            }
            targeted.add(new TargetedRule(path, rule, source, "source", source, rule.sourcePath() == null || rule.sourcePath().isBlank() ? null : rule.sourcePath()));
        }
        return construct(target, targeted, models, types, entered, 0);
    }

    /**
     * The records the gateways this context calls generate, by model id: every model their
     * operations reach, nested ones included, as the class in the context's gateway dto package.
     */
    private Map<String, String> gatewayDtoTypes(ProjectEntity project, BoundedContextEntity boundedContext) {
        var allModels = new java.util.HashMap<String, ModelEntity>();
        repository.findAllOfType(ModelEntity.class).forEach(m -> allModels.put(m.id(), m));
        var reachable = new java.util.LinkedHashMap<String, ModelEntity>();
        for (var gateway : repository.findAllOfType(GatewayEntity.class)) {
            if (gateway.operations() == null || !callsGateway(boundedContext, gateway.id())) continue;
            for (var op : gateway.operations()) {
                collectGatewayModel(op.inputModelId(), allModels, reachable);
                collectGatewayModel(op.outputModelId(), allModels, reachable);
            }
        }
        var pkg = project.packageName() + "." + boundedContextSlug(boundedContext.name()) + ".application.out.gateway.dto";
        var types = new HashMap<String, String>();
        reachable.values().forEach(m -> types.put(m.id(), pkg + "." + toTypeName(m.name())));
        return types;
    }

    /**
     * A rule, the part of its target path still to walk, and where it reads from: {@code source}, or an
     * element of one of its lists once inside it (then {@code sourcePath} is relative to the element).
     */
    private record TargetedRule(List<String> path, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity rule,
                                ModelEntity source, String root, ModelEntity from, String sourcePath) {
        TargetedRule deeper() {
            return new TargetedRule(path.subList(1, path.size()), rule, source, root, from, sourcePath);
        }

        /** The path up to its first list, and what is left of it inside each element; null when it goes through none. */
        String[] throughList() {
            var segments = MappingPaths.parse(sourcePath);
            for (int i = 0; i < segments.size() - 1; i++) {
                if (!segments.get(i).list()) continue;
                java.util.function.Function<List<MappingPaths.Segment>, String> text = l -> l.stream()
                        .map(x -> x.name() + (x.list() ? "[]" : "")).collect(java.util.stream.Collectors.joining("."));
                var before = text.apply(segments.subList(0, i + 1));
                return new String[]{before.substring(0, before.length() - 2), text.apply(segments.subList(i + 1, segments.size()))};
            }
            return null;
        }
    }

    private static List<String> construct(ModelEntity model, List<TargetedRule> rules, Map<String, ModelEntity> models,
                                          Map<String, String> types, Set<String> entered, int depth) {
        var out = new java.util.ArrayList<String>();
        for (var tf : model.fields() == null ? List.<ModelFieldEntity>of() : model.fields()) {
            var leaf = rules.stream().filter(r -> r.path().size() == 1 && r.path().get(0).equals(tf.name())).findFirst();
            if (leaf.isPresent()) {
                out.add(valueOf(leaf.get(), tf, models, types, entered));
                continue;
            }
            var deeper = rules.stream().filter(r -> r.path().size() > 1 && r.path().get(0).equals(tf.name()))
                    .map(TargetedRule::deeper).toList();
            var child = tf.modelId() == null ? null : models.get(tf.modelId());
            if (deeper.isEmpty() || child == null || !types.containsKey(child.id())) {
                out.add("null");
                continue;
            }
            if (!isList(tf)) {
                out.add("new " + types.get(child.id()) + "(" + String.join(", ", construct(child, deeper, models, types, entered, depth)) + ")");
                continue;
            }
            // from a list to a list: one for each. What does not come from the list is the same in all of them
            var lists = deeper.stream().filter(r -> r.throughList() != null).map(r -> r.root() + "|" + r.throughList()[0]).distinct().toList();
            if (lists.size() == 1) {
                var one = deeper.stream().filter(r -> r.throughList() != null).findFirst().orElseThrow();
                var each = "each" + (depth + 1);
                var element = MappingPaths.resolve(one.from(), one.throughList()[0], models).resolved()
                        .map(r -> models.get(r.leaf().modelId())).orElse(null);
                var inside = deeper.stream().map(r -> r.throughList() == null ? r
                        : new TargetedRule(r.path(), r.rule(), r.source(), each, element, r.throughList()[1])).toList();
                out.add("java.util.Optional.ofNullable(" + MappingPaths.read(one.root(), one.throughList()[0]) + ").map(all -> all.stream().map(" + each
                        + " -> new " + types.get(child.id()) + "(" + String.join(", ", construct(child, inside, models, types, entered, depth + 1))
                        + ")).toList()).orElse(null)");
                continue;
            }
            out.add("java.util.List.of(new " + types.get(child.id()) + "(" + String.join(", ", construct(child, deeper, models, types, entered, depth)) + "))");
        }
        return out;
    }

    /** What one rule writes into {@code tf}: its source read (through a path, if it has one), transformed. */
    private static String valueOf(TargetedRule targeted, ModelFieldEntity tf, Map<String, ModelEntity> models,
                                  Map<String, String> types, Set<String> entered) {
        var rule = targeted.rule();
        ModelFieldEntity sf;
        String read;
        if (targeted.sourcePath() != null) {
            sf = targeted.from() == null ? null : MappingPaths.resolve(targeted.from(), targeted.sourcePath(), models).resolved().map(MappingPaths.Resolved::leaf).orElse(null);
            read = sf == null ? "null" : MappingPaths.read(targeted.root(), targeted.sourcePath());
        } else {
            sf = ruleField(targeted.source(), rule.sourceFieldId());
            // a reference, or a list nobody goes into, is kept as text in the mapper's own records
            var own = sf != null && !sf.basicType() && blank(sf.enumId()) && !entered.contains(targeted.source().id() + "." + sf.name())
                    && String.valueOf(types.get(targeted.source().id())).contains(".application.mappers.dto.");
            read = sf == null ? "null" : "source." + (own ? sf.name() + "Id" : JavaNames.safe(sf.name())) + "()";
        }
        var direct = read;
        if (sf != null && tf.type() == FieldDataType.string && sf.basicType() && sf.type() != null && sf.type() != FieldDataType.string) {
            direct = "(" + read + " == null ? null : String.valueOf(" + read + "))";
        }
        // the same thing said in another type: a text that is a number, a moment that is a day
        var converted = sf == null || sf.type() == tf.type() || !sf.basicType() || !tf.basicType() ? null : conversion(sf.type(), tf.type());
        if (converted != null && direct.equals(read)) direct = converted.replace("$", read);
        var expr = direct;
        var expressions = rule.expressions() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingExpressionEntity>of() : rule.expressions();
        for (int i = expressions.size() - 1; i >= 0; i--) {
            var e = expressions.get(i);
            var output = e.transform() != null
                    ? MappingTransforms.java(e.transform(), e.argument(), sf, read, tf.type())
                    : e.outputExpression() == null || e.outputExpression().isBlank() ? direct : "(" + e.outputExpression() + ")";
            expr = e.inputExpression() == null || e.inputExpression().isBlank()
                    ? output
                    : "(" + e.inputExpression() + ") ? " + output + " : " + expr;
        }
        return expr;
    }

    /** How a value of a type is said in another, with {@code $} for the value; null when it is the same Java type or there is no way. */
    static String conversion(FieldDataType from, FieldDataType to) {
        if (from == null || to == null) return null;
        var number = from == FieldDataType.integer || from == FieldDataType.number || from == FieldDataType.money;
        var text = from == FieldDataType.string;
        var value = "new java.math.BigDecimal(String.valueOf($))";
        var expr = switch (to) {
            case number, money -> from == FieldDataType.integer || text ? value : null;
            case integer -> number || text ? value + ".setScale(0, java.math.RoundingMode.HALF_UP).intValueExact()" : null;
            case bool -> text ? "Boolean.valueOf($)" : null;
            case date -> from == FieldDataType.dateTime ? "$.toLocalDate()" : text ? "java.time.LocalDate.parse($)" : null;
            case dateTime -> from == FieldDataType.date ? "$.atStartOfDay()" : text ? "java.time.LocalDateTime.parse($)" : null;
            case time -> from == FieldDataType.dateTime ? "$.toLocalTime()" : text ? "java.time.LocalTime.parse($)" : null;
            default -> null;
        };
        return expr == null ? null : "($ == null ? null : " + expr + ")";
    }

    // ─── Business rules (fact = the aggregate whose modelId matches the rule) ───

    private void generateBusinessRulesForBoundedContext(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                                String boundedContextDir, String boundedContextPackageDir) {
        var aggregateIds = boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of();
        if (aggregateIds.isEmpty()) return;

        var allRules = repository.findAllOfType(BusinessRuleEntity.class);
        if (allRules == null || allRules.isEmpty()) return;

        var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";

        for (var aggregateId : aggregateIds) {
            if (!inScope(aggregateId)) continue;
            var aggregate = repository.findById(aggregateId, AggregateEntity.class).orElse(null);
            if (aggregate == null || aggregate.modelId() == null) continue;

            var rules = allRules.stream()
                    .filter(r -> aggregate.modelId().equals(r.modelId()))
                    .toList();
            if (rules.isEmpty()) continue;

            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/application/rules");
            var aggMap = aggregateToMap(aggregate);

            // per-aggregate port + evaluator (generated once)
            Map<String, Object> aggModel = buildBaseModel(project, service, boundedContext);
            aggModel.put("aggregate", aggMap);
            createFile(boundedContextDir, aggModel, "business-rule-port.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/rules/"
                            + capitalize(aggregate.name()) + "Rule.java");
            createFile(boundedContextDir, aggModel, "business-rules-evaluator.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/application/rules/"
                            + capitalize(aggregate.name()) + "RulesEvaluator.java");

            // per rule: generated glue + hook port, plus write-once default impl in the custom boundedContext
            for (var rule : rules) {
                Map<String, Object> model = buildBaseModel(project, service, boundedContext);
                model.put("aggregate", aggMap);
                model.put("rule", fromJson(toJson(rule)));

                createFile(boundedContextDir, model, "business-rule.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/application/rules/"
                                + capitalize(rule.name()) + "Rule.java");
                createFile(boundedContextDir, model, "business-rule-logic.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/application/rules/"
                                + capitalize(rule.name()) + "Logic.java");
                createCustomFile(customDir, model, "business-rule-logic-default.ftl",
                        "src/main/java/" + project.packageName().replace(".", "/")
                                + "/custom/Default" + capitalize(rule.name()) + "Logic.java");
            }
        }
    }

    // ─── Database schema migrations (Flyway) ───────────────────────────────────

    private void generateDatabaseMigrations(ProjectEntity project, ServiceEntity service, String serviceDir) {
        var tool = repository.findById(DeploymentEntity.idFor(project.id()), DeploymentEntity.class)
                .map(DeploymentEntity::dbMigrationTool).orElse(null);
        if (tool == DbMigrationTool.None) return;            // explicit opt-out → keep ddl-auto
        if (tool == DbMigrationTool.Liquibase) {
            System.out.println("[modux] Liquibase migrations are not generated yet; skipping for service "
                    + service.name() + ". Set dbMigrationTool=Flyway to generate migrations.");
            return;
        }
        // Flyway (also the default when unset)

        var tables = new ArrayList<Map<String, Object>>();
        for (var boundedContext : deployedUnits(service)) {
            for (var aggId : (boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of())) {
                if (!inScope(aggId)) continue;
                var agg = repository.findById(aggId, AggregateEntity.class).orElse(null);
                if (agg == null) continue;
                tables.add(aggregateTable(agg));
                if (isEventSourced(agg)) {
                    tables.add(eventStoreTable(agg));
                }
                for (var childCollection : childCollectionsOf(agg)) {
                    tables.add(childTable(agg, childCollection));
                }
            }
            var childTables = tables.stream().map(t -> String.valueOf(t.get("name"))).collect(java.util.stream.Collectors.toSet());
            for (var entId : (boundedContext.entityIds() != null ? boundedContext.entityIds() : List.<String>of())) {
                if (!inScope(entId)) continue;
                var ent = repository.findById(entId, EntityEntity.class).orElse(null);
                if (ent != null && ent.isCollection() && !isChildCollection(ent)) {
                    var table = collectionEntityTable(ent);
                    if (!childTables.contains(String.valueOf(table.get("name")))) tables.add(table);
                }
            }
            // read models are discovered by boundedContextId (the same way generateBoundedContext does), so
            // flow-materialized read models are included too
            repository.findAllOfType(ReadModelEntity.class).stream()
                    .filter(rm -> boundedContext.id().equals(rm.boundedContextId()))
                    .filter(rm -> inScope(rm.id()))
                    .forEach(rm -> tables.add(readModelTable(rm)));
            // the correlative series of the context (systemValue SEQUENCE), when it takes numbers
            if (usesSequences(boundedContext)) {
                var seqColumns = new ArrayList<Map<String, Object>>();
                seqColumns.add(column("name", "varchar(255)", true));
                seqColumns.add(column("last_value", "bigint", false));
                var seqTable = new HashMap<String, Object>();
                seqTable.put("name", boundedContext.name().toLowerCase().replaceAll("[^a-z0-9]", "") + "_sequence");
                seqTable.put("columns", seqColumns);
                tables.add(seqTable);
            }
            // contents (files, images, videos): their records, access lists and links
            if (contentSupport.usedBy(boundedContext)) tables.addAll(contentTables(boundedContext));
            // the business date of each scope (X-08), when the context reads it
            if (usesBusinessDate(boundedContext)) {
                var bdColumns = new ArrayList<Map<String, Object>>();
                bdColumns.add(column("scope", "varchar(255)", true));
                bdColumns.add(column("business_date", "date", false));
                var bdTable = new HashMap<String, Object>();
                bdTable.put("name", boundedContextSlug(boundedContext.name()) + "_business_date");
                bdTable.put("columns", bdColumns);
                tables.add(bdTable);
            }
        }

        if (deployedUnits(service).stream().anyMatch(unit -> !batonCommands(unit).isEmpty())) {
            var ledger = new HashMap<String, Object>();
            ledger.put("name", "modux_command_receipt");
            ledger.put("columns", List.of(column("key_hash", "varchar(64)", true),
                    column("approval_hash", "varchar(64) not null unique", false),
                    column("intent_hash", "varchar(64) not null", false),
                    column("claimed_at", "timestamp not null", false)));
            tables.add(ledger);
            if (!localPermissions()) {
                var reviews = new HashMap<String, Object>();
                reviews.put("name", "modux_command_review");
                reviews.put("columns", List.of(column("review_id", "varchar(36)", true),
                        column("intent_hash", "varchar(64) not null", false),
                        column("payload", "text", false),
                        column("requester_hash", "varchar(64)", false),
                        column("reviewer_hash", "varchar(64)", false),
                        column("decided_at", "timestamp with time zone", false),
                        column("approval_role", "text", false),
                        column("expires_at", "timestamp with time zone not null", false),
                        column("decision", "varchar(16) not null", false),
                        // one review per request: the caller's key, or the request itself while it is pending
                        column("request_slot", "varchar(66) unique", false)));
                tables.add(reviews);
            }
        }

        // Inbox table for idempotent subscriptions (see inbox.ftl)
        var needsInbox = deployedUnits(service).stream()
                .flatMap(bc -> (bc.subscriptionIds() != null ? bc.subscriptionIds() : List.<String>of()).stream())
                .map(id -> repository.findById(id, SubscriptionEntity.class).orElse(null))
                .anyMatch(sub -> sub != null && usesInbox(sub));
        if (needsInbox) {
            var inboxColumns = new ArrayList<Map<String, Object>>();
            inboxColumns.add(column("id", "bigint", true));
            inboxColumns.add(column("subscription_name", "varchar(255)", false));
            inboxColumns.add(column("message_hash", "varchar(64)", false));
            inboxColumns.add(column("processed_at", "timestamp", false));
            var inboxTable = new HashMap<String, Object>();
            inboxTable.put("name", "modux_inbox");
            inboxTable.put("columns", inboxColumns);
            inboxTable.put("sequence", "modux_inbox_sequence");
            inboxTable.put("indexes", List.of(index("ux_modux_inbox_message", 
                    "CREATE UNIQUE INDEX IF NOT EXISTS ux_modux_inbox_message ON modux_inbox (subscription_name, message_hash)")));
            tables.add(inboxTable);
        }
        if (deployedUnits(service).stream().flatMap(bc -> (bc.subscriptionIds() != null ? bc.subscriptionIds() : List.<String>of()).stream())
                .map(id -> repository.findById(id, SubscriptionEntity.class).orElse(null)).anyMatch(sub -> sub != null && sub.ordering() != null)) {
            var order = new HashMap<String, Object>();
            order.put("name", "modux_inbox_order");
            order.put("columns", List.of(column("subscription_name", "varchar(255) not null", false), column("order_key", "varchar(255) not null", false),
                    column("last_number", "bigint", false)));
            order.put("constraints", List.of("PRIMARY KEY (subscription_name, order_key)"));
            tables.add(order);
            var held = new HashMap<String, Object>();
            held.put("name", "modux_inbox_held");
            held.put("columns", List.of(column("subscription_name", "varchar(255) not null", false), column("order_key", "varchar(255) not null", false),
                    column("sequence_number", "bigint not null", false), column("message_id", "varchar(64)", false), column("payload", "text not null", false),
                    column("held_at", "timestamp not null", false), column("failed_at", "timestamp", false), column("error", "text", false)));
            held.put("constraints", List.of("PRIMARY KEY (subscription_name, order_key, sequence_number)"));
            tables.add(held);
        }
        if (deployedUnits(service).stream().anyMatch(this::contextAudits)) {
            var history = new HashMap<String, Object>();
            history.put("name", "modux_history");
            history.put("columns", List.of(column("change_id", "varchar(36) not null", false), column("aggregate_name", "varchar(255) not null", false),
                    column("aggregate_id", "varchar(255) not null", false), column("scope_id", "varchar(255)", false), column("happened_at", "timestamp not null", false),
                    column("username", "varchar(255)", false), column("what", "varchar(20) not null", false), column("changes", "text not null", false)));
            history.put("constraints", List.of("PRIMARY KEY (change_id)"));
            history.put("indexes", List.of(Map.of("name", "ix_modux_history_of", "sql",
                    "CREATE INDEX IF NOT EXISTS ix_modux_history_of ON modux_history (aggregate_name, aggregate_id, happened_at)")));
            tables.add(history);
        }
        if (deployedUnits(service).stream().anyMatch(bc -> !keeping(bc).isEmpty())) {
            var takeover = new HashMap<String, Object>();
            takeover.put("name", "modux_takeover");
            takeover.put("columns", List.of(column("copy_name", "varchar(255) not null", false), column("here", "boolean not null", false),
                    column("since", "timestamp", false), column("ignored", "bigint not null", false), column("ignored_at", "timestamp", false)));
            takeover.put("constraints", List.of("PRIMARY KEY (copy_name)"));
            tables.add(takeover);
            var waiting = new HashMap<String, Object>();
            waiting.put("name", "modux_takeover_waiting");
            waiting.put("columns", List.of(column("copy_name", "varchar(255) not null", false), column("row_id", "bigint not null", false),
                    column("field_name", "varchar(255) not null", false), column("other_name", "varchar(255) not null", false), column("other_key", "varchar(255) not null", false)));
            waiting.put("constraints", List.of("PRIMARY KEY (copy_name, row_id, field_name)"));
            waiting.put("indexes", List.of(Map.of("name", "ix_modux_takeover_waiting_for", "sql",
                    "CREATE INDEX IF NOT EXISTS ix_modux_takeover_waiting_for ON modux_takeover_waiting (other_name, other_key)")));
            tables.add(waiting);
        }
        if (deployedUnits(service).stream().anyMatch(bc -> !aggregationsOf(bc).isEmpty())) {
            var groups = new HashMap<String, Object>();
            groups.put("name", "modux_aggregation");
            groups.put("columns", List.of(column("aggregation", "varchar(255) not null", false), column("group_key", "varchar(255) not null", false),
                    column("started_at", "timestamp not null", false), column("changed_at", "timestamp not null", false), column("done_at", "timestamp", false),
                    column("outcome", "varchar(20)", false), column("published", "text", false), column("live", "boolean not null", false),
                    column("due_at", "timestamp", false)));
            groups.put("constraints", List.of("PRIMARY KEY (aggregation, group_key)"));
            groups.put("indexes", List.of(index("ix_modux_aggregation_due", 
                    "CREATE INDEX IF NOT EXISTS ix_modux_aggregation_due ON modux_aggregation (aggregation, due_at)")));
            tables.add(groups);
            var items = new HashMap<String, Object>();
            items.put("name", "modux_aggregation_item");
            items.put("columns", List.of(column("aggregation", "varchar(255) not null", false), column("source", "varchar(255) not null", false),
                    column("item_id", "varchar(255) not null", false), column("group_key", "varchar(255) not null", false), column("content", "text not null", false),
                    column("live", "boolean not null", false), column("changed_at", "timestamp not null", false)));
            items.put("constraints", List.of("PRIMARY KEY (aggregation, source, item_id)"));
            items.put("indexes", List.of(index("ix_modux_aggregation_item_group", 
                    "CREATE INDEX IF NOT EXISTS ix_modux_aggregation_item_group ON modux_aggregation_item (aggregation, group_key)")));
            tables.add(items);
        }
        if (service.outboxEnabled()) {
            var outboxName = service.outboxTableName() != null && !service.outboxTableName().isBlank()
                    ? service.outboxTableName() : "modux_outbox";
            var outboxColumns = new ArrayList<Map<String, Object>>();
            outboxColumns.add(column("id", "bigint", true));
            outboxColumns.add(column("destination", "varchar(255)", false));
            outboxColumns.add(column("payload", "text", false));
            outboxColumns.add(column("created_at", "timestamp", false));
            // who the event was sent on behalf of («name|ROLE_a,ROLE_b»): the relay signs it as that caller
            outboxColumns.add(column("sent_by", "varchar(1000)", false));
            var outboxTable = new HashMap<String, Object>();
            outboxTable.put("name", outboxName);
            outboxTable.put("columns", outboxColumns);
            outboxTable.put("sequence", outboxName + "_sequence");
            tables.add(outboxTable);
        }
        if (tables.isEmpty()) return;

        var appDir = serviceDir + "/" + serviceName(service) + "-app";
        var migrationDir = appDir + "/src/main/resources/db/migration";
        var snapshotPath = Path.of(project.outputPath(), ".modux", "schema-" + serviceName(service) + ".json");

        // Stored procedures for aggregate retrieval, in a Postgres-only location the local
        // profile does not load (see application-yaml.ftl). A repeatable migration: Flyway
        // reapplies it on checksum change and CREATE OR REPLACE keeps it idempotent.
        var procs = deployedUnits(service).stream()
                .flatMap(bc -> (bc.aggregateIds() != null ? bc.aggregateIds() : List.<String>of()).stream())
                .map(id -> repository.findById(id, AggregateEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .filter(agg -> inScope(agg.id()))
                .filter(agg -> "STORED_PROCEDURE".equals(dataAccessOf(project, agg)))
                .map(this::aggregateToMap)
                .toList();
        if (!procs.isEmpty()) {
            Map<String, Object> procModel = new HashMap<>();
            procModel.put("project", projectToMap(project));
            procModel.put("service", serviceToMap(service));
            procModel.put("procs", procs);
            createFile(appDir, procModel, "get-procs.ftl",
                    "src/main/resources/db/migration-pg/R__get_procs.sql");
        }
        // the indexes of the text searches: only Postgres has them. Once written the file stays, even
        // empty: Flyway stops when a migration it applied is gone
        var searches = new ArrayList<Map<String, Object>>();
        for (var unit : deployedUnits(service)) {
            repository.findAllOfType(ReadModelEntity.class).stream()
                    .filter(rm -> unit.id().equals(rm.boundedContextId()) && inScope(rm.id())).forEach(rm -> {
                        var typeName = toTypeName(rm.name());
                        var table = snakeCase((typeName.endsWith("ReadModel") ? typeName : typeName + "ReadModel") + "Entity");
                        searchesOf(rm).forEach(op -> searches.add(searchModel(project, table, op)));
                    });
            (unit.aggregateIds() != null ? unit.aggregateIds() : List.<String>of()).stream().filter(this::inScope)
                    .map(id -> repository.findById(id, AggregateEntity.class).orElse(null)).filter(java.util.Objects::nonNull)
                    .forEach(a -> searchOf(a, unit).ifPresent(op -> searches.add(searchModel(project, aggregateTableName(a), op))));
        }
        var searchIndexes = "src/main/resources/db/migration-pg/R__search_indexes.sql";
        if (!searches.isEmpty() || Files.exists(Path.of(appDir, searchIndexes))) {
            Map<String, Object> searchesModel = new HashMap<>();
            searchesModel.put("searches", searches);
            createFile(appDir, searchesModel, "search-indexes.ftl", searchIndexes);
        }
        var previous = readSchemaSnapshot(snapshotPath);

        if (previous == null) {
            // first generation → immutable baseline
            Map<String, Object> model = new HashMap<>();
            model.put("project", projectToMap(project));
            model.put("service", serviceToMap(service));
            model.put("tables", tables);
            createCustomFile(appDir, model, "flyway-baseline.ftl",
                    "src/main/resources/db/migration/V1__baseline.sql");
            writeSchemaSnapshot(snapshotPath, 1, tables);
            return;
        }

        // subsequent generation → diff the desired schema against the last snapshot
        var diff = diffSchema(asList(previous.get("tables")), tables);
        var newTables = asList(diff.get("newTables"));
        var addedColumns = asList(diff.get("addedColumns"));
        var widenedColumns = asList(diff.get("widenedColumns"));
        var review = asList(diff.get("review"));
        var addedIndexes = asList(diff.get("addedIndexes"));
        var replacedIndexes = asList(diff.get("replacedIndexes"));
        if (newTables.isEmpty() && addedColumns.isEmpty() && widenedColumns.isEmpty() && review.isEmpty()
                && addedIndexes.isEmpty()) {
            return;   // no schema change → no new migration
        }

        var nextVersion = Math.max(intValue(previous.get("version")), maxMigrationVersion(migrationDir)) + 1;
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));
        model.put("version", nextVersion);
        model.put("newTables", newTables);
        model.put("addedColumns", addedColumns);
        model.put("widenedColumns", widenedColumns);
        model.put("addedIndexes", addedIndexes);
        model.put("replacedIndexes", replacedIndexes);
        model.put("review", review);
        // each incremental migration is immutable once applied
        createCustomFile(appDir, model, "flyway-migration.ftl",
                "src/main/resources/db/migration/V" + nextVersion + "__model_changes.sql");
        writeSchemaSnapshot(snapshotPath, nextVersion, tables);
        if (!review.isEmpty()) {
            System.out.println("[modux] Schema migration V" + nextVersion + " for service " + service.name()
                    + " contains " + review.size() + " destructive/ambiguous change(s) left as comments for manual review.");
        }
    }

    @SuppressWarnings("unchecked")
    private List<Object> asList(Object value) {
        return value instanceof List<?> list ? (List<Object>) list : List.of();
    }

    private int intValue(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readSchemaSnapshot(Path path) {
        try {
            if (!Files.exists(path)) return null;
            return fromJson(Files.readString(path));
        } catch (Exception e) {
            return null;   // unreadable snapshot → treat as first generation
        }
    }

    @SneakyThrows
    private void writeSchemaSnapshot(Path path, int version, List<Map<String, Object>> tables) {
        path = contained(path.toFile()).toPath();
        Files.createDirectories(path.getParent());
        Map<String, Object> snapshot = new HashMap<>();
        snapshot.put("version", version);
        snapshot.put("tables", tables);
        Files.writeString(path, toJson(snapshot));
    }

    /** Highest existing V{n} migration number in the directory, or 0 if none. */
    private int maxMigrationVersion(String migrationDir) {
        var dir = Path.of(migrationDir);
        if (!Files.isDirectory(dir)) return 0;
        var max = 0;
        try (var stream = Files.list(dir)) {
            for (var p : (Iterable<Path>) stream::iterator) {
                var m = java.util.regex.Pattern.compile("^V(\\d+)__").matcher(p.getFileName().toString());
                if (m.find()) max = Math.max(max, Integer.parseInt(m.group(1)));
            }
        } catch (Exception ignored) {
            // best effort
        }
        return max;
    }

    /** Diff two table lists; additive changes are returned as DDL, destructive ones as review notes. */
    private Map<String, Object> diffSchema(List<Object> previous, List<Map<String, Object>> current) {
        var prevByName = new HashMap<String, Map<String, Object>>();
        for (var t : previous) {
            if (t instanceof Map<?, ?> m) prevByName.put(String.valueOf(m.get("name")), castMap(m));
        }
        var curByName = new HashMap<String, Map<String, Object>>();
        for (var t : current) curByName.put(String.valueOf(t.get("name")), t);

        var newTables = new ArrayList<Object>();
        var addedColumns = new ArrayList<Object>();
        var widenedColumns = new ArrayList<Object>();
        var addedIndexes = new ArrayList<Object>();
        var replacedIndexes = new ArrayList<Object>();
        var review = new ArrayList<Object>();

        for (var curTable : current) {
            var name = String.valueOf(curTable.get("name"));
            var prevTable = prevByName.get(name);
            if (prevTable == null) {
                newTables.add(curTable);
                continue;
            }
            var prevCols = columnTypes(prevTable);
            var curCols = columnTypes(curTable);
            for (var entry : curCols.entrySet()) {
                if (!prevCols.containsKey(entry.getKey())) {
                    var col = new HashMap<String, Object>();
                    col.put("table", name);
                    col.put("name", entry.getKey());
                    col.put("type", entry.getValue());
                    addedColumns.add(col);
                } else if (widens(prevCols.get(entry.getKey()), entry.getValue())) {
                    // only wider (varchar → text): nothing written so far can be lost
                    var col = new HashMap<String, Object>();
                    col.put("table", name);
                    col.put("name", entry.getKey());
                    col.put("type", entry.getValue());
                    col.put("was", prevCols.get(entry.getKey()));
                    widenedColumns.add(col);
                } else if (!prevCols.get(entry.getKey()).equals(entry.getValue())) {
                    review.add("ALTER TABLE " + name + " ALTER COLUMN " + entry.getKey()
                            + " TYPE " + entry.getValue() + ";  -- was " + prevCols.get(entry.getKey()));
                }
            }
            for (var prevColName : prevCols.keySet()) {
                if (!curCols.containsKey(prevColName)) {
                    review.add("ALTER TABLE " + name + " DROP COLUMN " + prevColName + ";");
                }
            }
            // indexes (unique keys, child-table lookups) added to a table that already exists
            var prevIndexes = new HashSet<String>();
            for (var i : asList(prevTable.get("indexes"))) {
                if (i instanceof Map<?, ?> im) prevIndexes.add(String.valueOf(im.get("name")));
            }
            for (var i : asList(curTable.get("indexes"))) {
                if (i instanceof Map<?, ?> im && !prevIndexes.contains(String.valueOf(im.get("name")))) addedIndexes.add(im);
            }
            // a unique key that now also counts its scope: the old index would go on refusing what the new one allows
            var curIndexes = asList(curTable.get("indexes")).stream().filter(Map.class::isInstance).map(i -> (Map<?, ?>) i).toList();
            for (var i : asList(prevTable.get("indexes"))) {
                if (i instanceof Map<?, ?> was && curIndexes.stream().noneMatch(now -> was.get("name").equals(now.get("name")))
                        && curIndexes.stream().anyMatch(now -> looser(was, now) && !prevIndexes.contains(String.valueOf(now.get("name"))))) {
                    replacedIndexes.add(String.valueOf(was.get("name")));
                }
            }
        }
        for (var prevName : prevByName.keySet()) {
            if (!curByName.containsKey(prevName)) {
                review.add("DROP TABLE " + prevName + ";");
            }
        }

        var diff = new HashMap<String, Object>();
        diff.put("newTables", newTables);
        diff.put("addedColumns", addedColumns);
        diff.put("widenedColumns", widenedColumns);
        diff.put("addedIndexes", addedIndexes);
        diff.put("replacedIndexes", replacedIndexes);
        diff.put("review", review);
        return diff;
    }

    /** Whether both are unique indexes and the second is the first with one more column before it: it lets through all the first did. */
    private static boolean looser(Map<?, ?> was, Map<?, ?> now) {
        var unique = java.util.regex.Pattern.compile("CREATE UNIQUE INDEX .* \\((.*)\\)");
        var before = unique.matcher(String.valueOf(was.get("sql")));
        var after = unique.matcher(String.valueOf(now.get("sql")));
        return before.matches() && after.matches() && after.group(1).matches("\\w+, " + java.util.regex.Pattern.quote(before.group(1)));
    }

    /** A column type change that keeps every value: varchar(n) to text, or to a longer varchar. */
    static boolean widens(String was, String now) {
        if (was == null || now == null || was.equals(now)) return false;
        var from = java.util.regex.Pattern.compile("varchar\\((\\d+)\\)").matcher(was.trim());
        if (!from.matches()) return false;
        if (now.trim().equals("text")) return true;
        var to = java.util.regex.Pattern.compile("varchar\\((\\d+)\\)").matcher(now.trim());
        return to.matches() && Integer.parseInt(to.group(1)) > Integer.parseInt(from.group(1));
    }

    private Map<String, String> columnTypes(Map<String, Object> table) {
        var result = new java.util.LinkedHashMap<String, String>();
        for (var c : asList(table.get("columns"))) {
            if (c instanceof Map<?, ?> col) {
                result.put(String.valueOf(col.get("name")), String.valueOf(col.get("type")));
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> aggregateTable(AggregateEntity aggregate) {
        var columns = new ArrayList<Map<String, Object>>();
        columns.add(column("id", "bigint", true));
        var modelEntity = (aggregate.modelId() != null && !aggregate.modelId().isBlank())
                ? repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null) : null;
        if (modelEntity != null && modelEntity.fields() != null) {
            for (var f : modelEntity.fields()) {
                if ("id".equals(f.name())) continue;
                // a child collection lives in its own table, with a foreign key to this one
                if (childEntityOf(aggregate, f).isPresent()) continue;
                // a list of value objects is kept as JSON: unbounded text, never varchar(255)
                var jsonList = !f.basicType() && f.modelId() != null && !f.modelId().isBlank()
                        && f.type() == FieldDataType.array;
                var maxLength = f.basicType() && !f.longText() && "string".equals(mapFieldDataType(f.type()))
                        ? FieldConstraints.maxLength(f) : null;
                var type = f.longText() ? "text"
                        : f.holdsContent() ? "varchar(" + ContentSupport.REFERENCE_LENGTH + ")"
                        : maxLength != null ? "varchar(" + maxLength + ")"
                        : f.basicType() ? sqlTypeForPrimitive(mapFieldDataType(f.type()))
                        : jsonList || holds(f) ? "text" : valueObjectColumn(f);
                columns.add(column(snakeCase("col_" + f.name()), type, false));
            }
        }
        // the scope column every scoped row carries, unless the model already has it as a field
        var scope = isScoped(aggregate) ? scopeOf(currentProject) : null;
        if (scope != null && columns.stream().noneMatch(c -> snakeCase("col_" + scope.fieldOrDefault()).equals(c.get("name")))) {
            columns.add(column(snakeCase("col_" + scope.fieldOrDefault()), "varchar(255)", false));
        }
        if (isVersioned(aggregate)) {
            // rows that existed before the version start at 0 (a null version would read as a new row)
            columns.add(column("row_version", "bigint DEFAULT 0", false));
        }
        var table = new HashMap<String, Object>();
        table.put("name", aggregateTableName(aggregate));
        table.put("columns", columns);
        // composite natural keys (X-12): a unique index each, which also guards concurrent creates
        table.put("indexes", uniqueKeysOf(aggregate).stream()
                .map(k -> index(k.get("indexName"),  "CREATE UNIQUE INDEX IF NOT EXISTS " + k.get("indexName")
                        + " ON " + aggregateTableName(aggregate) + " (" + String.join(", ", (List<String>) k.get("columns")) + ")"))
                .toList());
        table.put("sequence", aggregate.name().toLowerCase() + "_sequence");
        return table;
    }

    /** The append-only event-store table for an event-sourced aggregate. */
    private Map<String, Object> eventStoreTable(AggregateEntity aggregate) {
        var columns = new ArrayList<Map<String, Object>>();
        columns.add(column("id", "bigint", true));
        columns.add(column("aggregate_id", "varchar(255)", false));
        columns.add(column("sequence_number", "bigint", false));
        columns.add(column("event_type", "varchar(255)", false));
        columns.add(column("payload", "text", false));
        columns.add(column("occurred_at", "timestamp", false));
        columns.add(column("recorded_by", "varchar(255)", false));
        var table = new HashMap<String, Object>();
        table.put("name", aggregate.name().toLowerCase() + "_event");
        table.put("columns", columns);
        // two saves at once read the same last number: the second must fail, or its duplicate leaves
        // a history that replay refuses for ever
        var index = "ux_" + aggregate.name().toLowerCase() + "_event_sequence";
        table.put("indexes", List.of(Map.of("name", index, "sql", "CREATE UNIQUE INDEX IF NOT EXISTS " + index
                + " ON " + aggregate.name().toLowerCase() + "_event (aggregate_id, sequence_number)")));
        table.put("sequence", aggregate.name().toLowerCase() + "_event_sequence");
        return table;
    }

    /** A value object is kept as its one value, or as JSON when it has several. */
    private String valueObjectColumn(ModelFieldEntity f) {
        var valueObject = blank(f.valueObjectId()) || !blank(f.enumId()) ? null
                : repository.findById(f.valueObjectId(), ValueObjectEntity.class).orElse(null);
        if (valueObject == null) return "varchar(255)";
        var single = singleValueType(valueObject);
        return single == null ? "text" : sqlTypeForPrimitive(mapFieldDataType(single));
    }

    private Map<String, Object> readModelTable(ReadModelEntity readModel) {
        var columns = new ArrayList<Map<String, Object>>();
        columns.add(column("id", "varchar(255)", true));
        var modelEntity = rowModelOf(readModel.modelId()).orElse(null);
        if (modelEntity != null && modelEntity.fields() != null) {
            for (var f : modelEntity.fields()) {
                if ("id".equals(f.name())) continue;
                if (f.basicType()) {
                    columns.add(column(snakeCase("col_" + f.name()), f.longText() ? "text" : sqlTypeForRawType(f.type()), false));
                } else {
                    columns.add(column(snakeCase("col_" + f.name() + "_id"), "varchar(255)", false));
                }
            }
        }
        var typeName = toTypeName(readModel.name());
        var className = typeName.endsWith("ReadModel") ? typeName : typeName + "ReadModel";
        var table = new HashMap<String, Object>();
        table.put("name", snakeCase(className + "Entity"));
        table.put("columns", columns);
        table.put("sequence", null);
        return table;
    }

    /**
     * The child entity a field of the aggregate's model holds a collection of (X-10): a field with
     * {@code entityId} naming an entity, marked {@code collection: true} or naming a collection
     * entity. Its rows live in a child table with a foreign key to the aggregate. An event-sourced
     * aggregate keeps it as JSON (its events, not its tables, are the source of truth).
     */
    private java.util.Optional<EntityEntity> childEntityOf(AggregateEntity aggregate, ModelFieldEntity field) {
        if (field == null || field.entityId() == null || field.entityId().isBlank() || isEventSourced(aggregate)) {
            return java.util.Optional.empty();
        }
        return repository.findById(field.entityId(), EntityEntity.class)
                .filter(e -> Boolean.TRUE.equals(field.collection()) || e.isCollection())
                .filter(e -> e.modelId() != null && !e.modelId().isBlank());
    }

    /** Whether some aggregate's model holds this entity as a child collection. */
    private boolean isChildCollection(EntityEntity entity) {
        return repository.findAllOfType(AggregateEntity.class).stream()
                .anyMatch(agg -> agg.modelId() != null && repository.findById(agg.modelId(), ModelEntity.class)
                        .map(m -> m.fields() != null && m.fields().stream()
                                .anyMatch(f -> entity.id().equals(f.entityId()) && childEntityOf(agg, f).isPresent()))
                        .orElse(false));
    }

    /** The aggregate this entity is a child collection of, if any. */
    private java.util.Optional<AggregateEntity> childOwnerOf(EntityEntity entity) {
        return repository.findAllOfType(AggregateEntity.class).stream()
                .filter(agg -> childCollectionsOf(agg).stream().anyMatch(c -> entity.id().equals(c.get("entityId"))))
                .findFirst();
    }

    /**
     * The aggregate's child collections, as the templates need them: the field, the child's JPA
     * class and table, and its columns (with the Java type and whether a range query fits it).
     */
    private List<Map<String, Object>> childCollectionsOf(AggregateEntity aggregate) {
        if (aggregate.modelId() == null || aggregate.modelId().isBlank()) return List.of();
        var model = repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
        if (model == null || model.fields() == null) return List.of();
        var result = new ArrayList<Map<String, Object>>();
        for (var f : model.fields()) {
            var child = childEntityOf(aggregate, f).orElse(null);
            if (child == null) continue;
            var childModel = repository.findById(child.modelId(), ModelEntity.class).orElse(null);
            var columns = new ArrayList<Map<String, Object>>();
            for (var cf : childModel != null && childModel.fields() != null ? childModel.fields() : List.<ModelFieldEntity>of()) {
                if (List.of("id", "parentId", "lineNo").contains(cf.name())) continue;
                var primitive = cf.basicType() ? mapFieldDataType(cf.type()) : "string";
                var column = new HashMap<String, Object>();
                column.put("name", cf.name());
                column.put("columnName", snakeCase("col_" + cf.name()));
                column.put("javaType", javaTypeOfPrimitive(primitive));
                column.put("sqlType", cf.longText() ? "text" : sqlTypeForPrimitive(primitive));
                // dates, times and numbers are searched by range; the rest by value
                column.put("range", List.of("integer", "decimal", "date", "time", "datetime").contains(primitive));
                column.put("label", cf.label());
                columns.add(column);
            }
            var c = new HashMap<String, Object>();
            c.put("field", f.name());
            c.put("entityId", child.id());
            c.put("name", toTypeName(child.name()));
            c.put("className", toTypeName(child.name()) + "Entity");
            c.put("table", childTableName(child));
            c.put("columns", columns);
            result.add(c);
        }
        return result;
    }

    /** The table of a child collection entity: the snake_case of its name. */
    private String childTableName(EntityEntity entity) {
        return snakeCase(toTypeName(entity.name()));
    }

    /** The Java type of a resolved primitive type (output of mapFieldDataType). */
    private String javaTypeOfPrimitive(String primitive) {
        return switch (primitive == null ? "string" : primitive) {
            case "integer" -> "Integer";
            case "decimal" -> "java.math.BigDecimal";
            case "bool" -> "Boolean";
            case "date" -> "java.time.LocalDate";
            case "time" -> "java.time.LocalTime";
            case "datetime" -> "java.time.LocalDateTime";
            default -> "String";
        };
    }

    /**
     * The table of a child collection: its own id, the parent's id (a foreign key that deletes the
     * rows with their aggregate), the row's position in the collection and the child's columns.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> childTable(AggregateEntity aggregate, Map<String, Object> childCollection) {
        var tableName = String.valueOf(childCollection.get("table"));
        var columns = new ArrayList<Map<String, Object>>();
        columns.add(column("id", "bigint", true));
        columns.add(column("parent_id", "bigint", false));
        columns.add(column("line_no", "integer", false));
        for (var c : (List<Map<String, Object>>) childCollection.get("columns")) {
            columns.add(column(String.valueOf(c.get("columnName")), String.valueOf(c.get("sqlType")), false));
        }
        var table = new HashMap<String, Object>();
        table.put("name", tableName);
        table.put("columns", columns);
        table.put("sequence", tableName + "_sequence");
        table.put("constraints", List.of("CONSTRAINT fk_" + tableName + "_parent FOREIGN KEY (parent_id) REFERENCES "
                + aggregateTableName(aggregate) + " (id) ON DELETE CASCADE"));
        table.put("indexes", List.of(index("ix_" + tableName + "_parent",
                 "CREATE INDEX IF NOT EXISTS ix_" + tableName + "_parent ON " + tableName + " (parent_id, line_no)")));
        return table;
    }

    private Map<String, Object> collectionEntityTable(EntityEntity entity) {
        var columns = new ArrayList<Map<String, Object>>();
        columns.add(column("id", "varchar(255)", true));
        var modelEntity = (entity.modelId() != null && !entity.modelId().isBlank())
                ? repository.findById(entity.modelId(), ModelEntity.class).orElse(null) : null;
        if (modelEntity != null && modelEntity.fields() != null) {
            for (var f : modelEntity.fields()) {
                if ("id".equals(f.name())) continue;
                // collection entities use no @Column → the physical naming strategy snake-cases the field name
                if (f.basicType()) {
                    columns.add(column(snakeCase(f.name()), sqlTypeForRawType(f.type()), false));
                } else {
                    columns.add(column(snakeCase(f.name() + "Id"), "varchar(255)", false));
                }
            }
        }
        var table = new HashMap<String, Object>();
        table.put("name", entity.name().toLowerCase().replaceAll("[^a-z0-9]", "_"));
        table.put("columns", columns);
        table.put("sequence", null);
        return table;
    }

    private Map<String, Object> column(String name, String type, boolean pk) {
        var c = new HashMap<String, Object>();
        c.put("name", name);
        c.put("type", type);
        c.put("pk", pk);
        return c;
    }

    /** Table name for an aggregate: the model's explicit tableName if set, else snake_case of {Aggregate}Entity. */
    private String aggregateTableName(AggregateEntity aggregate) {
        if (aggregate.tableName() != null && !aggregate.tableName().isBlank()) {
            return aggregate.tableName();
        }
        return snakeCase(aggregate.name() + "Entity");
    }

    /** SQL type for an aggregate field's resolved primitive type (output of mapFieldDataType). */
    private String sqlTypeForPrimitive(String primitiveType) {
        if (primitiveType == null) return "varchar(255)";
        return switch (primitiveType) {
            case "integer" -> "integer";
            case "decimal" -> "numeric(19, 4)";
            case "bool" -> "boolean";
            case "date" -> "date";
            case "time" -> "time";
            case "datetime" -> "timestamp";
            case "json" -> "text";
            default -> "varchar(255)";
        };
    }

    /** SQL type for a raw model field data type (read-model / collection-entity fields). */
    private String sqlTypeForRawType(FieldDataType type) {
        if (type == null) return "varchar(255)";
        return switch (type) {
            case integer -> "integer";
            case number, money -> "numeric(19, 4)";
            case bool -> "boolean";
            case date -> "date";
            case time -> "time";
            case dateTime -> "timestamp";
            case array -> "text"; // kept as JSON
            default -> "varchar(255)";
        };
    }

    /**
     * Whether the aggregate carries an optimistic-locking version (X-18): {@code optimisticLockingEnabled},
     * not event-sourced (its event stream orders the changes), and no field of its own named
     * {@code version} to clash with.
     */
    private boolean isVersioned(AggregateEntity aggregate) {
        if (aggregate == null || !aggregate.optimisticLockingEnabled() || isEventSourced(aggregate)) return false;
        if (fieldsOf(aggregate.modelId()).stream().anyMatch(f -> "version".equals(f.name()))) {
            log.warn("{}: optimistic locking needs the name «version», which a field already has; not generated", aggregate.name());
            return false;
        }
        return true;
    }

    /** Whether an aggregate is event-sourced (by persistence type or the explicit flag). */
    /** Whether each change of its rows is written down. An event-sourced one has its events for that. */
    private boolean isAudited(AggregateEntity aggregate) {
        return aggregate != null && aggregate.audited() && !isEventSourced(aggregate);
    }

    /** Whether a field, or anything inside what it holds, is personal data. */
    private boolean isPersonal(ModelFieldEntity f, java.util.Set<String> seen) {
        if (f.piiClassification() != null && !"NONE".equals(f.piiClassification().name())) return true;
        var inside = !blank(f.modelId()) ? f.modelId() : blank(f.entityId()) ? null
                : repository.findById(f.entityId(), EntityEntity.class).map(EntityEntity::modelId).orElse(null);
        return !blank(inside) && seen.add(inside) && fieldsOf(inside).stream().anyMatch(x -> isPersonal(x, seen));
    }

    private boolean contextAudits(BoundedContextEntity context) {
        return context.aggregateIds() != null && context.aggregateIds().stream()
                .anyMatch(id -> isAudited(repository.findById(id, AggregateEntity.class).orElse(null)));
    }

    private boolean isEventSourced(AggregateEntity aggregate) {
        return aggregate.eventSourcingEnabled()
                || (aggregate.persistenceType() != null && "EVENT_SOURCED".equals(aggregate.persistenceType().name()));
    }

    /** Resolve a model schema-version string ("2", "v2", null...) to an int, defaulting to 1. */
    private int schemaVersionOf(String raw) {
        if (raw == null) return 1;
        var digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return 1;
        try {
            var v = Integer.parseInt(digits);
            return v < 1 ? 1 : v;
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** Lowercase snake_case of a Java identifier, matching how table names are emitted in @Table. */
    private String snakeCase(String value) {
        if (value == null || value.isEmpty()) return value;
        var sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (i > 0 && Character.isUpperCase(c)) {
                char prev = value.charAt(i - 1);
                if (Character.isLowerCase(prev) || Character.isDigit(prev)) sb.append('_');
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    // ─── Pages ────────────────────────────────────────────────────────────────

    private void generatePage(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                              String boundedContextDir, String boundedContextPackageDir, PageEntity page) {
        var pageSlug = pageSlug(page);
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + pageSlug);

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("page", fromJson(toJson(page)));
        model.put("pageSlug", pageSlug);
        model.put("pageClassName", pageClassName(page));
        model.put("pageRoles", pageRoles(page, null));


        // The ui→page assignment says the page IS the interface: the page class itself
        // carries @UI (path and mateu parameters from the declared UI) — no Home wrapper.
        repository.findAllOfType(UiEntity.class).stream()
                .filter(u -> u.appIds().isEmpty() && !u.pageIds().isEmpty()
                        && u.pageIds().get(0).equals(page.id()))
                .findFirst()
                .ifPresent(u -> model.put("ui", fromJson(toJson(u))));

        // Resolve aggregate
        if (page.aggregateId() != null && !page.aggregateId().isBlank()) {
            var aggregate = repository.findById(page.aggregateId(), AggregateEntity.class).orElse(null);
            model.put("aggregate", aggregate != null ? aggregateToMap(aggregate) : null);
        }

        // Resolve model for FORM pages
        if (page.modelId() != null && !page.modelId().isBlank()) {
            var pageModel = repository.findById(page.modelId(), ModelEntity.class).orElse(null);
            model.put("pageModel", pageModel != null ? fromJson(toJson(pageModel)) : null);
        }

        // Resolve components for DASHBOARD pages
        if (page.componentIds() != null && !page.componentIds().isEmpty()) {
            var components = page.componentIds().stream()
                    .map(cId -> repository.findById(cId, ComponentEntity.class).orElse(null))
                    .filter(c -> c != null)
                    .map(c -> fromJson(toJson(c)))
                    .toList();
            model.put("components", components);

            // Also generate each component class
            page.componentIds().stream()
                    .map(cId -> repository.findById(cId, ComponentEntity.class).orElse(null))
                    .filter(c -> c != null)
                    .forEach(component -> generateComponent(project, service, boundedContext, boundedContextDir, boundedContextPackageDir, component));
        }

        // Is this page the ficha some crud/listing navigates to? Its query op loads the record.
        var detailSource = repository.findAllOfType(PageEntity.class).stream()
                .filter(p -> inProject(p.projectId(), project))
                // sorted so the picked source doesn't flip between generations when
                // several listings point at the same ficha
                .sorted(java.util.Comparator.comparing(PageEntity::name,
                        java.util.Comparator.nullsLast(String::compareTo)))
                .flatMap(p -> flattenContent(p.content()))
                .filter(node -> page.id().equals(node.detailPageId()))
                .filter(node -> node.queryServiceId() != null)
                .findFirst().orElse(null);
        // A designed component tree wins over the page type: the page IS its design.
        var content = page.content() != null && !page.content().isEmpty() ? page.content() : recordForm(page, detailSource);
        var composed = !content.isEmpty();
        if (composed) {
            var wiring = new ComponentTreeJava.Wiring(
                    id -> repository.findById(id, ModelEntity.class).orElse(null),
                    id -> repository.findById(id, QueryServiceEntity.class).orElse(null),
                    contextId -> repository.findById(contextId, BoundedContextEntity.class)
                            .map(ctx -> project.packageName() + "." + boundedContextSlug(ctx.name()))
                            .orElse(null),
                    fieldId -> repository.findAllOfType(ModelEntity.class).stream()
                            .filter(m -> inProject(m.projectId(), project))
                            .filter(m -> m.fields() != null && m.fields().stream()
                                    .anyMatch(f -> fieldId.equals(f.id())))
                            .findFirst().orElse(null),
                    this::toTypeName,
                    id -> repository.findById(id, UseCaseEntity.class).orElse(null),
                    // a use case another service packages cannot be wired here (no class to import):
                    // the button stays unwired and the lint says why
                    useCaseId -> ownerUnit(deployedUnits(service), useCaseId, null)
                            .map(ctx -> project.packageName() + "." + boundedContextSlug(ctx.name()))
                            .orElse(null),
                    // the pages a row can open: a drawn one, or one that shows the fields of its model
                    id -> repository.findById(id, PageEntity.class)
                            .filter(p -> (p.content() != null && !p.content().isEmpty()) || PageBinding.modelForm(p, repository))
                            .orElse(null),
                    id -> repository.findById(id, ModelMappingEntity.class).orElse(null),
                    queryServiceId -> {
                        var roles = rolesOfQuery(queryServiceId);
                        return roles.isEmpty() ? null : project.packageName() + ".application.Forbidden.unless("
                                + roles.stream().map(TemplateEscapes::javaStringLiteral).collect(java.util.stream.Collectors.joining(", ")) + ");";
                    });
            if (detailSource != null) model.put("pageRoles", pageRoles(page, detailSource.queryServiceId()));
            var tree = ComponentTreeJava.of(content, wiring, detailSource, speaksSpanish(project));
            model.put("componentTree", tree.expression());
            layoutOf(project, service, boundedContext, boundedContextDir, page, tree).ifPresent(spec -> model.put("layoutSpec", spec));
            model.put("treeImports", tree.imports());
            model.put("treeFields", tree.classFields());
            model.put("treeNested", tree.nestedClasses());
            if (tree.actionHandler() != null) {
                model.put("actionHandler", tree.actionHandler());
            }
            if (tree.hydration() != null) {
                model.put("hydration", tree.hydration());
            }
            // The record's route must exist whenever some listing navigates here, even if
            // hydration could not be derived — a row click may not pre-fill, but it must land.
            if (tree.hydration() != null || detailSource != null) {
                var route = (blank(page.route()) ? page.id() : page.route()).replaceAll("^/+|/+$", "") + "/:id";
                model.put("recordRoutes", mountsOf(service).stream().map(mount -> mount + route).toList());
            }
        }

        var pageType = PageBinding.resolve(page, repository);
        var template = composed ? "page-composed.ftl" : switch (pageType) {
            case FORM -> "page-form.ftl";
            case DASHBOARD -> "page-dashboard.ftl";
            case WIZARD -> "page-wizard.ftl";
            // A generic page: the declaration decides — viewmodel => form, components => dashboard.
            case PAGE -> page.modelId() != null && !page.modelId().isBlank()
                    ? "page-form.ftl"
                    : (page.componentIds() != null && !page.componentIds().isEmpty())
                        ? "page-dashboard.ftl"
                        : "page-form.ftl";
            case CRUD -> "page-crud.ftl";
        };

        createFile(boundedContextDir, model, template,
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/pages/" + pageSlug
                        + "/" + pageClassName(page) + ".java");

        // FORM and WIZARD pages also emit an EventConductor form definition (for USER_TASK steps)
        if ((pageType == PageType.FORM || pageType == PageType.PAGE || pageType == PageType.WIZARD) && page.modelId() != null) {
            var pageModelEntity = repository.findById(page.modelId(), ModelEntity.class).orElse(null);
            if (pageModelEntity != null && pageModelEntity.fields() != null && !pageModelEntity.fields().isEmpty()) {
                createFile(boundedContextDir, Map.of("definition", toPrettyJson(formDefinitionOf(page))),
                        "workflow-definition-json.ftl", "src/main/resources/forms/"
                                + capitalize(page.name().replaceAll("[^a-zA-Z0-9]", "")) + ".form.json");
            }
        }
    }

    /**
     * A page that only names its model and that the rows of a listing open: the form of that model,
     * so that it loads the record as a drawn page does. Empty when nothing opens it with a record.
     */
    private List<UiComponentNodeEntity> recordForm(PageEntity page, UiComponentNodeEntity detailSource) {
        if (detailSource == null || !PageBinding.modelForm(page, repository)) return List.of();
        return List.of(UiComponentNodeEntity.builder().id(page.id() + "-record").kind("form").modelId(page.modelId())
                .title(blank(page.title()) ? page.name() : page.title()).build());
    }

    /**
     * A page drawn in Mateu's editor: its file is created once, with the drawing modux would make,
     * and copied next to the class that binds it. Returns where the class finds it.
     */
    private java.util.Optional<String> layoutOf(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                                String boundedContextDir, PageEntity page, ComponentTreeJava.Tree tree) {
        if (page.layoutFile() == null || page.layoutFile().isBlank()) return java.util.Optional.empty();
        if (!MateuLayout.validName(page.layoutFile())) {
            log.warn("Page {}: '{}' is not a YAML file under specs/ui; modux draws it", page.name(), page.layoutFile());
            return java.util.Optional.empty();
        }
        var context = boundedContextSlug(boundedContext.name());
        String proposed;
        try {
            proposed = MateuLayout.draw(tree.expression(), project.packageName() + "." + context + ".infra.in.ui.pages."
                    + pageSlug(page) + "." + pageClassName(page));
        } catch (MateuLayout.NotDrawable e) {
            log.warn("Page {}: it shows something a drawing cannot hold yet (a list, for one); modux draws it: {}", page.name(), e.getMessage());
            return java.util.Optional.empty();
        }
        var store = repository.storePath().toAbsolutePath();
        var file = (java.nio.file.Files.isDirectory(store) ? store : store.getParent()).resolve("specs/ui").resolve(page.layoutFile());
        try {
            if (!java.nio.file.Files.exists(file)) {
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, proposed);
                log.info("Page {}: draw it in Mateu's visual editor: {}", page.name(), file);
            }
            var drawn = java.nio.file.Files.readString(file);
            sayWhatDoesNotMatch(page, MateuLayout.names(drawn), MateuLayout.names(proposed));
            // not under specs/ui there: Mateu would also serve it by its name, without its page
            var spec = "layouts/" + context + "/" + pageSlug(page) + ".yaml";
            createFile(boundedContextDir, Map.of("definition", drawn), "workflow-definition-json.ftl", "src/main/resources/" + spec);
            return java.util.Optional.of(spec);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Page " + page.name() + ": cannot read its drawing " + file + ": " + e.getMessage(), e);
        }
    }

    private void sayWhatDoesNotMatch(PageEntity page, MateuLayout.Names drawn, MateuLayout.Names known) {
        for (var both : List.of(List.of("field", drawn.fields(), known.fields()), List.of("action", drawn.actions(), known.actions()))) {
            @SuppressWarnings("unchecked") var here = (java.util.Set<String>) both.get(1);
            @SuppressWarnings("unchecked") var there = (java.util.Set<String>) both.get(2);
            here.stream().filter(n -> !there.contains(n)).forEach(n -> log.warn(
                    "Page {}: its drawing names the {} '{}', which the page does not have: it will do nothing", page.name(), both.get(0), n));
            there.stream().filter(n -> !here.contains(n)).forEach(n -> log.warn(
                    "Page {}: the {} '{}' of the model is not in its drawing ({})", page.name(), both.get(0), n, page.layoutFile()));
        }
    }

    // ─── Components ───────────────────────────────────────────────────────────

    private void generateComponent(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                   String boundedContextDir, String boundedContextPackageDir, ComponentEntity component) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/components");

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("component", fromJson(toJson(component)));

        createFile(boundedContextDir, model, "component.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/ui/components/"
                        + capitalize(component.name().replaceAll("[^a-zA-Z0-9]", "")) + "Component.java");
    }

    // ─── Roles / Security ─────────────────────────────────────────────────────

    private void generateRolesConfig(ProjectEntity project, ServiceEntity service, String serviceDir) {
        // Only the project's roles, deduped by name (same-named roles in other
        // projects once produced a duplicated ROLE_X constant).
        var seenNames = new java.util.HashSet<String>();
        var roles = whoSignsIn().stream()
                .filter(r -> inProject(r.projectId(), project))
                .filter(r -> seenNames.add(r.name() == null ? r.id() : r.name().trim().toUpperCase()))
                .toList();
        // Always a SecurityConfig: the service ships spring-boot-starter-security, and without
        // one Spring's default locks every endpoint behind a random password. With no roles and
        // no IdP the model declares no authorization, and the config says so (open service).

        var serviceName = serviceName(service);
        var appDir = serviceDir + "/" + serviceName + "-app";
        var packageDir = project.packageName().replace(".", "/");

        createDir(appDir, "src/main/java/" + packageDir + "/infra/in/security");

        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));
        model.put("roles", roles.stream().map(r -> fromJson(toJson(r))).toList());
        idpFor(project).ifPresent(idp -> model.put("idp", idp));
        model.put("soap", servesSoap(service));
        model.put("contents", !contentStoresOf(project).isEmpty());
        // the use-case REST border: authenticated, except the endpoints the model declares public
        var unitUseCases = deployedUnits(service).stream()
                .flatMap(bc -> bc.useCaseIds() == null ? java.util.stream.Stream.<String>empty() : bc.useCaseIds().stream())
                .map(id -> repository.findById(id, UseCaseEntity.class).orElse(null))
                .filter(uc -> uc != null && inScope(uc.id()))
                .toList();
        var apiPrefixes = new java.util.TreeSet<String>(List.of("/v1/**"));
        unitUseCases.forEach(uc -> apiPrefixes.add(apiVersionOf(uc).map(v -> "/" + v + "/**").orElse("/v1/**")));
        // the operations of the APIs drawn in the model that this service answers: machine borders too,
        // with the same rules (a signed-in caller, but for the operations of public use cases)
        var drawnPublic = new ArrayList<Map<String, Object>>();
        for (var bc : deployedUnits(service)) {
            for (var api : repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity.class)) {
                var crud = api.id() != null && api.id().startsWith("api-crud-");
                if (!inScope(api.id()) || !blank(api.publishedByExternalSystemId())
                        || crud && !api.implementedByBoundedContextIds().contains(bc.id())) continue;
                for (var map : servedOperations(project, bc, api, false)) {
                    var path = String.valueOf(map.get("path"));
                    var method = String.valueOf(map.get("method")).toUpperCase(java.util.Locale.ROOT);
                    if (!SAFE_REST_PATH.matcher(path).matches() || !java.util.Set.of("GET", "POST", "PUT", "PATCH", "DELETE").contains(method)) continue;
                    apiPrefixes.add(path);
                    if (map.get("useCase") instanceof UseCaseEntity target && target.publicAccess()) {
                        drawnPublic.add(Map.of("method", method, "path", path, "useCase", target.name()));
                    }
                }
            }
        }
        model.put("apiPrefixes", List.copyOf(apiPrefixes));
        model.put("publicEndpoints", java.util.stream.Stream.concat(publicEndpoints(unitUseCases).stream(), drawnPublic.stream()).toList());
        // the workflow engine calls the use cases as the system identity (HTTP Basic), also with an IdP
        model.put("systemUser", unitUseCases.stream().anyMatch(this::targetOfAWorkflow));
        // the gRPC border follows the same rules: a signed-in caller, but for the rpcs of public use cases
        var grpcPublicMethods = new java.util.ArrayList<String>();
        for (var bc : deployedUnits(service)) {
            var grpcUseCases = grpcUseCases(bc);
            if (grpcUseCases.isEmpty()) continue;
            var contract = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.grpc.GrpcContracts.of(
                    bc.name(), project.packageName(), boundedContextSlug(bc.name()), grpcUseCases,
                    this::toTypeName, id -> id == null ? null : repository.findById(id, ModelEntity.class).orElse(null));
            for (int i = 0; i < grpcUseCases.size(); i++) {
                if (!grpcUseCases.get(i).publicAccess()) continue;
                var method = contract.protoPackage() + "." + contract.serviceName() + "/" + contract.rpcs().get(i).method();
                if (method.matches("[A-Za-z0-9._/]+")) grpcPublicMethods.add(method);
            }
        }
        model.put("grpcServer", servesGrpc(service));
        model.put("grpcPublicMethods", grpcPublicMethods);

        if (localPermissions()) {
            model.put("authorization", authorizationMap(project));
            model.put("audience", audienceOf(service));
            model.put("accessService", service.id().equals(project.authorization().accessServiceId()));
            createFile(appDir, model, "bus-identity-interceptor.ftl",
                    "src/main/java/" + packageDir + "/infra/in/security/BusIdentityInterceptor.java");
            createFile(appDir, model, "local-permissions-security.ftl",
                    "src/main/java/" + packageDir + "/infra/in/security/SecurityConfig.java");
            createFile(appDir, Map.of("definition", permissionsJson), "workflow-definition-json.ftl", "src/main/resources/permissions.json");
            return;
        }
        if (deployedUnits(service).stream().anyMatch(unit -> !batonCommands(unit).isEmpty())) {
            model.put("browserReview", true);
            createFile(appDir, model, "baton-review-security.ftl",
                    "src/main/java/" + packageDir + "/infra/in/security/BatonReviewSecurity.java");
        }
        createFile(appDir, model, "role-security.ftl",
                "src/main/java/" + packageDir + "/infra/in/security/SecurityConfig.java");
        // one login for the whole system: the form's (roles, no IdP) or the IdP's — either way the
        // system's own signed cookie is what every service then accepts
        if (!roles.isEmpty() || idpFor(project).isPresent()) {
            model.put("securityPackage", project.packageName() + ".infra.in.security");
            createFile(appDir, model, "auth-cookie.ftl",
                    "src/main/java/" + packageDir + "/infra/in/security/ModuxAuthCookie.java");
            // a browser's credentials do not act for another site's pages
            model.put("guardPackage", project.packageName() + ".infra.in.security");
            createFile(appDir, model, "cross-site-request-guard.ftl",
                    "src/main/java/" + packageDir + "/infra/in/security/CrossSiteRequestGuard.java");
            // the messages it puts on the bus carry who they are on behalf of, signed
            createFile(appDir, model, "bus-identity-interceptor.ftl",
                    "src/main/java/" + packageDir + "/infra/in/security/BusIdentityInterceptor.java");
            if (idpFor(project).isEmpty()) {
                createFile(appDir, model, "scaffold-users.ftl",
                        "src/main/java/" + packageDir + "/infra/in/security/ScaffoldUsers.java");
            }
            // failed sign-ins wait, whichever login (the form's, HTTP Basic: also the system user with an IdP)
            createFile(appDir, model, "login-throttle.ftl",
                    "src/main/java/" + packageDir + "/infra/in/security/LoginThrottle.java");
            if (servesGrpc(service)) {
                createFile(appDir, model, "grpc-security.ftl",
                        "src/main/java/" + packageDir + "/infra/in/security/GrpcSecurityInterceptor.java");
            }
        }
    }

    /** The roles of the security: an actor who does not sign in has none. */
    private List<RoleEntity> whoSignsIn() {
        if (localPermissions()) return List.of(); // nobody signs in at a service: the gateway says who they are
        return repository.findAllOfType(RoleEntity.class).stream().filter(r -> !r.anonymous()).toList();
    }

    /** Whether the system has a login (roles or an identity provider): then its messages are signed and verified. */
    private boolean hasLogin(ProjectEntity project) {
        return idpFor(project).isPresent() || whoSignsIn().stream()
                .anyMatch(r -> inProject(r.projectId(), project));
    }

    /** The REST endpoints of the use cases the model declares public. */
    private List<Map<String, Object>> publicEndpoints(List<UseCaseEntity> useCases) {
        return useCases.stream()
                .filter(UseCaseEntity::publicAccess)
                .map(uc -> Map.<String, Object>of(
                        "method", (uc.restHttpMethod() == null || uc.restHttpMethod().isBlank() ? "POST" : uc.restHttpMethod()).toUpperCase(java.util.Locale.ROOT),
                        "path", restPathOf(uc),
                        "useCase", uc.name()))
                .filter(e -> SAFE_REST_PATH.matcher((String) e.get("path")).matches()
                        && java.util.Set.of("GET", "POST", "PUT", "PATCH", "DELETE").contains((String) e.get("method")))
                .toList();
    }

    /** Whether its messages are signed and verified: whenever somebody signs in, wherever that is. */
    private boolean signsMessages(ProjectEntity project) {
        return localPermissions() || hasLogin(project);
    }

    // ─── Locally managed permissions ───────────────────────────────────────────

    /** Whether what people may do is managed in the Access service, and not in the provider's roles. */
    private boolean localPermissions() {
        return currentProject != null && currentProject.authorization() != null && currentProject.authorization().local();
    }

    private io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionModel permissionModel() {
        return io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionModel.of(repository.findAllOfType(BoundedContextEntity.class));
    }

    /**
     * Gives every new permission its bit, for good (permissions.lock, next to the model), and writes the
     * catalog the Access service, the applications and the token inspector read.
     */
    private void assignPermissionBits(ProjectEntity project) {
        permissionsJson = null;
        if (!localPermissions()) return;
        var folder = io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionModel.folderOf(repository.storePath());
        var declared = permissionModel().byContext();
        var before = io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionLock.read(folder);
        var lock = before.with(declared);
        // a view generates part of the system: it does not decide what the rest no longer has
        if (generationScope == null && !lock.equals(before)) lock.write(folder);
        var all = new java.util.TreeMap<>(lock.contexts());
        all.keySet().retainAll(declared.keySet());
        for (var imported : project.authorization().importedCatalogs()) {
            try {
                all.putAll(io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionLock.parse(Files.readString(folder.resolve(imported))).contexts());
            } catch (java.io.IOException e) {
                throw new IllegalArgumentException("The permission catalog " + imported + " cannot be read", e);
            }
        }
        permissionsJson = new io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionLock(all).permissionsJson(all.keySet());
        createFile(project.outputPath(), Map.of("definition", permissionsJson), "workflow-definition-json.ftl", "permissions.json");
        // what a release runs so that these permissions can be granted; the other contexts publish their own
        var published = new HashMap<String, Object>();
        published.put("project", projectToMap(project));
        published.put("authorization", authorizationMap(project));
        published.put("contexts", declared.keySet().stream().sorted().map(context -> Map.of("name", context,
                "json", permissionsOf(lock, context))).toList());
        createFile(project.outputPath(), published, "publish-permissions-sh.ftl", "publish-permissions.sh");
        new File(project.outputPath(), "publish-permissions.sh").setExecutable(true);
    }

    @SneakyThrows
    private static String permissionsOf(io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionLock lock, String context) {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        return json.writeValueAsString(json.readTree(lock.permissionsJson(List.of(context))).get(context));
    }

    private String permissionsJson;

    /** What an element asks for: its permission, everywhere unless the rows it works with have a scope; nobody has the one it does not say. */
    private List<String> asks(String permissionId, boolean scoped) {
        return List.of(permissionModel().key(permissionId)
                .map(key -> scoped ? key : key + io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionPolicies.EVERYWHERE)
                .orElse(io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionPolicies.NOBODY));
    }

    /** The permissions alone: whose scopes decide which rows are read. */
    private static List<String> scopeKeys(List<String> keys) {
        return keys.stream().map(k -> k.replace(io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionPolicies.EVERYWHERE, "")).toList();
    }

    private List<String> permissionOf(UseCaseEntity useCase) {
        if (useCase.publicAccess()) return List.of();
        for (var aggregate : repository.findAllOfType(AggregateEntity.class)) {
            var at = io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudUseCases.idsOf(aggregate.id()).indexOf(useCase.id());
            if (at >= 0) return permissionTo(List.of("create", "update", "delete").get(at), aggregate);
        }
        // what only the system runs has no way in from outside, and no person to look at
        if (blank(useCase.permissionId()) && !useCase.exposedAsRest() && !useCase.exposedAsUi() && ranOnlyByTheSystem(useCase.id())) return List.of();
        return asks(useCase.permissionId(), onlyScopedRows(useCase));
    }

    /** The rows decide the scope only when every aggregate it works with has one: a grant in Palma does not change what all share. */
    private boolean onlyScopedRows(UseCaseEntity useCase) {
        var ids = new java.util.LinkedHashSet<String>();
        if (!blank(useCase.rowActionForAggregateId())) ids.add(useCase.rowActionForAggregateId());
        if (useCase.steps() != null) {
            useCase.steps().stream().map(UseCaseStepEntity::aggregateId).filter(id -> !blank(id)).forEach(ids::add);
            // a step written by hand says which ones it changes, and what it looks at (not only aggregates)
            useCase.steps().stream().map(UseCaseStepEntity::changesAggregateIds).filter(java.util.Objects::nonNull).forEach(ids::addAll);
            useCase.steps().stream().map(UseCaseStepEntity::readsIds).filter(java.util.Objects::nonNull).flatMap(List::stream)
                    .filter(id -> repository.findById(id, AggregateEntity.class).isPresent()).forEach(ids::add);
        }
        return !ids.isEmpty() && ids.stream().allMatch(id -> repository.findById(id, AggregateEntity.class).map(this::isScoped).orElse(false));
    }

    private boolean ranOnlyByTheSystem(String useCaseId) {
        return repository.findAllOfType(ScheduledTriggerEntity.class).stream().anyMatch(t -> useCaseId.equals(t.useCaseId()))
                || repository.findAllOfType(SubscriptionEntity.class).stream().anyMatch(s -> s.actions() != null && s.actions().stream().anyMatch(a -> useCaseId.equals(a.useCaseId())))
                || repository.findAllOfType(BoundedContextEntity.class).stream().anyMatch(b -> b.domainPolicies() != null && b.domainPolicies().stream().anyMatch(p -> useCaseId.equals(p.useCaseId())));
    }

    private List<String> permissionTo(String action, AggregateEntity aggregate) {
        var at = List.of("create", "update", "delete").indexOf(action);
        var useCase = repository.findById(io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudUseCases.idsOf(aggregate.id()).get(at), UseCaseEntity.class);
        var own = useCase.map(UseCaseEntity::permissionId).filter(id -> !blank(id));
        var p = aggregate.permissions();
        return asks(own.orElse(p == null ? null : switch (action) {
            case "create" -> p.createPermissionId();
            case "update" -> p.updatePermissionId();
            default -> p.deletePermissionId();
        }), isScoped(aggregate));
    }

    private List<String> permissionToRead(AggregateEntity aggregate) {
        var own = aggregate.permissions() == null ? null : aggregate.permissions().viewPermissionId();
        return !blank(own) ? asks(own, isScoped(aggregate))
                : repository.findById("qs-crud-" + aggregate.id(), QueryServiceEntity.class).filter(q -> !blank(q.permissionId()))
                        .map(q -> asks(q.permissionId(), isScoped(aggregate))).orElse(asks(null, false));
    }

    /** What seeing a field asks for, besides reading its row. */
    private java.util.Optional<String> permissionToSee(AggregateEntity aggregate, ModelFieldEntity field) {
        if (!localPermissions() || aggregate.permissions() == null || aggregate.permissions().fieldPermissions() == null) return java.util.Optional.empty();
        return aggregate.permissions().fieldPermissions().stream().filter(p -> field.id() != null && field.id().equals(p.fieldId()))
                .map(p -> p.permissionId() == null ? "" : p.permissionId()).findFirst();
    }

    private List<String> permissionOfQuery(String queryServiceId) {
        var aggregate = queryServiceId != null && queryServiceId.startsWith("qs-crud-")
                ? repository.findById(queryServiceId.substring("qs-crud-".length()), AggregateEntity.class) : java.util.Optional.<AggregateEntity>empty();
        var query = repository.findById(queryServiceId, QueryServiceEntity.class);
        var own = query.map(QueryServiceEntity::permissionId).filter(id -> !blank(id));
        if (own.isEmpty()) return aggregate.map(this::permissionToRead).orElse(asks(null, false));
        return asks(own.get(), aggregate.map(this::isScoped).orElseGet(() -> query.get().operations() != null && !query.get().operations().isEmpty()
                && query.get().operations().stream().allMatch(op -> readModelOf(op).map(rm -> readModelScopeField(rm) != null)
                        .orElseGet(() -> repository.findAllOfType(AggregateEntity.class).stream()
                                .anyMatch(a -> a.modelId() != null && a.modelId().equals(op.outputModelId()) && isScoped(a))))));
    }

    /** What reading a read model asks for: the permission of any query that answers with it. */
    private List<String> permissionToRead(ReadModelEntity readModel) {
        var keys = repository.findAllOfType(QueryServiceEntity.class).stream()
                .filter(q -> q.operations() != null && q.operations().stream().anyMatch(op -> readModelOf(op).filter(rm -> rm.id().equals(readModel.id())).isPresent()))
                .flatMap(q -> permissionOfQuery(q.id()).stream()).distinct().toList();
        return keys.isEmpty() ? asks(null, false) : keys;
    }

    /** An index of a table; always in this order, so that two generations write the same file. */
    private static Map<String, Object> index(Object name, Object sql) {
        var index = new java.util.LinkedHashMap<String, Object>();
        index.put("name", name);
        index.put("sql", sql);
        return index;
    }

    /** What a service or the gateway has to know: whom to trust, and what each one is called. */
    private Map<String, Object> authorizationMap(ProjectEntity project) {
        var a = project.authorization();
        var m = new HashMap<String, Object>();
        var idp = repository.findById(a.identityProviderId(), IdentityProviderEntity.class)
                .orElseThrow(() -> new IllegalArgumentException("Locally managed permissions need an identity provider"));
        m.put("providerName", idp.name());
        m.put("providerIssuer", idp.issuer().trim());
        m.put("externalAudience", a.externalAudience() == null ? "" : a.externalAudience().trim());
        m.put("tokenIssuer", a.tokenIssuer().trim());
        m.put("jwksUrl", blank(a.externalGatewayJwksUrl()) ? "http://localhost:8088/.well-known/permissions/jwks.json" : a.externalGatewayJwksUrl().trim());
        var access = effectiveServices(project).stream().filter(s -> s.id().equals(a.accessServiceId())).findFirst();
        m.put("accessUrl", access.map(s -> "http://localhost:" + (s.port() != null ? s.port() : 8080)).orElse(a.accessServiceUrl()));
        m.put("externalGateway", !blank(a.externalGatewayJwksUrl()));
        // a path: its screens come in through this system's own gateway, as another application of it
        m.put("administrationApp", !blank(a.administrationUrl()) && a.administrationUrl().trim().startsWith("/") ? a.administrationUrl().trim().substring(1) : null);
        m.put("administrationUrl", blank(a.administrationUrl()) ? null : a.administrationUrl().trim());
        return m;
    }

    /** The public client people sign in with, at the gateway. */
    private static String gatewayClientOf(ProjectEntity project) {
        return project.name().toLowerCase().replaceAll("[^a-z0-9]+", "-") + "-gateway";
    }

    /**
     * The provider of a project whose permissions are managed here: who the gateway, and nobody else, trusts.
     * On this machine it comes with its realm when the Access service is part of the model.
     */
    private java.util.Optional<Map<String, Object>> authorizationProvider(ProjectEntity project) {
        return localPermissions() ? repository.findById(project.authorization().identityProviderId(), IdentityProviderEntity.class).map(this::idpMap)
                : java.util.Optional.empty();
    }

    /** Whether this project brings up the provider and its realm: it holds the Access service, and the provider is on this machine. */
    private java.util.Optional<Map<String, Object>> ownLocalProvider(ProjectEntity project) {
        return authorizationProvider(project).filter(GenerateCodeUseCase::isLocalIdp).filter(i -> !blank(project.authorization().accessServiceId()));
    }

    /** What a service is called in the internal tokens meant for it. */
    private String audienceOf(ServiceEntity service) {
        if (service.id().equals(currentProject.authorization().accessServiceId())) return ACCESS; // whatever this model calls it
        return slugOf(service);
    }

    /** What the Access service is called by every application that uses it: in the tokens and in the routes. */
    private static final String ACCESS = "access";

    private String slugOf(ServiceEntity service) {
        return serviceName(service).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
    }

    /** The contexts of the permissions a service asks for: the others stay out of its tokens. */
    private List<String> permissionContextsOf(ServiceEntity service) {
        return deployedUnits(service).stream()
                .map(unit -> repository.findById(unit.id(), BoundedContextEntity.class).orElse(unit))
                .filter(bc -> bc.permissionCatalog() != null && !bc.permissionCatalog().permissions().isEmpty())
                .map(io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionModel::contextOf).distinct().sorted().toList();
    }

    /** The variable holding a role's scaffold-user password: MODUX_USER_<ROLE>_PASSWORD. */
    static String rolePasswordEnv(String role) {
        return "MODUX_USER_" + role.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "_") + "_PASSWORD";
    }

    /** A REST path the security config may name: plain segments and path variables only. */
    static final java.util.regex.Pattern SAFE_REST_PATH = java.util.regex.Pattern.compile("/[A-Za-z0-9._~{}/-]*");

    /** The API version a use case's controller answers under ({@code v1} by default), as usecase-rest-controller.ftl maps it. */
    static java.util.Optional<String> apiVersionOf(UseCaseEntity useCase) {
        var version = useCase.apiVersion() != null && !useCase.apiVersion().isBlank() ? useCase.apiVersion() : "v1";
        if (!version.startsWith("v")) version = "v" + version;
        return version.matches("v[A-Za-z0-9._-]*") ? java.util.Optional.of(version) : java.util.Optional.empty();
    }

    /** Where a use case's REST controller answers, as usecase-rest-controller.ftl maps it. */
    public static String restPathOf(UseCaseEntity useCase) {
        var base = useCase.restPath() != null
                ? useCase.restPath()
                : "/" + useCase.name().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "-");
        return "/" + apiVersionOf(useCase).orElse("v1") + base;
    }

    // ─── UIAdapter Home ───────────────────────────────────────────────────────

    /** Accents out ("página" → "pagina") so identifiers stay plain ASCII. */
    private static String stripAccents(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }

    /** The page's package slug, accent-free ("página 3" → "pagina3"). */
    private String pageSlug(PageEntity page) {
        return stripAccents(page.name()).toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    /** The page's class name, accent-free ("página 3" → "Pagina3Page"). */
    private String pageClassName(PageEntity page) {
        return capitalize(stripAccents(page.name()).replaceAll("[^a-zA-Z0-9]", "")) + "Page";
    }

    /** A Java field name out of a human label ("Entrada 2" → "entrada2") — mateu humanizes it back. */
    private static String fieldNameFromLabel(String label, String fallback) {
        var base = stripAccents(label == null ? "" : label).replaceAll("[^a-zA-Z0-9 ]", "").trim();
        if (base.isEmpty()) return fallback;
        var parts = base.split("\\s+");
        var sb = new StringBuilder(parts[0].toLowerCase());
        for (var i = 1; i < parts.length; i++) {
            sb.append(parts[i].substring(0, 1).toUpperCase()).append(parts[i].substring(1).toLowerCase());
        }
        var name = sb.toString();
        // «Return», «New», «Import»: a word of Java cannot name a field
        if (JavaNames.KEYWORDS.contains(name)) return name + "Page";
        return Character.isJavaIdentifierStart(name.charAt(0)) ? name : "m" + name;
    }

    /** Whether the label cannot be read back from the field's name, so the entry has to say it. */
    private static boolean lostInTheName(String label) {
        return label != null && !label.isBlank() && (!stripAccents(label).equals(label) || JavaNames.KEYWORDS.contains(label.trim().toLowerCase()));
    }

    /**
     * The menu field names the CRUD's route. Two routes are taken: the aggregate's REST path (a
     * reload or a direct visit would get the REST listing's JSON) and the path of the app itself
     * (a federating shell strips it and opens the app's home, so the CRUD would be unreachable).
     */
    private String crudMenuField(String label, AggregateEntity aggregate, UiAdapterEntity adapter) {
        var field = fieldNameFromLabel(label, aggregate.name().toLowerCase() + "Crud");
        var restPath = io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudApi
                .pathSegment(aggregate.name(), aggregate.id());
        if (field.equalsIgnoreCase(restPath)) field = field + "s";
        var appPath = appPathOf(adapter);
        if (appPath != null && field.equalsIgnoreCase(appPath.replaceAll("^/+|/+$", "").replaceAll("[^a-zA-Z0-9]", ""))) {
            field = field + "List";
        }
        return field;
    }

    /** The path a federating shell mounts the app at (see generateUiShell): the modelled one, or the service's slug. */
    private String appPathOf(UiAdapterEntity adapter) {
        if (adapter == null) return null;
        if (adapter.path() != null && !adapter.path().isBlank()) return adapter.path();
        if (adapter.serviceId() == null) return null;
        return repository.findById(adapter.serviceId(), ServiceEntity.class)
                .map(s -> "/" + s.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"))
                .orElse(null);
    }

    /** Where the CRUD lives: the app menu entry that opens it, or else the module menu's plural. */
    private String crudRouteOf(AggregateEntity aggregate) {
        return "/" + repository.findAllOfType(UiAdapterEntity.class).stream()
                .flatMap(adapter -> flattenMenu(adapter.menuItems()).stream()
                        .filter(item -> aggregate.id().equals(item.aggregateId()))
                        .map(item -> crudMenuField(item.label(), aggregate, adapter)))
                .findFirst()
                .orElse(aggregate.name().toLowerCase() + "s");
    }

    /** The app's menu tree flattened, document order. */
    private List<UiMenuItemEntity> flattenMenu(List<UiMenuItemEntity> items) {
        if (items == null) return List.of();
        return items.stream()
                .flatMap(it -> java.util.stream.Stream.concat(
                        java.util.stream.Stream.of(it), flattenMenu(it.children()).stream()))
                .toList();
    }

    /** Every pageId referenced anywhere in an app's menu tree. */
    private java.util.stream.Stream<String> menuPageIds(List<UiMenuItemEntity> items) {
        if (items == null) return java.util.stream.Stream.empty();
        return items.stream().flatMap(it -> java.util.stream.Stream.concat(
                it.pageId() == null || it.pageId().isBlank()
                        ? java.util.stream.Stream.empty() : java.util.stream.Stream.of(it.pageId()),
                menuPageIds(it.children())));
    }

    /** The gateway route of an app (same slug as gateway-yaml): {@code /organizacion} → {@code /_organizacion}. */
    static String appRoute(String appPath) {
        return "/_" + appPath.replaceFirst("^/", "").replaceAll("[^a-z0-9-]", "");
    }

    /** The apps of a service, in a stable order (by name). */
    private List<UiAdapterEntity> adaptersOf(ServiceEntity service) {
        return repository.findAllOfType(UiAdapterEntity.class).stream()
                .filter(a -> service.id().equals(a.serviceId()))
                .sorted(java.util.Comparator.comparing(UiAdapterEntity::name, java.util.Comparator.nullsLast(String::compareTo)))
                .toList();
    }

    /** {@code Home} for the service's first app, {@code {App}Home} for the others. */
    private String homeClassOf(ServiceEntity service, UiAdapterEntity adapter) {
        var adapters = adaptersOf(service);
        if (adapters.isEmpty() || adapters.get(0).id().equals(adapter.id())) return "Home";
        return toTypeName(adapter.name()) + "Home";
    }

    private void generateUiAdapter(ProjectEntity project, ServiceEntity service, String serviceDir, UiAdapterEntity adapter) {
        var serviceName = serviceName(service);
        var appDir = serviceDir + "/" + serviceName + "-app";
        var packageDir = project.packageName().replace(".", "/");

        createDir(appDir, "src/main/java/" + packageDir + "/infra/in/ui");

        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));
        model.put("adapter", fromJson(toJson(adapter)));
        idpFor(project).ifPresent(idp -> model.put("idp", idp));

        // The declared UI this app REALIZES lends @UI its parameters (path wins over
        // the adapter's own; indexHtmlPath/frontendComponentPath only live on the UI).
        var realizedUi = repository.findAllOfType(UiEntity.class).stream()
                .filter(u -> u.appIds() != null && u.appIds().contains(adapter.id()))
                .findFirst()
                .orElse(null);
        if (realizedUi != null) {
            model.put("ui", fromJson(toJson(realizedUi)));
        }
        // Menu entries pointing at PAGES resolve to the page classes generated
        // with the UI's context (aggregate-slug entries keep their own path).
        var unitName = (realizedUi == null ? undeclaredAppUnit(adapter) : deployedUnits(service).stream()
                .filter(unit -> unit.id().equals(realizedUi.boundedContextId()))
                .findFirst())
                .map(BoundedContextEntity::name).orElse(null);
        if (unitName != null) {
            var moduleSlug = boundedContextSlug(unitName);
            // The app's declared home page opens on entry: first menu entry, selected.
            java.util.Optional.ofNullable(adapter.homePageId())
                    .flatMap(hid -> repository.findById(hid, PageEntity.class))
                    .filter(this::pageInScope)
                    .ifPresent(pg -> model.put("homePage", Map.of(
                            "className", pageClassName(pg),
                            "field", fieldNameFromLabel(
                                    pg.title() != null && !pg.title().isBlank() ? pg.title() : pg.name(),
                                    pageSlug(pg) + "Page"),
                            "moduleSlug", moduleSlug,
                            "pageSlug", pageSlug(pg))));
            model.put("menuPages", flattenMenu(adapter.menuItems()).stream()
                    .filter(it -> it.pageId() != null && !it.pageId().isBlank())
                    .map(it -> Map.entry(it, repository.findById(it.pageId(), PageEntity.class).orElse(null)))
                    .filter(e -> e.getValue() != null && pageInScope(e.getValue()))
                    .map(e -> Map.of(
                            "label", e.getKey().label() != null ? e.getKey().label() : e.getValue().name(),
                            "className", pageClassName(e.getValue()),
                            "field", fieldNameFromLabel(e.getKey().label(), pageSlug(e.getValue()) + "Page"),
                            "relabel", lostInTheName(e.getKey().label()),
                            "moduleSlug", moduleSlug,
                            "pageSlug", pageSlug(e.getValue()),
                            // only in the menu of whoever could do something on the page
                            "roles", pageRoles(e.getValue(), null)))
                    .toList());
        }

        // Menu entries targeting an AGGREGATE open its CRUD (what the app → aggregate gesture writes).
        model.put("menuCruds", flattenMenu(adapter.menuItems()).stream()
                .filter(it -> it.aggregateId() != null && !it.aggregateId().isBlank()
                        && (it.pageId() == null || it.pageId().isBlank())
                        && (it.route() == null || it.route().isBlank()))
                .map(it -> {
                    var aggregate = repository.findById(it.aggregateId(), AggregateEntity.class).orElse(null);
                    var unit = deployedUnits(service).stream()
                            .filter(u -> u.aggregateIds() != null && u.aggregateIds().contains(it.aggregateId()))
                            .findFirst().orElse(null);
                    if (aggregate == null || unit == null) return null;
                    return Map.of(
                            "name", aggregate.name(),
                            "slug", aggregate.name().toLowerCase(),
                            "moduleSlug", boundedContextSlug(unit.name()),
                            "label", it.label() != null ? it.label() : "",
                            "roles", rolesOfRows(aggregate),
                            "field", crudMenuField(it.label(), aggregate, adapter));
                })
                .filter(java.util.Objects::nonNull)
                .toList());

        // Menu entries pointing at USE CASES resolve to their exposed UI pages
        // (aggregate-slug entries keep their own path; pageId entries use menuPages).
        model.put("menuUseCases", flattenMenu(adapter.menuItems()).stream()
                .filter(it -> it.useCaseId() != null && !it.useCaseId().isBlank())
                .map(it -> Map.entry(it, repository.findById(it.useCaseId(), UseCaseEntity.class).orElse(null)))
                .filter(e -> e.getValue() != null && e.getValue().exposedAsUi())
                .map(e -> {
                    var item = e.getKey();
                    var uc = e.getValue();
                    var moduleSlug = deployedUnits(service).stream()
                            .filter(unit -> unit.useCaseIds() != null && unit.useCaseIds().contains(uc.id()))
                            .filter(unit -> crudTrioOf(unit, uc) == null)
                            .findFirst()
                            .map(unit -> boundedContextSlug(unit.name()))
                            .orElse(null);
                    if (moduleSlug == null) return null;
                    var ucSlug = uc.name().toLowerCase().replaceAll("[^a-z0-9]", "");
                    return Map.of(
                            "label", item.label() != null ? item.label() : uc.name(),
                            "className", toTypeName(uc.name()) + "Page",
                            "roles", effectiveAllowedRoles(uc),
                            "field", fieldNameFromLabel(item.label(), ucSlug + "Page"),
                            "relabel", lostInTheName(item.label()),
                            "moduleSlug", moduleSlug,
                            "pageSlug", ucSlug);
                })
                .filter(java.util.Objects::nonNull)
                .toList());

        // Menu entries pointing at a query: a read-only listing of its read model
        model.put("menuListings", flattenMenu(adapter.menuItems()).stream()
                .map(item -> readModelOfMenuItem(item).map(rm -> {
                    var unit = deployedUnits(service).stream()
                            .filter(u -> u.readModelIds() != null && u.readModelIds().contains(rm.id()))
                            .findFirst().orElse(null);
                    if (unit == null) return null;
                    var className = toTypeName(rm.name()).replaceAll("ReadModel$", "");
                    var moduleSlug = boundedContextSlug(unit.name());
                    Map<String, Object> listing = new HashMap<>();
                    listing.put("className", className + "Listing");
                    listing.put("moduleSlug", moduleSlug);
                    listing.put("slug", className.toLowerCase());
                    listing.put("label", item.label() != null ? item.label() : rm.name());
                    listing.put("field", fieldNameFromLabel(item.label(), className.toLowerCase()));
                    var listingModel = buildBaseModel(project, service, unit);
                    listingModel.put("className", className);
                    listingModel.put("title", listing.get("label"));
                    listing.put("roles", rolesOfQuery(item.queryServiceId()));
                    listingModel.put("queryRoles", listing.get("roles"));
                    // the row the listing shows: the model's labels, money with its two decimals
                    var rmFields = rm.modelId() == null ? List.<ModelFieldEntity>of()
                            : repository.findById(rm.modelId(), ModelEntity.class)
                                    .map(m -> m.fields() == null ? List.<ModelFieldEntity>of() : m.fields()).orElse(List.of());
                    // a row of a listing has no room for what has something inside
                    listingModel.put("rowFields", rmFields.stream().filter(f -> f.basicType() || !isStructured(f)).map(f -> {
                        Map<String, Object> rf = new HashMap<>();
                        rf.put("name", f.name());
                        rf.put("label", f.label() != null && !f.label().isBlank() ? f.label() : humanize(f.name()));
                        rf.put("accessor", f.basicType() ? f.name() : f.name() + "Id");
                        rf.put("money", f.basicType() && f.type() != null
                                && ("money".equals(f.type().name()) || "number".equals(f.type().name())));
                        return rf;
                    }).toList());
                    queryOperationOfMenuItem(item).ifPresent(op -> {
                        if (searches(op)) listingModel.put("search", searchMethodOf(op));
                        if (op.filter() != null && !op.filter().isBlank()) listingModel.put("filters", filtersOf(op.filter(), rmFields));
                        if (op.groupBy() != null && !op.groupBy().isBlank())
                            listingModel.put("grouping", groupingOf(project, service, rm, op.groupBy(), rmFields));
                    });
                    var unitDir = serviceDir + "/" + boundedContextSlug(unit.name());
                    var pagesDir = "src/main/java/" + packageDir + "/" + moduleSlug + "/infra/in/ui/pages/" + className.toLowerCase();
                    createDir(unitDir, pagesDir);
                    createFile(unitDir, listingModel, "readmodel-listing.ftl", pagesDir + "/" + className + "Listing.java");
                    return listing;
                }).orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList());

        // An event-sourced aggregate in the menu brings its history: what happened to each one, in order
        var histories = new java.util.ArrayList<Map<String, Object>>();
        for (var it : flattenMenu(adapter.menuItems())) {
            if (it.aggregateId() == null || it.aggregateId().isBlank()) continue;
            var aggregate = repository.findById(it.aggregateId(), AggregateEntity.class).orElse(null);
            if (aggregate == null || !isEventSourced(aggregate)) continue;
            var unit = deployedUnits(service).stream()
                    .filter(u -> u.aggregateIds() != null && u.aggregateIds().contains(aggregate.id()))
                    .findFirst().orElse(null);
            if (unit == null) continue;
            var className = aggregate.name() + "HistoryListing";
            var slug = aggregate.name().toLowerCase() + "historial";
            var moduleSlug = boundedContextSlug(unit.name());
            var shown = it.label() != null && !it.label().isBlank() ? it.label() : aggregate.name();
            var label = speaksSpanish(project) ? "Historial de " + shown.toLowerCase() : aggregate.name() + " history";
            var historyModel = buildBaseModel(project, service, unit);
            historyModel.put("className", className);
            historyModel.put("aggregateName", aggregate.name());
            // only the history of the rows the caller may reach (its scope, the access policies)
            historyModel.put("guarded", isScoped(aggregate) || !accessPoliciesOf(aggregate).isEmpty());
            // the recorded state is the aggregate's rows: the same roles as its other screens
            historyModel.put("queryRoles", rolesOfRows(aggregate));
            historyModel.put("moduleSlug", moduleSlug);
            historyModel.put("slug", slug);
            historyModel.put("title", label);
            var unitDir = serviceDir + "/" + boundedContextSlug(unit.name());
            var pagesDir = "src/main/java/" + packageDir + "/" + moduleSlug + "/infra/in/ui/pages/" + slug;
            createDir(unitDir, pagesDir);
            createFile(unitDir, historyModel, "es-history-listing.ftl", pagesDir + "/" + className + ".java");
            Map<String, Object> listing = new HashMap<>();
            listing.put("className", className);
            listing.put("moduleSlug", moduleSlug);
            listing.put("slug", slug);
            listing.put("label", label);
            listing.put("field", slug);
            listing.put("roles", rolesOfRows(aggregate));
            histories.add(listing);
        }
        if (!histories.isEmpty()) {
            @SuppressWarnings("unchecked")
            var all = new java.util.ArrayList<>((List<Map<String, Object>>) model.get("menuListings"));
            all.addAll(histories);
            model.put("menuListings", all);
        }

        // Overwrite Home.java with UIAdapter-driven version. A service may hold several apps: the
        // first keeps Home.java (it replaces the service's default home), each other one gets its
        // own class, so no app overwrites another.
        var homeClass = homeClassOf(service, adapter);
        model.put("homeClassName", homeClass);
        // the scope the user works in, picked on the app's header (X-01): the scopes it is granted
        var scopedUnit = deployedUnits(service).stream().filter(this::needsScopeContext).findFirst().orElse(null);
        if (scopedUnit != null && scopeOf(project) != null) {
            var selector = new HashMap<String, Object>(scopeMap(scopeOf(project)));
            selector.put("className", homeClass + "ScopeOptions");
            selector.put("moduleSlug", boundedContextSlug(scopedUnit.name()));
            model.put("scopeSelector", selector);
            createFile(appDir, model, "scope-options.ftl",
                    "src/main/java/" + packageDir + "/infra/in/ui/" + homeClass + "ScopeOptions.java");
        }
        createFile(appDir, model, "ui-adapter-home.ftl",
                "src/main/java/" + packageDir + "/infra/in/ui/" + homeClass + ".java");
    }

    // ─── Docker Compose ───────────────────────────────────────────────────────

    /**
     * The catalogue of the system ({@code docs/catalog.md}, {@code docs/catalog.json}) and an AsyncAPI
     * document per service that sends or receives events ({@code docs/asyncapi/{service}.asyncapi.yaml}):
     * the APIs its services expose, the events they publish (on which topic) and who consumes them —
     * services' subscriptions and the workflows they start.
     */
    @lombok.SneakyThrows
    private void generateCatalog(ProjectEntity project, List<ServiceEntity> services, boolean portable) {
        var apis = new java.util.ArrayList<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Api>();
        var avroMessages = new HashMap<WireEvent, Map<String, Object>>();
        var published = new java.util.ArrayList<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Published>();
        var consumed = new java.util.ArrayList<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Consumed>();
        var descriptions = new java.util.HashMap<String, String>();
        var serviceContracts = new java.util.HashMap<String, io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.ServiceContract>();
        for (var service : services) {
            serviceContracts.put(service.name(), new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.ServiceContract(
                    service.owner(), (service.urlIds() == null ? List.<String>of() : service.urlIds()).stream()
                            .map(id -> repository.findById(id, UrlEntity.class).orElse(null))
                            .filter(java.util.Objects::nonNull)
                            .map(u -> new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Server(
                                    u.url() != null && !u.url().isBlank() ? u.url() : u.name(), u.environment(), u.description()))
                            .toList()));
            for (var bc : deployedUnits(service)) {
                for (var useCaseId : bc.useCaseIds() == null ? List.<String>of() : bc.useCaseIds()) {
                    var useCase = repository.findById(useCaseId, UseCaseEntity.class).orElse(null);
                    if (useCase == null || !useCase.exposedAsRest()) continue;
                    var version = useCase.apiVersion() == null || useCase.apiVersion().isBlank() ? "v1" : useCase.apiVersion();
                    var path = useCase.restPath() != null && !useCase.restPath().isBlank() ? useCase.restPath()
                            : "/" + useCase.name().toLowerCase().replaceAll("[^a-z0-9]", "-");
                    // the controller's prefix (usecase-rest-controller.ftl): «1» is served at /v1
                    var pathVersion = version.startsWith("v") ? version : "v" + version;
                    if (useCase.description() != null && !useCase.description().isBlank()) {
                        descriptions.put(service.name() + "/" + useCase.name(), useCase.description());
                    }
                    apis.add(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Api(
                            service.name(), useCase.name(), useCase.title(),
                            useCase.restHttpMethod() == null || useCase.restHttpMethod().isBlank() ? "POST" : useCase.restHttpMethod().toUpperCase(),
                            portable ? restPathOf(useCase) : "/" + pathVersion + path, version, useCase.inputModelId(), useCase.outputModelId(), effectiveAllowedRoles(useCase),
                            ((portable || hasLogin(project)) && !useCase.publicAccess()) || !effectiveAllowedRoles(useCase).isEmpty()));
                }
                apis.addAll(apisServed(project, service, bc));
                for (var eventId : bc.domainEventIds() == null ? List.<String>of() : bc.domainEventIds()) {
                    var event = repository.findById(eventId, DomainEventEntity.class).orElse(null);
                    if (event == null) continue;
                    var topic = topicWrittenFor(event);
                    var payloadId = payloadModelOf(event);
                    if (publishesItself(event) && !blank(payloadId)
                            && AvroSchemas.AVRO.equals(AvroSchemas.formatOf(event, project))) {
                        avroMessages.put(new WireEvent(topic, event.name()),
                                AvroSchemas.schemaOf(toTypeName(event.name()), project.packageName() + ".events",
                                        payloadId, id -> repository.findById(id, ModelEntity.class).orElse(null)));
                    }
                    published.add(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Published(
                            service.name(), event.name(), topic, payloadId, event.description()));
                }
                for (var subscriptionId : bc.subscriptionIds() == null ? List.<String>of() : bc.subscriptionIds()) {
                    var subscription = repository.findById(subscriptionId, SubscriptionEntity.class).orElse(null);
                    if (subscription == null || subscription.topicName() == null) continue;
                    consumed.add(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Consumed(
                            service.name(), "subscription", subscription.name(), subscription.topicName(),
                            subscription.eventName(), subscription.inputModelId()));
                }
                consumed.addAll(listening(service, bc));
            }
        }
        for (var service : services) {
            for (var n : emailNotifications(project, service)) {
                consumed.add(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Consumed(
                        service.name(), "notification", (String) n.get("name"), (String) n.get("topic"), (String) n.get("eventName"),
                        eventNamed((String) n.get("eventName")).map(this::payloadModelOf).orElse(null)));
            }
        }
        for (var workflow : repository.findAllOfType(WorkflowEntity.class)) {
            if (!inScope(workflow.id()) || workflow.triggerEvent() == null || workflow.triggerEvent().isBlank()) continue;
            var event = eventNamed(workflow.triggerEvent());
            var topic = event.map(DomainEventEntity::topicName).filter(t -> t != null && !t.isBlank())
                    .or(() -> serviceEmitting(workflow.triggerEvent()).map(sv -> io.mateu.modux.modeldrivengenerator
                            .application.usecases.flow.expand.FlowExpander.topicOf(project.name(), sv.name(), workflow.triggerEvent())))
                    .or(() -> integrationEventNamed(workflow.triggerEvent()).map(IntegrationEventEntity::topicName));
            topic.ifPresent(t -> consumed.add(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Consumed(
                    "procesos", "workflow", workflow.name(), t, workflow.triggerEvent(), event.map(DomainEventEntity::modelId)
                            .or(() -> integrationEventNamed(workflow.triggerEvent()).map(IntegrationEventEntity::payloadModelId)).orElse(null))));
        }
        var inventory = new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Inventory(
                project.name(), apis, published, consumed,
                new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Contracts(
                        serviceContracts, descriptions, idpFor(project).isPresent()
                                ? io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Contracts.BEARER
                                : io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Contracts.BASIC,
                        true, deprecatedContracts(services), sunsets(services)));
        var systemCatalog = systemCatalog(project, services, inventory);
        dependencies = systemCatalog.dependencies();
        // the change log: what changed since the last published catalogue, when there is one
        var baseline = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogBaseline
                .find(Path.of(project.outputPath()));
        if (baseline.isPresent()) {
            var current = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(
                    io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalogMarkdown
                            .json(inventory, systemCatalog));
            systemCatalog = systemCatalog.withChangeLog(new io.mateu.modux.modeldrivengenerator.application.usecases.project
                    .generatecode.catalog.SystemCatalog.ChangeLog(baseline.get().label(),
                    io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogDiff
                            .diff(baseline.get().catalog(), (com.fasterxml.jackson.databind.JsonNode) current)));
        }
        if (apis.isEmpty() && published.isEmpty() && consumed.isEmpty() && systemCatalog.isEmpty()) return;
        java.util.function.Function<String, ModelEntity> models = id -> repository.findById(id, ModelEntity.class).orElse(null);
        createDir(project.outputPath(), "docs");
        createFile(project.outputPath(), Map.of("definition",
                io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.markdown(inventory)
                        + "\n" + io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalogMarkdown.markdown(systemCatalog)),
                "workflow-definition-json.ftl", "docs/catalog.md");
        createFile(project.outputPath(), Map.of("definition", new com.fasterxml.jackson.databind.ObjectMapper()
                        .writerWithDefaultPrettyPrinter().writeValueAsString(
                                io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalogMarkdown.json(inventory, systemCatalog))),
                "workflow-definition-json.ftl", "docs/catalog.json");
        if (portable) return;
        generateCatalogApp(project, inventory, systemCatalog);
        var yaml = io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.ModelYaml.writer();
        var withEvents = new java.util.TreeSet<String>();
        published.forEach(p -> withEvents.add(p.service()));
        consumed.forEach(c -> withEvents.add(c.consumer()));
        if (!withEvents.isEmpty()) createDir(project.outputPath(), "docs/asyncapi");
        for (var service : withEvents) {
            createFile(project.outputPath(), Map.of("definition", yaml.writeValueAsString(
                            io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog
                                    .asyncApi(inventory, service, models, avroMessages))),
                    "workflow-definition-json.ftl", "docs/asyncapi/" + service + ".asyncapi.yaml");
        }
        // an OpenAPI document per service with REST use cases, and the Backstage entities (idp-catalog.md §4.3)
        var withApis = new java.util.TreeSet<String>();
        apis.forEach(a -> withApis.add(a.service()));
        if (!withApis.isEmpty()) createDir(project.outputPath(), "docs/openapi");
        for (var service : withApis) {
            createFile(project.outputPath(), Map.of("definition", yaml.writeValueAsString(
                            io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog
                                    .openApi(inventory, service, models, this::holds))),
                    "workflow-definition-json.ftl", "docs/openapi/" + service + ".openapi.yaml");
        }
        createDir(project.outputPath(), "docs/backstage");
        var backstage = new StringBuilder("# Backstage entities of " + project.name()
                + ", generated by modux from the model (never edit: regenerated with the system)\n");
        for (var entity : io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.BackstageCatalog
                .entities(systemCatalog, withApis, withEvents, deprecatedSystems())) {
            backstage.append("---\n").append(yaml.writeValueAsString(entity).replaceFirst("^---\\s*\\n", ""));
        }
        createFile(project.outputPath(), Map.of("definition", backstage.toString()),
                "workflow-definition-json.ftl", "docs/backstage/catalog-info.yaml");
    }

    /**
     * The browsable IDP catalogue ({@code catalog/}, docs/design/idp-catalog.md §4.2): a standalone,
     * read-only Mateu app — one listing per table of {@link io.mateu.modux.modeldrivengenerator
     * .application.usecases.project.generatecode.catalog.CatalogTables}, rows as TSV resources.
     */
    private void generateCatalogApp(ProjectEntity project,
            io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Inventory inventory,
            io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalog systemCatalog) {
        var tables = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogTables.of(inventory, systemCatalog);
        var dir = project.outputPath() + "/" + CATALOG_APP;
        var catalogPackage = project.packageName() + ".catalog";
        var packageDir = catalogPackage.replace(".", "/");
        createDir(dir, "src/main/java/" + packageDir + "/infra/in/ui");
        createDir(dir, "src/main/resources/catalog");
        createDir(dir, "src/main/resources/static/images");
        copyClasspathResource("/static-assets/logo.svg", dir + "/src/main/resources/static/images/logo.svg");
        var model = new HashMap<String, Object>();
        model.put("project", projectToMap(project));
        model.put("catalogPackage", catalogPackage);
        model.put("catalogArtifactId", catalogArtifactId(project));
        model.put("tables", tables.stream()
                .map(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogTables::templateModel).toList());
        model.put("uiPath", "/" + CATALOG_APP);
        model.put("port", CATALOG_APP_PORT);
        model.put("intro", "What " + project.name() + " offers and how it is built, as its model says it: services, APIs, events,"
                + " aggregates with their rules and states, workflows and who depends on whom. Generated by modux;"
                + " regenerated with the system.");
        if (hasLogin(project)) {
            // the catalogue lists APIs, roles and findings: behind the system's login, like the shell
            model.put("secured", true);
            var securityPackage = catalogPackage + ".infra.config";
            model.put("securityPackage", securityPackage);
            model.put("guardPackage", securityPackage);
            createDir(dir, "src/main/java/" + packageDir + "/infra/config");
            createFile(dir, model, "auth-cookie.ftl", "src/main/java/" + packageDir + "/infra/config/ModuxAuthCookie.java");
            createFile(dir, model, "cross-site-request-guard.ftl", "src/main/java/" + packageDir + "/infra/config/CrossSiteRequestGuard.java");
            createFile(dir, model, "catalog-security.ftl", "src/main/java/" + packageDir + "/infra/config/CatalogSecurityConfig.java");
        }
        createFile(dir, model, "catalog-pom.ftl", "pom.xml");
        createFile(dir, model, "catalog-yaml.ftl", "src/main/resources/application.yaml");
        createFile(dir, model, "catalog-application.ftl", "src/main/java/" + packageDir + "/CatalogApplication.java");
        createFile(dir, model, "catalog-home.ftl", "src/main/java/" + packageDir + "/infra/in/ui/CatalogHome.java");
        createFile(dir, model, "catalog-data.ftl", "src/main/java/" + packageDir + "/infra/in/ui/CatalogData.java");
        // an image of its own, built like the shell's (mvn package, then the jar into a JRE)
        createFile(dir, Map.of("jar", "target/*.jar", "title", "IDP catalogue"), "runnable-dockerfile.ftl", "Dockerfile");
        for (var table : tables) {
            var tableModel = new HashMap<String, Object>(model);
            tableModel.put("table", io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogTables.templateModel(table));
            createFile(dir, tableModel, "catalog-listing.ftl",
                    "src/main/java/" + packageDir + "/infra/in/ui/" + table.className() + ".java");
            createFile(dir, Map.of("definition",
                            io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogTables.tsv(table)),
                    "workflow-definition-json.ftl", "src/main/resources/catalog/" + table.id() + ".tsv");
        }
    }

    private static String catalogArtifactId(ProjectEntity project) {
        return project.name().toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "") + "-catalog";
    }

    /** The language of the system ({@code docs/glossary.md}): the words of all its contexts, also when one view is generated. */
    private void generateGlossary(ProjectEntity project) {
        var glossary = new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.Glossary(catalogLookup(project))
                .markdown(project.name(), projectContexts(project));
        if (glossary == null) return;
        createDir(project.outputPath(), "docs");
        createFile(project.outputPath(), Map.of("definition", glossary), "workflow-definition-json.ftl", "docs/glossary.md");
    }

    private io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalogBuilder.Lookup catalogLookup(ProjectEntity project) {
        return new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalogBuilder.Lookup() {
            @Override public <T> java.util.Optional<T> byId(String id, Class<T> type) { return repository.findById(id, type); }
            @Override public <T> List<T> all(Class<T> type) { return repository.findAllOfType(type); }
            @Override public boolean inProject(String projectId) { return GenerateCodeUseCase.this.inProject(projectId, project); }
        };
    }

    /** The IDP catalogue (docs/design/idp-catalog.md): services, aggregates, workflows and the dependency graph. */
    private io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalog systemCatalog(
            ProjectEntity project, List<ServiceEntity> services,
            io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Inventory inventory) {
        var lookup = catalogLookup(project);
        var workflows = repository.findAllOfType(WorkflowEntity.class).stream()
                .filter(w -> inScope(w.id()) && inProject(w.projectId(), project)).toList();
        List<io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding> findings;
        try {
            findings = modelLintService.lint();
        } catch (RuntimeException e) {
            log.warn("The catalogue goes without scorecards: the lint failed ({})", e.toString());
            findings = null;
        }
        return new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalogBuilder(
                lookup, this::deployedUnits).build(project.name(), services, inventory, workflows, findings);
    }

    /**
     * Baton's catalogue entries for the system ({@code baton/catalogue/}, GitOps YAML): when the
     * model has AI agents, they are governed in Baton — an {@code apimcp} entry per agent and service with admitted REST
     * use cases (the use cases as MCP tools, with their roles) and an {@code agent} entry per internal
     * agent. Point Baton's GitOps at the folder (see the README there).
     */
    @lombok.SneakyThrows
    private void generateBatonCatalogue(ProjectEntity project, List<ServiceEntity> services) {
        var agents = repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity.class).stream()
                .filter(a -> inProject(a.projectId(), project))
                .filter(a -> !a.external())
                .sorted(java.util.Comparator.comparing(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity::name))
                .toList();
        if (agents.isEmpty()) return;
        java.util.function.Function<String, ModelEntity> models = id -> repository.findById(id, ModelEntity.class)
                .filter(m -> inProject(m.projectId(), project)).orElse(null);
        var yaml = io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.ModelYaml.writer().copy()
                .setSerializationInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS);
        var decisions = new java.util.ArrayList<Map<String, Object>>();
        var sources = new java.util.ArrayList<Map<String, Object>>();
        var entries = new java.util.HashSet<String>();
        createDir(project.outputPath(), "baton/catalogue");
        createDir(project.outputPath(), "baton/governance");
        var batonIdp = idpFor(project).orElse(null);
        var batonClients = batonIdp == null ? List.<Map<String, Object>>of() : keycloakAppClients(effectiveServices(project));
        for (var agent : agents) {
            var owner = BatonCatalogue.agentId(agent.name());
            if (owner.isBlank() || !entries.add("agent-" + owner))
                throw new IllegalArgumentException("Ambiguous Baton agent " + owner);
            if (BatonPolicy.shape(agent.outputModelId(), models) != BatonPolicy.Classification.NONE)
                throw new IllegalArgumentException("Restricted Baton output for " + owner + ": its output model is "
                        + BatonPolicy.shape(agent.outputModelId(), models) + " (only explicit, unclassified fields can leave an agent)");
            var requested = new java.util.TreeSet<String>();
            if (agent.allowedUseCaseIds() != null) requested.addAll(agent.allowedUseCaseIds());
            var unresolved = new java.util.TreeSet<>(requested);
            var apiIds = new java.util.ArrayList<String>();
            var names = new java.util.HashSet<String>();
            for (var service : services) {
                var tools = new java.util.ArrayList<BatonCatalogue.Tool>();
                var offer = serviceName(service) + "-for-" + BatonCatalogue.resourceId(agent.name());
                for (var bc : deployedUnits(service)) {
                    for (var id : bc.useCaseIds() == null ? List.<String>of() : bc.useCaseIds()) {
                        if (!requested.contains(id)) continue;
                        var uc = repository.findById(id, UseCaseEntity.class).orElse(null);
                        if (uc == null) continue;
                        if (!unresolved.remove(id)) throw new IllegalArgumentException("Ambiguous Baton deployment " + id);
                        var roles = effectiveAllowedRoles(uc).stream()
                                .map(r -> repository.findById(r, RoleEntity.class).map(RoleEntity::name).orElse(r))
                                .sorted().toList();
                        var input = BatonPolicy.shape(uc.inputModelId(), models);
                        var output = BatonPolicy.shape(uc.outputModelId(), models);
                        var reason = BatonPolicy.decision(uc, roles, batonIdp != null, !localPermissions(), input, output);
                        var tool = new BatonCatalogue.Tool(uc.name(),
                                uc.restHttpMethod() == null || uc.restHttpMethod().isBlank() ? "POST" : uc.restHttpMethod().toUpperCase(java.util.Locale.ROOT),
                                restPathOf(uc), uc.description() != null && !uc.description().isBlank() ? uc.description() : uc.title(),
                                uc.inputModelId(), uc.outputModelId(), roles,
                                uc.aiOperationType() == null ? "UNKNOWN" : uc.aiOperationType().name(), apiVersionOf(uc).orElse("v1"));
                        var row = new java.util.TreeMap<String, Object>();
                        row.put("agentId", owner);
                        row.put("useCaseId", id);
                        row.put("operationId", tool.operationId());
                        row.put("apiVersion", tool.version());
                        row.put("intent", tool.intent());
                        row.put("requiredRoles", roles);
                        row.put("permissionId", uc.permissionId());
                        if (uc.approvalRoleId() != null) {
                            row.put("approvalRoleId", uc.approvalRoleId());
                            row.put("approvalRole", approvalRoles(project, bc).get(uc.id()));
                        }
                        row.put("requiredScopes", uc.allowedScopes());
                        row.put("inputClassification", input);
                        row.put("outputClassification", output);
                        row.put("decision", reason);
                        decisions.add(row);
                        if (!"ALLOW".equals(reason)) continue;
                        if (!names.add(tool.toolName())) throw new IllegalArgumentException("Duplicate Baton tool " + tool.toolName());
                        row.put("apiId", BatonCatalogue.apiId(offer));
                        row.put("toolName", tool.toolName());
                        if ("COMMAND".equals(tool.intent())) row.put("execution", "PROPOSAL_ONLY");
                        tools.add(tool);
                    }
                }
                if (tools.isEmpty()) continue;
                if (!entries.add(BatonCatalogue.apiId(offer))) throw new IllegalArgumentException("Duplicate Baton offer " + offer);
                var slug = serviceName(service).replaceAll("[^a-z0-9-]", "-");
                var port = service.port() != null ? service.port() : 8080;
                var entry = BatonCatalogue.api(offer, "http://" + slug + ":" + port, tools, models);
                var mcp = BatonCatalogue.mcp(offer, "http://api-mcp:8113");
                var client = batonClients.stream().filter(c -> service.id().equals(c.get("serviceId")))
                        .map(c -> String.valueOf(c.get("clientId"))).findFirst().orElse(slug);
                BatonCatalogue.onBehalfOfThePerson(entry, String.valueOf(batonIdp.get("issuer")), client);
                BatonCatalogue.onBehalfOfThePerson(mcp);
                apiIds.add(mcp.get("id").toString());
                for (var item : List.of(entry, mcp))
                    createFile(project.outputPath(), Map.of("definition", yaml.writeValueAsString(item)),
                            "workflow-definition-json.ftl", "baton/catalogue/" + item.get("id") + ".yaml");
            }
            for (var id : unresolved)
                decisions.add(Map.of("agentId", owner, "useCaseId", id, "decision", "UNRESOLVED"));
            var ragIds = new java.util.ArrayList<String>();
            for (var id : agent.ragIds() == null ? List.<String>of() : agent.ragIds()) {
                var rag = repository.findById(id, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RagEntity.class)
                        .filter(r -> inProject(r.projectId(), project)).orElse(null);
                var classification = BatonPolicy.rag(rag, key -> repository.findById(key,
                        io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReadModelEntity.class)
                        .filter(r -> inProject(r.projectId(), project)).orElse(null), models);
                sources.add(Map.of("agentId", owner, "ragId", id, "classification", classification));
                if (classification == BatonPolicy.Classification.NONE) ragIds.add(BatonCatalogue.resourceId(rag.name()));
            }
            var peers = agents.stream().filter(p -> agent.delegateAgentIds() != null && agent.delegateAgentIds().contains(p.id()))
                    .map(p -> BatonCatalogue.agentId(p.name())).toList();
            var entry = BatonCatalogue.agent(agent, apiIds, ragIds, peers, models);
            createFile(project.outputPath(), Map.of("definition", yaml.writeValueAsString(entry)),
                    "workflow-definition-json.ftl", "baton/catalogue/agent-" + owner + ".yaml");
        }
        var contract = new java.util.TreeMap<String, Object>();
        contract.put("contractVersion", 1);
        contract.put("operations", decisions);
        contract.put("retrieval", sources);
        createFile(project.outputPath(), Map.of("definition", new com.fasterxml.jackson.databind.ObjectMapper()
                .writerWithDefaultPrettyPrinter().writeValueAsString(contract)),
                "workflow-definition-json.ftl", "baton/governance/contract.json");
        createFile(project.outputPath(), Map.of("definition", """
                # Baton catalogue (generated by modux)

                The AI this system uses, governed in [Baton](https://github.com/miguelperezcolom/ai-baton):
                one entry per file, Baton's GitOps format.

                Each agent has its own API and MCP entries per service. Tools run on behalf of the person
                through TOKEN_EXCHANGE. Configure the Baton clients and BATON_API_MCP_CLIENT_SECRET.
                Review governance/contract.json for withheld operations and knowledge sources.
                Retire old service-wide entries and revoke obsolete grants before enabling this catalogue.
                - `agent-<name>.yaml`: the model's agents. One with an output model has an `outputSchema` and is
                  published to EventConductor: a workflow step it does runs as an `AGENT` step.

                Agents run on the `llm` they name (`default-llm` unless the model says otherwise): define that entry
                in Baton (a model is the platform's choice, and its key never lives in a repository).

                The seeded assistant belongs to the console. An agent called Assistant is published
                as modux-assistant. Verify ownership and model ids against your deployment before rollout.

                Point Baton's GitOps at catalogue/ (`BATON_GITOPS_ENABLED=true`, directory source).
                """), "workflow-definition-json.ftl", "baton/README.md");
    }

    /**
     * The test doubles of the external systems ({@code doubles/}): one WireMock mappings file per
     * gateway, from its operations and output models plus what it declares ({@code testDouble}),
     * and {@code doubles/gateways.json} — the gateway configuration that points the services at a
     * double running as {@code doubles:8080} (merge it into {@code SPRING_APPLICATION_JSON}).
     */
    private void generateTestDoubles(ProjectEntity project, List<ServiceEntity> services) {
        var serviceIds = services.stream().map(ServiceEntity::id).collect(java.util.stream.Collectors.toSet());
        var gateways = repository.findAllOfType(GatewayEntity.class).stream()
                .filter(g -> g.serviceId() == null || serviceIds.contains(g.serviceId()))
                .filter(g -> g.operations() != null && !g.operations().isEmpty())
                .sorted(java.util.Comparator.comparing(GatewayEntity::name))
                .toList();
        if (gateways.isEmpty()) return;
        createDir(project.outputPath(), "doubles/mappings");
        createDir(project.outputPath(), "docs/pacts");
        var config = new java.util.LinkedHashMap<String, Object>();
        for (var gateway : gateways) {
            var mappings = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles
                    .TestDoubles.mappings(gateway, id -> repository.findById(id, ModelEntity.class).orElse(null));
            createFile(project.outputPath(), Map.of("definition", toPrettyJson(mappings)), "workflow-definition-json.ftl",
                    "doubles/mappings" + io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode
                            .doubles.TestDoubles.rootOf(gateway) + ".json");
            // what we expect of that system, for whoever owns it to verify
            var provider = repository.findAllOfType(ExternalSystemEntity.class).stream()
                    .filter(x -> gateway.id().equals(x.gatewayId())).map(ExternalSystemEntity::name).findFirst().orElse(gateway.name());
            createFile(project.outputPath(), Map.of("definition", toPrettyJson(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles
                            .PactFiles.pact(project.name(), provider, gateway, id -> repository.findById(id, ModelEntity.class).orElse(null)))),
                    "workflow-definition-json.ftl", "docs/pacts/" + io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode
                            .doubles.TestDoubles.rootOf(gateway).substring(1) + ".json");
            var one = new java.util.LinkedHashMap<String, Object>();
            one.put("base-url", io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles
                    .TestDoubles.baseUrlAgainst(gateway, "http://doubles:8080"));
            var tokenUrl = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles
                    .TestDoubles.tokenUrlAgainst(gateway, "http://doubles:8080");
            if (tokenUrl != null) one.put("token-url", tokenUrl);
            config.put(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles
                    .TestDoubles.rootOf(gateway).substring(1), one);
        }
        createFile(project.outputPath(), Map.of("definition", toPrettyJson(Map.of("modux", Map.of("gateway", config)))),
                "workflow-definition-json.ftl", "doubles/gateways.json");
    }

    /** The context's use cases exposed over gRPC (in scope). */
    private List<UseCaseEntity> grpcUseCases(BoundedContextEntity boundedContext) {
        if (boundedContext.useCaseIds() == null) return List.of();
        return boundedContext.useCaseIds().stream()
                .map(id -> repository.findById(id, UseCaseEntity.class).orElse(null))
                .filter(uc -> uc != null && uc.exposedAsGrpc() && inScope(uc.id()))
                .toList();
    }

    /** The context's use cases exposed over SOAP (in scope). */
    private List<UseCaseEntity> soapUseCases(BoundedContextEntity boundedContext) {
        if (boundedContext.useCaseIds() == null) return List.of();
        return boundedContext.useCaseIds().stream()
                .map(id -> repository.findById(id, UseCaseEntity.class).orElse(null))
                .filter(uc -> uc != null && uc.exposedAsSoap() && inScope(uc.id()))
                .toList();
    }

    /** Whether some module of the service serves SOAP (then the app maps /ws and lets it through). */
    private boolean servesSoap(ServiceEntity service) {
        return deployedUnits(service).stream().anyMatch(bc -> !soapUseCases(bc).isEmpty());
    }

    private void generateSoap(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                              String boundedContextDir, String boundedContextPackageDir) {
        var useCases = soapUseCases(boundedContext);
        if (useCases.isEmpty()) return;
        var moduleSlug = boundedContextPackageDir.substring(boundedContextPackageDir.lastIndexOf('/') + 1);
        var contract = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.soap.SoapContracts.of(project.packageName(), moduleSlug, useCases,
                this::toTypeName, id -> id == null ? null : repository.findById(id, ModelEntity.class).orElse(null));
        createDir(boundedContextDir, "src/main/resources/soap");
        createFile(boundedContextDir, Map.of("definition", contract.xsd()), "workflow-definition-json.ftl",
                "src/main/resources/soap/" + moduleSlug + ".xsd");
        createDir(project.outputPath(), "docs/soap");
        createFile(project.outputPath(), Map.of("definition", contract.xsd()), "workflow-definition-json.ftl",
                "docs/soap/" + serviceName(service) + "-" + moduleSlug + ".xsd");
        var model = buildBaseModel(project, service, boundedContext);
        model.put("soap", Map.of("namespace", contract.namespace()));
        model.put("operations", contract.operations().stream().map(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.soap.SoapContracts.Operation::asMap).toList());
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/soap");
        var className = Character.toUpperCase(moduleSlug.charAt(0)) + moduleSlug.substring(1);
        createFile(boundedContextDir, model, "soap-endpoint.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/soap/" + className + "SoapEndpoint.java");
        createFile(boundedContextDir, model, "soap-config.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/soap/" + className + "SoapConfig.java");
    }

    /** Whether some module of the service serves gRPC (then the app runs the gRPC server). */
    private boolean servesGrpc(ServiceEntity service) {
        return deployedUnits(service).stream().anyMatch(bc -> !grpcUseCases(bc).isEmpty());
    }

    /** The gRPC port of a service: its HTTP port + 1000 (8081 → 9081), so local services don't collide. */
    private static int grpcPortOf(ServiceEntity service) {
        return (service.port() != null ? service.port() : 8080) + 1000;
    }

    private void generateGrpc(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                              String boundedContextDir, String boundedContextPackageDir) {
        var useCases = grpcUseCases(boundedContext);
        if (useCases.isEmpty()) return;
        var moduleSlug = boundedContextPackageDir.substring(boundedContextPackageDir.lastIndexOf('/') + 1);
        var contract = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.grpc.GrpcContracts.of(boundedContext.name(), project.packageName(), moduleSlug, useCases,
                this::toTypeName, id -> id == null ? null : repository.findById(id, ModelEntity.class).orElse(null));
        createDir(boundedContextDir, "src/main/proto");
        createFile(boundedContextDir, Map.of("definition", contract.proto()), "workflow-definition-json.ftl",
                "src/main/proto/" + moduleSlug + ".proto");
        createDir(project.outputPath(), "docs/grpc");
        createFile(project.outputPath(), Map.of("definition", contract.proto()), "workflow-definition-json.ftl",
                "docs/grpc/" + serviceName(service) + "-" + moduleSlug + ".proto");
        var model = buildBaseModel(project, service, boundedContext);
        model.put("grpc", Map.of("serviceName", contract.serviceName(), "javaPackage", contract.javaPackage()));
        model.put("rpcs", contract.rpcs().stream().map(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.grpc.GrpcContracts.Rpc::asMap).toList());
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/grpc");
        createFile(boundedContextDir, model, "grpc-service.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/grpc/" + contract.serviceName() + "GrpcEndpoint.java");
    }

    /** Whether some event of the system travels as Avro (then the registry runs and the modules read Avro). */
    private boolean usesAvro(ProjectEntity project) {
        return repository.findAllOfType(DomainEventEntity.class).stream()
                .filter(e -> inScope(e.id()))
                .anyMatch(e -> io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas.AVRO.equals(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas.formatOf(e, project)));
    }

    /** The Avro schema of an event's payload, as JSON text. */
    @lombok.SneakyThrows
    private String avroSchemaJson(ProjectEntity project, String eventName, String modelId) {
        var schema = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas.schemaOf(eventName, project.packageName() + ".events", modelId,
                id -> repository.findById(id, ModelEntity.class).orElse(null));
        return new com.fasterxml.jackson.databind.ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(schema);
    }

    private static String javaStringLiteral(String text) {
        return TemplateEscapes.javaStringLiteral(text);
    }

    /** The Avro/JSON wire helper of a module (one per module that publishes or reads events). */
    private void generateEventPayloads(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                       String boundedContextDir, String boundedContextPackageDir) {
        var model = buildBaseModel(project, service, boundedContext);
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/avro");
        createFile(boundedContextDir, model, "event-payloads.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/avro/EventPayloads.java");
    }

    /** Whether a workflow of the project has a step an agent does (EventConductor's AGENT, run by Baton). */
    private boolean hasAgentSteps(ProjectEntity project) {
        return repository.findAllOfType(WorkflowEntity.class).stream()
                .filter(w -> inProject(w.projectId(), project))
                .flatMap(w -> w.steps() == null ? java.util.stream.Stream.empty() : w.steps().stream())
                .anyMatch(s -> s.agentId() != null && !s.agentId().isBlank());
    }

    /** Whether the project has agents of its own: their tools are governed in Baton. */
    private boolean hasInternalAgents(ProjectEntity project) {
        return repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity.class).stream()
                .anyMatch(a -> inProject(a.projectId(), project) && !a.external());
    }

    private void generateDockerCompose(ProjectEntity project) {
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("composeProject", composeProjectName(project.id()));

        // Gateway base URLs inside the compose network: the model's baseUrl points at
        // localhost (the local-run default), so a "http://localhost:<port>" that matches a
        // sibling service's port is rewritten to that service's compose hostname and
        // injected as the gateway's base-url property.
        var services = effectiveServices(project);
        var gatewayEnvs = outboundGatewayEnvs(services);
        model.put("gatewayEnvs", gatewayEnvs);
        var composeServiceIds = services.stream().map(ServiceEntity::id).collect(java.util.stream.Collectors.toSet());
        model.put("composeShells", repository.findAllOfType(UiShellEntity.class).stream()
                .filter(sh -> sh.serviceIds() != null && sh.serviceIds().stream().anyMatch(composeServiceIds::contains))
                .map(sh -> sh.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"))
                .toList());

        // where the external systems answer: from the host (host.docker.internal) unless the
        // environment says otherwise — the partner is not part of the compose network
        model.put("externalUrls", externalUrls(project).stream().map(e -> Map.of(
                "envName", e.getKey(),
                "url", e.getValue().replaceFirst("//(localhost|127\\.0\\.0\\.1)([:/]|$)", "//host.docker.internal$2"))).toList());
        model.put("externalJdbcEnvs", externalJdbcEnvs());
        model.put("changeCapture", generateChangeCapture(project));
        // a local keycloak runs in the compose too, with the realm up.sh generation writes
        idpFor(project).filter(GenerateCodeUseCase::isLocalIdp).or(() -> ownLocalProvider(project)).ifPresent(i -> model.put("localIdp", i));
        if (localPermissions()) {
            model.put("authorization", authorizationMap(project));
            services.stream().filter(s -> s.id().equals(project.authorization().accessServiceId())).findFirst()
                    .ifPresent(s -> model.put("accessHost", slugOf(s) + ":" + (s.port() != null ? s.port() : 8080)));
        }
        model.put("mail", mailEnabled(project));
        model.put("contentStores", contentSupport.localStores(contentStoresOf(project), projectSlug(project)));
        // the roles some email notification goes to: whose addresses the services read (NOTIFY_<ROLE>)
        model.put("notifyRoles", services.stream().flatMap(svc -> emailNotifications(project, svc).stream())
                .flatMap(n -> ((List<?>) n.getOrDefault("roles", List.of())).stream()).map(String::valueOf)
                .map(r -> r.toUpperCase().replaceAll("[^A-Z0-9]", "_")).distinct().sorted().toList());
        var procesos = generateWorkflowRuntime(project);
        if (procesos != null) model.put("procesos", procesos);
        // a workflow step done by an agent: the engine reads Baton's published agents (AGENT step)
        if (procesos != null && hasAgentSteps(project)) {
            var agentsIdp = idpFor(project).filter(GenerateCodeUseCase::isLocalIdp).orElse(null);
            model.put("workflowAgents", Map.of("tokenUri", agentsIdp != null
                    // the system's own keycloak: the workflow client lives in its realm (keycloak/<realm>-realm.json)
                    ? "http://keycloak:8080/realms/" + agentsIdp.get("realm") + "/protocol/openid-connect/token"
                    : "http://baton-keycloak:8180/realms/baton/protocol/openid-connect/token"));
        }
        // with an identity provider, a service takes only tokens meant for it (its client in the audience)
        idpFor(project).ifPresent(i -> {
            var audiences = new HashMap<String, Object>();
            keycloakAppClients(services).forEach(c -> services.stream().filter(s -> s.id().equals(c.get("serviceId")))
                    .findFirst().ifPresent(s -> audiences.put(s.name(), c.get("clientId"))));
            model.put("jwtAudiences", audiences);
        });
        model.put("avro", usesAvro(project));
        var grpcPorts = new HashMap<String, Object>();
        services.stream().filter(this::servesGrpc).forEach(svc -> grpcPorts.put(svc.name(), grpcPortOf(svc)));
        model.put("grpcPorts", grpcPorts);
        if (catalogApp) model.put("catalogApp", Map.of("name", CATALOG_APP, "port", CATALOG_APP_PORT, "secured", hasLogin(project)));
        // the passwords of the scaffold users (no IdP) or of the local keycloak's users: from .env
        var rolePasswordEnvs = whoSignsIn().stream()
                .filter(r -> inProject(r.projectId(), project)).map(RoleEntity::name)
                .map(GenerateCodeUseCase::rolePasswordEnv).distinct().sorted().toList();
        model.put("rolePasswordEnvs", rolePasswordEnvs);
        model.put("scaffoldUsers", idpFor(project).isEmpty() && !rolePasswordEnvs.isEmpty());
        model.put("batonClients", idpFor(project).filter(GenerateCodeUseCase::isLocalIdp).isPresent() && hasInternalAgents(project));
        if (model.containsKey("workflowAgents") && !Boolean.TRUE.equals(model.get("batonClients"))) {
            log.warn("docker-compose.yml: the workflow engine reads Baton's agents with Baton's development client secret"
                    + " unless BATON_WORKFLOW_CLIENT_SECRET is set — set it for any environment but this machine");
        }
        model.put("usesBroker", usesBroker(project));
        createFile(project.outputPath(), model, "docker-compose.ftl", "docker-compose.yml");
        createFile(project.outputPath(), model, "docker-compose-host-ports.ftl", "docker-compose.host-ports.yml");
        // what the compose file and up.sh need and nobody may know: random, once, in the git-ignored .env
        var secrets = new java.util.ArrayList<String>(List.of("MODUX_AUTH_SECRET"));
        secrets.addAll(rolePasswordEnvs);
        if (procesos != null) secrets.addAll(List.of("MODUX_SYSTEM_PASSWORD", "EC_ADMIN_PASSWORD"));
        if (Boolean.TRUE.equals(model.get("batonClients"))) {
            secrets.addAll(List.of("BATON_AGENT_CLIENT_SECRET", "BATON_API_MCP_CLIENT_SECRET", "BATON_WORKFLOW_CLIENT_SECRET"));
        }
        if (localPermissions()) secrets.add("MODUX_PERMISSION_READER_SECRET");
        if (ownLocalProvider(project).isPresent()) secrets.addAll(List.of("MODUX_CATALOG_PUBLISHER_SECRET", "MODUX_PROVISIONER_SECRET", "MODUX_USER_ADMIN_PASSWORD"));
        LocalSecrets.ensure(java.nio.file.Path.of(project.outputPath()), secrets);
        createDir(project.outputPath(), "postgres-init");
        createFile(project.outputPath(), model, "postgres-init.ftl",
                "postgres-init/create-databases.sql");
    }

    /** The version of EventConductor's orchestrator the generated system runs (overridable: EC_ORCHESTRATOR_IMAGE). */
    static final String EVENTCONDUCTOR_IMAGE = "miguelperezcolom/orchestrator-standalone-app:" + GeneratedDependencies.EVENTCONDUCTOR_VERSION;
    /** Its forms app: the human tasks' forms and the worklist (overridable: EC_FORMS_IMAGE). */
    static final String EVENTCONDUCTOR_FORMS_IMAGE = "miguelperezcolom/forms-standalone-app:" + GeneratedDependencies.EVENTCONDUCTOR_VERSION;

    /**
     * The runtime of the model's workflows: EventConductor's orchestrator, as is, with what the
     * model says mounted into it — the definitions ({@code procesos/workflows}, imported at start)
     * and its configuration ({@code procesos/config/application.yaml}): the topic of every event a
     * workflow starts on or waits for, and a connection to every service whose use cases its
     * steps run, authenticated as the system identity. Null when the model has no workflow.
     */
    private Map<String, Object> generateWorkflowRuntime(ProjectEntity project) {
        var workflows = repository.findAllOfType(WorkflowEntity.class).stream()
                .filter(workflow -> inScope(workflow.id()))
                .filter(workflow -> homeContextOf(workflow) != null)
                .toList();
        if (workflows.isEmpty()) return null;

        var connections = new java.util.TreeMap<String, Map<String, Object>>();
        var destinations = new java.util.TreeMap<String, String>();
        var humanTasks = false;
        var mounted = new StringBuilder();   // what the engine reads from disk, to tell a change
        var runtime = new io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                .EventConductorWorkflowDefinition.Runtime(
                useCaseId -> {
                    var useCase = repository.findById(useCaseId, UseCaseEntity.class).orElse(null);
                    var service = useCase == null ? null : serviceOfUseCase(useCaseId);
                    if (service == null) return null;
                    var slug = serviceName(service).replaceAll("[^a-z0-9-]", "-");
                    var port = service.port() != null ? service.port() : 8080;
                    connections.put(slug, Map.of("name", slug,
                            "envName", slug.toUpperCase().replace("-", "_") + "_URL",
                            "url", "http://" + slug + ":" + port));
                    var apiVersion = useCase.apiVersion() != null && !useCase.apiVersion().isBlank() ? useCase.apiVersion() : "v1";
                    if (!apiVersion.startsWith("v")) apiVersion = "v" + apiVersion;
                    var path = useCase.restPath() != null && !useCase.restPath().isBlank() ? useCase.restPath()
                            : "/" + useCase.name().toLowerCase().replaceAll("[^a-z0-9]", "-");
                    var fields = useCase.inputModelId() == null || useCase.inputModelId().isBlank() ? List.of("id")
                            : fieldsOf(useCase.inputModelId()).stream().map(this::wireName).toList();
                    var outputs = useCase.outputModelId() == null || useCase.outputModelId().isBlank() ? List.<String>of()
                            : fieldsOf(useCase.outputModelId()).stream().map(this::wireName).toList();
                    return new io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                            .EventConductorWorkflowDefinition.UseCaseCall(slug, "/" + apiVersion + path, fields, outputs);
                },
                eventName -> eventNamed(eventName).map(DomainEventEntity::modelId)
                        .or(() -> integrationEventNamed(eventName).map(IntegrationEventEntity::payloadModelId))
                        .map(model -> fieldsOf(model).stream().map(this::wireName).toList())
                        .orElse(List.of()),
                roleId -> repository.findById(roleId, RoleEntity.class).map(RoleEntity::name).orElse(roleId),
                // a step an agent does: the agent as Baton publishes it (only with an output model can
                // a workflow use it — the lint says so)
                agentId -> repository.findById(agentId, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity.class)
                        .filter(a -> !a.external() && a.outputModelId() != null && !a.outputModelId().isBlank())
                        .map(a -> io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton
                                .BatonCatalogue.agentId(a.name()))
                        .orElse(null),
                agentId -> repository.findById(agentId, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity.class)
                        .filter(a -> !a.external() && a.outputModelId() != null && !a.outputModelId().isBlank())
                        .map(a -> fieldsOf(a.outputModelId()).stream().map(ModelFieldEntity::name).toList())
                        .orElse(List.of()),
                this::elementFieldsOf,
                (agentId, field) -> repository.findById(agentId, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity.class)
                        .map(a -> fieldsOf(a.outputModelId())).stream().flatMap(List::stream)
                        .filter(f -> field.equals(f.name())).findFirst()
                        .map(io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton.BatonOutputSchema::choiceType)
                        .orElse(null));

        createDir(project.outputPath(), "procesos/workflows");
        for (var workflow : workflows) {
            var gateways = repository.findAllOfType(WorkflowGatewayEntity.class).stream()
                    .filter(g -> workflow.id().equals(workflowGraph.workflowOf(g.id()).orElse(null)))
                    .toList();
            var definition = io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                    .EventConductorWorkflowDefinition.runnable(workflow, gateways, this::formIdOfPage,
                            io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                                    .EventConductorWorkflowDefinition.topicPrefix(project.name(), workflow.name()),
                            runtime);
            // every event it starts on or waits for, on the topic its publisher sends it to
            var events = new java.util.ArrayList<String>();
            if (workflow.triggerEvent() != null) events.add(workflow.triggerEvent());
            if (workflow.steps() != null) workflow.steps().stream()
                    .filter(st -> st.completionEventName() != null && st.targetUseCaseId() == null && st.roleId() == null)
                    .forEach(st -> events.add(st.completionEventName()));
            for (var event : events) {
                var topic = eventNamed(event).map(DomainEventEntity::topicName).filter(t -> t != null && !t.isBlank())
                        .or(() -> serviceEmitting(event).map(sv -> io.mateu.modux.modeldrivengenerator.application
                                .usecases.flow.expand.FlowExpander.topicOf(project.name(), sv.name(), event)))
                        .or(() -> integrationEventNamed(event).map(IntegrationEventEntity::topicName));
                if (topic.isPresent()) {
                    destinations.put(io.mateu.modux.modeldrivengenerator.application.usecases.workflow
                            .EventConductorWorkflowDefinition.destinationOf(event), topic.get());
                } else {
                    log.warn("workflow '{}' waits for event '{}', which is not published to any topic: publish it"
                            + " (a flow that emits it, or publishAsIntegrationEvent)", workflow.name(), event);
                }
            }
            Map<String, Object> model = new HashMap<>();
            model.put("definition", toPrettyJson(definition));
            mounted.append(model.get("definition"));
            createFile(project.outputPath(), model, "workflow-definition-json.ftl",
                    "procesos/workflows/" + capitalize(workflow.name()) + ".workflow.json");
            // the forms of its human steps, for the forms app the worklist lives in
            if (workflow.steps() != null) {
                for (var st : workflow.steps()) {
                    if (st.roleId() == null || st.formPageId() == null) continue;
                    var page = repository.findById(st.formPageId(), PageEntity.class).orElse(null);
                    if (page == null) continue;
                    createDir(project.outputPath(), "procesos/forms");
                    mounted.append(toPrettyJson(formDefinitionOf(page)));
                    createFile(project.outputPath(), Map.of("definition", toPrettyJson(formDefinitionOf(page))),
                            "workflow-definition-json.ftl", "procesos/forms/"
                                    + capitalize(page.name().replaceAll("[^a-zA-Z0-9]", "")) + ".form.json");
                    humanTasks = true;
                }
            }
        }

        Map<String, Object> runtimeModel = new HashMap<>();
        runtimeModel.put("project", projectToMap(project));
        runtimeModel.put("connections", List.copyOf(connections.values()));
        runtimeModel.put("destinations", destinations.entrySet().stream()
                .map(e -> Map.of("name", e.getKey(), "topic", e.getValue())).toList());
        createDir(project.outputPath(), "procesos/config");
        createFile(project.outputPath(), runtimeModel, "procesos-config.ftl", "procesos/config/application.yaml");
        runtimeModel.put("image", EVENTCONDUCTOR_IMAGE);
        // the definitions are mounted files: a change to them would not restart the engine, so the
        // compose carries their hash and a different one recreates the container
        mounted.append(toPrettyJson(runtimeModel.get("connections"))).append(toPrettyJson(runtimeModel.get("destinations")));
        runtimeModel.put("definitionsHash", sha256(mounted.toString()).substring(0, 16));
        if (humanTasks) runtimeModel.put("formsImage", EVENTCONDUCTOR_FORMS_IMAGE);
        return runtimeModel;
    }

    /** The service whose context declares the event (and so publishes it). */
    /**
     * Whether an event comes from outside the system: no module of a service of this project emits
     * it (an external system's, imported). Its messages arrive unsigned; every other one must carry
     * a valid signature of a service of the system.
     */
    private boolean eventFromOutside(ProjectEntity project, DomainEventEntity event) {
        return effectiveServices(project).stream().noneMatch(sv -> deployedUnits(sv).stream()
                .anyMatch(bc -> bc.domainEventIds() != null && bc.domainEventIds().stream()
                        .anyMatch(id -> id.equals(event.id()) || repository.findById(id, DomainEventEntity.class)
                                .map(e -> event.name() != null && event.name().equals(e.name())).orElse(false))));
    }

    private java.util.Optional<ServiceEntity> serviceEmitting(String eventName) {
        for (var sv : repository.findAllOfType(ServiceEntity.class)) {
            for (var bc : deployedUnits(sv)) {
                if (bc.domainEventIds() != null && bc.domainEventIds().stream()
                        .map(id -> repository.findById(id, DomainEventEntity.class).orElse(null))
                        .anyMatch(e -> e != null && eventName.equals(e.name()))) {
                    return java.util.Optional.of(sv);
                }
            }
        }
        return java.util.Optional.empty();
    }

    private static String sha256(String text) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether a workflow has a person's task: then the system runs the forms app and its worklist. */
    private boolean hasHumanTasks() {
        return repository.findAllOfType(WorkflowEntity.class).stream()
                .filter(workflow -> inScope(workflow.id()))
                .filter(workflow -> homeContextOf(workflow) != null)
                .flatMap(wf -> wf.steps() == null ? java.util.stream.Stream.<WorkflowStepEntity>empty() : wf.steps().stream())
                .anyMatch(st -> st.roleId() != null && st.formPageId() != null);
    }

    /** The domain event with that name: the materialized one (with its topic) when there are several. */
    /**
     * An event a workflow starts on or waits for leaves its service: the workflow engine is another
     * process. So it travels as an integration event — by the publisher that writes to the topic the
     * engine (and any notification of it) listens on — unless the model already says so. Transient:
     * the store is reloaded after generation.
     */
    private void materializeWorkflowEvents() {
        var project = repository.findAllOfType(ProjectEntity.class).stream().findFirst().orElse(null);
        if (project == null) return;
        var names = new java.util.LinkedHashSet<String>();
        for (var workflow : repository.findAllOfType(WorkflowEntity.class)) {
            if (workflow.triggerEvent() != null && !workflow.triggerEvent().isBlank()) names.add(workflow.triggerEvent());
            if (workflow.steps() != null) workflow.steps().stream()
                    .filter(st -> st.completionEventName() != null && st.targetUseCaseId() == null && st.roleId() == null)
                    .forEach(st -> names.add(st.completionEventName()));
        }
        for (var name : names) {
            if (repository.findAllOfType(IntegrationEventEntity.class).stream().anyMatch(ie -> name.equals(ie.name()))) continue;
            var event = eventNamed(name).orElse(null);
            var service = serviceEmitting(name).orElse(null);
            if (event == null || service == null) continue;
            var boundedContext = repository.findAllOfType(BoundedContextEntity.class).stream()
                    .filter(bc -> bc.domainEventIds() != null && bc.domainEventIds().contains(event.id()))
                    .findFirst().orElse(null);
            if (boundedContext == null) continue;
            var topic = event.topicName() != null && !event.topicName().isBlank() ? event.topicName()
                    : io.mateu.modux.modeldrivengenerator.application.usecases.flow.expand.FlowExpander
                            .topicOf(project.name(), service.name(), name);
            repository.putTransient(new IntegrationEventEntity("ie-wf-" + event.id(), name, boundedContext.id(), null,
                    event.id(), event.modelId(), topic, null, null,
                    io.mateu.modux.modeldrivengenerator.domain.aggregates.integrationevent.vo.IntegrationEventSerializationFormat.JSON,
                    io.mateu.modux.modeldrivengenerator.domain.aggregates.integrationevent.vo.IntegrationEventCompressionType.NONE,
                    true, topic + ".dlq", 5, "v1", null, true, null));
        }
    }

    private java.util.Optional<DomainEventEntity> eventNamed(String name) {
        return repository.findAllOfType(DomainEventEntity.class).stream()
                .filter(e -> name.equals(e.name()))
                .sorted(java.util.Comparator.comparing((DomainEventEntity e) -> e.topicName() == null || e.topicName().isBlank()))
                .findFirst();
    }

    /** The fields of what a list of an event holds: {@code lineas}, or {@code pedido.lineas}. */
    private List<String> elementFieldsOf(String eventName, String items) {
        var modelId = eventNamed(eventName).map(DomainEventEntity::modelId)
                .or(() -> integrationEventNamed(eventName).map(IntegrationEventEntity::payloadModelId)).orElse(null);
        for (var name : items.split("\\.")) {
            modelId = fieldsOf(modelId).stream().filter(f -> f.name().equals(name)).map(ModelFieldEntity::modelId)
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
        return fieldsOf(modelId).stream().map(ModelFieldEntity::name).toList();
    }

    /** An event that carries its own wire configuration, so it gets a publisher of its own. */
    private boolean publishesItself(DomainEventEntity event) {
        return event.publishAsIntegrationEvent() && !blank(event.topicName()) && repository.findAllOfType(BoundedContextEntity.class).stream()
                .anyMatch(bc -> bc.domainEventIds() != null && bc.domainEventIds().contains(event.id()));
    }

    /** Whether an event goes out through a generated publisher: it is an integration event, or there is one of its name. */
    private boolean hasPublisher(DomainEventEntity event) {
        return publishesItself(event) || repository.findAllOfType(IntegrationEventEntity.class).stream().anyMatch(i -> event.name().equals(i.name()));
    }

    /**
     * The topic an event is written to, whoever writes it and whoever listens: its publisher's, the one
     * it says, or its own name.
     */
    private String topicWrittenFor(DomainEventEntity event) {
        if (publishesItself(event)) return event.topicName();
        return integrationEventNamed(event.name()).map(IntegrationEventEntity::topicName)
                .orElseGet(() -> !blank(event.topicName()) ? event.topicName() : event.name().toLowerCase().replaceAll("[^a-z0-9]", "-"));
    }

    /** The model of what is sent: an integration event may say less than the domain one. */
    private String payloadModelOf(DomainEventEntity event) {
        if (publishesItself(event)) return !blank(event.integrationModelId()) ? event.integrationModelId() : event.modelId();
        return repository.findAllOfType(IntegrationEventEntity.class).stream().filter(i -> event.name().equals(i.name()) && !blank(i.payloadModelId()))
                .map(IntegrationEventEntity::payloadModelId).findFirst().orElse(event.modelId());
    }

    /** The integration event with that name and a topic: what an aggregation publishes, or somebody else. */
    private java.util.Optional<IntegrationEventEntity> integrationEventNamed(String name) {
        return repository.findAllOfType(IntegrationEventEntity.class).stream()
                .filter(e -> name.equals(e.name()) && e.topicName() != null && !e.topicName().isBlank())
                .findFirst();
    }

    private void generateCiWorkflow(ProjectEntity project) {
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        if (catalogApp) model.put("catalogApp", CATALOG_APP);
        // the checks of the generated CI and the files they run with (.modux/quality, .spectral.yaml,
        // .gitleaks.toml): every check unless the deployment leaves it out
        var checksOff = repository.findById(DeploymentEntity.idFor(project.id()), DeploymentEntity.class)
                .map(DeploymentEntity::ciChecksOff).orElse(List.of());
        GeneratedCi.unknown(checksOff).forEach(id ->
                log.warn("ciChecksOff names no CI check: {} (the checks: {})", id, GeneratedCi.CHECKS));
        model.put("ci", GeneratedCi.model(checksOff));
        var projectDirs = new ArrayList<String>();
        project.serviceIds().forEach(id -> repository.findById(id, ServiceEntity.class)
                .ifPresent(svc -> projectDirs.add(svc.name().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "-"))));
        if (catalogApp) projectDirs.add(CATALOG_APP);
        model.put("projectDirs", projectDirs);
        createFile(project.outputPath(), model, "ci-workflow.ftl", ".github/workflows/ci.yml");
        GeneratedCi.FILES.forEach((resource, path) -> {
            copyClasspathResource("/quality/" + resource, project.outputPath() + "/" + path);
            recordGenerated(new File(project.outputPath() + "/" + path));
        });
    }

    private void generateTerraform(ProjectEntity project) {
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        // The declared URLs become DNS records (Cloudflare) pointing at the cluster ingress.
        model.put("dnsRecords", effectiveServices(project).stream()
                .flatMap(sv -> ingressUrls(sv).stream())
                .map(u -> u.get("host"))
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList());
        createFile(project.outputPath(), model, "terraform-main.ftl", "terraform/main.tf");
    }

    /**
     * What a use case's page shows when it went well: the label of what it returned, or — when it
     * returns nothing that is told in words — that it is done, in the project's language.
     */
    private String successTextOf(ProjectEntity project, UseCaseEntity uc) {
        var output = uc.outputModelId() == null || uc.outputModelId().isBlank() ? null
                : repository.findById(uc.outputModelId(), ModelEntity.class).orElse(null);
        if (output != null && output.fields() != null) {
            var told = output.fields().stream()
                    .filter(f -> f.stereotype() == null
                            || !List.of("html", "richText", "markdown").contains(String.valueOf(f.stereotype())))
                    .toList();
            // a list is counted only when there is nothing else to tell
            var first = told.stream().filter(f -> f.type() != FieldDataType.array).findFirst()
                    .or(() -> told.stream().findFirst());
            if (first.isPresent()) {
                var f = first.get();
                return (f.label() != null && !f.label().isBlank() ? f.label() : capitalize(f.name())) + ":";
            }
        }
        return (uc.title() != null && !uc.title().isBlank() ? uc.title() : toTypeName(uc.name()))
                + (speaksSpanish(project) ? ": hecho" : ": done");
    }

    /**
     * The e2e module: a Playwright suite that drives the generated apps AS A USER —
     * form login with the scaffold credentials (the in-memory users are roleId/roleId),
     * opens every exposed use-case page from its menu entry, fills its form with
     * type-appropriate sample values and submits it, and opens every CRUD listing.
     * Everything (credentials, menus, pages, fields, types) comes from the model.
     */
    private void generateE2e(ProjectEntity project) {
        var services = effectiveServices(project);
        var serviceIds = services.stream().map(ServiceEntity::id).collect(java.util.stream.Collectors.toSet());
        var roles = whoSignsIn();
        var apps = repository.findAllOfType(UiAdapterEntity.class).stream()
                .filter(a -> a.serviceId() != null && serviceIds.contains(a.serviceId()))
                .map(a -> {
                    var service = services.stream().filter(s -> s.id().equals(a.serviceId())).findFirst().orElseThrow();
                    var role = roles.stream()
                            .filter(r -> r.uiAdapterIds() != null && r.uiAdapterIds().contains(a.id()))
                            .findFirst()
                            .orElse(roles.stream().findFirst().orElse(null));
                    var useCasePages = new java.util.ArrayList<Map<String, Object>>();
                    var crudLabels = new java.util.ArrayList<String>();
                    for (var item : flattenMenu(a.menuItems())) {
                        if (item.useCaseId() != null && !item.useCaseId().isBlank()) {
                            repository.findById(item.useCaseId(), UseCaseEntity.class)
                                    .filter(uc -> uc.exposedAsUi())
                                    .ifPresent(uc -> {
                                        var fields = new java.util.ArrayList<Map<String, Object>>();
                                        if (uc.inputModelId() != null && !uc.inputModelId().isBlank()) {
                                            var inputModel = repository.findById(uc.inputModelId(), ModelEntity.class).orElse(null);
                                            if (inputModel != null && inputModel.fields() != null) {
                                                var fieldIndex = new java.util.concurrent.atomic.AtomicInteger();
                                                inputModel.fields().stream().filter(ModelFieldEntity::basicType)
                                                        .forEach(f -> fields.add(Map.of(
                                                                "name", f.name(),
                                                                "label", f.label() != null && !f.label().isBlank() ? f.label() : f.name(),
                                                                "type", mapFieldDataType(f.type()),
                                                                "sample", e2eSampleValue(mapFieldDataType(f.type()),
                                                                        fieldIndex.getAndIncrement()))));
                                            }
                                        }
                                        useCasePages.add(Map.of(
                                                // Same label the rendered menu shows: the Home's menu field
                                                // name comes from fieldNameFromLabel(item.label) and Mateu
                                                // humanizes it (parentheses and symbols do not survive).
                                                "menuLabel", humanizeUcName(fieldNameFromLabel(
                                                        item.label() != null ? item.label() : uc.name(), "")),
                                                "title", uc.title() != null && !uc.title().isBlank() ? uc.title() : uc.name(),
                                                "buttonLabel", humanizeUcName(uc.name()),
                                                // What the page says when it went well (usecase-page.ftl): the e2e
                                                // waits for exactly that text, so a backend failure turns the test RED.
                                                "successMessage",
                                                    successTextOf(project, uc),
                                                "methodName", toTypeName(uc.name()).substring(0, 1).toLowerCase()
                                                        + toTypeName(uc.name()).substring(1),
                                                "fields", fields));
                                    });
                        } else if (item.aggregateId() != null && !item.aggregateId().isBlank() && item.label() != null) {
                            crudLabels.add(item.label());
                        }
                    }
                    return (Object) Map.of(
                            "name", serviceName(service),
                            "title", a.title() != null && !a.title().isBlank() ? a.title() : a.name(),
                            "path", a.path() != null && !a.path().isBlank() ? a.path() : "/",
                            "port", service.port() != null ? service.port() : 8080,
                            "username", role != null ? role.id() : "operador",
                            // the scaffold user's password is the machine's (.env), read by the suite at run time
                            "password", rolePasswordEnv(role != null && role.name() != null ? role.name() : "operador"),
                            "useCasePages", useCasePages,
                            "crudLabels", crudLabels);
                })
                .toList();
        if (apps.isEmpty()) return;
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("apps", apps);
        idpFor(project).ifPresent(idp -> model.put("idp", idp));
        model.put("shells", repository.findAllOfType(UiShellEntity.class).stream()
                .filter(sh -> sh.serviceIds() != null && sh.serviceIds().stream().anyMatch(serviceIds::contains))
                .map(sh -> Map.of(
                        "slug", sh.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"),
                        "title", sh.title() != null && !sh.title().isBlank() ? sh.title() : sh.name()))
                .toList());
        var e2eDir = project.outputPath() + "/e2e";
        createDir(e2eDir, "src/test/java/e2e");
        createFile(e2eDir, model, "e2e-suite-pom.ftl", "pom.xml");
        createFile(e2eDir, model, "e2e-suite-base.ftl", "src/test/java/e2e/BaseE2eTest.java");
        createFile(e2eDir, model, "e2e-suite-apps.ftl", "src/test/java/e2e/AppsE2eTest.java");
    }

    /** A deterministic sample value for an e2e form field, by its resolved primitive type.
     * The index spreads same-type fields (two dates in a form must not collide: a checkout
     * needs to come after the check-in). */
    private String e2eSampleValue(String primitiveType, int fieldIndex) {
        return switch (primitiveType == null ? "string" : primitiveType) {
            case "integer" -> String.valueOf(1 + fieldIndex);
            case "decimal" -> "12.5";
            case "bool" -> "true";
            // the vaadin date inputs parse the US-locale short format
            case "date" -> "8/" + (10 + fieldIndex) + "/2026";
            case "time" -> "10:30";
            case "datetime" -> "2026-01-01T10:30";
            case "email" -> "e2e@example.com";
            case "url" -> "https://example.com";
            default -> "texto-e2e";
        };
    }

    /** The button caption Mateu shows for a use case: its name humanized (camelCase → spaces). */
    static String humanizeUcName(String name) {
        if (name == null || name.isBlank()) return name;
        var spaced = name.replaceAll("([a-záéíóúñ0-9])([A-ZÁÉÍÓÚÑ])", "$1 $2");
        return spaced.substring(0, 1).toUpperCase() + spaced.substring(1);
    }

    /**
     * up.sh / down.sh: the generated system's local run loop — infra (postgres with the
     * per-service databases, kafka with the listeners the generated defaults expect,
     * keycloak when a uiShell exists) plus every service and shell, all on the model's
     * declared ports with zero overrides. Idempotent by construction.
     */
    /**
     * The base URL each service's outbound gateways get in a container network: a gateway aimed at
     * localhost:{port} of another service of the system goes to that service by name. Service
     * name → its MODUX_GATEWAY_*_BASEURL variables.
     */
    private Map<String, List<Map<String, String>>> outboundGatewayEnvs(List<ServiceEntity> services) {
        var gatewayEnvs = new HashMap<String, List<Map<String, String>>>();
        for (var svc : services) {
            var list = new java.util.ArrayList<Map<String, String>>();
            for (var gwId : svc.gatewayIds() != null ? svc.gatewayIds() : List.<String>of()) {
                var gw = repository.findById(gwId, GatewayEntity.class).orElse(null);
                if (gw == null) {
                    continue;
                }
                var url = gw.baseUrl() != null ? gw.baseUrl().trim() : "";
                var matcher = java.util.regex.Pattern.compile("^https?://localhost:(\\d+)$").matcher(url);
                if (matcher.matches()) {
                    var port = Integer.parseInt(matcher.group(1));
                    var target = services.stream()
                            .filter(s -> s.port() != null && s.port() == port)
                            .findFirst();
                    if (target.isPresent()) {
                        url = "http://" + serviceName(target.get()) + ":" + port;
                    }
                }
                list.add(Map.of(
                        "envName", "MODUX_GATEWAY_" + gw.name().toUpperCase().replaceAll("[^A-Z0-9]", "") + "_BASEURL",
                        "url", url));
            }
            if (!list.isEmpty()) {
                gatewayEnvs.put(svc.name(), list);
            }
        }
        return gatewayEnvs;
    }

    /**
     * What `mvn modux:deploy` needs: an image per runnable (services, API gateway, shells) and, per
     * environment of the model that runs on Kubernetes, its complete manifest
     * ({@code deploy/k8s/{env}.yaml}: Postgres and Kafka in the namespace, the runnables, probes and
     * an Ingress for its URLs). {@code deploy/targets.json} tells the plugin what to build, where
     * to send it and which hosts to point the DNS at. The local Docker target is the compose file.
     */
    @SneakyThrows
    private void generateDeployment(ProjectEntity project) {
        var projectSlug = project.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
        var services = effectiveServices(project);
        var serviceIds = services.stream().map(ServiceEntity::id).collect(java.util.stream.Collectors.toSet());
        var shells = repository.findAllOfType(UiShellEntity.class).stream()
                .filter(sh -> sh.serviceIds() != null && sh.serviceIds().stream().anyMatch(serviceIds::contains))
                .toList();
        var deployment = repository.findById(DeploymentEntity.idFor(project.id()), DeploymentEntity.class).orElse(null);

        // the runnables, each one an image built from its own directory
        var runnables = new ArrayList<Map<String, Object>>();
        for (var sv : services) {
            var slug = serviceName(sv).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
            Map<String, Object> r = new HashMap<>();
            r.put("name", slug);
            r.put("dir", serviceName(sv));
            r.put("port", sv.port() != null ? sv.port() : 8080);
            r.put("kind", "service");
            r.put("title", sv.name());
            r.put("db", sv.name().toLowerCase().replace(" ", "_"));
            r.put("serviceId", sv.id());
            r.put("outboxEncrypted", sv.outboxEncryptionEnabled());
            r.put("kafkaEncrypted", sv.kafkaEncryptionEnabled());
            r.put("gatewayEnvs", outboundGatewayEnvs(services).getOrDefault(sv.name(), List.of()));
            r.put("contentStores", contentSupport.storesOf(deployedUnits(sv)));
            runnables.add(r);
        }
        if (catalogApp) {
            runnables.add(new HashMap<>(Map.of("name", CATALOG_APP, "dir", CATALOG_APP, "port", CATALOG_APP_PORT, "kind", "catalog")));
        }
        if (!shells.isEmpty()) {
            runnables.add(new HashMap<>(Map.of("name", "gateway", "dir", "gateway", "port", 8088, "kind", "gateway")));
            for (var sh : shells) {
                var slug = sh.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
                runnables.add(new HashMap<>(Map.of("name", slug, "dir", slug, "port", 8100, "kind", "shell", "shellId", sh.id(), "title", sh.name())));
                Map<String, Object> m = new HashMap<>();
                m.put("jar", "target/*.jar");
                m.put("title", sh.name());
                createFile(project.outputPath() + "/" + slug, m, "runnable-dockerfile.ftl", "Dockerfile");
            }
        } else if (localPermissions()) {
            // the gateway that checks the permissions is the front door, with a shell or without one
            runnables.add(new HashMap<>(Map.of("name", "gateway", "dir", "gateway", "port", 8088, "kind", "gateway")));
        }
        if (runnables.stream().anyMatch(r -> "gateway".equals(r.get("kind")))) {
            createFile(project.outputPath() + "/gateway", Map.of("jar", "target/*.jar", "title", "API gateway"), "runnable-dockerfile.ftl", "Dockerfile");
        }

        var targets = new ArrayList<Map<String, Object>>();
        var drawn = new ArrayList<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.Environment>();
        // the local Docker target is always there: the compose file next to up.sh
        // its own Compose project and what it exposes, so the deploy names the right stack and URLs
        var composeProject = composeProjectName(project.id());
        var localUrls = localUrls(services, !shells.isEmpty());
        targets.add(new HashMap<>(Map.of("name", "local", "target", "DOCKER", "compose", "docker-compose.yml",
                "composeProject", composeProject, "urls", localUrls)));
        var environments = deployment != null && deployment.environments() != null
                ? deployment.environments() : List.<ProjectEnvironmentConfigEntity>of();
        for (var env : environments) {
            if (env.environment() == null) continue;
            var target = env.deployTarget() != null && !env.deployTarget().isBlank() ? env.deployTarget().toUpperCase()
                    : (env.kubernetesContext() != null && !env.kubernetesContext().isBlank() ? "KUBERNETES" : "DOCKER");
            var envName = env.environment().toLowerCase();
            if (!"KUBERNETES".equals(target)) {
                targets.add(new HashMap<>(Map.of("name", envName, "target", "DOCKER", "compose", "docker-compose.yml",
                        "composeProject", composeProject, "urls", localUrls)));
                continue;
            }
            var registry = env.imageRegistry() != null && !env.imageRegistry().isBlank() ? env.imageRegistry()
                    : deployment.dockerRegistry();
            var namespace = env.kubernetesNamespace() != null && !env.kubernetesNamespace().isBlank()
                    ? env.kubernetesNamespace() : projectSlug + "-" + envName;
            var domain = env.ingressDomain() != null && !env.ingressDomain().isBlank() ? env.ingressDomain().trim() : null;
            var envRunnables = new ArrayList<Map<String, Object>>();
            var allHosts = new java.util.LinkedHashSet<String>();
            for (var r : runnables) {
                // the manifests of a gateway without a shell are not generated yet (own-permissions.md says so)
                if (shells.isEmpty() && "gateway".equals(r.get("kind"))) continue;
                var er = new HashMap<String, Object>(r);
                var image = (registry != null && !registry.isBlank() ? registry.replaceAll("/+$", "") + "/" : "")
                        + projectSlug + "-" + r.get("name");
                er.put("image", image);
                var hosts = new ArrayList<String>();
                if ("service".equals(r.get("kind"))) {
                    var sv = services.stream().filter(x -> x.id().equals(r.get("serviceId"))).findFirst().orElseThrow();
                    for (var id : sv.urlIds() == null ? List.<String>of() : sv.urlIds()) {
                        repository.findById(id, UrlEntity.class)
                                .filter(u -> urlApplies(u, env.environment(), domain))
                                .map(this::hostOf).ifPresent(hosts::add);
                    }
                    // a system without a shell is reached through its services
                    if (hosts.isEmpty() && shells.isEmpty() && domain != null) hosts.add(r.get("name") + "." + domain);
                } else if ("catalog".equals(r.get("kind"))) {
                    // with a shell, the catalogue is one of its menus (through the gateway); without one, a host of its own
                    if (shells.isEmpty() && domain != null) hosts.add(r.get("name") + "." + domain);
                } else if ("shell".equals(r.get("kind"))) {
                    // the shell is the front door, entered through the API gateway
                    var sh = shells.stream().filter(x -> x.id().equals(r.get("shellId"))).findFirst().orElseThrow();
                    var declared = sh.url() == null || sh.url().isBlank() ? null
                            : hostOf(UrlEntity.builder().url(sh.url()).build());
                    if (declared != null && (domain == null || declared.equals(domain) || declared.endsWith("." + domain))) {
                        hosts.add(declared);
                    } else if (domain != null) {
                        hosts.add(r.get("name") + "." + domain);
                    }
                }
                er.put("hosts", hosts);
                allHosts.addAll(hosts);
                envRunnables.add(er);
            }
            // the shell's hosts are served by the gateway
            var shellHosts = envRunnables.stream().filter(r -> "shell".equals(r.get("kind")))
                    .flatMap(r -> asList(r.get("hosts")).stream()).toList();
            envRunnables.stream().filter(r -> "gateway".equals(r.get("kind"))).forEach(r -> r.put("hosts", shellHosts));
            envRunnables.stream().filter(r -> "shell".equals(r.get("kind"))).forEach(r -> r.put("hosts", List.of()));

            Map<String, Object> model = new HashMap<>();
            model.put("project", projectToMap(project));
            model.put("projectSlug", projectSlug);
            model.put("namespace", namespace);
            model.put("runnables", envRunnables);
            model.put("databases", runnables.stream().filter(r -> r.get("db") != null).map(r -> r.get("db")).toList());
            model.put("ingressClass", env.ingressClassName() != null && !env.ingressClassName().isBlank() ? env.ingressClassName() : "nginx");
            model.put("tls", env.ingressTlsEnabled() == null || env.ingressTlsEnabled());
            model.put("certIssuer", env.certIssuer() != null && !env.certIssuer().isBlank() ? env.certIssuer() : null);
            model.put("externalUrls", externalUrls(project).stream()
                    .map(e -> Map.of("envName", e.getKey(), "url", e.getValue())).toList());
            model.put("externalJdbcEnvs", externalJdbcEnvs());
            var contentStores = contentSupport.storesIn(env, contentStoresOf(project), projectSlug);
            model.put("contentStores", contentStores);
            model.put("avro", usesAvro(project));
            model.put("schemaRegistryUrl", env.schemaRegistryUrl() == null || env.schemaRegistryUrl().isBlank() ? null : env.schemaRegistryUrl());
            var backup = backupModel(env.backup(), projectSlug, envName, contentStores);
            if (backup != null) {
                model.put("backup", backup);
                model.put("environment", envName);
                model.put("context", env.kubernetesContext());
                model.put("services", runnables.stream().filter(r -> "service".equals(r.get("kind"))).map(r -> r.get("name")).toList());
                createFile(project.outputPath(), model, "deploy-backup-sh.ftl", "deploy/backup-" + envName + ".sh");
                new File(project.outputPath(), "deploy/backup-" + envName + ".sh").setExecutable(true);
            }
            // the scaffold users' passwords (roles, no identity provider): keys of the namespace's Secret,
            // made up once by `mvn modux:deploy`
            var userPasswords = idpFor(project).isPresent() ? List.<Map<String, Object>>of()
                    : whoSignsIn().stream()
                            .filter(r -> inProject(r.projectId(), project)).map(RoleEntity::name)
                            .map(GenerateCodeUseCase::rolePasswordEnv).distinct().sorted()
                            .map(env2 -> Map.<String, Object>of("env", env2, "key", env2.toLowerCase(java.util.Locale.ROOT).replace('_', '-')))
                            .toList();
            model.put("userPasswords", userPasswords);
            model.put("usesBroker", usesBroker(project));
            createFile(project.outputPath(), model, "deploy-k8s.ftl", "deploy/k8s/" + envName + ".yaml");
            drawn.add(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.Environment(env.environment(), env.kubernetesContext(), namespace,
                    envRunnables.stream().map(GenerateCodeUseCase::containerOf).toList(), !asList(model.get("databases")).isEmpty(),
                    (boolean) model.get("usesBroker"), (boolean) model.get("avro"), (String) model.get("schemaRegistryUrl"),
                    contentStores.stream().map(c -> new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.Store((String) c.get("name"), (boolean) c.get("deployed"))).toList(),
                    backup == null ? null : (String) backup.get("bucket")));

            Map<String, Object> t = new HashMap<>();
            t.put("name", envName);
            t.put("target", "KUBERNETES");
            t.put("manifest", "deploy/k8s/" + envName + ".yaml");
            t.put("context", env.kubernetesContext());
            t.put("namespace", namespace);
            t.put("registry", registry);
            t.put("dbSecret", projectSlug + "-db");
            // keys the Secret must hold besides the database's and the login's: made up once, random
            t.put("secretKeys", userPasswords.stream().map(u -> u.get("key")).toList());
            // the keys of the content stores: the installed one's are made up on the first deploy, a
            // provider's have to be there
            if (contentStores.stream().anyMatch(c -> (boolean) c.get("deployed"))) t.put("contentSecret", projectSlug + "-content");
            t.put("providedContentSecrets", contentStores.stream().filter(c -> !(boolean) c.get("deployed"))
                    .map(c -> projectSlug + "-content-" + c.get("name")).toList());
            // the outbox keys are never made up here: losing them would lose what is pending
            t.put("keyringSecrets", envRunnables.stream().filter(r -> Boolean.TRUE.equals(r.get("outboxEncrypted")))
                    .map(r -> r.get("name") + "-outbox-keyring").toList());
            // the broker this manifest installs has no TLS, which protected Kafka requires outside this machine
            t.put("kafkaTlsServices", envRunnables.stream().filter(r -> Boolean.TRUE.equals(r.get("kafkaEncrypted")))
                    .map(r -> r.get("name")).toList());
            if (backup != null) t.put("backupSecret", projectSlug + "-backup");
            t.put("dnsProvider", env.dnsProvider());
            t.put("hosts", new ArrayList<>(allHosts));
            t.put("images", envRunnables.stream().map(r -> Map.of(
                    "name", r.get("name"), "dir", r.get("dir"), "image", r.get("image"))).toList());
            targets.add(t);
        }
        Map<String, Object> model = new HashMap<>();
        model.put("json", toPrettyJson(Map.of("project", projectSlug,
                        // who modux's marks in a DNS zone belong to; a digest, because a zone is public
                        "dnsOwner", dnsOwner(project),
                        "domains", domainsOf(project),
                        "builds", runnables.stream().map(r -> r.get("dir")).toList(),
                        "targets", targets)));
        createFile(project.outputPath(), model, "deploy-targets.ftl", "deploy/targets.json");

        var people = new HashMap<String, java.util.Set<String>>();
        for (var sv : services) {
            var roles = deployedUnits(sv).stream().flatMap(bc -> (bc.useCaseIds() == null ? List.<String>of() : bc.useCaseIds()).stream())
                    .flatMap(id -> repository.findById(id, UseCaseEntity.class).stream()).flatMap(u -> u.allowedRoles() == null ? java.util.stream.Stream.<String>empty() : u.allowedRoles().stream())
                    // whoever is not a person
                    .filter(r -> !"SYSTEM".equals(r))
                    .collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new));
            people.put(sv.name(), roles);
        }
        createFile(project.outputPath(), Map.of("definition", io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.render(new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.System(
                        project.name(), runnables.stream().map(GenerateCodeUseCase::containerOf).toList(), !services.isEmpty(), usesBroker(project),
                        dependencies, people, drawn))), "workflow-definition-json.ftl", io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.FILE);
    }

    /** Who uses whom, as the catalogue of this generation tells it. */
    private List<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalog.Dependency> dependencies = List.of();

    private static io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.Container containerOf(Map<String, Object> runnable) {
        return new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument.Container((String) runnable.get("name"), (String) runnable.get("kind"),
                (String) runnable.getOrDefault("title", "gateway".equals(runnable.get("kind")) ? "API gateway" : "Catalogue"),
                runnable.get("hosts") instanceof List<?> hosts ? hosts.stream().map(String::valueOf).toList() : List.of());
    }

    /** Where the copies of an environment go and when; null when it does not say where, or has nothing to copy. */
    private static Map<String, Object> backupModel(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BackupEntity backup,
            String projectSlug, String envName, List<Map<String, Object>> contentStores) {
        if (backup == null || !backup.usable()) return null;
        var schedule = blank(backup.schedule()) ? "0 3 * * *" : backup.schedule().trim();
        Map<String, Object> m = new HashMap<>();
        m.put("bucket", backup.bucket().trim());
        if (!blank(backup.endpoint())) m.put("endpoint", backup.endpoint().trim());
        m.put("region", blank(backup.region()) ? "us-east-1" : backup.region().trim());
        m.put("folder", blank(backup.folder()) ? projectSlug + "/" + envName : backup.folder().trim().replaceAll("^/+|/+$", ""));
        m.put("schedule", schedule);
        m.put("keepDays", backup.keepDays() == null ? 30 : backup.keepDays());
        m.put("checkSchedule", blank(backup.checkSchedule()) ? "0 5 * * 0" : backup.checkSchedule().trim());
        // a copy older than that is a sign that they have stopped being made
        var when = schedule.split("\\s+");
        m.put("maxAgeHours", when.length == 5 && (!"*".equals(when[2]) || !"*".equals(when[3])) ? 32 * 24
                : when.length == 5 && !"*".equals(when[4]) ? 8 * 24 : 48);
        m.put("stores", contentStores.stream().filter(c -> (boolean) c.get("deployed"))
                .map(c -> Map.of("name", c.get("name"), "bucket", c.get("bucket"))).toList());
        return m;
    }

    private static final java.util.regex.Pattern MESSAGING = java.util.regex.Pattern.compile(
            "StreamBridge|org\\.springframework\\.(kafka|messaging)|org\\.apache\\.kafka");

    /**
     * Whether anything in the system needs a message broker: the workflow engine, the capture of
     * changes, the schema registry, or the code of any service. The services' code is read as it was
     * just written, hand-written code included, instead of guessed from the model: a broker too many
     * costs memory, one missing loses messages.
     */
    private boolean usesBroker(ProjectEntity project) {
        if (usesAvro(project)) return true;
        if (currentManifest.keySet().stream().map(f -> f.replace('\\', '/'))
                .anyMatch(f -> f.startsWith("procesos/") || f.startsWith("cdc/"))) return true;
        for (var service : effectiveServices(project)) {
            var dir = Path.of(project.outputPath(), serviceName(service));
            if (!Files.isDirectory(dir)) continue;
            try (var files = Files.walk(dir)) {
                if (files.filter(f -> {
                    var path = dir.relativize(f).toString().replace('\\', '/');
                    return path.endsWith(".java") && path.contains("src/main/java/") && !path.contains("target/");
                }).filter(f -> !aboutToBeDeleted(f)).anyMatch(GenerateCodeUseCase::sendsOrReadsMessages)) return true;
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return false;
    }

    /** A file of the last run this one no longer writes: {@link #reportOrphanedGeneratedFiles} removes it at the end, unless edited. */
    private boolean aboutToBeDeleted(Path file) {
        var name = relPath(file.toFile());
        return generationScope == null && previousManifest.containsKey(name) && !currentManifest.containsKey(name)
                && previousManifest.get(name).equals(hashFile(file.toFile()));
    }

    private static boolean sendsOrReadsMessages(Path file) {
        try {
            return MESSAGING.matcher(Files.readString(file)).find();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static String dnsOwner(ProjectEntity project) {
        return java.util.UUID.nameUUIDFromBytes((project.id() + "|" + project.packageName())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString().replace("-", "").substring(0, 12);
    }

    /** The domains of the project, as {@code modux:dns} and the deploy read them. */
    private List<Map<String, Object>> domainsOf(ProjectEntity project) {
        return repository.findAllOfType(DomainEntity.class).stream()
                .filter(d -> d.name() != null && (d.projectId() == null || d.projectId().equals(project.id())))
                .map(d -> {
                    var map = new java.util.LinkedHashMap<String, Object>();
                    map.put("name", d.name());
                    if (d.provider() != null) map.put("provider", d.provider().name());
                    map.put("records", d.records().stream().filter(r -> r.type() != null && r.value() != null)
                            .map(r -> Map.of("name", r.name() == null || r.name().isBlank() ? "@" : r.name(),
                                    "type", r.type().name(), "value", r.value())).toList());
                    return (Map<String, Object>) map;
                }).toList();
    }

    /** A URL belongs to an environment when it names it, or names none and lives in its domain. */
    private static boolean urlApplies(UrlEntity url, String environment, String domain) {
        if (url.environment() != null && !url.environment().isBlank()) {
            return url.environment().equalsIgnoreCase(environment);
        }
        var host = hostOfStatic(url);
        return host != null && domain != null && (host.equals(domain) || host.endsWith("." + domain));
    }

    private String hostOf(UrlEntity url) {
        return hostOfStatic(url);
    }

    private static String hostOfStatic(UrlEntity url) {
        var raw = url.url() != null && !url.url().isBlank() ? url.url().trim() : (url.name() != null ? url.name().trim() : "");
        if (raw.isBlank()) return null;
        var withScheme = raw.matches("^[a-z][a-z0-9+.-]*://.*") ? raw : "https://" + raw;
        try {
            return java.net.URI.create(withScheme).getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** A keycloak on this machine: the one up.sh and the compose file start themselves. */
    static boolean isLocalIdp(Map<String, Object> idp) {
        var url = String.valueOf(idp.get("url"));
        return url.contains("://localhost") || url.contains("://127.0.0.1");
    }

    /**
     * One public keycloak client per app (and per adapter-less service), matching the
     * {@code @KeycloakSecured} clientIds the generated Homes carry.
     */
    private List<Map<String, Object>> keycloakAppClients(List<ServiceEntity> services) {
        var projectServiceIds = services.stream().map(ServiceEntity::id).collect(java.util.stream.Collectors.toSet());
        var appClients = new java.util.ArrayList<Map<String, Object>>();
        var servicesWithAdapter = new java.util.HashSet<String>();
        repository.findAllOfType(UiAdapterEntity.class).stream()
                .filter(a -> a.serviceId() != null && projectServiceIds.contains(a.serviceId()))
                .sorted(java.util.Comparator.comparing(UiAdapterEntity::name,
                        java.util.Comparator.nullsLast(String::compareTo)))
                .forEach(a -> {
                    servicesWithAdapter.add(a.serviceId());
                    var svc = services.stream()
                            .filter(s -> s.id().equals(a.serviceId())).findFirst().orElse(null);
                    var pathSlug = a.path() == null ? ""
                            : a.path().replaceFirst("^/", "").replaceAll("[^a-z0-9-]", "");
                    var clientId = !pathSlug.isBlank() ? pathSlug
                            : (svc != null ? svc.name() : a.name())
                                    .toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
                    appClients.add(Map.of("clientId", clientId, "serviceId", a.serviceId(),
                            "port", svc != null && svc.port() != null ? svc.port() : 8080));
                });
        services.stream()
                .filter(s -> !servicesWithAdapter.contains(s.id()))
                .forEach(s -> appClients.add(Map.of(
                        "clientId", s.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"),
                        "serviceId", s.id(),
                        "port", s.port() != null ? s.port() : 8080)));
        return appClients;
    }

    private void generateUpSh(ProjectEntity project) {
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        var services = effectiveServices(project);
        model.put("services", services.stream()
                .map(sv -> Map.of(
                        "name", serviceName(sv),
                        "port", sv.port() != null ? sv.port() : 8080,
                        "outboxEncrypted", sv.outboxEncryptionEnabled(),
                        "kafkaEncrypted", sv.kafkaEncryptionEnabled(),
                        "db", sv.name().toLowerCase().replace(" ", "_")))
                .toList());
        var projectServiceIds = services.stream().map(ServiceEntity::id)
                .collect(java.util.stream.Collectors.toSet());
        model.put("shells", repository.findAllOfType(UiShellEntity.class).stream()
                .filter(sh -> sh.serviceIds() != null && sh.serviceIds().stream().anyMatch(projectServiceIds::contains))
                .map(sh -> Map.of(
                        "slug", sh.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"),
                        "name", sh.name(),
                        "title", sh.title() != null && !sh.title().isBlank() ? sh.title() : sh.name()))
                .toList());
        // One public keycloak client per app (and per adapter-less service), matching the
        // @KeycloakSecured clientIds the generated Homes carry. Only when an IdP is chosen.
        var idp = idpFor(project);
        model.put("idp", idp.orElse(null));
        var appClients = idp.isPresent() ? keycloakAppClients(services) : List.<Map<String, Object>>of();
        model.put("appClients", appClients);
        // a local keycloak (the IdP's issuer is on localhost) comes with its realm: the model's
        // roles, one user per role and the clients of the shell and the apps — imported on start
        // by up.sh and by the compose file alike
        ownLocalProvider(project).ifPresent(i -> {
            model.put("idp", i);
            model.put("gatewayClient", gatewayClientOf(project));
            model.put("authorization", authorizationMap(project));
            model.put("secondFactor", Boolean.TRUE.equals(project.authorization().secondFactor()));
            // the invitations' language, until whoever runs it says another; the sign-in page follows the browser's
            model.put("realmLocale", blank(project.defaultLocale()) ? "en" : java.util.Locale.forLanguageTag(project.defaultLocale().trim()).getLanguage());
            createDir(project.outputPath(), "keycloak");
            createFile(project.outputPath(), model, "keycloak-realm-local-permissions.ftl", "keycloak/" + i.get("realm") + "-realm.json");
        });
        if (localPermissions() && blank(project.authorization().accessServiceId())) {
            // the realm is somebody else's: what to add to it, so that people sign in at this system's gateway
            model.put("gatewayClient", gatewayClientOf(project));
            model.put("authorization", authorizationMap(project));
            createFile(project.outputPath(), model, "keycloak-gateway-client.ftl", "keycloak/" + gatewayClientOf(project) + "-client.json");
        }
        model.put("frontDoor", localPermissions() && blank(project.authorization().externalGatewayJwksUrl()) || !((List<?>) model.get("shells")).isEmpty());
        idp.filter(GenerateCodeUseCase::isLocalIdp).ifPresent(i -> {
            var realm = new HashMap<String, Object>(model);
            realm.put("roles", whoSignsIn().stream()
                    .filter(r -> inProject(r.projectId(), project)).map(RoleEntity::name).sorted().toList());
            realm.put("hasShell", !((List<?>) model.get("shells")).isEmpty());
            // the system's agents are governed in Baton: its clients, to act on behalf of a person
            realm.put("baton", hasInternalAgents(project));
            realm.put("contents", !contentStoresOf(project).isEmpty());
            createDir(project.outputPath(), "keycloak");
            createFile(project.outputPath(), realm, "keycloak-realm.ftl", "keycloak/" + i.get("realm") + "-realm.json");
        });
        if (catalogApp) model.put("catalogApp", Map.of("dir", CATALOG_APP, "port", CATALOG_APP_PORT,
                "artifactId", catalogArtifactId(project)));
        model.put("contentStores", contentStoresOf(project));
        model.put("usesBroker", usesBroker(project));
        createFile(project.outputPath(), model, "up-sh.ftl", "up.sh");
        createFile(project.outputPath(), model, "down-sh.ftl", "down.sh");
        // run as ./up.sh, which is what their own output tells you
        new File(project.outputPath(), "up.sh").setExecutable(true);
        new File(project.outputPath(), "down.sh").setExecutable(true);
    }

    /**
     * The API gateway (Spring Cloud Gateway, webmvc): one front door for the shell and the
     * external channels. Routes come from the model — every service gets its /api border;
     * every app (uiAdapter) gets its micro-frontend routes (/_app → /app) and its natural
     * path (/app); everything else falls through to the shell.
     */
    private void generateApiGateway(ProjectEntity project) {
        var services = effectiveServices(project);
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("gatewayPort", 8088);
        // where each context serves its contents: a link in a screen or in a message comes in through here
        model.put("contents", services.stream().flatMap(sv -> deployedUnits(sv).stream()
                .filter(contentSupport::usedBy).map(bc -> Map.of("slug", boundedContextSlug(bc.name()),
                        "svc", serviceName(sv).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"),
                        "port", sv.port() != null ? sv.port() : 8080))).toList());
        model.put("shellPort", 8100);
        model.put("services", services.stream()
                .map(sv -> Map.of(
                        "name", serviceName(sv),
                        "slug", serviceName(sv).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"),
                        "port", sv.port() != null ? sv.port() : 8080))
                .toList());
        var portsByServiceId = services.stream().collect(java.util.stream.Collectors.toMap(
                ServiceEntity::id, sv -> sv.port() != null ? sv.port() : 8080));
        model.put("apps", repository.findAllOfType(UiAdapterEntity.class).stream()
                .filter(a -> a.serviceId() != null && portsByServiceId.containsKey(a.serviceId()))
                .filter(a -> a.path() != null && !a.path().isBlank())
                .sorted(java.util.Comparator.comparing(UiAdapterEntity::name,
                        java.util.Comparator.nullsLast(String::compareTo)))
                .map(a -> {
                    var slug = a.path().replaceFirst("^/", "").replaceAll("[^a-z0-9-]", "");
                    var svc = services.stream().filter(sv -> sv.id().equals(a.serviceId())).findFirst()
                            .map(sv -> serviceName(sv).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"))
                            .orElse(slug);
                    return Map.of(
                            "slug", slug,
                            "svc", svc,
                            "port", portsByServiceId.get(a.serviceId()));
                })
                .toList());
        if (catalogApp) {
            // the IDP catalogue, a remote app of the shell like any other: /_idp-catalog → its /idp-catalog
            var apps = new ArrayList<Object>((List<?>) model.get("apps"));
            apps.add(Map.of("slug", CATALOG_APP, "svc", CATALOG_APP, "port", CATALOG_APP_PORT));
            model.put("apps", apps);
        }
        var proxies = gatewayProxies(services);
        model.put("proxies", proxies);
        var gatewayDir = project.outputPath() + "/gateway";
        var packageDir = (project.packageName() + ".gateway").replace(".", "/");
        // the human tasks' worklist (EventConductor's forms app) under /_forms, with who is signed in
        model.put("forms", hasHumanTasks());
        if (hasHumanTasks()) {
            createFile(gatewayDir, model, "gateway-identity-bridge.ftl",
                    "src/main/java/" + packageDir + "/IdentityBridge.java");
        }
        if (hasLogin(project)) {
            // the services' sign-in throttle counts by the client the gateway saw, signed
            createFile(gatewayDir, model, "gateway-client-address.ftl", "src/main/java/" + packageDir + "/ClientAddress.java");
            // the browser's login travels through the gateway: a page of another site does not act with it
            var guardModel = new HashMap<String, Object>(model);
            guardModel.put("guardPackage", project.packageName() + ".gateway");
            guardModel.put("guardComponent", true);
            createFile(gatewayDir, guardModel, "cross-site-request-guard.ftl",
                    "src/main/java/" + packageDir + "/CrossSiteRequestGuard.java");
        }
        model.put("hasShell", repository.findAllOfType(UiShellEntity.class).stream().anyMatch(shell -> inProject(shell.projectId(), project)));
        if (localPermissions()) {
            model.put("authorization", authorizationMap(project));
            var byName = services.stream().collect(java.util.stream.Collectors.toMap(this::slugOf, s -> s, (a, b) -> a));
            var routes = new ArrayList<Map<String, Object>>();
            services.forEach(s -> routes.add(Map.of("path", "/api/" + slugOf(s) + "/**", "audience", audienceOf(s), "contexts", permissionContextsOf(s))));
            for (var app : (List<?>) model.get("apps")) {
                var slug = String.valueOf(((Map<?, ?>) app).get("slug"));
                var target = byName.get(String.valueOf(((Map<?, ?>) app).get("svc")));
                if (target == null) continue;
                for (var path : List.of("/_" + slug + "/**", "/" + slug + "/**")) {
                    routes.add(Map.of("path", path, "audience", audienceOf(target), "contexts", permissionContextsOf(target)));
                }
            }
            var mounted = (String) authorizationMap(project).get("administrationApp");
            if (mounted != null) for (var path : List.of("/_" + mounted + "/**", "/" + mounted + "/**")) {
                routes.add(Map.of("path", path, "audience", ACCESS, "contexts", List.of(ACCESS)));
            }
            for (var proxy : proxies) {
                var target = byName.get(String.valueOf(proxy.get("svc")).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"));
                if (target != null) routes.add(Map.of("path", proxy.get("path") + "/**", "audience", audienceOf(target), "contexts", permissionContextsOf(target)));
            }
            if (Boolean.FALSE.equals(model.get("hasShell"))) {
                // without a shell, the first service with screens answers at the root
                var withScreens = repository.findAllOfType(UiAdapterEntity.class).stream().filter(a -> inProject(a.projectId(), project))
                        .map(UiAdapterEntity::serviceId).collect(java.util.stream.Collectors.toSet());
                services.stream().filter(s -> withScreens.contains(s.id())).findFirst().ifPresent(s -> {
                    model.put("rootService", Map.of("slug", slugOf(s), "port", s.port() != null ? s.port() : 8080,
                            "home", repository.findAllOfType(UiAdapterEntity.class).stream().filter(a -> s.id().equals(a.serviceId()))
                                    .map(a -> a.path() == null ? "" : a.path()).sorted().findFirst().orElse("")));
                    routes.add(Map.of("path", "/**", "audience", audienceOf(s), "contexts", permissionContextsOf(s)));
                });
            }
            model.put("permissionRoutes", routes);
            model.put("gatewayClient", gatewayClientOf(project));
            var open = new ArrayList<Map<String, Object>>();
            for (var s : services) {
                var useCases = deployedUnits(s).stream().flatMap(bc -> bc.useCaseIds() == null ? java.util.stream.Stream.<String>empty() : bc.useCaseIds().stream())
                        .flatMap(id -> repository.findById(id, UseCaseEntity.class).stream()).filter(uc -> inScope(uc.id())).toList();
                for (var e : publicEndpoints(useCases)) {
                    var through = new HashMap<>(e);
                    through.put("path", "/api/" + slugOf(s) + e.get("path"));
                    open.add(through);
                }
            }
            model.put("publicEndpoints", open);
            createFile(gatewayDir, model, "gateway-local-permissions-security.ftl", "src/main/java/" + packageDir + "/SecurityConfig.java");
            var guardModel = new HashMap<String, Object>(model);
            guardModel.put("guardPackage", project.packageName() + ".gateway");
            guardModel.put("guardComponent", true);
            createFile(gatewayDir, guardModel, "cross-site-request-guard.ftl", "src/main/java/" + packageDir + "/CrossSiteRequestGuard.java");
        }
        createFile(gatewayDir, model, "gateway-pom.ftl", "pom.xml");
        createFile(gatewayDir, model, "gateway-application.ftl",
                "src/main/java/" + packageDir + "/ApiGatewayApplication.java");
        createFile(gatewayDir, model, "gateway-yaml.ftl", "src/main/resources/application.yaml");
        if (proxies.stream().anyMatch(p -> (int) p.get("ttl") > 0)) {
            // answers differ by the scope asked for, in the header the model names
            model.put("scopeHeader", scopeOf(project) != null ? scopeMap(scopeOf(project)).get("header") : "X-Scope");
            createFile(gatewayDir, model, "gateway-proxy-cache.ftl",
                    "src/main/java/" + packageDir + "/ProxyCacheFilter.java");
        }
    }

    /**
     * Every proxy that fronts an API some deployed service implements becomes a gateway route —
     * its public path to that service's REST — with the proxy's cache, when it declares one.
     */
    private List<Map<String, Object>> gatewayProxies(List<ServiceEntity> services) {
        var out = new java.util.ArrayList<Map<String, Object>>();
        for (var proxy : repository.findAllOfType(ProxyApiEntity.class)) {
            if (proxy.targetApiId() == null) continue;
            var api = repository.findById(proxy.targetApiId(), ApiEntity.class).orElse(null);
            if (api == null || api.implementedByBoundedContextIds() == null) continue;
            var service = services.stream()
                    .filter(sv -> deployedUnits(sv).stream().anyMatch(bc -> api.implementedByBoundedContextIds().contains(bc.id())))
                    .findFirst().orElse(null);
            if (service == null) continue;
            var slug = proxy.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-").replaceAll("^-|-$", "");
            var path = proxy.path() != null && !proxy.path().isBlank()
                    ? "/" + proxy.path().replaceAll("^/+|/+$", "") : "/public/" + slug;
            out.add(Map.of(
                    "slug", slug,
                    "name", proxy.name(),
                    "path", path,
                    "segments", path.split("/").length - 1,
                    "svc", serviceName(service).toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"),
                    "port", service.port() != null ? service.port() : 8080,
                    "ttl", proxy.cacheTtlSeconds() != null ? proxy.cacheTtlSeconds() : 0));
        }
        return out;
    }

    // ─── UI Shells ────────────────────────────────────────────────────────────

    private void generateUiShell(ProjectEntity project, UiShellEntity shell) {
        var shellSlug = shell.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
        var shellDir = project.outputPath() + "/" + shellSlug;
        var shellPackage = project.packageName() + "." + shell.name().toLowerCase().replaceAll("[^a-z0-9]", "");
        var shellClassName = toClassName(shell.name());
        var packageDir = shellPackage.replace(".", "/");

        createDir(shellDir, "");
        createDir(shellDir, "src/main/java/" + packageDir + "/infra/in/ui");
        createDir(shellDir, "src/main/java/" + packageDir + "/infra/config");
        createDir(shellDir, "src/main/resources/static/images");
        createDir(shellDir, "src/test/java");

        // The shell's @Logo/@FavIcon point here: the mateu logo when the model names none.
        copyClasspathResource("/static-assets/logo.svg",
                shellDir + "/src/main/resources/static/images/logo.svg");

        // resolve serviceIds → ServiceEntity maps (name + the app path its remote menu answers to)
        var resolvedServices = (shell.serviceIds() != null ? shell.serviceIds() : List.<String>of()).stream()
                .map(id -> repository.findById(id, ServiceEntity.class).orElse(null))
                .filter(s -> s != null)
                .map(s -> {
                    var map = new HashMap<String, Object>();
                    map.putAll(fromJson(toJson(s)));
                    var adapters = adaptersOf(s);
                    var appPath = adapters.stream()
                            .map(UiAdapterEntity::path)
                            .filter(p -> p != null && !p.isBlank())
                            .findFirst()
                            .orElse("/" + s.name().toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-"));
                    map.put("appPath", appPath);
                    // the gateway route of an app is /_{its path} (gateway-yaml): the remote menu goes through it
                    map.put("route", appRoute(appPath));
                    // one menu entry per app of the service (a service may hold several)
                    var apps = new java.util.ArrayList<Map<String, Object>>();
                    for (var a : adapters) {
                        if (a.path() == null || a.path().isBlank()) continue;
                        apps.add(Map.of(
                                "field", (s.name() + "_" + a.name()).toLowerCase().replaceAll("[^a-z0-9]", "_"),
                                "label", a.title() != null && !a.title().isBlank() ? a.title() : a.name(),
                                "path", a.path(),
                                "route", appRoute(a.path())));
                    }
                    map.put("apps", apps);
                    return (Map<String, Object>) map;
                })
                .toList();

        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("shell", fromJson(toJson(shell)));
        model.put("shellPackage", shellPackage);
        model.put("shellClassName", shellClassName);
        model.put("resolvedServices", resolvedServices);
        model.put("tasks", hasHumanTasks());
        if (catalogApp) model.put("catalogApp", CATALOG_APP);
        idpFor(project).ifPresent(idp -> model.put("idp", idp));
        model.put("renderer", GeneratedDependencies.rendererFor(shell.designSystem()));
        model.put("density", densityOf(shell));

        createFile(shellDir, model, "uishell-pom.ftl", "pom.xml");
        createFile(shellDir, model, "uishell-application.ftl",
                "src/main/java/" + packageDir + "/" + shellClassName + "Application.java");
        createFile(shellDir, model, "uishell-home.ftl",
                "src/main/java/" + packageDir + "/infra/in/ui/" + shellClassName + "Home.java");
        var shellRoles = whoSignsIn().stream()
                .filter(r -> inProject(r.projectId(), project)).map(r -> fromJson(toJson(r))).toList();
        model.put("roles", shellRoles);
        createFile(shellDir, model, "uishell-security.ftl",
                "src/main/java/" + packageDir + "/infra/config/SecurityConfig.java");
        if (!shellRoles.isEmpty() || idpFor(project).isPresent()) {
            model.put("securityPackage", shellPackage + ".infra.config");
            model.put("contents", !contentStoresOf(project).isEmpty());
            createFile(shellDir, model, "auth-cookie.ftl",
                    "src/main/java/" + packageDir + "/infra/config/ModuxAuthCookie.java");
            model.put("guardPackage", shellPackage + ".infra.config");
            createFile(shellDir, model, "cross-site-request-guard.ftl",
                    "src/main/java/" + packageDir + "/infra/config/CrossSiteRequestGuard.java");
            if (idpFor(project).isEmpty()) {
                createFile(shellDir, model, "scaffold-users.ftl",
                        "src/main/java/" + packageDir + "/infra/config/ScaffoldUsers.java");
            }
            createFile(shellDir, model, "login-throttle.ftl",
                    "src/main/java/" + packageDir + "/infra/config/LoginThrottle.java");
        }
        createFile(shellDir, model, "uishell-yaml.ftl",
                "src/main/resources/application.yaml");
    }

    // ─── Projections ──────────────────────────────────────────────────────────

    private void generateProjection(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                    String boundedContextDir, String boundedContextPackageDir, ProjectionEntity projection) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/projection");

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("projection", fromJson(toJson(projection)));

        var className = projectionClassName(projection);
        model.put("className", className);
        // only ever appended to, like a history: every event is a row of its own
        model.put("appendOnly", projection.handlers() != null && projection.handlers().stream()
                .allMatch(h -> h.type() != null && "Create".equals(h.type().name())));

        ModelEntity rmModelEntity = null;
        if (projection.readModelId() != null && !projection.readModelId().isBlank()) {
            var rm = repository.findById(projection.readModelId(), ReadModelEntity.class).orElse(null);
            if (rm != null) {
                var typeName = toTypeName(rm.name());
                var rmClassName = typeName.endsWith("ReadModel") ? typeName : typeName + "ReadModel";
                Map<String, Object> rmModel = new HashMap<>();
                rmModel.put("className", rmClassName);
                rmModel.put("entityClassName", rmClassName + "Entity");
                rmModel.put("name", rm.name());
                if (rm.modelId() != null && !rm.modelId().isBlank()) {
                    rmModelEntity = rowModelOf(rm.modelId()).orElse(null);
                    if (rmModelEntity != null && rmModelEntity.fields() != null) {
                        rmModel.put("fields", toFieldMaps(rmModelEntity.fields()));
                    }
                }
                model.put("readModel", rmModel);
            }
        }

        // a derived read model counted in the saving transaction (X-21): a class the repository calls
        if (projection.counter() != null) {
            var counter = counterModel(projection);
            if (counter != null) {
                model.put("counter", counter);
                createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence");
                createFile(boundedContextDir, model, "projection-counter.ftl",
                        "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + className + ".java");
            }
            return;
        }

        // fed from outside: an external system's operation or a legacy table, polled and mirrored
        var poll = pollSourceOf(projection);
        if (poll != null && model.get("readModel") != null && rmModelEntity != null && rmModelEntity.fields() != null) {
            var translated = arriving(project, boundedContext, projection.modelMappingId());
            model.put("poll", poll);
            translated.ifPresent(t -> model.put("translate", t.get("translate")));
            model.put("mappers", translated.map(t -> List.of(mapperField(t))).orElse(List.of()));
            var shown = toFieldMaps(rmModelEntity.fields());
            for (var f : shown) if ("text".equals(f.get("as")) || translated.isPresent()) f.put("knows", comesFrom(translated, (String) f.get("name")));
            model.put("fields", shown);
            createFile(boundedContextDir, model, "cdc".equals(poll.get("kind")) ? "projection-cdc.ftl" : "projection-poller.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/projection/" + className + ".java");
            return;
        }

        // Enrich each handler with payload fields + field mapping for auto-deserialization
        var mappers = new java.util.LinkedHashSet<Map<String, Object>>();
        model.put("mappers", mappers);
        var enrichedHandlers = new java.util.ArrayList<Map<String, Object>>();
        if (projection.handlers() != null) {
            for (var h : projection.handlers()) {
                Map<String, Object> handler = new HashMap<>();
                handler.put("id", h.id());
                handler.put("name", h.name());
                handler.put("type", h.type() != null ? h.type().name() : null);
                handler.put("domainEventId", h.domainEventId());
                var translated = arriving(project, boundedContext, h.modelMappingId());
                translated.ifPresent(t -> {
                    handler.put("translate", t.get("translate"));
                    mappers.add(mapperField(t));
                });

                if (h.domainEventId() != null) {
                    var ev = repository.findById(h.domainEventId(), DomainEventEntity.class).orElse(null);
                    handler.put("trustUnsigned", ev != null && eventFromOutside(project, ev));
                    if (ev != null && ev.modelId() != null) {
                        var payloadModel = repository.findById(ev.modelId(), ModelEntity.class).orElse(null);
                        if (payloadModel != null && payloadModel.fields() != null) {
                            var payloadFields = payloadModel.fields();
                            payloadFields.stream()
                                    .filter(ModelFieldEntity::basicType)
                                    .findFirst()
                                    .map(ModelFieldEntity::name)
                                    .ifPresent(idField -> handler.put("idField", idField));
                            // what gives the read model its id, when the mapping says it
                            if (translated.isPresent() && ((Set<?>) translated.get().get("filled")).contains("id")) handler.put("idField", "id");
                            if (rmModelEntity != null && rmModelEntity.fields() != null) {
                                var payloadNames = payloadFields.stream()
                                        .map(ModelFieldEntity::name)
                                        .collect(java.util.stream.Collectors.toSet());
                                var matched = new java.util.ArrayList<Map<String, Object>>();
                                var unmatched = new java.util.ArrayList<String>();
                                for (var rmf : rmModelEntity.fields()) {
                                    if (arrives(rmf.name(), payloadNames, translated)) {
                                        matched.addAll(toFieldMaps(List.of(rmf)));
                                    } else {
                                        unmatched.add(rmf.name());
                                    }
                                }
                                handler.put("matchedFields", matched);
                                handler.put("unmatchedFields", unmatched);
                            }
                        }
                    }
                }
                enrichedHandlers.add(handler);
            }
        }
        model.put("enrichedHandlers", enrichedHandlers);
        model.put("busIdentity", signsMessages(project));
        if (signsMessages(project) && !enrichedHandlers.isEmpty()) {
            createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/async");
            createFile(boundedContextDir, model, "message-identity.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/async/MessageIdentity.java");
        }

        createFile(boundedContextDir, model, "projection.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/projection/" + className + ".java");
    }

    private List<Map<String, Object>> toFieldMaps(List<ModelFieldEntity> fields) {
        var out = new java.util.ArrayList<Map<String, Object>>();
        for (var f : fields) {
            Map<String, Object> m = new HashMap<>();
            m.put("name", f.name());
            m.put("basicType", f.basicType());
            m.put("type", f.type() != null ? f.type().name() : null);
            m.put("as", aggregatedAs(f));
            out.add(m);
        }
        return out;
    }

    // ─── Shared step enrichment ───────────────────────────────────────────────

    /** What a Custom step says its code does, a line for each thing: whoever writes the code reads it on the hook. */
    private List<String> declaredBy(UseCaseStepEntity step) {
        var lines = new ArrayList<String>();
        declared("Publishes", step.publishesEventIds(), lines);
        declared("Changes", step.changesAggregateIds(), lines);
        declared("Reads", step.readsIds(), lines);
        return lines;
    }

    private void declared(String what, List<String> ids, List<String> lines) {
        if (ids == null || ids.isEmpty()) return;
        lines.add(what + ": " + String.join(", ", ids.stream().map(id -> {
            for (var type : List.of(DomainEventEntity.class,
                    io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApplicationEventEntity.class, IntegrationEventEntity.class,
                    AggregateEntity.class, ReadModelEntity.class, QueryServiceEntity.class)) {
                var found = repository.findById(id, type);
                if (found.isPresent()) return String.valueOf(((Map<?, ?>) fromJson(toJson(found.get()))).get("name"));
            }
            return id;
        }).toList()) + ".");
    }

    private Map<String, Object> enrichStep(String id, String name, String type,
                                           String aggregateId, String operationId,
                                           String gatewayId, String gatewayOperationId,
                                           String domainEventId, String useCaseId, String modelMappingId) {
        var stepMap = new HashMap<String, Object>();
        stepMap.put("id", id);
        stepMap.put("name", name);
        stepMap.put("type", type);

        switch (type) {
            case "ReadAggregate", "CallAggregateOperation", "SaveAggregate" -> {
                if (aggregateId != null) {
                    var agg = repository.findById(aggregateId, AggregateEntity.class).orElse(null);
                    if (agg != null) {
                        stepMap.put("aggregate", fromJson(toJson(agg)));
                        if ("CallAggregateOperation".equals(type) && operationId != null && agg.operations() != null) {
                            agg.operations().stream()
                                    .filter(op -> op.id().equals(operationId))
                                    .findFirst()
                                    .ifPresent(op -> stepMap.put("operation", fromJson(toJson(op))));
                        }
                    }
                }
            }
            case "CallGateway" -> {
                if (gatewayId != null) {
                    var gw = repository.findById(gatewayId, GatewayEntity.class).orElse(null);
                    if (gw != null) {
                        stepMap.put("gateway", named(fromJson(toJson(gw)), gw.name()));
                        if (gatewayOperationId != null && gw.operations() != null) {
                            gw.operations().stream()
                                    .filter(op -> op.id().equals(gatewayOperationId))
                                    .findFirst()
                                    .ifPresent(op -> stepMap.put("gatewayOperation", fromJson(toJson(op))));
                        }
                    }
                }
            }
            case "PublishDomainEvent" -> {
                if (domainEventId != null) {
                    var event = repository.findById(domainEventId, DomainEventEntity.class).orElse(null);
                    if (event != null) {
                        stepMap.put("domainEvent", named(fromJson(toJson(event)), event.name()));
                        // an event another service consumes travels by its integration publisher:
                        // that one writes to the topic the subscribers listen on
                        stepMap.put("topic", topicWrittenFor(event));
                        if (hasPublisher(event)) {
                            stepMap.put("integrationClass", toTypeName(event.name()));
                        }
                    }
                }
            }
            case "CallUseCase" -> {
                if (useCaseId != null) {
                    var calledUC = repository.findById(useCaseId, UseCaseEntity.class).orElse(null);
                    if (calledUC != null) stepMap.put("useCase", named(fromJson(toJson(calledUC)), calledUC.name()));
                }
            }
            case "ApplyModelMapping" -> {
                if (modelMappingId != null) {
                    var mapping = repository.findById(modelMappingId, ModelMappingEntity.class).orElse(null);
                    if (mapping != null) stepMap.put("modelMapping", fromJson(toJson(mapping)));
                }
            }
        }
        return stepMap;
    }

    /** A named element's map with its safe Java type name precomputed (names may contain spaces). */
    private Map<String, Object> named(Map<String, Object> map, String name) {
        map.put("className", toTypeName(name));
        return map;
    }

    // ─── Domain events / Subscriptions / Scheduled triggers ──────────────────

    private Map<String, Object> buildBaseModel(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext) {
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));
        model.put("module", boundedContextToMap(boundedContext));
        return model;
    }

    private void generateDomainEvent(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                     String boundedContextDir, String boundedContextPackageDir, DomainEventEntity event) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/domain/events");

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        if (event.modelId() != null && !event.modelId().isBlank()) {
            var modelEntity = repository.findById(event.modelId(), ModelEntity.class).orElse(null);
            model.put("eventModel", modelEntity != null ? fromJson(toJson(modelEntity)) : null);
        }
        model.put("event", fromJson(toJson(event)));
        var schemaVersion = schemaVersionOf(event.schemaVersion());
        model.put("schemaVersion", schemaVersion);

        createFile(boundedContextDir, model, "domain-event.ftl",
                "src/main/java/" + boundedContextPackageDir + "/domain/events/" + event.name() + "Event.java");

        // when the event has evolved past v1, scaffold a two-zone upcaster hook to migrate older payloads
        if (schemaVersion > 1) {
            model.put("upcasterClass", event.name() + "EventUpcaster");
            model.put("upcasterPackage", project.packageName() + "." + boundedContextSlug(boundedContext.name()) + ".domain.events");
            model.put("eventLabel", event.name() + "Event");
            createFile(boundedContextDir, model, "event-upcaster.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/domain/events/" + event.name() + "EventUpcaster.java");
            var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
            createCustomFile(customDir, model, "event-upcaster-default.ftl",
                    "src/main/java/" + project.packageName().replace(".", "/")
                            + "/custom/Default" + event.name() + "EventUpcaster.java");
        }
    }

    private void generateSubscription(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                      String boundedContextDir, String boundedContextPackageDir, SubscriptionEntity subscription) {
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/async");

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("subscription", fromJson(toJson(subscription)));

        // Resolve subscription's input model (payload schema): of a table, what a row of it is
        var table = capturedTable(subscription.externalTableId());
        if (subscription.externalTableId() != null && table == null) {
            throw new IllegalStateException("Subscription '" + subscription.name() + "': '" + subscription.externalTableId() + "' is not a table with changeCapture");
        }
        var payloadModelId = payloadModelIdOf(subscription, table);
        var payloadModel = payloadModelId == null ? null : repository.findById(payloadModelId, ModelEntity.class).orElse(null);
        if (table != null) {
            changeFields(payloadModelId, table);
            model.put("table", table);
        }
        if (subscription.filterExpression() != null && !subscription.filterExpression().isBlank()) model.put("filter", javaStringLiteral(subscription.filterExpression().strip()));
        if (subscription.idempotencyKeyField() != null && !subscription.idempotencyKeyField().isBlank()) model.put("keyField", javaStringLiteral(subscription.idempotencyKeyField().strip()));
        var ordering = subscription.ordering();
        if (ordering != null) {
            if (ordering.keyField() == null || ordering.keyField().isBlank() || ordering.sequenceField() == null || ordering.sequenceField().isBlank()) {
                throw new IllegalStateException("Subscription '" + subscription.name() + "': its ordering needs a keyField and a sequenceField");
            }
            var consecutive = ordering.mode() == io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionOrderingEntity.Mode.CONSECUTIVE;
            model.put("ordering", Map.of("keyField", javaStringLiteral(ordering.keyField().strip()), "sequenceField", javaStringLiteral(ordering.sequenceField().strip()),
                    "startsAt", consecutive ? (ordering.startsAt() == null ? 1 : ordering.startsAt()) + "L" : "null",
                    "waitSeconds", !consecutive || ordering.waitSeconds() == null ? "null" : String.valueOf(ordering.waitSeconds()),
                    "said", (consecutive ? "one after another" : "only what is newer than the last one done") + ", by " + ordering.sequenceField() + " among those of the same " + ordering.keyField()));
        }
        var mappers = new java.util.LinkedHashSet<Map<String, Object>>();
        model.put("mappers", mappers);
        var payloadNames = payloadModel != null && payloadModel.fields() != null
                ? payloadModel.fields().stream().map(ModelFieldEntity::name).collect(java.util.stream.Collectors.toSet())
                : java.util.Collections.<String>emptySet();

        var enrichedActions = new java.util.ArrayList<Map<String, Object>>();
        if (subscription.actions() != null) {
            for (var a : subscription.actions()) {
                Map<String, Object> action = new HashMap<>();
                action.put("id", a.id());
                action.put("name", a.name());
                action.put("type", a.type() != null ? a.type().name() : null);
                action.put("useCaseId", a.useCaseId());
                action.put("projectionId", a.projectionId());
                if ("StartSaga".equals(action.get("type")) && a.sagaId() != null && boundedContext.sagaIds() != null
                        && boundedContext.sagaIds().contains(a.sagaId())) {
                    repository.findById(a.sagaId(), SagaEntity.class).ifPresent(saga -> action.put("sagaClass", capitalize(saga.name()) + "Saga"));
                }
                var translated = arriving(project, boundedContext, a.modelMappingId());

                if (a.type() != null && "CallUseCase".equals(a.type().name()) && a.useCaseId() != null) {
                    var uc = repository.findById(a.useCaseId(), UseCaseEntity.class).orElse(null);
                    if (uc != null) {
                        var ucName = capitalize(uc.name());
                        var ucSlug = uc.name().toLowerCase().replaceAll("[^a-z0-9]", "");
                        action.put("useCaseName", uc.name());
                        action.put("useCaseClassName", ucName + "UseCase");
                        action.put("commandClassName", ucName + "Command");
                        action.put("useCaseFieldName", uncapitalize(uc.name()) + "UseCase");
                        action.put("useCaseSlug", ucSlug);
                        translated.ifPresent(t -> {
                            action.put("translate", t.get("translate"));
                            mappers.add(mapperField(t));
                        });

                        if (uc.inputModelId() != null && !uc.inputModelId().isBlank()) {
                            var commandModel = repository.findById(uc.inputModelId(), ModelEntity.class).orElse(null);
                            if (commandModel != null && commandModel.fields() != null) {
                                var matched = new java.util.ArrayList<Map<String, Object>>();
                                var unmatched = new java.util.ArrayList<String>();
                                for (var cf : commandModel.fields()) {
                                    if (arrives(cf.name(), payloadNames, translated)) {
                                        Map<String, Object> m = new HashMap<>();
                                        m.put("name", cf.name());
                                        m.put("basicType", cf.basicType());
                                        m.put("type", cf.type() != null ? cf.type().name() : null);
                                        matched.add(m);
                                    } else {
                                        unmatched.add(cf.name());
                                    }
                                }
                                action.put("commandFields", toFieldMaps(commandModel.fields()));
                                action.put("matchedFields", matched);
                                action.put("unmatchedFields", unmatched);
                            }
                        }
                    }
                }
                if (a.type() == io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.vo.SubscriptionActionType.KeepAggregate) {
                    var aggregate = a.aggregateId() == null ? null : repository.findById(a.aggregateId(), AggregateEntity.class).orElse(null);
                    if (aggregate == null || boundedContext.aggregateIds() == null || !boundedContext.aggregateIds().contains(aggregate.id())) {
                        throw new IllegalStateException("Subscription '" + subscription.name() + "': '" + a.aggregateId() + "' is not an aggregate of " + boundedContext.name());
                    }
                    action.put("copy", Map.of("aggregate", aggregate.name(), "var", uncapitalize(aggregate.name()) + "Copy"));
                }
                enrichedActions.add(action);
            }
        }
        model.put("enrichedActions", enrichedActions);
        if (usesAvro(project)) {
            model.put("avro", true);
            generateEventPayloads(project, service, boundedContext, boundedContextDir, boundedContextPackageDir);
        }

        model.put("waits", waits(subscription));
        model.put("busIdentity", signsMessages(project));
        // an event from outside the system (its source is no service of this project) comes unsigned
        var source = subscription.sourceService();
        // (a table's change feed, too: Debezium's messages carry no signature)
        model.put("trustUnsigned", model.get("table") != null || (source != null && !source.isBlank() && effectiveServices(project).stream()
                .noneMatch(sv -> source.equalsIgnoreCase(sv.id()) || source.equalsIgnoreCase(sv.name())
                        || source.equalsIgnoreCase(serviceName(sv)))));
        if (signsMessages(project)) {
            createFile(boundedContextDir, model, "message-identity.ftl",
                    "src/main/java/" + boundedContextPackageDir + "/infra/in/async/MessageIdentity.java");
        }
        createFile(boundedContextDir, model, "subscription.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/async/" + capitalize(subscription.name()) + "Subscription.java");
    }

    // ─── Taking over what a system that was already there keeps ────────────────

    /** The subscriptions of a context that keep an aggregate as a copy, with the action that says so. */
    private List<Map.Entry<SubscriptionEntity, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionActionEntity>> keeping(BoundedContextEntity context) {
        return (context.subscriptionIds() == null ? List.<String>of() : context.subscriptionIds()).stream()
                .map(id -> repository.findById(id, SubscriptionEntity.class).orElse(null)).filter(s -> s != null && s.actions() != null)
                .flatMap(s -> s.actions().stream()
                        .filter(a -> a.type() == io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.vo.SubscriptionActionType.KeepAggregate && a.aggregateId() != null)
                        .map(a -> Map.entry(s, a)))
                .toList();
    }

    /** The system an aggregate is taken over from. */
    private java.util.Optional<String> keptIn(AggregateEntity aggregate) {
        return repository.findAllOfType(BoundedContextEntity.class).stream().flatMap(c -> keeping(c).stream())
                .filter(e -> aggregate.id().equals(e.getValue().aggregateId())).findFirst()
                .map(e -> {
                    var table = capturedTable(e.getKey().externalTableId());
                    return table != null ? (String) table.get("system") : !blank(e.getKey().sourceService()) ? e.getKey().sourceService() : e.getKey().name();
                });
    }

    /**
     * The copy of an aggregate that is still kept somewhere else: how a row there is one here. Only the fields
     * the mapping fills, or that are called the same there, come from there.
     */
    private void generateCopy(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                              String boundedContextDir, String boundedContextPackageDir, AggregateEntity aggregate) {
        var keeping = keeping(boundedContext).stream().filter(e -> aggregate.id().equals(e.getValue().aggregateId())).toList();
        if (keeping.isEmpty()) return;
        var subscription = keeping.get(0).getKey();
        var model = aggregateModel(project, service, boundedContext, aggregate);
        @SuppressWarnings("unchecked")
        var aggregateMap = (Map<String, Object>) model.get("aggregate");
        var keys = uniqueKeysOf(aggregate);
        java.util.function.Function<String, IllegalStateException> no = why -> new IllegalStateException("'" + aggregate.name() + "' cannot be taken over by '" + subscription.name() + "': " + why);
        if (keeping.size() > 1) throw no.apply("there are two subscriptions that keep it");
        if (isEventSourced(aggregate)) throw no.apply("it is event-sourced, and there are no events of what it was before");
        if (keys.isEmpty()) throw no.apply("it needs a unique key (uniqueKeys), to know which one each row is");
        if (aggregateMap.get("scope") instanceof Map<?, ?> scope && !Boolean.TRUE.equals(scope.get("declared"))) {
            throw no.apply("its rows belong to a scope that is not a field of its model: nobody could say whose each one is");
        }
        var table = capturedTable(subscription.externalTableId());
        var translated = arriving(project, boundedContext, keeping.get(0).getValue().modelMappingId());
        var payloadModelId = !blank(subscription.inputModelId()) ? subscription.inputModelId() : table == null ? null : (String) table.get("modelId");
        var called = fieldsOf(payloadModelId).stream().map(f -> f.name().toLowerCase()).collect(java.util.stream.Collectors.toSet());
        var filled = translated.map(t -> (Set<?>) t.get("filled")).orElse(Set.of());
        var anything = translated.map(t -> ((ModelMappingEntity) t.get("mapping")).hasCustomPart()).orElse(false) || payloadModelId == null;

        var kept = new HashMap<String, Object>();
        kept.put("system", keptIn(aggregate).orElseThrow());
        var others = new java.util.LinkedHashMap<String, Map<String, Object>>();
        var fields = new ArrayList<Map<String, Object>>();
        var lifecycle = aggregateMap.get("lifecycle") instanceof Map<?, ?> lc ? lc : null;
        for (var f : fieldsOf(aggregate.modelId())) {
            if ("id".equals(f.name())) continue;
            @SuppressWarnings("unchecked")
            var shape = ((List<Map<String, Object>>) aggregateMap.get("fields")).stream().filter(x -> f.name().equals(x.get("name"))).findFirst().orElseThrow();
            var state = lifecycle != null && f.name().equals(lifecycle.get("stateField"));
            var m = new HashMap<String, Object>();
            m.put("name", f.name());
            m.put("taken", shape.get("content") == null && (anything || filled.contains(f.name()) || called.contains(f.name().toLowerCase())));
            m.put("as", copiedAs(shape));
            m.put("knows", table == null ? "" : comesFrom(translated, f.name()));
            m.put("personal", f.piiClassification() != null && !"NONE".equals(f.piiClassification().name()));
            m.put("initial", state ? javaStringLiteral(String.valueOf(lifecycle.get("initialState"))) : Boolean.TRUE.equals(shape.get("children")) ? "new ArrayList<>()" : "null");
            if (Boolean.TRUE.equals(shape.get("children"))) m.put("childClass", shape.get("childClass"));
            if (shape.get("enumConstants") != null) m.put("enumeration", shape.get("enumConstants"));
            else if (state && lifecycle.get("flow") == null && aggregate.lifecycle().states() != null && !aggregate.lifecycle().states().isEmpty()) m.put("enumeration", aggregate.lifecycle().states());
            // what it points to is called there by its key, and here by its id
            var other = blank(f.referenceAggregateId()) ? null : repository.findById(f.referenceAggregateId(), AggregateEntity.class).orElse(null);
            if (other != null && boundedContext.aggregateIds().contains(other.id())) {
                var otherKey = uniqueKeysOf(other).stream().filter(k -> ((List<?>) k.get("fields")).size() == 1).findFirst().orElse(null);
                if (otherKey != null) {
                    m.put("other", other.name());
                    others.put(other.name(), Map.of("name", other.name(), "var", uncapitalize(other.name()) + "Rows", "finder", otherKey.get("entityMethod"),
                            "as", keyAs(other, (String) ((Map<?, ?>) ((List<?>) otherKey.get("fields")).get(0)).get("name"))));
                }
            }
            fields.add(m);
        }
        kept.put("fields", fields);
        kept.put("others", List.copyOf(others.values()));
        var key = keys.get(0);
        kept.put("finder", key.get("entityMethod"));
        kept.put("key", ((List<?>) key.get("fields")).stream().map(k -> (String) ((Map<?, ?>) k).get("name"))
                .map(name -> Map.of("name", name, "as", keyAs(aggregate, name))).toList());
        for (var k : (List<?>) key.get("fields")) {
            var name = String.valueOf(((Map<?, ?>) k).get("name"));
            if (fields.stream().noneMatch(f -> name.equals(f.get("name")) && Boolean.TRUE.equals(f.get("taken")))) throw no.apply("nothing that comes says its " + name + ", which is part of its key");
        }
        kept.put("keyColumns", ((List<?>) key.get("fields")).stream().map(k -> comesFrom(translated, (String) ((Map<?, ?>) k).get("name")))
                .filter(c -> !c.isBlank()).collect(java.util.stream.Collectors.joining(", ")));
        translated.ifPresent(t -> {
            kept.put("translate", t.get("translate"));
            kept.put("mapper", mapperField(t));
        });
        if (table != null) {
            kept.put("table", table.get("name"));
            changeFields(payloadModelId, kept);
            for (var part : List.of("jdbcProperty:_JDBC_URL", "userProperty:_JDBC_USER", "passwordProperty:_JDBC_PASSWORD")) {
                kept.put(part.split(":")[0], jdbcPrefix(subscription.externalTableId()) + part.split(":")[1]);
            }
        }
        if (!blank(subscription.filterExpression())) kept.put("filter", javaStringLiteral(subscription.filterExpression().strip()));
        model.put("kept", kept);
        createFile(boundedContextDir, model, "aggregate-copy.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/out/persistence/" + aggregate.name() + "Copy.java");
    }

    /** The conversion of {@code Payloads} that gives a field of an aggregate the type its row has. */
    private static String copiedAs(Map<String, Object> field) {
        return switch (String.valueOf(field.get("primitiveType"))) {
            case "integer" -> "integer";
            case "decimal" -> "num";
            case "bool" -> "bool";
            case "date" -> "date";
            case "time" -> "time";
            case "datetime" -> "dateTime";
            default -> "text";
        };
    }

    private String keyAs(AggregateEntity aggregate, String field) {
        return fieldsOf(aggregate.modelId()).stream().filter(f -> field.equals(f.name())).findFirst()
                .map(f -> copiedAs(Map.of("primitiveType", mapFieldDataType(f.type())))).orElse("text");
    }

    /** {@code ERP}: what the variables that say where the database of a table is begin with. */
    private String jdbcPrefix(String tableId) {
        return repository.findAllOfType(ExternalSystemEntity.class).stream().filter(x -> x.tables() != null && x.tables().stream().anyMatch(t -> tableId.equals(t.id())))
                .findFirst().map(x -> externalUrlProperty(x).replaceAll("_URL$", "")).orElseThrow();
    }

    private void generateScheduledTrigger(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                          String boundedContextDir, String boundedContextPackageDir, ScheduledTriggerEntity trigger) {
        // A trigger fires a use case; one that names none has nothing to run (validate flags it).
        var useCase = trigger.useCaseId() == null ? null
                : repository.findById(trigger.useCaseId(), UseCaseEntity.class).orElse(null);
        if (useCase == null) return;
        createDir(boundedContextDir, "src/main/java/" + boundedContextPackageDir + "/infra/in/scheduler");

        Map<String, Object> model = buildBaseModel(project, service, boundedContext);
        model.put("trigger", fromJson(toJson(trigger)));
        var uc = new HashMap<String, Object>();
        uc.put("className", toTypeName(useCase.name()));
        uc.put("slug", useCase.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
        // a scheduled run carries no input: every command field is passed empty
        var inputFields = useCase.inputModelId() == null || useCase.inputModelId().isBlank() ? 1
                : repository.findById(useCase.inputModelId(), ModelEntity.class)
                        .map(m -> m.fields() == null ? 0 : m.fields().size()).orElse(0);
        uc.put("commandArity", inputFields);
        model.put("useCase", uc);
        model.put("triggerClass", toTypeName(trigger.name()) + "Scheduler");
        var each = perScope(trigger, boundedContext);
        if (Boolean.TRUE.equals(trigger.perScope()) && !each) {
            throw new IllegalStateException(trigger.name() + " runs once for each scope, and " + boundedContext.name() + " has nothing kept by scope.");
        }
        model.put("perScope", each);
        model.put("afterBusinessDate", trigger.afterBusinessDate());

        createFile(boundedContextDir, model, "scheduled-trigger.ftl",
                "src/main/java/" + boundedContextPackageDir + "/infra/in/scheduler/" + toTypeName(trigger.name()) + "Scheduler.java");
    }

    // ─── createFile overloads ─────────────────────────────────────────────────

    @SneakyThrows
    private void createFile(String baseDir, ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                            AggregateEntity aggregate, String template, String destFile) {
        createFile(baseDir, aggregateModel(project, service, boundedContext, aggregate), template, destFile);
    }

    /** Custom (write-once) variant of the aggregate-model file generation. */
    private void createCustomFile(String baseDir, ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                  AggregateEntity aggregate, String template, String destFile) {
        createCustomFile(baseDir, aggregateModel(project, service, boundedContext, aggregate), template, destFile);
    }

    /**
     * The invariant conditions written as comparisons (option A, spec-driven completion): checked by
     * the generated aggregate itself. The rest stay for the developer's hook.
     */
    private List<Map<String, Object>> modeledChecks(AggregateEntity aggregate, Map<String, Object> aggregateMap, String today) {
        var types = withStateAttributes(aggregate, plainFieldTypesOf(aggregateMap));
        var checks = new java.util.ArrayList<Map<String, Object>>();
        // required while a feature switch says so (X-06)
        var ownModel = aggregate.modelId() == null ? null : repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
        for (var f : ownModel == null || ownModel.fields() == null ? List.<ModelFieldEntity>of() : ownModel.fields()) {
            if (!f.basicType()) continue;
            var when = fieldCondition(aggregate, f.requiredWhen(), f.name(), "requiredWhen");
            if (when == null) continue;
            var value = "this." + f.name();
            var empty = f.type() == FieldDataType.string || f.type() == null
                    ? "(" + value + " == null || " + value + ".isBlank())" : "(" + value + " == null)";
            var label = f.label() == null || f.label().isBlank() ? f.name() : f.label();
            checks.add(Map.of("java", "!(" + when + ") || !" + empty, "expression", f.name() + " required when " + f.requiredWhen(),
                    "message", (label + ": required").replace("\\", "\\\\").replace("\"", "\\\"")));
        }
        // a date range ends on or after it starts (either side may be open)
        for (var range : rangesOf(aggregate)) {
            var from = "this." + range.name() + DateRanges.FROM;
            var to = "this." + range.name() + DateRanges.TO;
            var label = range.label() == null || range.label().isBlank() ? range.name() : range.label();
            checks.add(Map.of("java", "(" + from + " == null || " + to + " == null || !" + to + ".isBefore(" + from + "))",
                    "expression", range.name() + " ends on or after it starts",
                    "message", (label + ": the end is before the start")));
        }
        for (var inv : aggregate.invariants() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity>of() : aggregate.invariants()) {
            for (var c : inv.conditions() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantConditionEntity>of() : inv.conditions()) {
                if (c.custom()) continue;
                InvariantExpression.toJava(c.expression(), types, today).ifPresent(java -> {
                    var message = c.errorMessage() != null && !c.errorMessage().isBlank() ? c.errorMessage()
                            : inv.name() + ": " + c.expression();
                    checks.add(Map.of("java", java, "expression", c.expression(),
                            "message", message));
                });
            }
        }
        return checks;
    }

    /** The conditions nothing generated checks: what the developer's hook has to do (name, text, message). */
    private static List<Map<String, Object>> pendingInvariants(AggregateEntity aggregate, List<Map<String, Object>> checks) {
        var checked = checks.stream().map(c -> c.get("expression")).collect(java.util.stream.Collectors.toSet());
        var pending = new ArrayList<Map<String, Object>>();
        for (var inv : aggregate.invariants() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity>of() : aggregate.invariants()) {
            for (var c : inv.conditions() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantConditionEntity>of() : inv.conditions()) {
                if (!c.custom() && c.expression() != null
                        && (checked.contains(c.expression()) || DateRanges.noOverlap(c.expression()).isPresent())) continue;
                var text = c.description() != null && !c.description().isBlank() ? c.description() : c.expression();
                pending.add(Map.of("name", String.valueOf(inv.name()), "text", text == null ? "" : text,
                        "message", c.errorMessage() == null ? "" : c.errorMessage()));
            }
        }
        return pending;
    }

    /** A model as the templates read it, each field with the jakarta annotations of its validations (X-13). */
    @SuppressWarnings("unchecked")
    /**
     * Whether a field has a whole model inside (an address, an amount with its tax), and is kept as its
     * JSON text under its own name. The model of an aggregate is another thing with a life of its own:
     * the field is a reference to it, and is called {@code …Id}.
     */
    private boolean holds(ModelFieldEntity f) {
        return !f.basicType() && f.type() != FieldDataType.array && !Boolean.TRUE.equals(f.collection()) && blank(f.enumId())
                && blank(f.valueObjectId()) && blank(f.entityId()) && blank(f.referenceAggregateId()) && holdsModel(f.modelId());
    }

    /**
     * The fields a form asks for instead of a whole model inside its input: {@code destino} is typed as
     * {@code destinoCalle} and {@code destinoCiudad}. One with something deeper in it is typed as JSON.
     */
    private Map<String, Object> heldParts(String inputModelId) {
        var parts = new HashMap<String, Object>();
        for (var f : fieldsOf(inputModelId)) {
            if (!holds(f)) continue;
            var inside = fieldsOf(f.modelId());
            if (inside.isEmpty() || inside.stream().anyMatch(p -> p.type() == FieldDataType.array || !p.basicType() && blank(p.enumId()))) continue;
            var label = blank(f.label()) ? capitalize(f.name()) : f.label();
            parts.put(f.name(), inside.stream().map(p -> Map.of("name", p.name(), "javaType", javaTypeOf(p),
                    "read", switch (javaTypeOf(p)) {
                        case "String" -> "text -> text";
                        case "java.math.BigDecimal" -> "java.math.BigDecimal::new";
                        case "Integer", "Boolean" -> javaTypeOf(p) + "::valueOf";
                        default -> javaTypeOf(p) + "::parse";
                    },
                    "field", JavaNames.safe(f.name() + capitalize(p.name())),
                    "label", javaStringLiteral(label + ": " + (blank(p.label()) ? p.name() : p.label())))).toList());
        }
        return parts;
    }

    /** A list or a model inside: JSON kept as text. */
    private boolean isStructured(ModelFieldEntity f) {
        return f.type() == FieldDataType.array || holds(f);
    }

    /**
     * The fields of a read model as its table keeps them: what has something inside (a list, an
     * address) is its JSON text under its own name; the rest are what they are.
     */
    private List<ModelFieldEntity> rowFieldsOf(String modelId) {
        return fieldsOf(modelId).stream().map(f -> !f.basicType() && isStructured(f) ? f.asJsonText() : f).toList();
    }

    private java.util.Optional<ModelEntity> rowModelOf(String modelId) {
        return blank(modelId) ? java.util.Optional.empty() : repository.findById(modelId, ModelEntity.class)
                .map(m -> new ModelEntity(m.id(), m.name(), m.fields() == null ? null : rowFieldsOf(modelId), m.validations(), m.projectId(), m.mixinModelIds()));
    }

    /** The name a field has in the generated records and on the wire: a reference is its id. */
    private String wireName(ModelFieldEntity f) {
        return f.basicType() || f.type() == FieldDataType.array || !blank(f.enumId()) || holds(f) ? f.name() : f.name() + "Id";
    }

    /** How the references of a record are read: {@code command.clienteId()} for the field {@code cliente}. */
    private Map<String, String> referenceReads(String var, String modelId) {
        var reads = new HashMap<String, String>();
        fieldsOf(modelId).stream().filter(f -> !wireName(f).equals(f.name()))
                .forEach(f -> reads.put(f.name(), var + "." + JavaNames.safe(wireName(f)) + "()"));
        return reads;
    }

    private boolean holdsModel(String modelId) {
        return !blank(modelId) && repository.findById(modelId, ModelEntity.class).isPresent()
                && repository.findAllOfType(AggregateEntity.class).stream().noneMatch(a -> modelId.equals(a.modelId()));
    }

    /** An element as the templates see it: a field with a whole model inside says so ({@code holds}). */
    private Map<String, Object> fromJson(String json) {
        var map = Json.fromJson(json);
        markHolding(map);
        return map;
    }

    @SuppressWarnings("unchecked")
    private void markHolding(Object value) {
        if (value instanceof List<?> items) items.forEach(this::markHolding);
        if (!(value instanceof Map<?, ?> map)) return;
        map.values().forEach(this::markHolding);
        if (!Boolean.FALSE.equals(map.get("basicType")) || "array".equals(map.get("type")) || Boolean.TRUE.equals(map.get("collection"))) return;
        for (var other : List.of("enumId", "valueObjectId", "entityId", "referenceAggregateId")) {
            if (map.get(other) instanceof String s && !s.isBlank()) return;
        }
        if (map.get("modelId") instanceof String modelId && holdsModel(modelId)) ((Map<String, Object>) map).put("holds", true);
    }

    private Map<String, Object> withConstraints(ModelEntity model) {
        var map = fromJson(toJson(model));
        if (map.get("fields") instanceof List<?> fields && model.fields() != null) {
            for (int i = 0; i < fields.size() && i < model.fields().size(); i++) {
                if (fields.get(i) instanceof Map<?, ?> fm) {
                    ((Map<String, Object>) fm).put("constraints", FieldConstraints.annotations(model.fields().get(i)));
                }
            }
        }
        return map;
    }

    /**
     * The checks the domain runs besides its invariants (X-13): each field's validations (length,
     * range, pattern, sign, digits, dates) and the model's cross-field validations written as
     * comparisons ({@code validTo >= validFrom}). They answer 400 with their message.
     */
    private List<Map<String, Object>> validationChecks(AggregateEntity aggregate, Map<String, Object> aggregateMap) {
        var checks = new ArrayList<Map<String, Object>>();
        var model = aggregate.modelId() == null ? null : repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
        if (model == null) return checks;
        for (var f : model.fields() != null ? model.fields() : List.<ModelFieldEntity>of()) {
            if ("id".equals(f.name()) || !f.basicType() || f.type() == FieldDataType.array) continue;
            checks.addAll(FieldConstraints.checks(f, mapFieldDataType(f.type())));
        }
        var types = plainFieldTypesOf(aggregateMap);
        for (var v : model.validations() != null ? model.validations() : List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelValidationEntity>of()) {
            if (v == null || v.condition() == null) continue;
            InvariantExpression.toJava(v.condition(), types).ifPresentOrElse(java -> {
                var message = v.message() != null && !v.message().isBlank() ? v.message() : v.condition();
                checks.add(Map.of("java", java, "expression", v.condition(),
                        "message", message));
            }, () -> log.warn("Validation «{}» of model {} is not a comparison over its plain fields; not generated",
                    v.condition(), model.name()));
        }
        return checks;
    }

    /**
     * Values its rules accept and values each one refuses, for the generated tests; none when it has no
     * rules, or some check that cannot be told from here (money, a date range, a flow, a feature switch).
     */
    @SuppressWarnings("unchecked")
    private java.util.Optional<AggregateSamples.Samples> samplesOf(AggregateEntity aggregate, Map<String, Object> aggregateMap, List<Map<String, Object>> checks) {
        var model = aggregate.modelId() == null ? null : repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
        if (model == null || model.fields() == null || checks.isEmpty()) return java.util.Optional.empty();
        if (aggregateMap.get("moneyFields") instanceof List<?> money && !money.isEmpty()) return java.util.Optional.empty();
        var lifecycle = aggregateMap.get("lifecycle") instanceof Map<?, ?> lc ? (Map<String, Object>) lc : Map.<String, Object>of();
        if (lifecycle.get("flow") != null) return java.util.Optional.empty();
        var types = plainFieldTypesOf(aggregateMap);
        var fields = new ArrayList<AggregateSamples.Field>();
        var known = new java.util.HashSet<String>();
        for (var raw : (List<Map<String, Object>>) aggregateMap.get("fields")) {
            var name = String.valueOf(raw.get("name"));
            if ("id".equals(name)) continue;
            var own = model.fields().stream().filter(f -> name.equals(f.name())).findFirst().orElse(null);
            var type = types.get(name);
            var rules = own == null || !own.basicType() || own.type() == FieldDataType.array ? List.<FieldConstraints.Rule>of()
                    : FieldConstraints.rules(own, mapFieldDataType(own.type()));
            rules.forEach(r -> known.add(r.message()));
            // born in its first state, whatever it is given
            var initial = name.equals(lifecycle.get("stateField")) ? String.valueOf(lifecycle.get("initialState")) : null;
            Object fixed = initial == null || type == null ? null
                    : type.startsWith("enum:") ? new AggregateSamples.Constant(InvariantExpression.enumClass(type), initial) : initial;
            fields.add(new AggregateSamples.Field(name, type, rules, fixed));
        }
        var conditions = new ArrayList<AggregateSamples.Condition>();
        for (var check : checks) {
            if (known.contains(check.get("expression")) && check.get("expression").equals(check.get("message"))) continue;
            conditions.add(new AggregateSamples.Condition(String.valueOf(check.get("expression")), String.valueOf(check.get("message"))));
        }
        return AggregateSamples.of(fields, conditions);
    }

    /** The aggregate's plain fields and their primitive types: what a modeled condition may name. */
    @SuppressWarnings("unchecked")
    private Map<String, String> plainFieldTypesOf(Map<String, Object> aggregateMap) {
        var types = new HashMap<String, String>();
        if (aggregateMap.get("fields") instanceof List<?> fields) {
            for (var f : fields) {
                var field = (Map<String, Object>) f;
                if ("Wrapper".equals(field.get("type")) && field.get("primitiveType") != null) {
                    types.put(String.valueOf(field.get("name")), String.valueOf(field.get("primitiveType")));
                }
                // one of a closed list: the class of its values is imported where the aggregate is
                if (field.get("enumConstants") instanceof List<?> constants) {
                    types.put(String.valueOf(field.get("name")), InvariantExpression.enumType(capitalize(String.valueOf(field.get("name"))), (List<String>) constants));
                }
            }
        }
        return types;
    }

    /**
     * Option A for operations: per operation name, its preconditions; those written as comparisons
     * over the aggregate's fields carry their Java check ({@code java}), the rest stay TODOs.
     */
    private Map<String, List<Map<String, Object>>> modeledPreconditions(AggregateEntity aggregate, Map<String, Object> aggregateMap, String today) {
        var types = withStateAttributes(aggregate, plainFieldTypesOf(aggregateMap));
        var out = new HashMap<String, List<Map<String, Object>>>();
        for (var op : aggregate.operations() == null ? List.<OperationEntity>of() : aggregate.operations()) {
            if (op.name() == null) continue;
            var list = new java.util.ArrayList<Map<String, Object>>();
            for (var raw : splitCsv(op.preconditions())) {
                var text = raw.trim();
                if (text.isEmpty()) continue;
                var entry = new HashMap<String, Object>();
                entry.put("text", text.replace("\n", " "));
                InvariantExpression.toJava(text, types, today).ifPresent(java -> {
                    entry.put("java", java);
                    entry.put("message", (op.name() + ": " + text));
                });
                list.add(entry);
            }
            out.put(op.name(), list);
        }
        return out;
    }

    /** What an aggregate operation receives: its input model, when it has fields (else it takes none). */
    private Map<String, Object> operationInputOf(String inputModelId) {
        if (inputModelId == null || inputModelId.isBlank()) return null;
        return repository.findById(inputModelId, ModelEntity.class)
                .filter(m -> m.fields() != null && !m.fields().isEmpty())
                .map(m -> fromJson(toJson(m)))
                .orElse(null);
    }

    private Map<String, Object> aggregateModel(ProjectEntity project, ServiceEntity service, BoundedContextEntity boundedContext,
                                               AggregateEntity aggregate) {
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));
        model.put("module", boundedContextToMap(boundedContext));
        var aggregateMap = aggregateToMap(aggregate);
        model.put("aggregate", aggregateMap);
        var today = businessDateCall(boundedContext, "today");
        var checks = new ArrayList<Map<String, Object>>(validationChecks(aggregate, aggregateMap));
        checks.addAll(modeledChecks(aggregate, aggregateMap, today));
        model.put("modeledChecks", checks);
        model.put("pendingInvariants", pendingInvariants(aggregate, checks));
        samplesOf(aggregate, aggregateMap, checks).ifPresent(samples -> model.put("samples", samples.asMap()));
        model.put("modeledPreconditions", modeledPreconditions(aggregate, aggregateMap, today));
        model.put("dataAccess", dataAccessOf(project, aggregate));
        // drawn into a read model somewhere: its repository publishes the state on every change
        if (flowStoreMaterializer.stateProjections().isStateSource(aggregate.id())) {
            model.put("stateTopic", AggregateStateProjections.topicOf(AggregateStateProjections.stateEventName(aggregate.name())));
            model.put("deletedTopic", AggregateStateProjections.topicOf(AggregateStateProjections.deletedEventName(aggregate.name())));
        }
        return model;
    }

    /**
     * The effective data-access strategy for an aggregate: its own override wins, then
     * the project's, then STORED_PROCEDURE (stored proc with JDBC fallback) as the default.
     */
    private String dataAccessOf(ProjectEntity project, AggregateEntity aggregate) {
        var raw = aggregate != null && aggregate.dataAccess() != null && !aggregate.dataAccess().isBlank()
                ? aggregate.dataAccess()
                : project.dataAccess();
        if (raw == null || raw.isBlank()) return "STORED_PROCEDURE";
        var v = raw.trim().toUpperCase().replace('-', '_').replace(' ', '_');
        return switch (v) {
            case "JPA" -> "JPA";
            case "JDBC" -> "JDBC";
            default -> "STORED_PROCEDURE"; // STORED_PROCEDURE / STORED_PROC / PROC / unknown → proc
        };
    }

    // ─── Model mappers ────────────────────────────────────────────────────────

    private ProjectEntity withOutputPath(ProjectEntity p, String outputPath) {
        return p.toBuilder().outputPath(outputPath).build();
    }

    private Map<String, Object> projectToMap(ProjectEntity project) {
        var map = new HashMap<String, Object>();
        map.putAll(fromJson(toJson(project)));
        var services = project.serviceIds().stream()
                .map(id -> repository.findById(id, ServiceEntity.class).orElseThrow())
                .map(this::serviceToMap)
                .toList();
        map.put("services", services);
        // the identity unattended work runs as (workflows, triggers, subscriptions): its name is seen
        // in every history it writes, so it speaks the project's language
        map.put("systemUser", systemUserOf(project));
        return map;
    }

    /** The system identity's user name: «sistema» in a Spanish project, «system» otherwise. */
    static String systemUserOf(ProjectEntity project) {
        return speaksSpanish(project) ? "sistema" : "system";
    }

    /**
     * The service's declared URLs resolved to ingress rules (host + path). A bare
     * host (no scheme) is accepted; entries that don't parse to a host are skipped.
     */
    private List<Map<String, Object>> ingressUrls(ServiceEntity service) {
        return (service.urlIds() == null ? List.<String>of() : service.urlIds()).stream()
                .map(id -> repository.findById(id, UrlEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .map(u -> {
                    var raw = u.url() != null && !u.url().isBlank() ? u.url().trim() : u.name().trim();
                    var withScheme = raw.matches("^[a-z][a-z0-9+.-]*://.*") ? raw : "https://" + raw;
                    try {
                        var uri = java.net.URI.create(withScheme);
                        if (uri.getHost() == null) return null;
                        Map<String, Object> m = new HashMap<>();
                        m.put("host", uri.getHost());
                        m.put("path", uri.getPath() == null || uri.getPath().isBlank() ? "/" : uri.getPath());
                        return m;
                    } catch (IllegalArgumentException e) {
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    private Map<String, Object> serviceToMap(ServiceEntity service) {
        var map = new HashMap<String, Object>();
        map.putAll(fromJson(toJson(service)));
        map.put("modules", deployedUnits(service).stream()
                .map(this::boundedContextToMap)
                .toList());
        return map;
    }

    /**
     * The service's deployed modules, each as a generation unit: a bounded-context
     * view named after the module and restricted to the elements the module
     * actually packages. For a main module alone, that is the whole context.
     */
    private List<BoundedContextEntity> deployedUnits(ServiceEntity service) {
        var allModules = repository.findAllOfType(ModuleEntity.class);
        return (service.moduleIds() == null ? List.<String>of() : service.moduleIds()).stream()
                .map(id -> repository.findById(id, ModuleEntity.class).orElseThrow(
                        () -> new IllegalArgumentException("Unknown module: " + id)))
                .map(module -> restrictedTo(module, allModules))
                .toList();
    }

    private BoundedContextEntity restrictedTo(ModuleEntity module, List<ModuleEntity> allModules) {
        var boundedContext = repository.findById(module.boundedContextId(), BoundedContextEntity.class)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Module " + module.id() + " distributes an unknown bounded context: " + module.boundedContextId()));
        var keep = ModuleTopology.effectiveElementIds(allModules, boundedContext, module);
        return boundedContext.toBuilder()
                .name(module.name())
                .aggregateIds(retain(boundedContext.aggregateIds(), keep))
                .entityIds(retain(boundedContext.entityIds(), keep))
                .valueObjectIds(retain(boundedContext.valueObjectIds(), keep))
                .useCaseIds(retain(boundedContext.useCaseIds(), keep))
                .domainEventIds(retain(boundedContext.domainEventIds(), keep))
                .projectionIds(retain(boundedContext.projectionIds(), keep))
                .readModelIds(retain(boundedContext.readModelIds(), keep))
                .subscriptionIds(retain(boundedContext.subscriptionIds(), keep))
                .sagaIds(retain(boundedContext.sagaIds(), keep))
                .scheduledTriggerIds(retain(boundedContext.scheduledTriggerIds(), keep))
                .decisionIds(retain(boundedContext.decisionIds(), keep))
                .applicationEventIds(retain(boundedContext.applicationEventIds(), keep))
                .domainServiceIds(retain(boundedContext.domainServiceIds(), keep))
                .uiAdapterIds(retain(boundedContext.uiAdapterIds(), keep))
                .build();
    }

    private static List<String> retain(List<String> ids, java.util.Set<String> keep) {
        return ids == null ? List.of() : ids.stream().filter(keep::contains).toList();
    }

    private Map<String, Object> boundedContextToMap(BoundedContextEntity boundedContext) {
        var map = new HashMap<String, Object>();
        map.putAll(fromJson(toJson(boundedContext)));

        var aggregates = (boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of()).stream()
                .map(aggregateId -> repository.findById(aggregateId, AggregateEntity.class).orElseThrow())
                .map(this::aggregateToMap)
                .toList();

        map.put("aggregates", aggregates);
        map.put("slug", boundedContextSlug(boundedContext.name()));
        return map;
    }

    private Map<String, Object> aggregateToMap(AggregateEntity aggregate) {
        var map = new HashMap<String, Object>();
        map.putAll(fromJson(toJson(aggregate)));

        // Use cases that surface as row actions on this aggregate's CRUD listing (their
        // command is the row id). E.g. RelanzarCompra on CompraHotel: the waiting queue.
        map.put("rowActionUseCases", repository.findAllOfType(UseCaseEntity.class).stream()
                .filter(uc -> aggregate.id().equals(uc.rowActionForAggregateId()))
                .filter(uc -> uc.inputModelId() == null || uc.inputModelId().isBlank())
                .map(uc -> {
                    var action = new HashMap<String, Object>();
                    action.put("className", capitalize(uc.name()));
                    action.put("fieldName", uncapitalize(capitalize(uc.name())));
                    action.put("slug", uc.name().toLowerCase().replaceAll("[^a-z0-9]", ""));
                    action.put("title", uc.title() != null && !uc.title().isBlank() ? uc.title() : uc.name());
                    action.put("roles", effectiveAllowedRoles(uc));
                    action.put("confirm", uc.confirm() != null ? uc.confirm() : "");
                    return (Object) action;
                })
                .toList());

        if (!map.containsKey("operations") || map.get("operations") == null) {
            map.put("operations", List.of());
        } else {
            map.put("operations", aggregate.operations().stream()
                    .filter(operation -> operation.type() != null && "CUSTOM".equals(operation.type()))
                    .map(operationEntity -> new OperationDto(
                            operationEntity.id(),
                            operationEntity.name(),
                            operationEntity.inputModelId(),
                            operationEntity.outputModelId(),
                            splitCsv(operationEntity.preconditions()),
                            listFromJson(operationEntity.sets(), FieldValueSettingDto.class),
                            splitCsv(operationEntity.emits()),
                            OperationType.valueOf(operationEntity.type()),
                            operationEntity.paginated(),
                            operationEntity.defaultPageSize(),
                            operationEntity.intent()
                    ))
                    .map(op -> {
                        var opMap = fromJson(toJson(op));
                        // the operation's Input record exists only when its model has fields
                        opMap.put("hasInput", operationInputOf(op.inputModelId()) != null);
                        opMap.put("pureTransition", aggregate.operations().stream()
                                .anyMatch(o -> o.id() != null && o.id().equals(op.id()) && isPureTransition(o, aggregate)));
                        // the lifecycle's transitions this operation makes: from which states, to which
                        // (several per origin, picked by their guards in order: X-16)
                        opMap.put("transitions", transitionsOf(aggregate, op.id(), op.name()));
                        // the generic «change status» of a flow defined by data (X-15)
                        var flowTarget = flowChangeTarget(aggregate, op.id());
                        if (flowTarget != null) opMap.put("flowTarget", flowTarget);
                        return opMap;
                    })
                    .toList());
        }
        // whether an operation says, while it runs, which events happened
        map.put("announces", aggregate.operations() != null && aggregate.operations().stream()
                .filter(o -> "CUSTOM".equals(o.type()))
                .anyMatch(o -> o.id() != null && !eventsRegisteredBy(aggregate.id(), o.id()).isEmpty()));
        // The explicit state machine: where it is born, which operations move it, when it can be edited
        if (aggregate.lifecycle() != null && aggregate.lifecycle().initialState() != null
                && !aggregate.lifecycle().initialState().isBlank()) {
            var lc = new HashMap<String, Object>();
            var stateField = aggregate.lifecycle().stateField() != null && !aggregate.lifecycle().stateField().isBlank()
                    ? aggregate.lifecycle().stateField() : "status";
            lc.put("stateField", stateField);
            lc.put("initialState", aggregate.lifecycle().initialState());
            lc.put("editableStates", aggregate.lifecycle().editableStates());
            var flow = statusFlowOf(aggregate);
            if (flow != null) lc.put("flow", flow);
            map.put("lifecycle", lc);
        } else {
            map.remove("lifecycle");
        }
        // With operations the aggregate has behaviour: it changes through them, never by a
        // generic update that would overwrite its state and skip their rules.
        // unless it is declared editable too (a draft written freely, moved on by operations).
        map.put("behavioural", map.get("operations") instanceof List<?> ops && !ops.isEmpty()
                && !Boolean.TRUE.equals(aggregate.editable()));

        if (!map.containsKey("invariants") || map.get("invariants") == null) {
            map.put("invariants", List.of());
        }

        if (aggregate.modelId() != null && !aggregate.modelId().isBlank()) {
            var modelEntity = repository.findById(aggregate.modelId(), ModelEntity.class).orElse(null);
            if (modelEntity != null && modelEntity.fields() != null) {
                var contentFields = contentSupport.fieldsOf(aggregate);
                var fields = modelEntity.fields().stream()
                        .map(f -> {
                            var fieldMap = new HashMap<String, Object>();
                            fieldMap.put("name", f.name());
                            fieldMap.put("columnName", snakeCase("col_" + f.name()));
                            fieldMap.put("basicType", f.basicType());
                            fieldMap.put("searchable", true);
                            fieldMap.put("visible", true);
                            fieldMap.put("mandatory", mandatory(f));
                            // kept by the system (a state, a number, who asked): read-only in the form,
                            // and the generic update keeps what is stored
                            fieldMap.put("readonly", Boolean.TRUE.equals(f.readOnly()) || f.workedOut() || f.numbered());
                            fieldMap.put("label", labelOf(f));
                            permissionToSee(aggregate, f).ifPresent(id -> {
                                fieldMap.put("seenWith", asks(id, isScoped(aggregate)));
                                fieldMap.put("seenKey", scopeKeys(asks(id, isScoped(aggregate))).getFirst());
                            });
                            fieldMap.put("priority", f.priority());
                            fieldMap.put("identifier", Boolean.TRUE.equals(f.identifier()));
                            // how Mateu shows it (richText, html, markdown, textarea…)
                            fieldMap.put("stereotype", f.stereotype() != null ? f.stereotype().name() : null);
                            // validations beyond required (X-13): annotations for the form, a length for the column
                            fieldMap.put("constraints", f.basicType() ? FieldConstraints.annotations(f) : List.of());
                            // shown / required by feature switches, for the caller (X-06)
                            var visibleWhen = fieldCondition(aggregate, f.visibleWhen(), f.name(), "visibleWhen");
                            if (visibleWhen != null) fieldMap.put("visibleWhenJava", visibleWhen);
                            var requiredWhen = fieldCondition(aggregate, f.requiredWhen(), f.name(), "requiredWhen");
                            if (requiredWhen != null) fieldMap.put("requiredWhenJava", requiredWhen);
                            var maxLength = f.basicType() && !f.longText() ? FieldConstraints.maxLength(f) : null;
                            if (maxLength != null) fieldMap.put("maxLength", maxLength);
                            if (contentFields.contains(f)) {
                                fieldMap.put("content", contentSupport.uploadOf(f));
                                fieldMap.put("maxLength", ContentSupport.REFERENCE_LENGTH);
                            }
                            // a list of another model has no class of its own: the aggregate keeps it as JSON,
                            // which is what the form's inline grid hands the command
                            var jsonList = !f.basicType() && f.modelId() != null && !f.modelId().isBlank()
                                    && f.type() == FieldDataType.array;
                            // a collection of a child entity: the same JSON for the domain, the command and
                            // the form's inline grid, but stored as rows of a child table (X-10)
                            var child = childEntityOf(aggregate, f).orElse(null);
                            if (child != null) {
                                fieldMap.put("type", "Wrapper");
                                fieldMap.put("primitiveType", "json");
                                fieldMap.put("children", true);
                                fieldMap.put("childClass", toTypeName(child.name()) + "Entity");
                                fieldMap.put("money", false);
                                // a listing row has no room for a collection, nor can a text search match it
                                fieldMap.put("searchable", false);
                                fieldMap.put("visible", false);
                                repository.findById(child.modelId(), ModelEntity.class).ifPresent(gm -> {
                                    fieldMap.put("modelId", gm.id());
                                    fieldMap.put("gridClass", toTypeName(gm.name()) + "Fila");
                                });
                            } else if (f.basicType() || jsonList) {
                                fieldMap.put("type", "Wrapper");
                                fieldMap.put("primitiveType", jsonList ? "json" : mapFieldDataType(f.type()));
                                if (jsonList) {
                                    // the CRUD form edits it as an inline grid of this row class
                                    fieldMap.put("modelId", f.modelId());
                                    repository.findById(f.modelId(), ModelEntity.class).ifPresent(gm ->
                                            fieldMap.put("gridClass", toTypeName(gm.name()) + "Fila"));
                                }
                                if (contentFields.contains(f)) {
                                    // a listing row has no room for a reference, nor is it a text to search
                                    fieldMap.put("searchable", false);
                                    fieldMap.put("visible", false);
                                }
                                // money and number are both decimals; a listing shows money with 2 decimals
                                fieldMap.put("money", f.type() == FieldDataType.money);
                            } else if (f.enumId() != null && !f.enumId().isBlank()) {
                                fieldMap.put("type", "ValueObject");
                                fieldMap.put("primitiveType", null);
                            } else {
                                // a value object of one value is kept as that value; anything with fields
                                // of its own (a value object, one other model) as its JSON
                                var single = f.valueObjectId() == null || f.valueObjectId().isBlank() ? null
                                        : repository.findById(f.valueObjectId(), ValueObjectEntity.class)
                                        .map(GenerateCodeUseCase::singleValueType).orElse(null);
                                fieldMap.put("type", "Wrapper");
                                fieldMap.put("primitiveType", single != null ? mapFieldDataType(single) : "json");
                                fieldMap.put("money", single == FieldDataType.money);
                            }
                            if (!f.basicType() && f.enumId() != null && !f.enumId().isBlank()) fieldMap.put("enumConstants", enumConstantsOf(f.enumId()));
                            fieldMap.put("isEnum",
                                    !f.basicType() && f.enumId() != null && !f.enumId().isBlank());
                            return (Object) fieldMap;
                        })
                        .toList();
                map.put("fields", fields);
                map.put("naturalKeys", naturalKeysOf(aggregate));
                map.put("childCollections", childCollectionsOf(aggregate));
                map.put("uniqueKeyFinders", uniqueKeysOf(aggregate));
            } else {
                map.put("fields", List.of());
            }
        } else {
            map.put("fields", List.of());
        }
        map.putIfAbsent("naturalKeys", List.of());
        map.putIfAbsent("childCollections", List.of());
        map.putIfAbsent("uniqueKeyFinders", List.of());
        // optimistic locking (X-18): a version that travels from the row to the form and back
        map.put("versioned", isVersioned(aggregate));
        // a code table (X-03): its rows are offered by GET /lov/{slug}
        repository.findById(aggregate.id(), io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CodeTableEntity.class)
                .ifPresent(ct -> map.put("codeTable", Map.of(
                        "slug", aggregate.name().toLowerCase().replaceAll("[^a-z0-9]", ""),
                        "scoped", Boolean.TRUE.equals(ct.scoped()))));

        // the screens' create/update/delete honour the roles modelled on the aggregate's CRUD use cases
        var crudIds = io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudUseCases.idsOf(aggregate.id());
        var crudRoles = new HashMap<String, List<String>>();
        for (var i = 0; i < 3; i++) {
            var role = List.of("create", "update", "delete").get(i);
            crudRoles.put(role, localPermissions() ? permissionTo(role, aggregate)
                    : repository.findById(crudIds.get(i), UseCaseEntity.class).map(this::effectiveAllowedRoles).orElse(List.of()));
        }
        map.put("crudRoles", crudRoles);
        if (aggregate.deletion() != null && !blank(aggregate.deletion().previewUseCaseId())) {
            repository.findById(aggregate.deletion().previewUseCaseId(), UseCaseEntity.class).ifPresent(uc -> {
                map.put("deletePreview", Map.of(
                        "className", capitalize(uc.name()),
                        "fieldName", uncapitalize(capitalize(uc.name())),
                        "slug", uc.name().toLowerCase().replaceAll("[^a-z0-9]", ""),
                        "answers", repository.findById(uc.outputModelId(), ModelEntity.class).orElseThrow().fields().stream().map(f -> f.name()).toList()));
            });
        }
        map.put("queryRoles", rolesOfRows(aggregate));
        customDeleteOf(aggregate).ifPresent(useCase -> map.put("customDelete", Map.of(
                "className", toTypeName(useCase.name()),
                "slug", useCase.name().toLowerCase().replaceAll("[^a-z0-9]", ""))));
        map.put("tableName", aggregateTableName(aggregate));
        putAccess(aggregate, map);
        putDateRanges(aggregate, map);
        var amounts = moneyFieldsOf(aggregate);
        map.put("moneyFields", amounts);
        map.put("moneyCurrencies", amounts.stream().map(a -> (String) a.get("currency")).filter(c -> !c.isEmpty()).distinct().toList());
        map.put("counters", countersOf(aggregate));
        map.put("audited", isAudited(aggregate));
        var numbers = numbersOf(aggregate);
        numbers.stream().filter(n -> !n.errors().isEmpty()).findFirst().ifPresent(n -> {
            throw new IllegalStateException(aggregate.name() + ": " + String.join(" ", n.errors()));
        });
        map.put("numbers", numbers.stream().map(n -> Map.of("name", n.name(), "series", n.series(), "value", n.value(), "needs", n.needs(), "scoped", n.scoped())).toList());
        if (numbers.stream().anyMatch(Numbering.Numbered::dated)) map.put("numbersDay", businessDateCall(contextOfAggregate(aggregate.id()), "today"));
        var computed = ComputedFields.of(fieldsOf(aggregate.modelId()));
        if (!computed.errors().isEmpty()) throw new IllegalStateException(aggregate.name() + ": " + String.join(" ", computed.errors()));
        map.put("computedFields", computed.fields().stream().map(c -> Map.of("name", c.name(), "expression", c.expression(), "java", c.java())).toList());
        map.put("personalFields", fieldsOf(aggregate.modelId()).stream().filter(f -> isPersonal(f, new HashSet<>())).map(ModelFieldEntity::name).toList());
        if (!isEventSourced(aggregate)) keptIn(aggregate).ifPresent(system -> map.put("kept", Map.of("system", system)));

        return map;
    }

    // ─── Tenancy (the project's scope) and access policies ───────────────────

    /**
     * The project's scope: declared, or the default one ({@code tenantId}) when the project says
     * {@code tenancyStrategy: SHARED_SCHEMA} (on the project or its deployment). Null: no scoping.
     */
    private io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScopeEntity scopeOf(ProjectEntity project) {
        if (project == null) return null;
        if (project.scope() != null) return project.scope();
        var strategy = project.tenancyStrategy();
        if (strategy == null) {
            strategy = repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity.class).stream()
                    .filter(d -> io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity.idFor(project.id()).equals(d.id()))
                    .map(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity::tenancyStrategy)
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
        return strategy == io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.TenancyStrategy.SHARED_SCHEMA
                ? io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScopeEntity.builder().build() : null;
    }

    /**
     * The scope field of a read model's rows (X-01): the project's scope field when the read model
     * declares it and is not listed as global; null when its rows are visible to every scope.
     */
    private String readModelScopeField(ReadModelEntity readModel) {
        var scope = scopeOf(currentProject);
        if (scope == null || readModel == null || scope.globalAggregateIds().contains(readModel.id())) return null;
        var model = readModel.modelId() == null ? null : repository.findById(readModel.modelId(), ModelEntity.class).orElse(null);
        if (model == null || model.fields() == null) return null;
        var field = scope.fieldOrDefault();
        return model.fields().stream().anyMatch(f -> field.equals(f.name()) && f.basicType()) ? field : null;
    }

    /** Whether the aggregate's rows belong to a scope: the project has one and it is not a global table. */
    private boolean isScoped(AggregateEntity aggregate) {
        var scope = scopeOf(currentProject);
        return scope != null && aggregate != null && !scope.globalAggregateIds().contains(aggregate.id())
                // the feature settings hold every level (global, group, unit, user): not one scope's rows
                && !modelSugar.isFeatureSettings(aggregate.id());
    }

    /** The access policies declared for this aggregate, in any bounded context. */
    private List<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AccessPolicyEntity> accessPoliciesOf(AggregateEntity aggregate) {
        return repository.findAllOfType(BoundedContextEntity.class).stream()
                .flatMap(bc -> (bc.accessPolicies() != null ? bc.accessPolicies()
                        : List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AccessPolicyEntity>of()).stream())
                .filter(p -> aggregate.id().equals(p.appliesToId()))
                .toList();
    }

    /** Whether a context needs the ScopeContext port: a scoped aggregate or an access policy in it. */
    private boolean needsScopeContext(BoundedContextEntity boundedContext) {
        return (boundedContext.aggregateIds() != null ? boundedContext.aggregateIds() : List.<String>of()).stream()
                .map(id -> repository.findById(id, AggregateEntity.class).orElse(null))
                .filter(java.util.Objects::nonNull)
                .anyMatch(a -> isScoped(a) || !accessPoliciesOf(a).isEmpty())
                || (boundedContext.readModelIds() != null ? boundedContext.readModelIds() : List.<String>of()).stream()
                        .map(id -> repository.findById(id, ReadModelEntity.class).orElse(null))
                        .anyMatch(rm -> rm != null && readModelScopeField(rm) != null);
    }

    private Map<String, Object> scopeMap(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScopeEntity scope) {
        var m = new HashMap<String, Object>();
        var field = scope != null ? scope.fieldOrDefault() : "tenantId";
        m.put("field", field);
        m.put("enabled", scope != null);
        m.put("label", scope != null && scope.label() != null && !scope.label().isBlank() ? scope.label() : field);
        m.put("claim", scope != null && scope.claim() != null && !scope.claim().isBlank() ? scope.claim() : field);
        m.put("header", scope != null && scope.header() != null && !scope.header().isBlank() ? scope.header() : "X-Scope");
        m.put("grantType", scope != null && scope.grantType() != null ? scope.grantType() : "");
        m.put("allScopesRoles", scope != null && !scope.allScopesRoles().isEmpty() ? scope.allScopesRoles() : List.of("SYSTEM", "SISTEMA"));
        return m;
    }

    /**
     * What the persistence adapters need to keep a row in its scope and its policies: the scope
     * column (and whether the model already has it as a field) and every policy as a Java predicate.
     */
    @SuppressWarnings("unchecked")
    private void putAccess(AggregateEntity aggregate, Map<String, Object> map) {
        var fields = map.get("fields") instanceof List<?> l ? (List<Map<String, Object>>) l : List.<Map<String, Object>>of();
        var getters = new java.util.LinkedHashMap<String, String>();
        for (var f : fields) {
            var name = (String) f.get("name");
            if (name == null || "id".equals(name)) continue;
            getters.put(name, "Entity".equals(f.get("type")) ? "e.get" + capitalize(name) + "Id()" : "e.get" + capitalize(name) + "()");
        }
        if (isScoped(aggregate)) {
            var scope = scopeMap(scopeOf(currentProject));
            var field = (String) scope.get("field");
            scope.put("column", snakeCase("col_" + field));
            scope.put("declared", getters.containsKey(field));
            getters.putIfAbsent(field, "e.get" + capitalize(field) + "()");
            map.put("scope", scope);
        }
        var policies = new ArrayList<Map<String, Object>>();
        // an event-sourced aggregate is checked on its current-state snapshot, like any other row
        for (var p : accessPoliciesOf(aggregate)) {
            var java = AccessPolicyExpression.toJava(p.expression(), getters);
            if (java.isEmpty()) {
                log.warn("Access policy '{}' of {} is not understood ({}): its rows are denied until it is rewritten.",
                        p.name(), aggregate.name(), p.expression());
            }
            var pm = new HashMap<String, Object>();
            pm.put("name", p.name() != null ? p.name() : p.id());
            pm.put("expression", p.expression() == null ? "" : p.expression().replace("*/", "* /"));
            pm.put("java", java.orElse("false"));
            pm.put("translated", java.isPresent());
            policies.add(pm);
        }
        map.put("accessPolicies", policies);
        map.put("guarded", map.containsKey("scope") || !policies.isEmpty());
        if (localPermissions()) map.put("readKeys", scopeKeys(permissionToRead(aggregate)));
    }

    /** The basic type a value object of one value has; null when it has fields of its own. */
    private static FieldDataType singleValueType(ValueObjectEntity vo) {
        if (vo.modelId() != null && !vo.modelId().isBlank() || vo.fieldsJson() != null && !vo.fieldsJson().isBlank()) return null;
        return java.util.Arrays.stream(FieldDataType.values())
                .filter(t -> t.name().equalsIgnoreCase(vo.dataType())).findFirst().orElse(FieldDataType.string);
    }

    private String mapFieldDataType(FieldDataType type) {
        if (type == null) return "string";
        return switch (type) {
            case integer -> "integer";
            case number, money -> "decimal";
            case date -> "date";
            case time -> "time";
            case dateTime -> "datetime";
            case bool -> "bool";
            case file -> "file";
            default -> "string";
        };
    }

    // ─── File I/O ─────────────────────────────────────────────────────────────

    /** Generates the developer-owned custom boundedContext: structure is generated, contents scaffolded once. */
    private void generateCustomBoundedContext(ProjectEntity project, ServiceEntity service, String serviceDir, String serviceName) {
        var customDir = serviceDir + "/" + serviceName + "-custom";
        var packageDir = project.packageName().replace(".", "/");
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));

        createDir(customDir, "");
        model.put("ownDependencies", ownDependencies(new File(contained(new File(customDir)), "dependencies.xml")));
        createFile(customDir, model, "custom-pom.ftl", "pom.xml");
        createDir(customDir, "src/main/java/" + packageDir + "/custom");
        createFile(customDir, model, "custom-package-info.ftl",
                "src/main/java/" + packageDir + "/custom/package-info.java");
    }

    /**
     * What the developer's code needs besides what modux gives it: {@code {service}-custom/dependencies.xml}, theirs
     * and never written here, holds a Maven {@code <dependencies>} element that goes into the generated pom as it is.
     */
    static String ownDependencies(File file) {
        if (!file.isFile()) return "";
        try {
            var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var root = factory.newDocumentBuilder().parse(file).getDocumentElement();
            if (!"dependencies".equals(root.getTagName())) throw new IllegalArgumentException("its root is <" + root.getTagName() + ">, not <dependencies>");
            var children = root.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                if (children.item(i) instanceof org.w3c.dom.Element e && !"dependency".equals(e.getTagName())) {
                    throw new IllegalArgumentException("<" + e.getTagName() + "> is not a <dependency>");
                }
            }
            var text = Files.readString(file.toPath());
            var from = text.indexOf('>', text.indexOf("<dependencies")) + 1;
            var to = text.lastIndexOf("</dependencies>");
            return to < from ? "" : text.substring(from, to).strip();
        } catch (java.io.IOException | javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException | IllegalArgumentException e) {
            throw new IllegalArgumentException(file + ": " + e.getMessage(), e);
        }
    }

    /** Writes a developer-owned file only if it does not already exist (scaffold once, never overwrite). */
    private void createCustomFile(String baseDir, Map<String, Object> model, String template, String destFile) {
        var file = contained(new File(baseDir + "/" + destFile));
        if (file.exists()) {
            return; // developer-owned: never overwritten, not tracked in the manifest
        }
        renderFile(file, model, template);
    }

    private void createFile(String baseDir, Map<String, Object> model, String template, String destFile) {
        var file = contained(new File(baseDir + "/" + destFile));
        warnIfTampered(file);
        renderFile(file, model, template);
        recordGenerated(file);
    }

    /** Copies a generator classpath resource verbatim into the generated tree (static assets). */
    @SneakyThrows
    private void copyClasspathResource(String resource, String destPath) {
        try (var in = this.getClass().getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("Missing generator resource " + resource);
            var dest = contained(new File(destPath));
            if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
            java.nio.file.Files.write(dest.toPath(), in.readAllBytes());
        }
    }

    @SneakyThrows
    private void renderFile(File file, Map<String, Object> model, String template) {
        file = contained(file);
        var cfg = new freemarker.template.Configuration(freemarker.template.Configuration.VERSION_2_3_32);
        cfg.setClassForTemplateLoading(this.getClass(), "/templates");
        cfg.setDefaultEncoding("UTF-8");
        for (var v : GeneratedDependencies.templateVariables().entrySet()) cfg.setSharedVariable(v.getKey(), v.getValue());
        for (var v : TemplateEscapes.sharedVariables().entrySet()) cfg.setSharedVariable(v.getKey(), v.getValue());
        for (var v : io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionPolicies.templateVariables(localPermissions(), localPermissions() ? (String) authorizationMap(currentProject).get("administrationApp") : null).entrySet()) cfg.setSharedVariable(v.getKey(), v.getValue());

        var t = cfg.getTemplate(template);
        var parent = file.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }

        // Finish evaluation before opening the destination. A template error must not truncate
        // an existing generated file or leave behind a partial create-once custom file.
        var out = new StringWriter();
        t.process(model, out);
        Files.writeString(file.toPath(), formatIfJava(file, marked(out.toString(), model, template)));
    }

    /** The class that stands for an element, and what its template calls that element. */
    private static final Map<String, String> CLASS_OF = Map.ofEntries(Map.entry("usecase.ftl", "usecase"), Map.entry("crud-trio-usecase.ftl", "trio"),
            Map.entry("usecase-rest-controller.ftl", "usecase"), Map.entry("usecase-page.ftl", "usecase"), Map.entry("aggregate.ftl", "aggregate"),
            Map.entry("domain-event.ftl", "event"), Map.entry("integration-event.ftl", "integrationEvent"), Map.entry("drawn-api-controller.ftl", "api"),
            Map.entry("page-form.ftl", "page"), Map.entry("page-dashboard.ftl", "page"), Map.entry("page-wizard.ftl", "page"),
            Map.entry("page-crud.ftl", "page"), Map.entry("page-composed.ftl", "page"));

    /** What is on its way out says so in its class: whoever still calls it reads it in their IDE. */
    private String marked(String code, Map<String, Object> model, String template) {
        var element = CLASS_OF.get(template);
        if (element == null || !(model.get(element) instanceof Map<?, ?> map) || map.get("id") == null || !deprecatedIds().contains(map.get("id"))) return code;
        return code.replaceFirst("(?m)^public (?=(final |abstract )?(class|record) )", "@Deprecated\npublic ");
    }

    private java.util.Set<String> deprecatedIds;

    private java.util.Set<String> deprecatedIds() {
        if (deprecatedIds == null) deprecatedIds = new io.mateu.modux.modeldrivengenerator.application.usecases.model.DeprecatedElements(store.allElements()).ids();
        return deprecatedIds;
    }

    /** What else of a context listens to events: its projections, and what joins several into one. */
    private List<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Consumed> listening(
            ServiceEntity service, BoundedContextEntity context) {
        var out = new java.util.LinkedHashSet<io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Consumed>();
        for (var id : context.projectionIds() == null ? List.<String>of() : context.projectionIds()) {
            var projection = repository.findById(id, ProjectionEntity.class).filter(p -> inScope(p.id())).orElse(null);
            // one that polls a table or an API has no use for its handlers
            if (projection == null || projection.handlers() == null || pollSourceOf(projection) != null) continue;
            // how the state of an aggregate gets to its copies is nobody's contract: the dependency on the aggregate says it
            if (!blank(projection.sourceAggregateId())) continue;
            for (var handler : projection.handlers()) {
                if (handler.domainEventId() == null) continue;
                repository.findById(handler.domainEventId(), DomainEventEntity.class).ifPresent(e -> out.add(
                        new io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.EventCatalog.Consumed(
                                service.name(), "projection", projection.name(), topicWrittenFor(e), e.name(), payloadModelOf(e))));
            }
        }
        for (var aggregation : aggregationsOf(context)) {
            for (var source : aggregation.sources() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EventAggregationSourceEntity>of() : aggregation.sources()) {
                if (source.eventId() == null) continue;
                repository.findById(source.eventId(), IntegrationEventEntity.class).map(e -> new io.mateu.modux.modeldrivengenerator.application.usecases.project
                                .generatecode.catalog.EventCatalog.Consumed(service.name(), "aggregation", aggregation.name(), e.topicName(), e.name(), e.payloadModelId()))
                        .or(() -> repository.findById(source.eventId(), DomainEventEntity.class).map(e -> new io.mateu.modux.modeldrivengenerator.application.usecases
                                .project.generatecode.catalog.EventCatalog.Consumed(service.name(), "aggregation", aggregation.name(), e.topicName(), e.name(), payloadModelOf(e))))
                        .filter(c -> !blank(c.topic())).ifPresent(out::add);
            }
        }
        return List.copyOf(out);
    }

    private java.util.Set<String> deprecatedSystems() {
        return java.util.stream.Stream.concat(
                store.findAllOfType(ServiceEntity.class).stream().filter(s -> deprecatedIds().contains(s.id())).map(ServiceEntity::name),
                store.findAllOfType(ExternalSystemEntity.class).stream().filter(s -> deprecatedIds().contains(s.id())).map(ExternalSystemEntity::name))
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
    }

    /** The day each contract is withdrawn, by the same names. */
    private java.util.Map<String, String> sunsets(List<ServiceEntity> services) {
        var out = new java.util.HashMap<String, String>();
        for (var e : store.allElements()) {
            var date = io.mateu.modux.modeldrivengenerator.application.usecases.model.DeprecatedElements.sunsetOf(e);
            if (date.isEmpty()) continue;
            sunsetOf(e.getClass().getSimpleName(), date);
            switch (e) {
                case UseCaseEntity u -> services.forEach(s -> out.put(s.name() + "/" + u.name(), date));
                case io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity a -> out.put("api:" + a.name() + " " + pathVersionOf(a), date);
                case DomainEventEntity d -> out.put("event:" + d.name(), date);
                case IntegrationEventEntity i -> out.put("event:" + i.name(), date);
                default -> { }
            }
        }
        return out;
    }

    /** What the contracts say is on its way out: {@code service/useCase}, {@code api:name version} and {@code event:name}. */
    private java.util.Set<String> deprecatedContracts(List<ServiceEntity> services) {
        var out = new java.util.HashSet<String>();
        if (deprecatedIds().isEmpty()) return out;
        for (var u : store.findAllOfType(UseCaseEntity.class)) {
            if (deprecatedIds().contains(u.id())) services.forEach(s -> out.add(s.name() + "/" + u.name()));
        }
        store.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity.class).stream()
                .filter(a -> deprecatedIds().contains(a.id())).forEach(a -> out.add("api:" + a.name() + " " + pathVersionOf(a)));
        store.findAllOfType(DomainEventEntity.class).stream().filter(e -> deprecatedIds().contains(e.id())).forEach(e -> out.add("event:" + e.name()));
        store.findAllOfType(IntegrationEventEntity.class).stream().filter(e -> deprecatedIds().contains(e.id())).forEach(e -> out.add("event:" + e.name()));
        return out;
    }

    // ─── Generated-zone integrity (manifest) ───────────────────────────────────

    private String relPath(File file) {
        return generationRoot.relativize(file.toPath().toAbsolutePath().normalize()).toString();
    }

    private void warnIfTampered(File file) {
        if (generationRoot == null || !file.exists()) {
            return;
        }
        // a file written twice in one generation (a UI's home replacing the service's default one)
        // already holds this run's first version: only its first write compares with the last run
        if (currentManifest.containsKey(relPath(file))) {
            return;
        }
        var prev = previousManifest.get(relPath(file));
        if (prev != null && !prev.equals(hashFile(file))) {
            log.warn("Generated file was edited by hand and is being overwritten: {} — put custom logic in the *-custom module instead.",
                    relPath(file));
        }
    }

    private void recordGenerated(File file) {
        if (generationRoot != null) {
            currentManifest.put(relPath(file), hashFile(file));
        }
    }

    @SneakyThrows
    private String hashFile(File file) {
        var digest = java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file.toPath()));
        var sb = new StringBuilder();
        for (var b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    @SneakyThrows
    private Map<String, String> loadManifest() {
        var path = generationRoot.resolve(".modux/generated-manifest.json");
        if (!Files.exists(path)) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        Map<String, String> m = new com.fasterxml.jackson.databind.ObjectMapper().readValue(path.toFile(), Map.class);
        return m;
    }

    /** A failed full run may already have written files. Only trust those completed writes.
     * Keep the original fingerprints for untouched files so the next run still detects edits
     * and orphans. A failure before the first write has nothing to recover. */
    private void recoverManifest(Exception failure) {
        if (generationScope != null || currentManifest.isEmpty()) return;
        var recovered = new HashMap<>(previousManifest);
        recovered.putAll(currentManifest);
        try {
            writeManifest(recovered);
        } catch (java.io.IOException | RuntimeException recoveryFailure) {
            failure.addSuppressed(recoveryFailure);
        }
    }

    @SneakyThrows
    private void saveManifest() {
        writeManifest(currentManifest);
    }

    private void writeManifest(Map<String, String> hashes) throws java.io.IOException {
        var path = generationRoot.resolve(".modux/generated-manifest.json");
        Files.createDirectories(path.getParent());
        // Use the ordinary file creation mode (including umask) on first publication.
        var temp = Files.createFile(path.resolveSibling("generated-manifest-" + java.util.UUID.randomUUID() + ".tmp"));
        try {
            if (Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                var attrs = Files.getFileAttributeView(path, java.nio.file.attribute.PosixFileAttributeView.class,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS);
                if (attrs != null) Files.setPosixFilePermissions(temp, attrs.readAttributes().permissions());
            }
            Files.writeString(temp, new com.fasterxml.jackson.databind.ObjectMapper()
                    .writerWithDefaultPrettyPrinter().writeValueAsString(new java.util.TreeMap<>(hashes)));
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * The generated zone is fully owned by the generator, so files the model no longer produces
     * are deleted on regeneration — otherwise stale adapters (an async consumer whose use case
     * went REST, say) linger and keep compiling against the new code. Safety valve: a file whose
     * content no longer matches what we generated (hand-edited despite the contract) is left in
     * place with a warning instead of being destroyed.
     */
    private void reportOrphanedGeneratedFiles() {
        previousManifest.entrySet().stream()
                .filter(e -> !currentManifest.containsKey(e.getKey()))
                .forEach(e -> {
                    var file = generationRoot.resolve(e.getKey()).normalize();
                    if (!file.startsWith(generationRoot)) {
                        log.warn("Manifest entry outside the output folder ignored: {}", e.getKey());
                        return;
                    }
                    if (!Files.exists(file)) {
                        return;
                    }
                    if (!e.getValue().equals(hashFile(file.toFile()))) {
                        log.warn("Orphaned generated file was edited by hand, NOT deleting it: {}", e.getKey());
                        return;
                    }
                    try {
                        Files.delete(file);
                        log.info("Deleted generated file no longer produced by the model: {}", e.getKey());
                    } catch (java.io.IOException ex) {
                        log.warn("Could not delete orphaned generated file {}: {}", e.getKey(), ex.getMessage());
                    }
                });
    }

    /**
     * google-java-format needs jdk.compiler internals opened up; a JVM launched without
     * the --add-exports flags (an IDE run config, typically) can't format AT ALL —
     * probe once, warn once with the fix, and generate unformatted quietly after that.
     */
    private static volatile Boolean formatterAvailable;

    private String formatIfJava(File file, String source) {
        if (!file.getName().endsWith(".java")) return source;
        var tidy = JavaTidy.tidy(source);
        if (Boolean.FALSE.equals(formatterAvailable)) return tidy;
        try {
            var formatted = new Formatter().formatSource(tidy);
            formatterAvailable = Boolean.TRUE;
            return formatted;
        } catch (NoClassDefFoundError | IllegalAccessError e) {
            formatterAvailable = Boolean.FALSE;
            log.warn("""
                    The generated-code formatter cannot start on this JVM — the .java files \
                    are generated UNFORMATTED. Add to the JVM startup options (VM options):
                    --add-exports jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED \
                    --add-exports jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED \
                    --add-exports jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED \
                    --add-exports jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED \
                    --add-exports jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED \
                    --add-exports jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED \
                    --add-exports jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED""");
        } catch (Throwable e) {
            log.warn("Could not format generated file {}", file.getAbsolutePath(), e);
        }
        return tidy;
    }

    private void createDir(String baseDir, String dir) {
        contained(new File(baseDir + "/" + dir)).mkdirs();
    }

    /**
     * Every file the generator writes, creates or deletes stays inside the output folder: a path
     * that resolves outside it (a model name that is not an identifier, a tampered manifest) is
     * refused before anything is written.
     */
    private File contained(File file) {
        if (generationRoot == null) return file;
        var path = file.toPath().toAbsolutePath().normalize();
        if (!path.startsWith(generationRoot)) {
            throw new IllegalArgumentException("Refusing to write " + file + ": it resolves outside the output folder "
                    + generationRoot + ". A model element name used in file names must be an identifier"
                    + " (no '/', '\\', '..' or control characters) — run the lint.");
        }
        return path.toFile();
    }

    /** Null/blank-safe CSV split: returns an empty list instead of NPE-ing on null. */
    private List<String> splitCsv(String value) {
        if (value == null || value.isBlank()) return List.of();
        return Arrays.asList(value.split(","));
    }

    /**
     * The modeled body of an operation as a template model: its explicit {@code steps}, or the
     * desugaring of its legacy {@code preconditions}/{@code sets}/{@code emits} (operation-body.md
     * §7) — so both flavours drive the same scaffold. Recursive, mirroring control-flow nesting.
     */
    private List<Map<String, Object>> operationStepsModel(OperationEntity operation) {
        return stepsToModel(OperationBodyDesugar.effectiveSteps(operation));
    }

    /**
     * Generates a domain service (operation-body.md Phase 4): a stateless coordinator interface in
     * the owning bounded context, plus a developer-owned {@code Default…} impl in the custom zone
     * for what the model does not say. An operation is given the aggregates its steps name, and what its
     * input model says; it neither loads nor saves them, because the domain knows no repository: the use
     * case that calls it does.
     */
    private void generateDomainService(ProjectEntity project, ServiceEntity service,
            BoundedContextEntity boundedContext, String boundedContextDir, String boundedContextPackageDir,
            DomainServiceEntity domainService) {
        var typeName = toTypeName(domainService.name());
        var operations = new ArrayList<Map<String, Object>>();
        // the names of the operations are taken: a step by hand cannot be called like one
        var usedNames = new HashSet<String>();
        for (var op : domainService.operations()) usedNames.add(sanitizeIdentifier(op.name()));
        var readsLists = false;
        for (var op : domainService.operations()) {
            Map<String, Object> m = new HashMap<>();
            m.put("participants", participantsOf(op).stream().map(p -> Map.of("var", p.var(), "type",
                    packageOf(project, boundedContext) + ".domain.aggregates." + p.aggregate().name().toLowerCase() + "." + p.aggregate().name())).toList());
            if (operationInputOf(op.inputModelId()) != null) m.put("inputFields", operationInputOf(op.inputModelId()).get("fields"));
            if (OperationBodyDesugar.hasModeledBody(op)) {
                var hooks = new java.util.LinkedHashMap<String, Map<String, Object>>();
                var body = executableSteps(op.steps(), List.of(), hooks, usedNames, serviceScope(op, boundedContext, packageOf(project, boundedContext)));
                m.put("executableBody", Map.of("body", body, "hooks", new ArrayList<>(hooks.values())));
                readsLists |= readsLists(body);
            }
            m.put("name", op.name());
            if (op.intent() != null) m.put("intent", op.intent());
            m.put("steps", operationStepsModel(op));
            operations.add(m);
        }
        Map<String, Object> model = new HashMap<>();
        model.put("project", projectToMap(project));
        model.put("service", serviceToMap(service));
        model.put("module", boundedContextToMap(boundedContext));
        model.put("domainService", Map.of("name", typeName));
        model.put("operations", operations);

        if (readsLists) {
            createFile(boundedContextDir, model, "list-item.ftl", "src/main/java/" + boundedContextPackageDir + "/domain/ListItem.java");
        }
        createFile(boundedContextDir, model, "domain-service.ftl",
                "src/main/java/" + boundedContextPackageDir + "/domain/services/" + typeName + ".java");

        var customDir = project.outputPath() + "/" + serviceName(service) + "/" + serviceName(service) + "-custom";
        createCustomFile(customDir, model, "domain-service-operation-default.ftl",
                "src/main/java/" + project.packageName().replace(".", "/") + "/custom/Default" + typeName + ".java");
    }

    /**
     * What the body of an operation can name, how each thing is read, and the date the business is on.
     * {@code lists}: the ones that can be gone through → how their JSON text is read; {@code listModels}:
     * what each element is; {@code saves}: an element that can be changed → its list, and what puts it back.
     */
    private record BodyScope(Map<String, String> operands, Map<String, String> fieldTypes, Map<String, String> setters, String today,
            String arguments, String aggregateId, Map<String, String> lists, Map<String, String> listModels, String contextPackage,
            Map<String, KeptList> saves, java.util.function.Function<OperationStepEntity, java.util.Optional<OperationEntity>> callable) {

        BodyScope saving(String itemVar, KeptList save) {
            var saves = new HashMap<>(this.saves);
            if (save == null) saves.remove(itemVar);
            else saves.put(itemVar, save);
            return new BodyScope(operands, fieldTypes, setters, today, arguments, aggregateId, lists, listModels, contextPackage, saves, callable);
        }

        BodyScope with(Map<String, String> moreOperands, Map<String, String> moreLists, Map<String, String> moreModels) {
            var operands = new HashMap<>(this.operands);
            var lists = new HashMap<>(this.lists);
            var models = new HashMap<>(this.listModels);
            operands.putAll(moreOperands);
            lists.putAll(moreLists);
            models.putAll(moreModels);
            return new BodyScope(operands, fieldTypes, setters, today, arguments, aggregateId, lists, models, contextPackage, saves, callable);
        }
    }

    /** The list a loop goes through, in a variable, and the statements that keep it once it changes. */
    private record KeptList(String items, String save) {}

    /** A list of models, which is kept as JSON text. */
    private static boolean isListOfModels(ModelFieldEntity f) {
        return (f.type() == FieldDataType.array || Boolean.TRUE.equals(f.collection())) && !blank(f.modelId());
    }

    /** The same, with what one element of that list says at hand under the name the loop gives it. */
    private BodyScope inside(BodyScope scope, String list, String itemVar) {
        var operands = new HashMap<String, String>();
        var lists = new HashMap<String, String>();
        var models = new HashMap<>(Map.of(itemVar, scope.listModels().get(list)));
        for (var f : fieldsOf(scope.listModels().get(list))) {
            var name = itemVar + "." + f.name();
            if (isListOfModels(f)) {
                lists.put(name, itemVar + ".text(\"" + f.name() + "\")");
                models.put(name, f.modelId());
            } else if (f.basicType() || !blank(f.enumId())) {
                var type = f.basicType() ? mapFieldDataType(f.type()) : "string";
                var reader = switch (type) {
                    case "integer", "decimal", "bool", "date", "time", "datetime" -> type;
                    default -> "text";
                };
                operands.put(name, (reader.equals("text") ? "string" : type) + "|" + itemVar + "." + reader + "(\"" + f.name() + "\")");
            }
        }
        return scope.with(operands, lists, models);
    }

    private static boolean readsLists(List<Map<String, Object>> steps) {
        return steps.stream().anyMatch(s -> s.containsKey("readsList") || String.valueOf(s.get("java")).contains(".domain.ListItem.")
                || java.util.stream.Stream.of("then", "elseBranch", "body").anyMatch(b -> s.get(b) != null && readsLists(asSteps(s.get(b)))));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> asSteps(Object steps) {
        return (List<Map<String, Object>>) steps;
    }

    /**
     * The executable-body model of an operation with an explicit modeled body (operation-body.md
     * §5). Generates real control-flow structure — {@code if}, {@code for}, precondition guards —
     * and, inside it, everything the model says completely: a condition written as a comparison, a
     * field set to a value ({@link ValueExpression}), an event announced. What it does not say is a
     * typed {@code (context, input, loopVars…)} hook the developer writes. Returns {@code {body, hooks}}.
     */
    private Map<String, Object> executableBodyModel(OperationEntity operation, AggregateEntity aggregate,
            BoundedContextEntity boundedContext, String contextPackage) {
        return executableBodyModel(operation, aggregate, boundedContext, contextPackage, java.util.Set.of());
    }

    private static boolean movesLifecycle(AggregateEntity aggregate, OperationEntity operation) {
        return aggregate.lifecycle() != null && aggregate.lifecycle().transitions() != null
                && aggregate.lifecycle().transitions().stream().anyMatch(t -> operation.id().equals(t.operationId()));
    }

    /** {@code callers}: the operations on the way here, which it cannot call back. */
    private Map<String, Object> executableBodyModel(OperationEntity operation, AggregateEntity aggregate,
            BoundedContextEntity boundedContext, String contextPackage, java.util.Set<String> callers) {
        var hooks = new java.util.LinkedHashMap<String, Map<String, Object>>();
        var way = new HashSet<>(callers);
        way.add(operation.id());
        var scope = bodyScope(operation, aggregate, boundedContext, contextPackage, step -> {
            if (step.operationId() == null || way.contains(step.operationId())
                    || step.aggregateId() != null && !step.aggregateId().equals(aggregate.id())) return java.util.Optional.empty();
            // one with something by hand, or that also moves the lifecycle, is more than its steps
            return operationOf(aggregate.id(), step.operationId())
                    .filter(o -> "CUSTOM".equals(o.type()) && OperationBodyDesugar.hasModeledBody(o) && blank(o.preconditions())
                            && !movesLifecycle(aggregate, o) && flowChangeTarget(aggregate, o.id()) == null)
                    .filter(o -> ((List<?>) executableBodyModel(o, aggregate, boundedContext, contextPackage, way).get("hooks")).isEmpty());
        });
        // «execute» is the operation itself
        var body = executableSteps(operation.steps(), List.of(), hooks, new HashSet<>(java.util.Set.of("execute")), scope);
        return Map.of("body", body, "hooks", new ArrayList<>(hooks.values()), "readsLists", readsLists(body));
    }

    private String packageOf(ProjectEntity project, BoundedContextEntity boundedContext) {
        return project.packageName() + "." + boundedContextSlug(boundedContext.name());
    }

    /** What a field of an aggregate is in an expression; null when none can name it. */
    private String operandType(Map<?, ?> field, AggregateEntity aggregate, String contextPackage) {
        if (field.get("enumConstants") instanceof List<?> constants) {
            return InvariantExpression.enumType(contextPackage + ".domain.aggregates." + aggregate.name().toLowerCase() + ".vo."
                    + capitalize(String.valueOf(field.get("name"))), constants.stream().map(String::valueOf).toList());
        }
        if ("Entity".equals(field.get("type"))) return "ref";
        return "Wrapper".equals(field.get("type")) && field.get("primitiveType") != null ? String.valueOf(field.get("primitiveType")) : null;
    }

    /** What an operation receives, as something its steps can name; whether it receives anything. */
    private boolean inputScope(OperationEntity operation, Map<String, String> operands, Map<String, String> lists, Map<String, String> listModels) {
        var input = operationInputOf(operation.inputModelId()) == null ? List.<ModelFieldEntity>of() : fieldsOf(operation.inputModelId());
        for (var f : input) {
            var enumerated = !f.basicType() && f.enumId() != null && !f.enumId().isBlank();
            if (f.type() == FieldDataType.array || Boolean.TRUE.equals(f.collection())) continue;
            var reference = !f.basicType() && !enumerated && !holds(f);
            if (!f.basicType() && !enumerated && !reference) continue;
            // the Input record takes an enumeration as text and a reference as its id
            var type = (reference ? "ref" : enumerated ? "string" : mapFieldDataType(f.type())) + "|input." + f.name() + (reference ? "Id" : "") + "()";
            operands.put("input." + f.name(), type);
            operands.put(f.name(), type);
        }
        for (var f : input) if (isListOfModels(f)) {
            for (var name : List.of("input." + f.name(), f.name())) {
                lists.put(name, "input." + f.name() + "()");
                listModels.put(name, f.modelId());
            }
        }
        // one thing received whole: an element to add to a list
        for (var f : input) if (holds(f)) listModels.put("input." + f.name(), f.modelId());
        return !input.isEmpty();
    }

    private BodyScope bodyScope(OperationEntity operation, AggregateEntity aggregate, BoundedContextEntity boundedContext, String contextPackage,
            java.util.function.Function<OperationStepEntity, java.util.Optional<OperationEntity>> callable) {
        var operands = new HashMap<String, String>();
        var fieldTypes = new HashMap<String, String>();
        var setters = new HashMap<String, String>();
        var lists = new HashMap<String, String>();
        var listModels = new HashMap<String, String>();
        var input = inputScope(operation, operands, lists, listModels);
        // a field of the aggregate wins over what is received with the same name
        for (var o : asList(aggregateToMap(aggregate).get("fields"))) {
            var f = (Map<?, ?>) o;
            var name = String.valueOf(f.get("name"));
            if ("id".equals(name)) continue;
            var reference = "Entity".equals(f.get("type"));
            var type = operandType(f, aggregate, contextPackage);
            if (type == null) continue;
            var accessor = reference ? name + "Id" : name;
            operands.put(name, type + "|context." + accessor + "()");
            fieldTypes.put(name, type);
            setters.put(name, accessor);
        }
        operands.putAll(featureOperands(boundedContext));
        for (var f : fieldsOf(aggregate.modelId())) if (isListOfModels(f)) {
            lists.put(f.name(), "context." + f.name() + "()");
            listModels.put(f.name(), f.modelId());
        }
        return new BodyScope(operands, fieldTypes, setters, businessDateCall(boundedContext, "today"), input ? "context, input" : "context", aggregate.id(),
                lists, listModels, contextPackage, Map.of(), callable);
    }

    /**
     * A step that runs another operation of the same aggregate: written when the model says the whole of
     * that operation and each thing it receives is at hand under its name, in the element of the loop, in
     * what this operation receives or in the aggregate, in that order.
     */
    private java.util.Optional<String> operationCall(OperationStepEntity step, List<String> loopVars, BodyScope scope) {
        var called = scope.callable().apply(step).orElse(null);
        if (called == null) return java.util.Optional.empty();
        var type = capitalize(called.name()) + repository.findById(scope.aggregateId(), AggregateEntity.class).orElseThrow().name() + "Operation";
        return argumentsFor(called, loopVars, scope).map(arguments -> "new " + type + "() {}.execute(context"
                + (arguments.isEmpty() ? "" : ", new " + type + ".Input(" + String.join(", ", arguments) + ")") + ");");
    }

    /** What an operation receives, each thing by its name; empty when one is not at hand. */
    private java.util.Optional<List<String>> argumentsFor(OperationEntity called, List<String> loopVars, BodyScope scope) {
        var arguments = new ArrayList<String>();
        for (var f : operationInputOf(called.inputModelId()) == null ? List.<ModelFieldEntity>of() : fieldsOf(called.inputModelId())) {
            var names = new ArrayList<String>();
            for (var i = loopVars.size() - 1; i >= 0; i--) names.add(loopVars.get(i) + "." + f.name());
            names.add("input." + f.name());
            names.add(f.name());
            var argument = names.stream().map(name -> argumentFor(f, name, scope)).flatMap(java.util.Optional::stream).findFirst();
            if (argument.isEmpty()) return java.util.Optional.empty();
            arguments.add(argument.get());
        }
        return java.util.Optional.of(arguments);
    }

    private java.util.Optional<String> argumentFor(ModelFieldEntity f, String name, BodyScope scope) {
        if (!blank(f.systemValue())) return java.util.Optional.empty();
        if (isListOfModels(f)) {
            return java.util.Optional.ofNullable(f.modelId().equals(scope.listModels().get(name)) ? scope.lists().get(name) : null);
        }
        if (f.type() == FieldDataType.array || Boolean.TRUE.equals(f.collection()) || !scope.operands().containsKey(name)) return java.util.Optional.empty();
        if (!f.basicType() && blank(f.enumId()) && holds(f)) return java.util.Optional.empty();
        var type = f.basicType() ? mapFieldDataType(f.type()) : blank(f.enumId()) ? "ref" : "string";
        return ValueExpression.toJava(name, type, scope.operands(), scope.today());
    }

    /** The aggregates an operation of a domain service works on, in the order its steps name them. */
    private List<Participant> participantsOf(OperationEntity operation) {
        var found = new java.util.LinkedHashMap<String, Participant>();
        eachStep(operation.steps(), step -> {
            if (step.aggregateId() == null) return;
            repository.findById(step.aggregateId(), AggregateEntity.class).ifPresent(aggregate -> {
                var name = instanceName(step.as(), aggregate.name());
                found.putIfAbsent(name, new Participant(name, aggregate));
            });
        });
        return List.copyOf(found.values());
    }

    /** One of the aggregates a domain service works on. */
    private record Participant(String name, AggregateEntity aggregate) {
        String var() {
            return Character.toLowerCase(name.charAt(0)) + name.substring(1);
        }
    }

    /** What an aggregate is called where there may be two of its kind: what the step says, or like its kind. */
    private String instanceName(String as, String kind) {
        var said = sanitizeIdentifier(as);
        return said.isEmpty() ? kind : capitalize(said);
    }

    private static void eachStep(List<OperationStepEntity> steps, java.util.function.Consumer<OperationStepEntity> what) {
        if (steps == null) return;
        for (var step : steps) {
            what.accept(step);
            eachStep(step.then(), what);
            eachStep(step.elseSteps(), what);
            eachStep(step.body(), what);
        }
    }

    /** What an operation of a domain service can name: {@code input.quantity}, and what its aggregates hold, {@code order.total}. */
    private BodyScope serviceScope(OperationEntity operation, BoundedContextEntity boundedContext, String contextPackage) {
        var operands = new HashMap<String, String>();
        var lists = new HashMap<String, String>();
        var listModels = new HashMap<String, String>();
        var input = inputScope(operation, operands, lists, listModels);
        var arguments = new ArrayList<String>();
        for (var participant : participantsOf(operation)) {
            var aggregate = participant.aggregate();
            var at = participant.var();
            arguments.add(at);
            for (var o : asList(aggregateToMap(aggregate).get("fields"))) {
                var f = (Map<?, ?>) o;
                var name = String.valueOf(f.get("name"));
                var type = "id".equals(name) ? null : operandType(f, aggregate, contextPackage);
                if (type != null && !"ref".equals(type)) operands.put(at + "." + name, type + "|" + at + ".get" + capitalize(name) + "()");
            }
            for (var f : fieldsOf(aggregate.modelId())) if (isListOfModels(f)) {
                lists.put(at + "." + f.name(), at + ".get" + capitalize(f.name()) + "()");
                listModels.put(at + "." + f.name(), f.modelId());
            }
        }
        if (input) arguments.add("input");
        operands.putAll(featureOperands(boundedContext));
        return new BodyScope(operands, Map.of(), Map.of(), businessDateCall(boundedContext, "today"), String.join(", ", arguments), null,
                lists, listModels, contextPackage, Map.of(), step -> step.aggregateId() == null || step.operationId() == null ? java.util.Optional.empty()
                : operationOf(step.aggregateId(), step.operationId()));
    }

    /** An operation of an aggregate a domain service was given: the aggregate runs it, with its rules and its lifecycle. */
    private java.util.Optional<String> participantCall(OperationStepEntity step, List<String> loopVars, BodyScope scope) {
        var called = scope.callable().apply(step).orElse(null);
        if (called == null || !"CUSTOM".equals(called.type())) return java.util.Optional.empty();
        var aggregate = repository.findById(step.aggregateId(), AggregateEntity.class).orElseThrow();
        var call = uncapitalize(instanceName(step.as(), aggregate.name())) + "." + uncapitalize(called.name());
        if (isPureTransition(called, aggregate)) return java.util.Optional.of(call + "();");
        if (!OperationBodyDesugar.hasModeledBody(called) || flowChangeTarget(aggregate, called.id()) != null
                || !((List<?>) executableBodyModel(called, aggregate, contextOfAggregate(aggregate.id()), scope.contextPackage()).get("hooks")).isEmpty()) {
            return java.util.Optional.empty();
        }
        var type = scope.contextPackage() + ".domain.aggregates." + aggregate.name().toLowerCase() + "." + capitalize(called.name()) + aggregate.name() + "Operation";
        return argumentsFor(called, loopVars, scope).map(arguments -> call + "(new " + type + "() {}"
                + (arguments.isEmpty() ? "" : ", new " + type + ".Input(" + String.join(", ", arguments) + ")") + ");");
    }

    /** What a SetField puts in its field: the value it says or, when it says none, what is received with that name. */
    private java.util.Optional<String> setterCall(OperationStepEntity step, BodyScope scope) {
        var type = scope.fieldTypes().get(step.fieldName());
        // a whole list, for another of the same
        var list = blank(step.value()) ? "input." + step.fieldName() : step.value().trim();
        if (scope.lists().containsKey(list) && scope.listModels().get(list).equals(scope.listModels().get(step.fieldName()))
                && scope.lists().get(step.fieldName()).startsWith("context.")) {
            return java.util.Optional.of("context." + step.fieldName() + "(" + scope.lists().get(list) + ");");
        }
        var more = blank(step.value()) ? null : LONGER_LIST.matcher(step.value().trim());
        if (more != null && more.matches() && scope.lists().getOrDefault(step.fieldName(), "").startsWith("context.")) {
            var model = scope.listModels().get(step.fieldName());
            var parts = java.util.stream.Stream.of(more.group(1), more.group(2)).map(part -> elements(part, model, scope)).toList();
            if (parts.stream().allMatch(java.util.Optional::isPresent)) {
                return java.util.Optional.of("context." + step.fieldName() + "(" + scope.contextPackage() + ".domain.ListItem.join("
                        + parts.get(0).get() + ", " + parts.get(1).get() + "));");
            }
        }
        if (step.fieldName() != null && step.fieldName().contains(".")) return elementSetter(step, scope);
        if (type == null) return java.util.Optional.empty();
        var value = blank(step.value()) ? "input." + step.fieldName() : step.value();
        return ValueExpression.toJava(value, type, scope.operands(), scope.today())
                .map(java -> "context." + scope.setters().get(step.fieldName()) + "(" + java + ");");
    }

    /** A list and what is added at its end: {@code lines + input.line}. */
    private static final java.util.regex.Pattern LONGER_LIST = java.util.regex.Pattern.compile("([\\w.]+)\\s*\\+\\s*([\\w.]+)");

    /** The elements something has, when they are of that model: the ones of a list, or the one it is. */
    private java.util.Optional<String> elements(String name, String model, BodyScope scope) {
        if (model == null || !model.equals(scope.listModels().get(name))) return java.util.Optional.empty();
        var item = scope.contextPackage() + ".domain.ListItem";
        if (scope.lists().containsKey(name)) return java.util.Optional.of(item + ".of(" + scope.lists().get(name) + ")");
        if (name.startsWith("input.")) {
            // what a caller sends as one element: exactly one object, with the element's fields and their types
            var spec = fieldsOf(model).stream()
                    .map(f -> "\"" + f.name() + ":" + (f.basicType() && f.type() != null ? f.type().name().toLowerCase(java.util.Locale.ROOT) : "object") + "\"")
                    .collect(java.util.stream.Collectors.joining(", "));
            return java.util.Optional.of(item + ".one(" + name + "()" + (spec.isEmpty() ? "" : ", " + spec) + ")");
        }
        return java.util.Optional.of("java.util.List.of(" + name + ")");
    }

    /** A field of the element a loop is at ({@code line.picked}): it changes, and its list is kept with the change. */
    private java.util.Optional<String> elementSetter(OperationStepEntity step, BodyScope scope) {
        var dot = step.fieldName().lastIndexOf('.');
        var item = step.fieldName().substring(0, dot);
        var name = step.fieldName().substring(dot + 1);
        var save = scope.saves().get(item);
        if (save == null) return java.util.Optional.empty();
        var field = fieldsOf(scope.listModels().get(item)).stream().filter(f -> name.equals(f.name()) && !isListOfModels(f)
                && (f.basicType() || !blank(f.enumId()))).findFirst().orElse(null);
        if (field == null) return java.util.Optional.empty();
        var value = blank(step.value()) ? "input." + name : step.value().trim();
        // the element keeps an enumeration as text
        if (!field.basicType() && enumConstantsOf(field.enumId()).contains(value)) value = "'" + value + "'";
        var type = field.basicType() ? mapFieldDataType(field.type()) : "string";
        if (!java.util.Set.of("integer", "decimal", "bool", "date", "time", "datetime").contains(type)) type = "string";
        return ValueExpression.toJava(value, type, scope.operands(), scope.today())
                .map(java -> item + ".set(\"" + name + "\", " + java + ");\n" + save.save());
    }

    /** The step takes the element of its loop out of the list: the inner one, unless it says which. */
    private java.util.Optional<String> removal(OperationStepEntity step, List<String> loopVars, BodyScope scope) {
        var item = !blank(step.itemVar()) ? sanitizeIdentifier(step.itemVar()) : loopVars.isEmpty() ? null : loopVars.get(loopVars.size() - 1);
        var list = item == null ? null : scope.saves().get(item);
        return java.util.Optional.ofNullable(list).map(kept -> kept.items() + ".removeIf(other -> other == " + item + ");\n" + kept.save());
    }

    /** Whether a loop takes out some of the elements it goes through. */
    private boolean removesElements(List<OperationStepEntity> body, String itemVar, boolean inner) {
        return body != null && body.stream().anyMatch(step -> step.type() == UseCaseStepType.RemoveItem
                        && (blank(step.itemVar()) ? inner : sanitizeIdentifier(step.itemVar()).equals(itemVar))
                || removesElements(step.then(), itemVar, inner) || removesElements(step.elseSteps(), itemVar, inner)
                || removesElements(step.body(), itemVar, false));
    }

    /** Whether a loop changes the elements it goes through, or the ones inside them. */
    private boolean changesElements(List<OperationStepEntity> body, String itemVar) {
        if (removesElements(body, itemVar, true)) return true;
        var found = new boolean[1];
        eachStep(body, step -> {
            if (step.type() == UseCaseStepType.SetField && step.fieldName() != null && step.fieldName().startsWith(itemVar + ".")) found[0] = true;
            if (step.type() == UseCaseStepType.ForEach && step.collection() != null && step.collection().trim().startsWith(itemVar + ".")
                    && !blank(step.itemVar()) && changesElements(step.body(), sanitizeIdentifier(step.itemVar()))) found[0] = true;
        });
        return found[0];
    }

    /** Whether some step changes that list otherwise, itself or through an operation it runs: the loop would undo it. */
    private boolean changesList(List<OperationStepEntity> steps, String list, BodyScope scope, java.util.Set<String> seen) {
        var found = new boolean[1];
        eachStep(steps, step -> {
            if (step.type() == UseCaseStepType.SetField && list.equals(step.fieldName())) found[0] = true;
            if (step.type() == UseCaseStepType.ForEach && step.collection() != null && list.equals(step.collection().trim())
                    && !blank(step.itemVar()) && changesElements(step.body(), sanitizeIdentifier(step.itemVar()))) found[0] = true;
            if (step.type() == UseCaseStepType.CallAggregateOperation && step.operationId() != null && seen.add(step.operationId())) {
                scope.callable().apply(step).ifPresent(called -> { if (changesList(called.steps(), list, scope, seen)) found[0] = true; });
            }
        });
        return found[0];
    }

    /** What puts a list back once one of its elements has changed; null when it cannot be: a list received is not the aggregate's. */
    private String saveOf(String list, String items, List<OperationStepEntity> body, BodyScope scope) {
        if (changesList(body, list, scope, new HashSet<>())) return null;
        var dot = list.lastIndexOf('.');
        if (dot > 0) {
            var outer = scope.saves().get(list.substring(0, dot));
            return outer == null ? null : list.substring(0, dot) + ".set(\"" + list.substring(dot + 1) + "\", " + items + ");\n" + outer.save();
        }
        return scope.lists().get(list).startsWith("context.") ? "context." + list + "(" + scope.contextPackage() + ".domain.ListItem.json(" + items + "));" : null;
    }

    private List<Map<String, Object>> executableSteps(List<OperationStepEntity> steps,
            List<String> loopVars, Map<String, Map<String, Object>> hooks, java.util.Set<String> usedNames, BodyScope scope) {
        if (steps == null || steps.isEmpty()) return List.of();
        var out = new ArrayList<Map<String, Object>>();
        // what a hook is given of each loop it is in
        var params = loopVars.stream().map(v -> (scope.listModels().containsKey(v) ? scope.contextPackage() + ".domain.ListItem " : "Object ") + v).toList();
        for (var step : steps) {
            var type = step.type();
            // a domain service is given its aggregates, and who calls it saves them
            if (scope.aggregateId() == null && (type == UseCaseStepType.ReadAggregate || type == UseCaseStepType.SaveAggregate)) continue;
            var name = uniqueHookName(step, usedNames);
            var call = name + "(" + scope.arguments() + loopVars.stream().map(v -> ", " + v).reduce("", String::concat) + ")";
            Map<String, Object> node = new HashMap<>();
            node.put("name", name);
            node.put("label", (type == null ? "step" : type.name()) + (step.name() != null ? " " + step.name() : ""));
            if (type == UseCaseStepType.CheckPrecondition || type == UseCaseStepType.If) {
                var condition = type == UseCaseStepType.If
                        ? InvariantExpression.decisionToJava(step.condition(), scope.operands(), scope.today())
                        : InvariantExpression.toJava(step.condition(), scope.operands(), scope.today());
                if (condition.isEmpty()) registerHook(hooks, name, "boolean", params, blank(step.condition()) ? step.intent() : step.condition());
                node.put("java", condition.orElse(call));
                if (type == UseCaseStepType.CheckPrecondition) {
                    node.put("render", "precondition");
                    node.put("message", javaText(!blank(step.name()) ? step.name() : step.condition()));
                } else {
                    node.put("render", "if");
                    node.put("then", executableSteps(step.then(), loopVars, hooks, usedNames, scope));
                    if (step.elseSteps() != null && !step.elseSteps().isEmpty()) {
                        node.put("elseBranch", executableSteps(step.elseSteps(), loopVars, hooks, usedNames, scope));
                    }
                }
            } else if (type == UseCaseStepType.ForEach) {
                node.put("render", "foreach");
                var itemVar = (step.itemVar() == null || step.itemVar().isBlank())
                        ? "item" + (loopVars.size() + 1) : sanitizeIdentifier(step.itemVar());
                node.put("itemVar", itemVar);
                var inner = new ArrayList<>(loopVars);
                inner.add(itemVar);
                var list = step.collection() == null ? "" : step.collection().trim();
                var known = scope.lists().get(list);
                if (known == null) registerHook(hooks, name, "Iterable<Object>", params, step.collection());
                else node.put("readsList", true);
                node.put("java", known == null ? call : scope.contextPackage() + ".domain.ListItem.of(" + known + ")");
                var items = name + "Items";
                var save = known != null && changesElements(step.body(), itemVar) ? saveOf(list, items, step.body(), scope) : null;
                if (save != null) node.put("items", items);
                if (save != null && removesElements(step.body(), itemVar, true)) node.put("removes", true);
                node.put("body", executableSteps(step.body(), inner, hooks, usedNames, known == null ? scope : inside(scope, list, itemVar).saving(itemVar, save == null ? null : new KeptList(items, save))));
            } else {
                node.put("render", "call");
                var written = type == UseCaseStepType.SetField ? setterCall(step, scope)
                        : type == UseCaseStepType.RemoveItem ? removal(step, loopVars, scope)
                        : type == UseCaseStepType.PublishDomainEvent && step.domainEventId() != null && scope.aggregateId() != null
                        ? java.util.Optional.of("context.announce(\"" + javaText(eventNameOf(step.domainEventId())) + "\");")
                        : type == UseCaseStepType.CallAggregateOperation && scope.aggregateId() == null ? participantCall(step, loopVars, scope)
                        : type == UseCaseStepType.CallAggregateOperation ? operationCall(step, loopVars, scope)
                        : java.util.Optional.<String>empty();
                // what the model does not say completely is a typed hook: inlining a text nobody
                // understood would not compile
                if (written.isEmpty()) registerHook(hooks, name, "void", params,
                        !blank(step.intent()) ? step.intent() : step.fieldName() == null ? null : step.fieldName() + " = " + (blank(step.value()) ? "…" : step.value()));
                node.put("java", written.orElse(call + ";"));
            }
            out.add(node);
        }
        return out;
    }

    private static String javaText(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("\\s+", " ");
    }

    private void registerHook(Map<String, Map<String, Object>> hooks, String name, String returnType,
            List<String> params, String what) {
        Map<String, Object> hook = new HashMap<>();
        if (!blank(what)) hook.put("what", what.replaceAll("\\s+", " ").replace("*/", "* /"));
        hook.put("name", name);
        hook.put("returnType", returnType);
        hook.put("params", new ArrayList<>(params));
        hooks.put(name, hook);
    }

    /** A unique Java identifier for a step's hook, so no two hooks collide on name or arity. */
    private String uniqueHookName(OperationStepEntity step, java.util.Set<String> used) {
        var base = sanitizeIdentifier(step.name());
        if (base.isEmpty()) {
            base = step.type() == null ? "step" : uncapitalize(step.type().name());
        }
        var name = base;
        var i = 1;
        while (used.contains(name)) {
            name = base + "_" + (++i);
        }
        used.add(name);
        return name;
    }

    private String sanitizeIdentifier(String raw) {
        if (raw == null) return "";
        var cleaned = raw.replaceAll("[^A-Za-z0-9]", "");
        if (cleaned.isEmpty()) return "";
        var first = Character.toLowerCase(cleaned.charAt(0));
        return first + cleaned.substring(1);
    }

    private List<Map<String, Object>> stepsToModel(List<OperationStepEntity> steps) {
        if (steps == null || steps.isEmpty()) return List.of();
        var out = new ArrayList<Map<String, Object>>();
        for (var step : steps) {
            Map<String, Object> m = new HashMap<>();
            m.put("type", step.type() == null ? null : step.type().name());
            m.put("name", step.name());
            if (step.intent() != null) m.put("intent", step.intent());
            if (step.fieldName() != null) m.put("fieldName", step.fieldName());
            if (step.value() != null) m.put("value", step.value());
            if (step.condition() != null) m.put("condition", step.condition());
            if (step.collection() != null) m.put("collection", step.collection());
            if (step.itemVar() != null) m.put("itemVar", step.itemVar());
            var thenModel = stepsToModel(step.then());
            if (!thenModel.isEmpty()) m.put("then", thenModel);
            var elseModel = stepsToModel(step.elseSteps());
            if (!elseModel.isEmpty()) m.put("elseBranch", elseModel);
            var bodyModel = stepsToModel(step.body());
            if (!bodyModel.isEmpty()) m.put("body", bodyModel);
            out.add(m);
        }
        return out;
    }

    /**
     * The IdP the project's app authenticates against: the first UI adapter declaring
     * one WITH an issuer (an issuer-less IdP cannot configure OIDC — the SecurityConfig
     * stays permissive until the ficha declares it).
     */
    private java.util.Optional<Map<String, Object>> idpFor(ProjectEntity project) {
        // with locally managed permissions the services never meet the provider: the gateway does
        if (localPermissions()) return java.util.Optional.empty();
        return repository.findAllOfType(UiAdapterEntity.class).stream()
                .filter(a -> inProject(a.projectId(), project))
                // the store iterates unordered: sort so two adapters with different IdPs
                // don't make the chosen one flip between generations
                .sorted(java.util.Comparator.comparing(UiAdapterEntity::name,
                        java.util.Comparator.nullsLast(String::compareTo)))
                .map(UiAdapterEntity::identityProviderId)
                .filter(id -> id != null && !id.isBlank())
                .flatMap(id -> repository.findById(id, IdentityProviderEntity.class).stream())
                .filter(idp -> idp.issuer() != null && !idp.issuer().isBlank())
                .findFirst()
                .map(this::idpMap);
    }

    private Map<String, Object> idpMap(IdentityProviderEntity idp) {
        var map = new HashMap<String, Object>();
        map.put("name", idp.name());
        map.put("slug", idp.name().toLowerCase().replaceAll("[^a-z0-9]+", "-"));
        var issuer = idp.issuer().trim();
        map.put("issuer", issuer);
        // A keycloak-style issuer (https://host/realms/<realm>) splits into the
        // pieces @KeycloakSecured and the local keycloak provisioning need.
        var realmsIdx = issuer.indexOf("/realms/");
        if (realmsIdx > 0) {
            map.put("url", issuer.substring(0, realmsIdx));
            map.put("realm", issuer.substring(realmsIdx + "/realms/".length()).replaceAll("/.*$", ""));
        } else {
            map.put("url", issuer);
            map.put("realm", "master");
        }
        map.put("type", idp.type() == null ? "CORPORATE" : idp.type());
        return map;
    }

    /** Every node of a content tree, depth-first. */
    private static java.util.stream.Stream<UiComponentNodeEntity> flattenContent(List<UiComponentNodeEntity> nodes) {
        if (nodes == null) return java.util.stream.Stream.empty();
        return nodes.stream().flatMap(n -> java.util.stream.Stream.concat(
                java.util.stream.Stream.of(n), flattenContent(n.children())));
    }

    private String capitalize(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        return value.substring(0, 1).toUpperCase() + value.substring(1);
    }

    /** A safe Java type name from a model name: strip non-identifier chars and capitalize. */
    private String typeName(String value) {
        if (value == null || value.isBlank()) {
            return "Object";
        }
        var cleaned = value.replaceAll("[^A-Za-z0-9]", "");
        if (cleaned.isEmpty()) {
            return "Object";
        }
        return cleaned.substring(0, 1).toUpperCase() + cleaned.substring(1);
    }

    private String uncapitalize(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        return value.substring(0, 1).toLowerCase() + value.substring(1);
    }

    /** Converts an arbitrary name to a PascalCase Java type name (alphanumerics only). */
    private String toTypeName(String name) {
        if (name == null || name.isBlank()) return "Type";
        var sb = new StringBuilder();
        boolean upperNext = true;
        for (var c : name.toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                sb.append(upperNext ? Character.toUpperCase(c) : c);
                upperNext = false;
            } else {
                upperNext = true;
            }
        }
        var result = sb.toString();
        if (result.isEmpty()) return "Type";
        if (Character.isDigit(result.charAt(0))) result = "_" + result;
        return result;
    }

    /** Converts "booking service" or "booking-service" to "booking-service" (kebab-case slug) */
    /** The folder of a service, under the output of its project. */
    public static String serviceName(ServiceEntity service) {
        return service.name().toLowerCase().replaceAll("[\\s_]+", "-");
    }

    /** Converts "My BoundedContext" or "my-boundedContext" to "myboundedContext" (no separator, lower) */
    private String boundedContextSlug(String name) {
        return name.toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    /** Converts "booking service" or "booking-service" to "BookingService" (PascalCase) */
    private String toClassName(String name) {
        if (name == null || name.isBlank()) return "App";
        // Mirrors the class-name logic in application.ftl (cap-first per word, preserving internal case)
        return Arrays.stream(name.replace("-", " ").replace("_", " ").split("\\s+"))
                .map(w -> w.isEmpty() ? "" : Character.toUpperCase(w.charAt(0)) + w.substring(1))
                .collect(java.util.stream.Collectors.joining());
    }
}
