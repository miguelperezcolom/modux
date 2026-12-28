---
title: Operations
description: Commands and queries on aggregates
---

**Operations** define the commands and queries that can be performed on an aggregate. They are the primary way to express the behaviour of your domain.

## Types of operations

| Type | Description |
|---|---|
| `CREATE` | Creates a new instance of the aggregate |
| `UPDATE` | Modifies an existing instance |
| `DELETE` | Removes an instance |
| `CUSTOM` | A custom command with domain-specific logic |
| `QUERY` | A read-only operation that returns data |

A `CREATE` operation is the aggregate's **factory**: a use case that calls it on an aggregate nothing
loaded builds the aggregate from what it has at hand (see [what the steps have at hand](/manual/use-cases/#what-the-steps-have-at-hand)).
Its `PublishDomainEvent` steps are the events the aggregate emits when it is born; the use case
dispatches them once it saves the aggregate.

## Creating an operation

Operations live inside their aggregate, in its `operations` list (`modux/aggregates/{id}.yaml`). Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Configuration

### Basic

| Field | Description |
|---|---|
| **Name** | Operation name (camelCase, e.g. `confirmBooking`) |
| **Type** | `CREATE`, `UPDATE`, `DELETE`, `CUSTOM`, or `QUERY` |
| **Description** | Human-readable description of what this operation does |

### Input model

Define the fields that the caller must provide:

| Property | Description |
|---|---|
| **Fields** | Input fields with name, type, and constraints |
| **Validations** | Cross-field validation rules |

### Output model

For `QUERY` operations, define what the operation returns:

| Property | Description |
|---|---|
| **Fields** | Output fields |
| **Pagination** | Enable paginated results (page number, page size, total count) |

### Preconditions

Business rules that must hold before the operation can execute. Expressed as boolean conditions referencing the aggregate's current state. If a precondition fails, the operation throws a domain exception.

Example: a `confirmBooking` operation might require `status == PENDING`.

### Side effects

What happens after the operation executes:

| Setting | Description |
|---|---|
| **Field sets** | Which aggregate fields are updated and how |
| **Events emitted** | Domain events fired as a result of this operation |

### Intent (CUSTOM operations)

A `CUSTOM` operation delegates its body to a two-zone hook (`Default{Op}{Aggregate}Operation`, developer-owned). Its **spec is natural language**: fill the operation's `intent` field with what it must do.

```yaml
- id: "crear-habitacion"
  name: "Crear"
  type: "CUSTOM"
  intent: "Da de alta la habitación con su tipo y estado LIBRE, validando que el número no exista ya en la planta"
```

The intent becomes javadoc on the generated hook and scaffold, and [`mvn modux:ai-complete`](/manual/ai-completion/) proposes the `execute()` body from it (mutating state only through the `OperationContext`). The developer — who owns the scaffold — reviews, commits or rewrites the proposal. An operation with an intent also satisfies the `operation-pipeline` lint rule: the NL is its declared effect.

### Its body, step by step

An operation can also say **how** it does it: its `steps`, one after another. What a step says
completely is generated into the operation and changes with the model; only what it does not say is
left as a method to write in the custom module.

```yaml
- id: "op-withdraw"
  name: "withdraw"
  type: "CUSTOM"
  inputModelId: "m-withdraw"        # quantity, reason
  steps:
  - {id: "s1", name: "There are enough", type: CheckPrecondition, condition: "input.quantity <= units"}
  - {id: "s2", name: "take them", type: SetField, fieldName: "units", value: "units - input.quantity"}
  - {id: "s3", name: "note why", type: SetField, fieldName: "reason"}
  - id: "s4"
    name: "none left"
    type: If
    condition: "units == 0"
    then:
    - {id: "s5", name: "close", type: SetField, fieldName: "status", value: "SOLD_OUT"}
    - {id: "s6", name: "tell", type: PublishDomainEvent, domainEventId: "ev-sold-out"}
    else:
    - {id: "s7", name: "check soon", type: SetField, fieldName: "reviewOn", value: "today + 7"}
```

| Step | What is generated |
|---|---|
| `CheckPrecondition` | Its `condition`, in the [comparison language of invariants](/manual/aggregates/#invariants): when it does not hold, 409 with the name of the step |
| `SetField` | The field takes its `value`; without one, what the operation receives with the name of the field |
| `If` | Its `condition`, with the steps of `then` and `else`. Unlike in a rule, an ordering with an empty side does not hold: without a total, `total > 1000` goes through `else` |
| `PublishDomainEvent` | The use case that runs the operation sends the event once the aggregate is saved. In a branch, only when the operation went through it |
| `ForEach` | Its `body`, once per element of the list its `collection` names: a list of models of the aggregate (`lines`) or of the input (`input.lines`), or one inside the element of an outer loop. What each element has is named after `itemVar`: `line.quantity` |
| `CallAggregateOperation` | The call to another operation of the same aggregate. Each thing it receives is taken by its name: from the element of the loop, from what this operation receives, or from the aggregate, in that order. If one is missing, or that operation has a step to write or moves the lifecycle, it is a method to write |
| `Custom` | A method to write; its `intent` says what it has to do |

A `value` is a literal, a field of the aggregate, `input.<field>`, `today`, a value of an enumeration
(`SOLD_OUT`) or sums, subtractions and products of those (`price * units`, `today + 7`, `'n-' + code`).
A list of the aggregate takes a whole list of the same model (`input.lines`), or itself with something
added at its end: `lines + input.line`, `lines + input.lines`.
If something it uses is empty, the result is empty. A division is not translated, because how it
rounds is a decision: that step, like any condition or value outside these languages, becomes a
method to write.

An order that adds up its lines, and refuses the ones without units:

```yaml
steps:
- {id: "s1", name: "keep the lines", type: SetField, fieldName: "lines", value: "input.lines"}
- {id: "s2", name: "start from zero", type: SetField, fieldName: "total", value: "0"}
- id: "s3"
  name: "each line"
  type: ForEach
  collection: "lines"
  itemVar: "line"
  body:
  - {id: "s4", name: "There are units", type: CheckPrecondition, condition: "line.quantity > 0"}
  - {id: "s5", name: "add up", type: SetField, fieldName: "total", value: "total + line.price * line.quantity"}
```

Inside the loop, a `SetField` can change **the element it is at**, and only that one: name the field
after `itemVar`. An order with some units of one line picked:

```yaml
- id: "p1"
  name: "find the line"
  type: ForEach
  collection: "lines"
  itemVar: "line"
  body:
  - id: "p2"
    name: "this one"
    type: If
    condition: "line.code == input.code"
    then:
    - {id: "p3", name: "less to pick", type: SetField, fieldName: "line.pending", value: "line.pending - input.quantity"}
```

It works on the lists of the aggregate and on the ones inside their elements. If no line has that code,
nothing changes and nothing fails. It is left as a method to write in a loop over a list the operation
received, or when something else in the loop also changes the list.

`RemoveItem` takes the element the loop is at out of the list, usually inside an `If`:

```yaml
- id: "p4"
  name: "nothing pending"
  type: If
  condition: "line.pending == 0"
  then:
  - {id: "p5", name: "out", type: RemoveItem}
```

In a loop inside another it is the element of the inner one; `itemVar` names the other.

In the graphical editor, drop an **Operation step** on the operation, or on a step that decides or
repeats to put it inside. A line to a field, to an event or to another operation says what it does.

### Non-functional

| Setting | Description |
|---|---|
| **Idempotency key** | Field used to detect duplicate requests |
| **Rate limiting** | Max calls per time window |
| **Transaction** | Transaction propagation and isolation level |

## What gets generated

For a `CUSTOM` operation named `confirmBooking` on a `Booking` aggregate:

- `ConfirmBookingBookingOperation.java` — the operation strategy in the aggregate's domain package (locked, regenerated)
- `BookingOperationContext.java` — context object giving the operation access to the aggregate's state (locked)
- `DefaultConfirmBookingBookingOperation.java` — write-once default implementation scaffolded in the `{service}-custom` module, for you to fill in (see [two zones](/manual/generating-code/#generated-code-vs-your-code-two-zones))

### Its input

The operation's **input model** (`inputModelId`) becomes a record nested in the operation, and the
implementation receives it next to the context:

```java
public interface SalirARepartoEnvioOperation {
    record Input(String transportista) {}
    void execute(EnvioOperationContext context, Input input);
}
```

Without an input model (or with one with no fields) it is `execute(context)`.

### Calling it from a use case

A use case whose steps are `ReadAggregate`, `CallAggregateOperation` and `SaveAggregate` runs the
operation itself — no use-case hook is left to write:

```java
var envio = envioRepository.findById(new EnvioId(Long.valueOf(String.valueOf(command.envioId()))))
        .orElseThrow(() -> BusinessRuleException.notFound("Envio " + command.envioId() + " no existe"));
envio.salirAReparto(salirARepartoEnvioOperation, new SalirARepartoEnvioOperation.Input(command.transportista()));
envioRepository.save(envio);
```

The aggregate is loaded from the command's `id`, or from its `{aggregate}Id` field (which the
generated form shows as a lookup of that aggregate — or, from another context, of the read model
kept of it, see [projections](/manual/projections/#an-aggregates-state-in-one-line)). Each input field is taken from the command
field with its name; when one is missing the step stays a hook, with the operation as its intent.

### Values the system supplies

An input field with a `systemValue` is not taken from the command: the use case fills it.

| `systemValue` | The use case passes |
|---|---|
| `CURRENT_USER` | `currentUser.username()` — who signed in (the identity provider's `preferred_username`), through the generated `CurrentUser` port |
| `CURRENT_USER_NAME` | `currentUser.displayName()`: their name, to show it. With [permissions of your own](/manual/own-permissions/) `CURRENT_USER` is an id of the identity provider, which nobody recognises; keep both, and write the rules («whoever approved it cannot pay it») over `CURRENT_USER`, since names repeat and change |
| `NOW` | `LocalDateTime.now()`: the clock, for «recorded at» |
| `TODAY` / `BUSINESS_DATE` | `BusinessDate.today()`: the [business date](/manual/business-date/) of the caller's scope (the server's date until one is set) |
| `BUSINESS_NOW` | `BusinessDate.now()`: that date with the time of day in the scope's zone |
| `SEQUENCE` | The next number of the `{Aggregate}.{field}` series, from the generated `Sequences` port: one row per series, locked while the number is taken, inside the use case's transaction — a use case that fails gives its number back, so there are no gaps |

So «approved by» and «issue number» reach the domain without anyone typing them, and an invariant
can hold «whoever asked for it cannot approve it»:

```java
numero.aprobar(aprobarNumeroOperation, new AprobarNumeroOperation.Input(
        currentUser.username(), java.time.LocalDateTime.now(), Math.toIntExact(sequences.next("Numero.numero"))));
numeroInvariants.check(new NumeroContext(numero));
numeroRepository.save(numero);
```

The aggregate's invariants are checked after the operation, before saving.

`CurrentUser` (in `application/out` of every module) is also there for the custom zone: any hook can
inject it to ask who is running it or whether they have a role.

### An aggregate with operations has no generic update

Once an aggregate has `CUSTOM` operations it changes only through them: the aggregate has no
`update(...)`, its CRUD shows no **Edit** (it keeps create, view and delete), and the generic update
use case — the REST `PUT` included — answers `409 Conflict` naming the operations to use. A generic
update would overwrite the whole state and skip the rules the operations hold. Unless it is declared
`editable` — see [Aggregates](/manual/aggregates/#editable-with-operations).

For `QUERY` operations:

- `{OperationName}Query.java` — query parameters DTO
- `{OperationName}Result.java` — result DTO
- Query method on `{Aggregate}QueryService`

## Example

```
Operation: confirmBooking
Type: CUSTOM
Preconditions:
  - status == PENDING
Side effects:
  - set status = CONFIRMED
  - emit BookingConfirmed event
```

This generates a use case that validates the precondition, updates the aggregate, and publishes the event — all in a single transactional boundary.

## What two aggregates do together

What no aggregate can do alone goes in an operation of a **domain service**. Its steps are the same,
with two differences: it has no fields of its own to set, and each aggregate is named before what is
read from it (`shelf.room`).

```yaml
domainServices:
- id: "ds-storage"
  name: "Storage"
  operations:
  - id: "op-store"
    name: "store"
    type: "CUSTOM"
    inputModelId: "m-store"         # quantity
    steps:
    - {id: "s1", name: "It is still sold", type: CheckPrecondition, condition: "item.status != RETIRED"}
    - {id: "s2", name: "take room", type: CallAggregateOperation, aggregateId: "shelf", operationId: "op-take"}
    - {id: "s3", name: "count them", type: CallAggregateOperation, aggregateId: "item", operationId: "op-add"}
```

It is given the aggregates its steps name, and its input. It neither loads nor saves them: the use
case that calls it does, with a `CallDomainService` step between its `ReadAggregate` and its
`SaveAggregate` steps. Both saves are done or neither is, and the events the aggregates announced go
out when each one is saved.

```yaml
steps:
- {id: "u1", name: "read the item", type: ReadAggregate, aggregateId: "item"}
- {id: "u2", name: "read the shelf", type: ReadAggregate, aggregateId: "shelf"}
- {id: "u3", name: "store it", type: CallDomainService, domainServiceId: "ds-storage", operationId: "op-store"}
- {id: "u4", name: "save the item", type: SaveAggregate, aggregateId: "item"}
- {id: "u5", name: "save the shelf", type: SaveAggregate, aggregateId: "shelf"}
```

To work with **two aggregates of the same kind**, each step says which one with `as`, both in the
service and in the use case, and conditions name it that way (`destination.room >= origin.room`). The
command brings one id for each: `originId` and `destinationId`. If both are the same one, the use case
answers 409, because the second save would undo the first.

```yaml
- {id: "m1", name: "out", type: CallAggregateOperation, aggregateId: "shelf", as: "origin", operationId: "op-free"}
- {id: "m2", name: "in", type: CallAggregateOperation, aggregateId: "shelf", as: "destination", operationId: "op-take"}
```

Left as a method to write: an event published by the service itself (let an aggregate announce it),
a mapping, a call to another domain service, and an operation of an aggregate that has a step to
write.

In the graphical editor, drop a **Domain service** on the context, its operations on it, and draw a
line from a step of the use case to the operation it runs.
