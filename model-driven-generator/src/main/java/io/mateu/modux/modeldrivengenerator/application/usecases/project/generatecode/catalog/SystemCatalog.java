package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * The IDP catalogue of a system, as its model says it (see {@code docs/design/idp-catalog.md}):
 * its services and who owns them, the aggregates they hold — fields, invariants, lifecycle,
 * commands, the events those commands register — and who depends on whom. Derived on every
 * generation, never written by hand. Plain records: serialized as they are into
 * {@code docs/catalog.json}, next to the APIs and topics of {@link EventCatalog}.
 */
public record SystemCatalog(String project, List<Service> services, List<Aggregate> aggregates,
                            List<Workflow> workflows, List<Dependency> dependencies,
                            List<ReadModel> readModels, List<QueryService> queryServices,
                            List<ExternalSystem> externalSystems, List<Mapping> mappings,
                            List<CodeTable> codeTables, List<CodeList> enums, List<Lookup> lookups,
                            List<PersonalData> personalData, List<Contract> contracts, List<Scorecard> scorecards,
                            ChangeLog changeLog) {

    /** Bumped when the shape of an existing key changes; new keys alone keep it. */
    public static final int VERSION = 2;

    public SystemCatalog {
        services = services == null ? List.of() : List.copyOf(services);
        aggregates = aggregates == null ? List.of() : List.copyOf(aggregates);
        workflows = workflows == null ? List.of() : List.copyOf(workflows);
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        readModels = readModels == null ? List.of() : List.copyOf(readModels);
        queryServices = queryServices == null ? List.of() : List.copyOf(queryServices);
        externalSystems = externalSystems == null ? List.of() : List.copyOf(externalSystems);
        mappings = mappings == null ? List.of() : List.copyOf(mappings);
        codeTables = codeTables == null ? List.of() : List.copyOf(codeTables);
        enums = enums == null ? List.of() : List.copyOf(enums);
        lookups = lookups == null ? List.of() : List.copyOf(lookups);
        personalData = personalData == null ? List.of() : List.copyOf(personalData);
        contracts = contracts == null ? List.of() : List.copyOf(contracts);
        scorecards = scorecards == null ? List.of() : List.copyOf(scorecards);
    }

    /** The v2 catalogue: no contracts, scorecards or change log. */
    public SystemCatalog(String project, List<Service> services, List<Aggregate> aggregates,
                         List<Workflow> workflows, List<Dependency> dependencies,
                         List<ReadModel> readModels, List<QueryService> queryServices,
                         List<ExternalSystem> externalSystems, List<Mapping> mappings,
                         List<CodeTable> codeTables, List<CodeList> enums, List<Lookup> lookups,
                         List<PersonalData> personalData) {
        this(project, services, aggregates, workflows, dependencies, readModels, queryServices, externalSystems,
                mappings, codeTables, enums, lookups, personalData, null, null, null);
    }

    /** The same catalogue with what changed since a baseline. */
    public SystemCatalog withChangeLog(ChangeLog log) {
        return new SystemCatalog(project, services, aggregates, workflows, dependencies, readModels, queryServices,
                externalSystems, mappings, codeTables, enums, lookups, personalData, contracts, scorecards, log);
    }

    /** The v1 catalogue: services, aggregates, workflows and dependencies only. */
    public SystemCatalog(String project, List<Service> services, List<Aggregate> aggregates,
                         List<Workflow> workflows, List<Dependency> dependencies) {
        this(project, services, aggregates, workflows, dependencies, null, null, null, null, null, null, null, null,
                null, null, null);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return services.isEmpty() && aggregates.isEmpty() && workflows.isEmpty() && dependencies.isEmpty()
                && readModels.isEmpty() && queryServices.isEmpty() && externalSystems.isEmpty() && mappings.isEmpty()
                && codeTables.isEmpty() && enums.isEmpty() && lookups.isEmpty() && personalData.isEmpty();
    }

    /** A deployable service, the bounded contexts (modules) it runs and who owns it. */
    public record Service(String name, String owner, String description, Integer port,
                          List<BoundedContext> boundedContexts) {}

    /** A bounded context as deployed in a service (one per module). */
    public record BoundedContext(String name, String subdomainType, String description) {}

    /** An aggregate: its shape, the rules it protects, the states it goes through and what changes it. */
    public record Aggregate(String name, String title, String service, String boundedContext,
                            String description, String persistence, List<Field> fields,
                            List<Invariant> invariants, Lifecycle lifecycle, List<Command> commands,
                            List<String> events) {}

    /**
     * A field: its type as the model names it (a nested model, an enum, a value object…), whether
     * it is required, the identifier or a collection, and its data classification (PII, SENSITIVE).
     */
    public record Field(String name, String type, boolean required, boolean identifier,
                        boolean collection, String classification) {}

    /** An invariant of the aggregate, or of one of its entities ({@code entity} names it). */
    public record Invariant(String name, String entity, List<Condition> conditions) {}

    public record Condition(String expression, String description, String message, boolean custom) {}

    /** The aggregate's state machine: the field holding the state, where it starts and how it moves. */
    public record Lifecycle(String stateField, String initialState, List<String> states,
                            List<Transition> transitions) {}

    /** {@code command} moves the aggregate from {@code from} to {@code to}, when {@code guard} holds. */
    public record Transition(String from, String to, String command, String guard, String description) {}

    /** An operation of the aggregate: what it takes and returns, and the domain events it registers. */
    public record Command(String name, String type, String input, String output, String description,
                          List<String> emits) {}

    /** A workflow (an EventConductor definition): what starts it, the use cases it runs and its steps. */
    public record Workflow(String name, String description, String triggerEvent, String triggerUseCase,
                           List<String> useCases, List<WorkflowStep> steps) {
        public Workflow {
            useCases = useCases == null ? List.of() : List.copyOf(useCases);
            steps = steps == null ? List.of() : List.copyOf(steps);
        }

        public Workflow(String name, String description, String triggerEvent, String triggerUseCase, List<String> useCases) {
            this(name, description, triggerEvent, triggerUseCase, useCases, null);
        }
    }

    /**
     * A step of a workflow: its type (ACTION, USER_TASK, TIMER…), the use case it runs and the one
     * that compensates it, the role of a human task, the agent of an agent step and what it waits for.
     */
    public record WorkflowStep(String name, String type, String useCase, String compensation, String role,
                               String agent, List<String> dependsOn) {}

    // ─── v2: read side, integrations, code tables, personal data ──────────────

    /**
     * A read model: where it is stored, how consistent it is, the aggregate it is a view of and the
     * projections that feed it (from events, an aggregate's state, an external system's operation
     * or table) — and the query services that read it in the same context.
     */
    public record ReadModel(String name, String service, String boundedContext, String description, String model,
                            String storage, String consistency, String aggregate, List<Projection> projections) {}

    /** {@code source}: events, aggregate, external-use-case or external-table; {@code from}: their names. */
    public record Projection(String name, String source, List<String> from, String rebuildStrategy) {}

    /** A query service: its operations (cardinality, input and output). */
    public record QueryService(String name, String service, String boundedContext, String description,
                               List<QueryOperation> operations) {}

    public record QueryOperation(String name, String cardinality, String input, String output, String description) {}

    /**
     * An external system: who owns it, how it is reached (its gateway and operations; {@code
     * testDouble} is the WireMock double generated for the gateway) and the anti-corruption layers
     * of this system that talk to it.
     */
    public record ExternalSystem(String name, String description, String owner, String protocol, String direction,
                                 String gateway, String baseUrl, String auth, String testDouble,
                                 List<GatewayOperation> operations, List<String> useCases, List<String> tables,
                                 List<Acl> acls, List<String> usedBy) {}

    public record GatewayOperation(String name, String method, String path, String input, String output,
                                   Integer timeoutMs, Integer retries) {}

    /**
     * An anti-corruption layer: the bounded context (in a service) whose use cases call the
     * external system, and the mappings they translate with.
     */
    public record Acl(String boundedContext, String service, List<String> useCases, List<String> mappings) {}

    /** A model mapping: from which model to which, its rules, who applies it and towards which external system. */
    public record Mapping(String name, String source, String target, List<String> usedBy, List<String> externalSystems,
                          List<MappingRule> rules) {}

    /** A rule: a source field to a target field, copied or transformed (FORMAT_DATE, SCALE, LOOKUP…). */
    public record MappingRule(String source, String target, String transform, String argument) {}

    /** A code table (rows maintained as data): its bounded context, whether codes are per scope and its extra columns. */
    public record CodeTable(String name, String title, String service, String boundedContext, boolean scoped,
                            List<String> columns, String description) {}

    /** An enumeration of the model: its values ({@code ID} or {@code ID (Name)}) and the fields typed with it. */
    public record CodeList(String name, List<String> values, List<String> usedBy) {}

    /**
     * A LOOKUP of a mapping: the codes it translates ({@code from} → {@code to}), the fallback for
     * any other code (none: an unknown code is an error) and the external system it talks to.
     */
    public record Lookup(String mapping, String source, String target, List<String> externalSystems,
                         List<LookupEntry> entries, String fallback) {}

    public record LookupEntry(String from, String to) {}

    /**
     * Where personal or sensitive data travels: a field ({@code a.b} when nested) classified PII or
     * SENSITIVE in an aggregate, an API's input or output, an event or a read model.
     */
    public record PersonalData(String kind, String element, String service, String field, String classification,
                               String anonymization) {}

    /**
     * An edge of the dependency graph: {@code from} depends on {@code to}. Kinds: {@code calls}
     * (a use case calls another service's), {@code uses} (an external system, through a gateway),
     * {@code consumes} (subscribes to a topic another service publishes), {@code orchestrates} (a
     * workflow runs a service's use case), {@code triggered-by} (a workflow starts on a service's
     * event) and the context map's relations ({@code context-map}). Nodes are services, workflows,
     * external systems and bounded contexts ({@code fromKind}/{@code toKind}).
     */
    public record Dependency(String from, String fromKind, String to, String toKind, String kind, String via) {}

    // ─── v3: contracts, change log, governance ───────────────────────────────

    /**
     * What a consumer depends on: an API ({@code kind} api: its request and response fields) or an
     * event (kind event: its topic and payload, in {@code response}). Nested fields are dotted
     * ({@code cliente.email}). The change log compares these between two catalogues. {@code state} is
     * DEPRECATED when it is on its way out, and {@code sunset} the day it is withdrawn (ISO date).
     */
    public record Contract(String kind, String name, String service, String topic, List<PayloadField> request,
                           List<PayloadField> response, String state, String sunset) {
        /** In use. */
        public Contract(String kind, String name, String service, String topic, List<PayloadField> request, List<PayloadField> response) {
            this(kind, name, service, topic, request, response, null, null);
        }
    }

    public record PayloadField(String name, String type, boolean required) {}

    /**
     * What changed since a baseline catalogue (the last published one): {@code baseline} names it
     * (a file or a git tag).
     */
    public record ChangeLog(String baseline, List<Change> changes) {
        public ChangeLog {
            changes = changes == null ? List.of() : List.copyOf(changes);
        }
    }

    /**
     * A change: {@code level} SAFE, NEEDS_DEFAULT (existing data needs a value) or BREAKING (a
     * consumer or existing data breaks); {@code area} service, api, event or aggregate.
     */
    public record Change(String level, String area, String element, String change) {}

    /**
     * A service's governance scorecard: the lint findings on its elements (by severity and rule),
     * a score (100 − 10 per error − 3 per warning − 1 per advice, at least 0) and coverage counts
     * ({@code covered/total}): APIs with roles, events with a schema version, aggregates with
     * invariants, personal-data fields with an anonymization strategy; and whether it has an owner.
     */
    public record Scorecard(String service, String owner, int score, int errors, int warnings, int infos,
                            String apisWithRoles, String eventsVersioned, String aggregatesWithInvariants,
                            String personalDataAnonymized, List<RuleCount> rules, List<Finding> findings) {}

    public record RuleCount(String rule, String severity, int count) {}

    public record Finding(String severity, String rule, String elementType, String element, String message) {}
}
