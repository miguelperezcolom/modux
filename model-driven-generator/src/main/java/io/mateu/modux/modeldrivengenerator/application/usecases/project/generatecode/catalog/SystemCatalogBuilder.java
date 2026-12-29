package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.usecase.vo.UseCaseStepType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CodeTableEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EnumEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.MappingTransform;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReadModelEntity;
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

        /** Whether an element of this project id belongs to the system being catalogued (null: legacy, yes). */
        default boolean inProject(String projectId) {
            return true;
        }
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
        return build(project, services, inventory, workflows, null);
    }

    /**
     * The catalogue with the governance scorecards of the services, from {@code findings} (the
     * model's lint; null: no scorecards).
     */
    public SystemCatalog build(String project, List<ServiceEntity> services, EventCatalog.Inventory inventory,
                               List<WorkflowEntity> workflows,
                               List<io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding> findings) {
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

        // v2: the read side, the integrations, the code tables and where personal data travels
        var readModels = new ArrayList<SystemCatalog.ReadModel>();
        var queryServices = new ArrayList<SystemCatalog.QueryService>();
        var codeTables = new ArrayList<SystemCatalog.CodeTable>();
        var mappingUse = new java.util.LinkedHashMap<String, Set<String>>();      // mapping id → use cases
        var mappingSystems = new java.util.LinkedHashMap<String, Set<String>>();  // mapping id → external systems
        var acls = new java.util.LinkedHashMap<String, List<SystemCatalog.Acl>>(); // external system → ACLs
        var usedBy = new java.util.LinkedHashMap<String, Set<String>>();          // external system → services
        for (var service : services) {
            for (var bc : units.get(service.name())) {
                readModels(bc, service.name(), readModels);
                model.all(QueryServiceEntity.class).stream().filter(q -> bc.id().equals(q.boundedContextId()))
                        .forEach(q -> queryServices.add(queryService(q, service.name(), bc.name())));
                model.all(CodeTableEntity.class).stream().filter(t -> bc.id().equals(t.boundedContextId()))
                        .forEach(t -> codeTables.add(new SystemCatalog.CodeTable(t.name(), blankToNull(t.title()),
                                service.name(), bc.name(), Boolean.TRUE.equals(t.scoped()),
                                t.fields().stream().map(ModelFieldEntity::name).toList(), blankToNull(t.description()))));
                integrations(bc, service.name(), mappingUse, mappingSystems, acls, usedBy);
            }
        }
        reads(readModels, aggregates, dependencies);
        var externalSystems = externalSystems(services, acls, usedBy);
        var mappings = new ArrayList<SystemCatalog.Mapping>();
        var lookups = new ArrayList<SystemCatalog.Lookup>();
        for (var mapping : model.all(ModelMappingEntity.class)) {
            if (!model.inProject(mapping.projectId())) continue;
            mapping(mapping, List.copyOf(mappingUse.getOrDefault(mapping.id(), Set.of())),
                    List.copyOf(mappingSystems.getOrDefault(mapping.id(), Set.of())), mappings, lookups);
        }
        var personalData = personalData(aggregates, inventory, readModels);
        return new SystemCatalog(project, catalogServices, aggregates, catalogWorkflows, new ArrayList<>(dependencies),
                readModels, queryServices, externalSystems, mappings, codeTables, enums(aggregates), lookups,
                personalData, contracts(inventory),
                findings == null ? null : scorecards(services, units, inventory, aggregates, personalData, findings),
                null);
    }

    // ─── Contracts ───────────────────────────────────────────────────────────

    /** What consumers depend on: every API's request and response, every event's topic and payload. */
    private List<SystemCatalog.Contract> contracts(EventCatalog.Inventory inventory) {
        var out = new ArrayList<SystemCatalog.Contract>();
        var leaving = inventory.contracts();
        for (var api : inventory.apis()) {
            var keys = EventCatalog.keysOf(api);
            out.add(new SystemCatalog.Contract("api", api.service() + " " + (api.served() == null ? "" : api.served().api()
                    + (api.version().isBlank() ? "" : " " + api.version()) + " ") + api.useCase(), api.service(), null,
                    payload(api.inputModelId()), answer(api), state(leaving, keys), sunset(leaving, keys)));
        }
        var seen = new java.util.HashSet<String>();
        for (var p : inventory.published()) {
            if (!seen.add(p.event())) continue;
            out.add(new SystemCatalog.Contract("event", p.event(), p.service(), p.topic(), List.of(), payload(p.modelId()),
                    state(leaving, List.of("event:" + p.event())), sunset(leaving, List.of("event:" + p.event()))));
        }
        return out;
    }

    private static String state(EventCatalog.Contracts contracts, List<String> keys) {
        return keys.stream().anyMatch(contracts.deprecated()::contains) ? "DEPRECATED" : null;
    }

    private static String sunset(EventCatalog.Contracts contracts, List<String> keys) {
        return contracts.sunsetOf(keys);
    }

    /** What an operation answers: its model or, for a query without one, the fields of its rows. */
    private List<SystemCatalog.PayloadField> answer(EventCatalog.Api api) {
        var fields = payload(api.outputModelId());
        if (!fields.isEmpty() || api.served() == null || api.served().row() == null
                || !(api.served().row().get("properties") instanceof Map<?, ?> properties)) return fields;
        var required = api.served().row().get("required") instanceof List<?> r ? r : List.of();
        properties.forEach((name, schema) -> fields.add(new SystemCatalog.PayloadField(String.valueOf(name), wireType(schema), required.contains(name))));
        return fields;
    }

    private static String wireType(Object schema) {
        if (!(schema instanceof Map<?, ?> s)) return "object";
        if (s.get("$ref") instanceof String ref) return ref.substring(ref.lastIndexOf('/') + 1);
        if ("array".equals(s.get("type"))) return wireType(s.get("items")) + "[]";
        return s.get("format") instanceof String format && (format.startsWith("date") || format.equals("time")) ? format : String.valueOf(s.get("type"));
    }

    private List<SystemCatalog.PayloadField> payload(String modelId) {
        var out = new ArrayList<SystemCatalog.PayloadField>();
        payload(modelId, "", out, new java.util.HashSet<>());
        return out;
    }

    private void payload(String modelId, String prefix, List<SystemCatalog.PayloadField> into, Set<String> seen) {
        if (modelId == null || modelId.isBlank() || !seen.add(modelId)) return;
        var m = model.byId(modelId, ModelEntity.class).orElse(null);
        if (m == null || m.fields() == null) return;
        for (var f : m.fields()) {
            var field = field(f);
            into.add(new SystemCatalog.PayloadField(prefix + f.name(),
                    field.type() + (field.collection() && !"array".equals(field.type()) ? "[]" : ""), field.required()));
            if (f.modelId() != null && !f.modelId().isBlank()) payload(f.modelId(), prefix + f.name() + ".", into, seen);
        }
    }

    // ─── Governance ──────────────────────────────────────────────────────────

    private List<SystemCatalog.Scorecard> scorecards(List<ServiceEntity> services, Map<String, List<BoundedContextEntity>> units,
                                                     EventCatalog.Inventory inventory, List<SystemCatalog.Aggregate> aggregates,
                                                     List<SystemCatalog.PersonalData> personalData,
                                                     List<io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding> findings) {
        // whose element each finding is on: what a service deploys, and the models and gateways it uses
        var owner = new HashMap<String, String>(serviceOf);
        for (var service : services) {
            var name = service.name();
            owner.putIfAbsent(service.id(), name);
            ids(service.gatewayIds()).forEach(id -> owner.putIfAbsent(id, name));
            for (var bc : units.get(name)) {
                owner.putIfAbsent(bc.id(), name);
                for (var list : List.of(ids(bc.subscriptionIds()), ids(bc.readModelIds()), ids(bc.projectionIds()),
                        ids(bc.entityIds()), ids(bc.valueObjectIds()), ids(bc.sagaIds()), ids(bc.scheduledTriggerIds()))) {
                    list.forEach(id -> owner.putIfAbsent(id, name));
                }
                model.all(QueryServiceEntity.class).stream().filter(q -> bc.id().equals(q.boundedContextId()))
                        .forEach(q -> owner.putIfAbsent(q.id(), name));
                model.all(CodeTableEntity.class).stream().filter(t -> bc.id().equals(t.boundedContextId()))
                        .forEach(t -> owner.putIfAbsent(t.id(), name));
                ids(bc.aggregateIds()).forEach(id -> model.byId(id, AggregateEntity.class)
                        .ifPresent(a -> { if (a.modelId() != null) owner.putIfAbsent(a.modelId(), name); }));
                ids(bc.useCaseIds()).forEach(id -> model.byId(id, UseCaseEntity.class).ifPresent(uc -> {
                    if (uc.inputModelId() != null) owner.putIfAbsent(uc.inputModelId(), name);
                    if (uc.outputModelId() != null) owner.putIfAbsent(uc.outputModelId(), name);
                }));
            }
        }
        var byService = new java.util.LinkedHashMap<String, List<SystemCatalog.Finding>>();
        services.forEach(s -> byService.put(s.name(), new ArrayList<>()));
        for (var f : findings) {
            var service = f.elementId() == null ? null : owner.get(f.elementId());
            if (service == null) continue;
            byService.get(service).add(new SystemCatalog.Finding(f.severity().name(), f.ruleId(), f.elementType(),
                    f.elementName() != null ? f.elementName() : f.elementId(), f.message()));
        }
        var out = new ArrayList<SystemCatalog.Scorecard>();
        for (var service : services) {
            var name = service.name();
            var list = byService.get(name);
            int errors = (int) list.stream().filter(f -> "ERROR".equals(f.severity())).count();
            int warnings = (int) list.stream().filter(f -> "WARNING".equals(f.severity())).count();
            int infos = list.size() - errors - warnings;
            var rules = new java.util.TreeMap<String, int[]>();
            var severities = new HashMap<String, String>();
            for (var f : list) {
                rules.computeIfAbsent(f.rule(), k -> new int[1])[0]++;
                severities.putIfAbsent(f.rule(), f.severity());
            }
            var apis = inventory.apis().stream().filter(a -> name.equals(a.service())).toList();
            var events = inventory.published().stream().filter(p -> name.equals(p.service())).map(EventCatalog.Published::event)
                    .distinct().toList();
            var versioned = events.stream().filter(e -> model.all(DomainEventEntity.class).stream()
                    .anyMatch(d -> e.equals(d.name()) && d.schemaVersion() != null && !d.schemaVersion().isBlank())).count();
            var aggs = aggregates.stream().filter(a -> name.equals(a.service())).toList();
            var personal = personalData.stream().filter(p -> name.equals(p.service()) && "aggregate".equals(p.kind())).toList();
            out.add(new SystemCatalog.Scorecard(name, blankToNull(service.owner()),
                    Math.max(0, 100 - 10 * errors - 3 * warnings - infos), errors, warnings, infos,
                    ratio(apis.stream().filter(a -> a.roles() != null && !a.roles().isEmpty()).count(), apis.size()),
                    ratio(versioned, events.size()),
                    ratio(aggs.stream().filter(a -> !a.invariants().isEmpty()).count(), aggs.size()),
                    ratio(personal.stream().filter(p -> p.anonymization() != null && !"NONE".equals(p.anonymization())).count(),
                            personal.size()),
                    rules.entrySet().stream().map(e -> new SystemCatalog.RuleCount(e.getKey(), severities.get(e.getKey()),
                            e.getValue()[0])).toList(),
                    list));
        }
        return out;
    }

    private static String ratio(long covered, long total) {
        return covered + "/" + total;
    }

    // ─── Read side ───────────────────────────────────────────────────────────

    private void readModels(BoundedContextEntity bc, String service, List<SystemCatalog.ReadModel> into) {
        var projections = ids(bc.projectionIds()).stream()
                .map(id -> model.byId(id, ProjectionEntity.class).orElse(null)).filter(Objects::nonNull).toList();
        for (var id : ids(bc.readModelIds())) {
            var rm = model.byId(id, ReadModelEntity.class).orElse(null);
            if (rm == null) continue;
            var feeding = new ArrayList<SystemCatalog.Projection>();
            // projections are listed on the context; also those of the store that name this read model
            var candidates = new LinkedHashSet<ProjectionEntity>(projections);
            model.all(ProjectionEntity.class).stream().filter(p -> id.equals(p.readModelId())).forEach(candidates::add);
            for (var p : candidates) {
                if (id.equals(p.readModelId())) feeding.add(projection(p));
            }
            into.add(new SystemCatalog.ReadModel(rm.name(), service, bc.name(), blankToNull(rm.description()),
                    modelName(rm.modelId()), rm.storageType() == null ? null : rm.storageType().name(),
                    rm.consistency() == null ? null : rm.consistency().name(),
                    rm.aggregateId() == null ? null : model.byId(rm.aggregateId(), AggregateEntity.class)
                            .map(AggregateEntity::name).orElse(null),
                    feeding));
        }
    }

    /** A read model copies what is of another service, or of an external system. */
    private void reads(List<SystemCatalog.ReadModel> readModels, List<SystemCatalog.Aggregate> aggregates, Set<SystemCatalog.Dependency> into) {
        for (var readModel : readModels) {
            for (var projection : readModel.projections()) {
                for (var from : projection.from()) {
                    if ("aggregate".equals(projection.source())) {
                        aggregates.stream().filter(a -> from.equals(a.name())).map(SystemCatalog.Aggregate::service).findFirst()
                                .filter(s -> !s.equals(readModel.service()))
                                .ifPresent(s -> into.add(new SystemCatalog.Dependency(readModel.service(), "service", s, "service", "consumes", from)));
                    } else if (projection.source().startsWith("external-")) {
                        model.all(ExternalSystemEntity.class).stream().map(ExternalSystemEntity::name).filter(n -> from.startsWith(n + ".")).findFirst()
                                .ifPresent(n -> into.add(new SystemCatalog.Dependency(readModel.service(), "service", n, "external-system", "uses", from.substring(n.length() + 1))));
                    }
                }
            }
        }
    }

    private SystemCatalog.Projection projection(ProjectionEntity p) {
        if (p.sourceAggregateId() != null) {
            return new SystemCatalog.Projection(p.name(), "aggregate", List.of(model.byId(p.sourceAggregateId(),
                    AggregateEntity.class).map(AggregateEntity::name).orElse(p.sourceAggregateId())), blankToNull(p.rebuildStrategy()));
        }
        if (p.sourceExternalUseCaseId() != null || p.sourceExternalTableId() != null) {
            var external = p.sourceExternalUseCaseId() != null;
            var wanted = external ? p.sourceExternalUseCaseId() : p.sourceExternalTableId();
            String from = wanted;
            for (var system : model.all(ExternalSystemEntity.class)) {
                var name = external
                        ? (system.useCases() == null ? null : system.useCases().stream().filter(u -> wanted.equals(u.id()))
                                .map(u -> system.name() + "." + u.name()).findFirst().orElse(null))
                        : (system.tables() == null ? null : system.tables().stream().filter(t -> wanted.equals(t.id()))
                                .map(t -> system.name() + "." + t.name()).findFirst().orElse(null));
                if (name != null) from = name;
            }
            return new SystemCatalog.Projection(p.name(), external ? "external-use-case" : "external-table", List.of(from),
                    blankToNull(p.rebuildStrategy()));
        }
        var events = new LinkedHashSet<String>();
        for (var h : p.handlers() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectionEventHandlerEntity>of() : p.handlers()) {
            if (h.domainEventId() == null) continue;
            events.add(model.byId(h.domainEventId(), DomainEventEntity.class).map(DomainEventEntity::name).orElse(h.domainEventId()));
        }
        return new SystemCatalog.Projection(p.name(), "events", List.copyOf(events), blankToNull(p.rebuildStrategy()));
    }

    private SystemCatalog.QueryService queryService(QueryServiceEntity q, String service, String boundedContext) {
        var operations = q.operations() == null ? List.<SystemCatalog.QueryOperation>of() : q.operations().stream()
                .map(o -> new SystemCatalog.QueryOperation(o.name(), o.cardinality() == null ? null : o.cardinality().name(),
                        modelName(o.inputModelId()), modelName(o.outputModelId()), blankToNull(o.description()))).toList();
        return new SystemCatalog.QueryService(q.name(), service, boundedContext, blankToNull(q.description()), operations);
    }

    // ─── Integrations ────────────────────────────────────────────────────────

    /**
     * A bounded context whose use cases call an external system (a gateway or one of its use
     * cases) is an anti-corruption layer towards it; the mappings those use cases apply translate
     * to and from that system.
     */
    private void integrations(BoundedContextEntity bc, String service, Map<String, Set<String>> mappingUse,
                              Map<String, Set<String>> mappingSystems, Map<String, List<SystemCatalog.Acl>> acls,
                              Map<String, Set<String>> usedBy) {
        var bySystem = new java.util.LinkedHashMap<String, Set<String>[]>(); // system → {use cases, mappings}
        for (var useCaseId : ids(bc.useCaseIds())) {
            var useCase = model.byId(useCaseId, UseCaseEntity.class).orElse(null);
            if (useCase == null || useCase.steps() == null) continue;
            var systems = new LinkedHashSet<String>();
            var mappings = new LinkedHashSet<String>();
            for (var step : useCase.steps()) {
                if (step.modelMappingId() != null) {
                    mappings.add(step.modelMappingId());
                    mappingUse.computeIfAbsent(step.modelMappingId(), k -> new LinkedHashSet<>()).add(service + "." + useCase.name());
                }
                if (step.type() == UseCaseStepType.CallGateway && step.gatewayId() != null) {
                    externalSystemOfGateway(step.gatewayId()).ifPresent(x -> systems.add(x.name()));
                } else if (step.type() == UseCaseStepType.CallExternalUseCase && step.externalUseCaseId() != null) {
                    for (var system : model.all(ExternalSystemEntity.class)) {
                        if (system.useCases() != null && system.useCases().stream().anyMatch(u -> step.externalUseCaseId().equals(u.id()))) {
                            systems.add(system.name());
                        }
                    }
                }
            }
            for (var system : systems) {
                usedBy.computeIfAbsent(system, k -> new LinkedHashSet<>()).add(service);
                @SuppressWarnings("unchecked")
                var acl = bySystem.computeIfAbsent(system, k -> new Set[]{new LinkedHashSet<String>(), new LinkedHashSet<String>()});
                acl[0].add(useCase.name());
                for (var m : mappings) {
                    acl[1].add(model.byId(m, ModelMappingEntity.class).map(ModelMappingEntity::name).orElse(m));
                    mappingSystems.computeIfAbsent(m, k -> new LinkedHashSet<>()).add(system);
                }
            }
        }
        bySystem.forEach((system, acl) -> acls.computeIfAbsent(system, k -> new ArrayList<>())
                .add(new SystemCatalog.Acl(bc.name(), service, List.copyOf(acl[0]), List.copyOf(acl[1]))));
    }

    /** The external systems the services talk to, or whose gateway one of them holds. */
    private List<SystemCatalog.ExternalSystem> externalSystems(List<ServiceEntity> services,
                                                               Map<String, List<SystemCatalog.Acl>> acls,
                                                               Map<String, Set<String>> usedBy) {
        var gatewaysHeld = new java.util.HashMap<String, String>();
        for (var service : services) {
            ids(service.gatewayIds()).forEach(g -> gatewaysHeld.putIfAbsent(g, service.name()));
        }
        var out = new ArrayList<SystemCatalog.ExternalSystem>();
        for (var system : model.all(ExternalSystemEntity.class)) {
            var held = system.gatewayId() == null ? null : gatewaysHeld.get(system.gatewayId());
            if (!acls.containsKey(system.name()) && !usedBy.containsKey(system.name()) && held == null) continue;
            var users = new LinkedHashSet<String>(usedBy.getOrDefault(system.name(), Set.of()));
            if (held != null) users.add(held);
            var gateway = system.gatewayId() == null ? null : model.byId(system.gatewayId(), GatewayEntity.class).orElse(null);
            var operations = gateway == null || gateway.operations() == null ? List.<SystemCatalog.GatewayOperation>of()
                    : gateway.operations().stream().map(o -> new SystemCatalog.GatewayOperation(o.name(),
                            o.httpMethod() == null ? null : o.httpMethod().toUpperCase(), blankToNull(o.path()),
                            modelName(o.inputModelId()), modelName(o.outputModelId()), o.timeoutMs(), o.retryMaxAttempts())).toList();
            out.add(new SystemCatalog.ExternalSystem(system.name(), blankToNull(system.description()), blankToNull(system.owner()),
                    system.protocol() == null ? null : system.protocol().name(),
                    system.direction() == null ? null : system.direction().name(),
                    gateway == null ? null : gateway.name(),
                    gateway != null && gateway.baseUrl() != null && !gateway.baseUrl().isBlank() ? gateway.baseUrl() : blankToNull(system.baseUrl()),
                    gateway == null || gateway.authType() == null ? null : gateway.authType().name(),
                    gateway == null || gateway.operations() == null || gateway.operations().isEmpty() ? null
                            : "doubles/mappings" + io.mateu.modux.modeldrivengenerator.application.usecases.project
                                    .generatecode.doubles.TestDoubles.rootOf(gateway) + ".json",
                    operations,
                    system.useCases() == null ? List.of() : system.useCases().stream().map(u -> u.name()).toList(),
                    system.tables() == null ? List.of() : system.tables().stream().map(t -> t.name()).toList(),
                    acls.getOrDefault(system.name(), List.of()), List.copyOf(users)));
        }
        return out;
    }

    private void mapping(ModelMappingEntity mapping, List<String> usedBy, List<String> systems,
                         List<SystemCatalog.Mapping> mappings, List<SystemCatalog.Lookup> lookups) {
        var source = model.byId(mapping.sourceModelId() == null ? "" : mapping.sourceModelId(), ModelEntity.class).orElse(null);
        var target = model.byId(mapping.targetModelId() == null ? "" : mapping.targetModelId(), ModelEntity.class).orElse(null);
        var rules = new ArrayList<SystemCatalog.MappingRule>();
        for (var rule : mapping.rules() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity>of() : mapping.rules()) {
            var from = rule.sourcePath() != null && !rule.sourcePath().isBlank() ? rule.sourcePath() : fieldName(source, rule.sourceFieldId());
            var to = rule.targetPath() != null && !rule.targetPath().isBlank() ? rule.targetPath() : fieldName(target, rule.targetFieldId());
            var expressions = rule.expressions() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingExpressionEntity>of() : rule.expressions();
            if (expressions.isEmpty()) rules.add(new SystemCatalog.MappingRule(from, to, null, null));
            for (var x : expressions) {
                var transform = x.transform() != null ? x.transform().name()
                        : x.outputExpression() != null && !x.outputExpression().isBlank() ? "EXPRESSION" : null;
                var argument = x.transform() != null ? blankToNull(x.argument()) : blankToNull(x.outputExpression());
                rules.add(new SystemCatalog.MappingRule(from, to, transform, argument));
                if (x.transform() == MappingTransform.LOOKUP) {
                    lookups.add(lookup(mapping.name(), from, to, systems, x.argument()));
                }
            }
        }
        mappings.add(new SystemCatalog.Mapping(mapping.name(), source == null ? null : source.name(),
                target == null ? null : target.name(), usedBy, systems, rules));
    }

    /** A LOOKUP's table, {@code DBL=DBLK; SGL=SNGK; *=X}: the pairs and the fallback ({@code *}). */
    static SystemCatalog.Lookup lookup(String mapping, String source, String target, List<String> systems, String argument) {
        var entries = new ArrayList<SystemCatalog.LookupEntry>();
        String fallback = null;
        for (var pair : (argument == null ? "" : argument).split("[;\n]")) {
            var i = pair.indexOf('=');
            if (i < 0) continue;
            var from = pair.substring(0, i).strip();
            var to = pair.substring(i + 1).strip();
            if (from.isEmpty()) continue;
            if (from.equals("*")) fallback = to;
            else entries.add(new SystemCatalog.LookupEntry(from, to));
        }
        return new SystemCatalog.Lookup(mapping, source, target, systems, entries, fallback);
    }

    private static String fieldName(ModelEntity model, String fieldId) {
        if (fieldId == null) return null;
        if (model == null || model.fields() == null) return fieldId;
        return model.fields().stream().filter(f -> fieldId.equals(f.id())).map(ModelFieldEntity::name).findFirst().orElse(fieldId);
    }

    // ─── Code tables and enums ───────────────────────────────────────────────

    /** The enumerations of the system, with the aggregate fields typed with each. */
    private List<SystemCatalog.CodeList> enums(List<SystemCatalog.Aggregate> aggregates) {
        var out = new ArrayList<SystemCatalog.CodeList>();
        for (var e : model.all(EnumEntity.class)) {
            if (!model.inProject(e.projectId())) continue;
            var values = e.values() == null ? List.<String>of() : e.values().stream()
                    .map(v -> v.name() == null || v.name().isBlank() || v.name().equals(v.id()) ? v.id() : v.id() + " (" + v.name() + ")")
                    .toList();
            var used = new ArrayList<String>();
            for (var a : aggregates) {
                a.fields().stream().filter(f -> e.id().equals(f.type())).forEach(f -> used.add(a.name() + "." + f.name()));
            }
            out.add(new SystemCatalog.CodeList(e.id(), values, used));
        }
        return out;
    }

    // ─── Personal data ───────────────────────────────────────────────────────

    /** Where fields classified PII or SENSITIVE travel: aggregates, APIs (input and output), events, read models. */
    private List<SystemCatalog.PersonalData> personalData(List<SystemCatalog.Aggregate> aggregates, EventCatalog.Inventory inventory,
                                                          List<SystemCatalog.ReadModel> readModels) {
        var out = new ArrayList<SystemCatalog.PersonalData>();
        for (var a : model.all(AggregateEntity.class)) {
            var catalogued = aggregates.stream().filter(x -> x.name().equals(a.name())).findFirst().orElse(null);
            if (catalogued == null) continue;
            classified("aggregate", a.name(), catalogued.service(), a.modelId(), out);
        }
        for (var api : inventory.apis()) {
            var name = api.method() + " " + api.path();
            classified("api-input", name, api.service(), api.inputModelId(), out);
            classified("api-output", name, api.service(), api.outputModelId(), out);
        }
        for (var p : inventory.published()) classified("event", p.event(), p.service(), p.modelId(), out);
        for (var rm : readModels) {
            model.all(ReadModelEntity.class).stream().filter(r -> r.name().equals(rm.name())).findFirst()
                    .ifPresent(r -> classified("read-model", rm.name(), rm.service(), r.modelId(), out));
        }
        return out;
    }

    private void classified(String kind, String element, String service, String modelId, List<SystemCatalog.PersonalData> into) {
        classified(kind, element, service, modelId, "", into, new java.util.HashSet<>());
    }

    private void classified(String kind, String element, String service, String modelId, String prefix,
                            List<SystemCatalog.PersonalData> into, Set<String> seen) {
        if (modelId == null || modelId.isBlank() || !seen.add(modelId)) return;
        var m = model.byId(modelId, ModelEntity.class).orElse(null);
        if (m == null || m.fields() == null) return;
        for (var f : m.fields()) {
            var classification = f.piiClassification() == null ? "NONE" : f.piiClassification().name();
            if (!"NONE".equals(classification)) {
                into.add(new SystemCatalog.PersonalData(kind, element, service, prefix + f.name(), classification,
                        f.anonymizationStrategy() == null ? null : f.anonymizationStrategy().name()));
            }
            if (f.modelId() != null && !f.modelId().isBlank()) {
                classified(kind, element, service, f.modelId(), prefix + f.name() + ".", into, seen);
            }
        }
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

    /** What a service listens to, that another service of the system publishes. */
    private static void consumes(EventCatalog.Inventory inventory, Set<SystemCatalog.Dependency> into) {
        for (var consumed : inventory.consumed()) {
            if ("workflow".equals(consumed.kind())) continue;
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
        var stepNames = new HashMap<String, String>();
        var allSteps = workflow.steps() == null ? List.<WorkflowStepEntity>of() : workflow.steps();
        allSteps.forEach(st -> stepNames.put(st.id(), st.name()));
        var steps = allSteps.stream().map(st -> new SystemCatalog.WorkflowStep(st.name(), blankToNull(st.type()),
                st.targetUseCaseId() == null ? null : useCaseName(st.targetUseCaseId()),
                st.compensationUseCaseId() == null ? null : useCaseName(st.compensationUseCaseId()),
                st.roleId() == null ? null : roleName(st.roleId()), blankToNull(st.agentId()),
                st.dependsOnStepIds() == null ? List.of() : st.dependsOnStepIds().stream()
                        .map(id -> stepNames.getOrDefault(id, id)).toList())).toList();
        return new SystemCatalog.Workflow(workflow.name(), blankToNull(workflow.description()), trigger,
                workflow.triggerUseCaseId() == null ? null : useCaseName(workflow.triggerUseCaseId()), List.copyOf(useCases),
                steps);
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

    private String roleName(String id) {
        return model.byId(id, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity.class)
                .map(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity::name).orElse(id);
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
