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
                            List<Workflow> workflows, List<Dependency> dependencies) {

    /** Bumped when the shape of an existing key changes; new keys alone keep it. */
    public static final int VERSION = 2;

    public SystemCatalog {
        services = services == null ? List.of() : List.copyOf(services);
        aggregates = aggregates == null ? List.of() : List.copyOf(aggregates);
        workflows = workflows == null ? List.of() : List.copyOf(workflows);
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return services.isEmpty() && aggregates.isEmpty() && workflows.isEmpty() && dependencies.isEmpty();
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

    /** A workflow (an EventConductor definition): what starts it and the use cases it runs. */
    public record Workflow(String name, String description, String triggerEvent, String triggerUseCase,
                           List<String> useCases) {}

    /**
     * An edge of the dependency graph: {@code from} depends on {@code to}. Kinds: {@code calls}
     * (a use case calls another service's), {@code uses} (an external system, through a gateway),
     * {@code consumes} (subscribes to a topic another service publishes), {@code orchestrates} (a
     * workflow runs a service's use case), {@code triggered-by} (a workflow starts on a service's
     * event) and the context map's relations ({@code context-map}). Nodes are services, workflows,
     * external systems and bounded contexts ({@code fromKind}/{@code toKind}).
     */
    public record Dependency(String from, String fromKind, String to, String toKind, String kind, String via) {}
}
