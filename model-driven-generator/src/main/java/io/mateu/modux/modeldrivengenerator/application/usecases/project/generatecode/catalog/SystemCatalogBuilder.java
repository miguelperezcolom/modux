package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.usecase.vo.UseCaseStepType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContextMapRelationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EntityEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationBodyDesugar;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ValueObjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Builds the {@link SystemCatalog} from the model: walks every service's deployed modules (each a
 * bounded-context view restricted to what the module packages) and reads what they hold. The
 * dependency graph comes from what the model already wires — use-case steps, subscriptions,
 * workflows and the context map — so it cannot drift from the code generated from the same model.
 */
public final class SystemCatalogBuilder {

    /** Read access to the model: the two queries of the store the catalogue needs. */
    public interface Lookup {
        <T> Optional<T> byId(String id, Class<T> type);

        <T> List<T> all(Class<T> type);
    }

    private final Lookup model;
    private final Function<ServiceEntity, List<BoundedContextEntity>> deployedUnits;

    /** Where each element is deployed: element id → service name. */
    private final Map<String, String> serviceOf = new HashMap<>();
    /** The bounded contexts the system deploys, by id. */
    private final Set<String> deployedContexts = new java.util.HashSet<>();

    public SystemCatalogBuilder(Lookup model, Function<ServiceEntity, List<BoundedContextEntity>> deployedUnits) {
        this.model = model;
        this.deployedUnits = deployedUnits;
    }

    /**
     * The catalogue of the system: {@code inventory} is the APIs/events view already built for
     * {@code catalog.json} (who publishes and consumes each topic); {@code workflows} the
     * workflows in scope.
     */
    public SystemCatalog build(String project, List<ServiceEntity> services, EventCatalog.Inventory inventory,
                               List<WorkflowEntity> workflows) {
        serviceOf.clear();
        deployedContexts.clear();
        var units = new HashMap<String, List<BoundedContextEntity>>();
        for (var service : services) {
            var deployed = deployedUnits.apply(service);
            units.put(service.name(), deployed);
            for (var bc : deployed) {
                deployedContexts.add(bc.id());
                ids(bc.useCaseIds()).forEach(id -> serviceOf.putIfAbsent(id, service.name()));
                ids(bc.aggregateIds()).forEach(id -> serviceOf.putIfAbsent(id, service.name()));
                ids(bc.domainEventIds()).forEach(id -> serviceOf.putIfAbsent(id, service.name()));
            }
        }

        var catalogServices = new ArrayList<SystemCatalog.Service>();
        var aggregates = new ArrayList<SystemCatalog.Aggregate>();
        var dependencies = new LinkedHashSet<SystemCatalog.Dependency>();
        var seenAggregates = new java.util.HashSet<String>();
        for (var service : services) {
            var contexts = new ArrayList<SystemCatalog.BoundedContext>();
            for (var bc : units.get(service.name())) {
                contexts.add(new SystemCatalog.BoundedContext(bc.name(),
                        bc.subdomainType() == null ? null : bc.subdomainType().name(), blankToNull(bc.description())));
                for (var aggregateId : ids(bc.aggregateIds())) {
                    if (!seenAggregates.add(aggregateId)) continue;
                    model.byId(aggregateId, AggregateEntity.class)
                            .ifPresent(a -> aggregates.add(aggregate(a, service.name(), bc.name())));
                }
                for (var useCaseId : ids(bc.useCaseIds())) {
                    model.byId(useCaseId, UseCaseEntity.class).ifPresent(uc -> calls(service.name(), uc, dependencies));
                }
            }
            catalogServices.add(new SystemCatalog.Service(service.name(), blankToNull(service.owner()),
                    blankToNull(service.description()), service.port(), contexts));
        }

        consumes(inventory, dependencies);
        var catalogWorkflows = new ArrayList<SystemCatalog.Workflow>();
        for (var workflow : workflows) {
            catalogWorkflows.add(workflow(workflow, inventory, dependencies));
        }
        contextMap(dependencies);
        return new SystemCatalog(project, catalogServices, aggregates, catalogWorkflows, new ArrayList<>(dependencies));
    }

    // ─── Aggregates ──────────────────────────────────────────────────────────

    private SystemCatalog.Aggregate aggregate(AggregateEntity aggregate, String service, String boundedContext) {
        var operations = aggregate.operations() == null ? List.<OperationEntity>of() : aggregate.operations();
        var operationNames = new HashMap<String, String>();
        operations.forEach(op -> operationNames.put(op.id(), op.name()));

        var fields = model.byId(aggregate.modelId(), ModelEntity.class)
                .map(m -> m.fields() == null ? List.<ModelFieldEntity>of() : m.fields())
                .orElse(List.of()).stream().map(this::field).toList();

        var invariants = new ArrayList<SystemCatalog.Invariant>();
        (aggregate.invariants() == null ? List.<InvariantEntity>of() : aggregate.invariants())
                .forEach(inv -> invariants.add(invariant(inv, null)));
        model.all(EntityEntity.class).stream()
                .filter(e -> aggregate.id().equals(e.parentAggregateId()))
                .forEach(e -> e.invariants().forEach(inv -> invariants.add(invariant(inv, e.name()))));

        SystemCatalog.Lifecycle lifecycle = null;
        if (aggregate.lifecycle() != null) {
            var lc = aggregate.lifecycle();
            lifecycle = new SystemCatalog.Lifecycle(
                    lc.stateField() == null || lc.stateField().isBlank() ? "status" : lc.stateField(),
                    lc.initialState(), lc.states(),
                    lc.transitions().stream().map(t -> new SystemCatalog.Transition(t.fromState(), t.toState(),
                            operationNames.getOrDefault(t.operationId(), t.operationId()),
                            blankToNull(t.guard()), blankToNull(t.description()))).toList());
        }

        var commands = new ArrayList<SystemCatalog.Command>();
        var events = new LinkedHashSet<String>();
        for (var op : operations) {
            var emits = new LinkedHashSet<String>();
            emitted(OperationBodyDesugar.effectiveSteps(op), emits);
            events.addAll(emits);
            commands.add(new SystemCatalog.Command(op.name(), op.type(), modelName(op.inputModelId()),
                    modelName(op.outputModelId()),
                    blankToNull(op.description() != null && !op.description().isBlank() ? op.description() : op.intent()),
                    List.copyOf(emits)));
        }

        var persistence = aggregate.eventSourcingEnabled() ? "EVENT_SOURCED"
                : aggregate.persistenceType() == null ? null : aggregate.persistenceType().name();
        return new SystemCatalog.Aggregate(aggregate.name(), blankToNull(aggregate.title()), service, boundedContext,
                blankToNull(aggregate.description()), persistence, fields, invariants, lifecycle, commands,
                List.copyOf(events));
    }

    private void emitted(List<OperationStepEntity> steps, Set<String> into) {
        if (steps == null) return;
        for (var step : steps) {
            if (step.type() == UseCaseStepType.PublishDomainEvent) {
                var name = step.domainEventId() == null ? null
                        : model.byId(step.domainEventId(), DomainEventEntity.class).map(DomainEventEntity::name).orElse(null);
                if (name == null) name = step.intent() != null && !step.intent().isBlank() ? step.intent() : step.name();
                if (name != null && !name.isBlank()) into.add(name.strip());
            }
            emitted(step.then(), into);
            emitted(step.elseSteps(), into);
            emitted(step.body(), into);
        }
    }

    private SystemCatalog.Invariant invariant(InvariantEntity invariant, String entity) {
        var conditions = invariant.conditions() == null ? List.<SystemCatalog.Condition>of()
                : invariant.conditions().stream().map(c -> new SystemCatalog.Condition(blankToNull(c.expression()),
                        blankToNull(c.description()), blankToNull(c.errorMessage()), c.custom())).toList();
        return new SystemCatalog.Invariant(invariant.name(), entity, conditions);
    }

    private SystemCatalog.Field field(ModelFieldEntity field) {
        var collection = Boolean.TRUE.equals(field.collection())
                || (field.type() != null && "array".equals(field.type().name()));
        var required = Boolean.TRUE.equals(field.identifier()) || (field.validations() != null
                && field.validations().stream().anyMatch(v -> v.type() != null
                        && Set.of("NotNull", "NotEmpty", "NotBlank").contains(v.type().name())));
        var classification = field.piiClassification() == null || "NONE".equals(field.piiClassification().name())
                ? null : field.piiClassification().name();
        return new SystemCatalog.Field(field.name(), typeOf(field), required, Boolean.TRUE.equals(field.identifier()),
                collection, classification);
    }

    /** The type as the model names it: the nested model, enum, entity or value object, else the basic type. */
    private String typeOf(ModelFieldEntity field) {
        if (field.isEnum() && field.enumId() != null) return field.enumId();
        if (field.entityId() != null) {
            var name = model.byId(field.entityId(), EntityEntity.class).map(EntityEntity::name).orElse(null);
            if (name != null) return name;
        }
        if (field.valueObjectId() != null) {
            var name = model.byId(field.valueObjectId(), ValueObjectEntity.class).map(ValueObjectEntity::name).orElse(null);
            if (name != null) return name;
        }
        if (field.modelId() != null && !field.modelId().isBlank()) {
            var name = modelName(field.modelId());
            if (name != null) return name;
        }
        return field.type() == null ? "string" : field.type().name();
    }

    private String modelName(String modelId) {
        if (modelId == null || modelId.isBlank()) return null;
        return model.byId(modelId, ModelEntity.class).map(ModelEntity::name).orElse(null);
    }

    // ─── Dependency graph ────────────────────────────────────────────────────

    /** A use case's steps: another service's use case (calls) or an external system (uses). */
    private void calls(String service, UseCaseEntity useCase, Set<SystemCatalog.Dependency> into) {
        if (useCase.steps() == null) return;
        for (var step : useCase.steps()) {
            if (step.type() == null) continue;
            switch (step.type()) {
                case CallUseCase -> {
                    var target = serviceOf.get(step.useCaseId());
                    if (target != null && !target.equals(service)) {
                        into.add(new SystemCatalog.Dependency(service, "service", target, "service", "calls",
                                useCaseName(step.useCaseId())));
                    }
                }
                case CallGateway -> {
                    if (step.gatewayId() == null) break;
                    var gateway = model.byId(step.gatewayId(), GatewayEntity.class).orElse(null);
                    var system = externalSystemOfGateway(step.gatewayId())
                            .map(ExternalSystemEntity::name).orElse(gateway == null ? step.gatewayId() : gateway.name());
                    into.add(new SystemCatalog.Dependency(service, "service", system, "external-system", "uses",
                            gateway == null ? null : gateway.name()));
                }
                case CallExternalUseCase -> {
                    if (step.externalUseCaseId() == null) break;
                    for (var system : model.all(ExternalSystemEntity.class)) {
                        if (system.useCases() == null) continue;
                        system.useCases().stream().filter(u -> step.externalUseCaseId().equals(u.id())).findFirst()
                                .ifPresent(u -> into.add(new SystemCatalog.Dependency(service, "service", system.name(),
                                        "external-system", "uses", u.name())));
                    }
                }
                default -> {
                }
            }
        }
    }

    private Optional<ExternalSystemEntity> externalSystemOfGateway(String gatewayId) {
        return model.all(ExternalSystemEntity.class).stream().filter(s -> gatewayId.equals(s.gatewayId())).findFirst();
    }

    /** A service's subscription to a topic another service of the system publishes. */
    private static void consumes(EventCatalog.Inventory inventory, Set<SystemCatalog.Dependency> into) {
        for (var consumed : inventory.consumed()) {
            if (!"subscription".equals(consumed.kind())) continue;
            for (var published : inventory.published()) {
                if (!Objects.equals(published.topic(), consumed.topic()) || published.service().equals(consumed.consumer())) continue;
                into.add(new SystemCatalog.Dependency(consumed.consumer(), "service", published.service(), "service",
                        "consumes", published.event()));
            }
        }
    }

    /** A workflow: who starts it (triggered-by) and whose use cases it runs (orchestrates). */
    private SystemCatalog.Workflow workflow(WorkflowEntity workflow, EventCatalog.Inventory inventory,
                                            Set<SystemCatalog.Dependency> into) {
        var trigger = blankToNull(workflow.triggerEvent());
        if (trigger != null) {
            inventory.published().stream().filter(p -> trigger.equals(p.event())).map(EventCatalog.Published::service)
                    .distinct().forEach(p -> into.add(new SystemCatalog.Dependency(workflow.name(), "workflow", p,
                            "service", "triggered-by", trigger)));
        }
        if (workflow.triggerUseCaseId() != null && serviceOf.containsKey(workflow.triggerUseCaseId())) {
            into.add(new SystemCatalog.Dependency(workflow.name(), "workflow", serviceOf.get(workflow.triggerUseCaseId()),
                    "service", "triggered-by", useCaseName(workflow.triggerUseCaseId())));
        }
        var useCases = new LinkedHashSet<String>();
        for (var step : workflow.steps() == null ? List.<WorkflowStepEntity>of() : workflow.steps()) {
            for (var useCaseId : java.util.Arrays.asList(step.targetUseCaseId(), step.compensationUseCaseId())) {
                if (useCaseId == null) continue;
                var name = useCaseName(useCaseId);
                if (name != null && useCaseId.equals(step.targetUseCaseId())) useCases.add(name);
                var target = serviceOf.get(useCaseId);
                if (target != null) {
                    into.add(new SystemCatalog.Dependency(workflow.name(), "workflow", target, "service", "orchestrates", name));
                }
            }
        }
        return new SystemCatalog.Workflow(workflow.name(), blankToNull(workflow.description()), trigger,
                workflow.triggerUseCaseId() == null ? null : useCaseName(workflow.triggerUseCaseId()), List.copyOf(useCases));
    }

    /** The context map's relations, between bounded contexts this system deploys. */
    private void contextMap(Set<SystemCatalog.Dependency> into) {
        for (var relation : model.all(ContextMapRelationEntity.class)) {
            var source = contextName(relation.sourceBoundedContextId());
            var target = contextName(relation.targetBoundedContextId());
            if (source == null || target == null) continue;
            into.add(new SystemCatalog.Dependency(source, "bounded-context", target, "bounded-context", "context-map",
                    blankToNull(relation.type())));
        }
    }

    private String contextName(String id) {
        return id == null || !deployedContexts.contains(id) ? null : model.byId(id, BoundedContextEntity.class).map(BoundedContextEntity::name).orElse(null);
    }

    private String useCaseName(String id) {
        return id == null ? null : model.byId(id, UseCaseEntity.class).map(UseCaseEntity::name).orElse(id);
    }

    private static List<String> ids(List<String> ids) {
        return ids == null ? List.of() : ids;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
