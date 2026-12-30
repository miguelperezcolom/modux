---
title: Aggregates
description: A set of entities and the business rules they must always keep
---

An **aggregate** is a set of entities and value objects bound together by business rules that must
always hold: its **invariants**. Preserving those invariants is what an aggregate is for.

For example, a `Booking` with required dates must satisfy `departure > arrival`. If a guest
moves arrival from 10 May to 12 May while departure is still 12 May, the root must reject
the change and leave the original booking intact. A single rescheduling operation can instead
move both dates to 12 and 14 May. It checks the proposed stay as a whole.

The booking can enforce this rule using its own state. It cannot guarantee that another
booking has not taken the last room. Assign that decision to the aggregate that owns the
available inventory and coordinate the reservation with it.

These design choices follow from protecting the invariants:

- **What goes inside.** What a rule needs to be checked, and nothing more. If an order's total may not
  exceed its limit, the order and its lines belong together; the customer's address does not.
- **One way in.** Changes go through one entity, the **aggregate root**, so no change can skip the rules.
- **All or nothing.** The aggregate is saved in one transaction. Either every invariant holds
  afterwards, or nothing changes.
- **Other aggregates, by id.** A rule that spans two aggregates is not guaranteed at every moment: it is
  coordinated with events or a workflow. If it can never be broken, not even for an instant, the
  boundary is in the wrong place.

An aggregate can be a single entity. What it cannot do without is a rule to protect: **with no
invariant, you probably want a plain [model](/getting-started/authoring-path/#2-models-first--then-escalate-only-when-needed)**,
which can be stored and listed without one. Aggregates are for changing data; to read it, use
[query services](/manual/projections/).

## Creating an aggregate

Add `modux/aggregates/{id}.yaml` and list the id in its bounded context's `aggregateIds`. An aggregate carries `modelId`, the `models/` element holding its state (by convention `model-{name}`). Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Configuration

### Identity

| Field | Description |
|---|---|
| **Name** | Aggregate name (PascalCase, e.g. `Booking`) |
| **ID type** | Type of the aggregate identifier: `UUID`, `ULID`, `Long`, `String` |

### Fields

Fields define the data held by the aggregate. Each field has:

| Property | Description |
|---|---|
| **Name** | Field name (camelCase) |
| **Type** | Java type: `String`, `Integer`, `Long`, `Boolean`, `LocalDate`, `LocalDateTime`, `BigDecimal`, `Enum`, `ValueObject`, or another aggregate ID |
| **Required** | Whether the field is mandatory |
| **Constraints** (`validations`) | Validation rules (length, pattern, range, sign, digits, e-mail, dates) — see [Validations](#validations) |
| **Stereotype** | How Mateu shows it: `richText`, `html`, `markdown`, `textarea`… A formatted text is edited with an editor, shown rendered, and stored as `text` (no length limit) |
| **Date range** (`type: dateRange`) | A period of days, both ends included, an empty end open: stored and edited as two dates (`validityFrom`, `validityTo`), read as a `DateRange` value (`getValidity()`), checked to end on or after it starts, and queried by overlap. See [Business Date & Date Ranges](/manual/business-date/#date-ranges) |
| **Money** (`type: money`, `currencyField`) | An amount. With `currencyField` it has a currency, in a field of the model or one the generator adds. It is rounded to its currency's scale on every change, and an empty currency takes the caller's default. Read it as a `Money` value with `getPriceMoney()`. See [Money & Currencies](/manual/money/) |
| **Shown / required by a switch** (`visibleWhen`, `requiredWhen`) | A condition over [feature switches](/manual/feature-switches/) (`feature('deposits')`). The CRUD form shows or requires the field for the caller, and `requiredWhen` is also checked by the domain |
| **Read-only** (`readOnly`) | Kept by the system, not typed by a person — a state, a number assigned on publishing, who asked for it. The form shows it read-only and the generic edit keeps the stored value whatever the command says |
| **System value** (`systemValue`) | On an operation's input: the value comes from the system, not from the caller — `CURRENT_USER` (who runs the use case), `CURRENT_USER_NAME` (their name), `NOW`, `TODAY` / `BUSINESS_DATE` (the [business date](/manual/business-date/)), `BUSINESS_NOW` or `SEQUENCE` (the next correlative number of that field, without gaps). See [Operations](/manual/operations/#values-the-system-supplies) |

### Validations

A field's `validations` say what a valid value is. `NotNull` / `NotEmpty` / `NotBlank` make it
required on screen; the rest are checked by the form (Mateu reads them as jakarta annotations)
**and** by the generated domain on every create, edit and operation, answering 400 with a message
(«code: at most 10 characters»). An empty value always passes them, also a text field that was filled
in and then cleared: whether it is required is the required validation's business.

| `type` | `params` | Applies to |
|---|---|---|
| `Size` | `max=20`, `min=2,max=20`, `2..20` or a bare maximum | text (the maximum is also the column's length: `varchar(20)`) |
| `Min`, `Max` | a whole number | integer |
| `DecimalMin`, `DecimalMax` | a number (`0.01`) | integer, number, money |
| `Digits` | `integer=7,fraction=2` or `7,2` | integer, number, money |
| `Pattern` | the regular expression (`[A-Z0-9-]+`, the whole value must match) | text |
| `Email` | — | text |
| `Positive`, `PositiveOrZero`, `Negative`, `NegativeOrZero` | — | integer, number, money |
| `Future`, `Past`, `FutureOrPresent`, `PastOrPresent` | — | date, date-time, time |

```yaml
- id: f-o-code
  name: code
  basicType: true
  type: string
  validations:
  - {id: v-o-code-req, type: NotEmpty}
  - {id: v-o-code-size, type: Size, params: "max=10"}
  - {id: v-o-code-pat, type: Pattern, params: "[A-Z0-9-]+"}
```

A rule across fields goes in the model's own `validations`, written in the comparison language of
the [invariants](#invariants); it becomes a domain check with its message:

```yaml
validations:
- {id: v-o-dates, condition: "validTo >= validFrom", message: "The offer ends after it starts"}
```

A use case's form gets the same annotations from its input model's fields, and so does its
command, so the validations hold at every entry, not only on screen:

| Entry | What a missing or malformed field gets |
|---|---|
| Page (UI) | the form marks it; the page refuses to run the use case |
| REST (`exposedAsRest`, API operations) | `400` problem detail, field by field (`nombre: must not be blank`), before the use case runs (`@Valid`) |
| MCP (`exposedAsMcp`) | a tool result with `isError: true` and the same message |
| gRPC (`exposedAsGrpc`) | `INVALID_ARGUMENT` |
| SOAP (`exposedAsSoap`) | a SOAP fault with the message |
| Async (`exposedAsAsync`), another use case (`CallUseCase`) | the call fails with the message (an async message goes the binder's error way: retries, then its DLQ) |

The command's checks are the use case's own (Spring method validation, `@Validated`), so every
entry gets them; `NotEmpty` / `NotBlank` on a text field mean «not blank», on any other type «not
null». The generated unit test calls the use case directly, without Spring, so it is not refused.

### References to other aggregates

A field named `{aggregate}Id` (`authorId`) is taken as a reference to that aggregate. When the
name cannot say it — two references to the same aggregate, a self reference, a name of the
business — declare it with `referenceAggregateId`:

```yaml
- {id: f-p-stocked, name: stockedAt, basicType: true, type: string, referenceAggregateId: agg-warehouse}
- {id: f-p-returns, name: returnsTo, basicType: true, type: string, referenceAggregateId: agg-warehouse}
- {id: f-p-replaced, name: replacedBy, basicType: true, type: string, referenceAggregateId: agg-product}
```

The CRUD form and a use case's form pick one from a searchable list (when the target is in the
same bounded context and has CRUD pages), the listing shows the target's label instead of its id,
and a `ReadAggregate` step loads the aggregate a command field references. A reference that does
not resolve is reported by `modux:validate`. It is stored as the target's id; no foreign key is
written.

The screens call it as what it refers to (`toolId` is «Tool»), unless the field has a `label`.

In the list where one is chosen, and where a reference is shown, a row shows its first text; when that is a code or a
number and there is a `name` or a `title` too, both: `T1 · Drill`. Something with no `identifier` and no name, code, title or
number of its own that refers to others, such as a loan, shows what it refers to and its first date: `T1 · luis ·
2026-12-28`.

### Unique keys

A field no two of them share (an e-mail, a tax number) is ticked **Not repeated** in the editor, next
to the field. In the model it goes in `uniqueKeys`, one list of field names per key, and so does a
natural key made of several fields — a code unique within a region, a number unique per year:

```yaml
id: agg-warehouse
name: Warehouse
modelId: model-warehouse
uniqueKeys:
- [region, code]
```

Each key becomes a unique index in the migration (`ux_warehouse_entity_region_code`, which also
stops two concurrent creates), a finder in the repository port (`findByRegionAndCode(region, code)`)
and a check in the generated create and edit: repeating a key that another aggregate holds answers
409 («Warehouse already exists with region north, code W1»). Those with no value in one of its fields
do not count: two contacts without an e-mail are not a repeated one. A use case that repeats one answers
409 too («It already exists», in the language of the project). A key whose fields are not all
plain values of the model is skipped with a warning. A single text field marked `identifier: true`
is still a natural key of its own (`findBy{Field}`, and use cases load the aggregate by it).

With [scopes](/manual/scopes/), a key is unique **within each scope**: two tenants may use the same bank reference,
and neither learns that the other has it. There is nothing to add to the key. Its index starts with the scope's
column, and a service generated before gets a migration that creates it and drops the old one. Two cases stay
unique in the whole table: the aggregates in `globalAggregateIds`, and those a
[takeover](/manual/taking-over/) finds by their key.

### What its listing can be narrowed to

The CRUD listing searches in the text fields, and offers a filter for each field that takes its
values from an enumeration: click the search box, choose the field, and tick one value or several.
There is nothing to declare.

### Persistence

| Field | Description |
|---|---|
| **Persistence type** | `JPA` (default) or `EVENT_SOURCED` |
| **Optimistic locking** (`optimisticLockingEnabled`) | An edit made on a stale copy fails instead of overwriting a newer one — see below |
| **Event sourcing** | Store state as a sequence of events instead of current state |
| **Snapshot frequency** | How often to take aggregate snapshots (for event-sourced aggregates) |
| **Schema name** | Custom database schema |
| **Table name** | Custom database table name |

### Optimistic locking

With `optimisticLockingEnabled: true` the aggregate carries a version:

- its table gets `row_version bigint DEFAULT 0` (rows saved before start at 0) and its JPA entity
  `@Version Long version`, so two saves racing on the same version cannot both win;
- the version travels with it: the domain class, the DTO a screen or API reads, a hidden field
  of the CRUD form and the update command (`version`, last);
- the generated edit compares the version it was made on with the stored one and answers 409
  («Member was changed by someone else while you were editing it: reload it»); a `null` version
  skips that check (an API caller that does not send it), and a race the database detects is a
  409 too.

Operations load and save the aggregate with its version as well. Set it wherever an operation adds to what it
read (`paid + input.amount`): without it, of two payments at the same time one is lost, and `modux:validate`
warns (`lost-update`). An event-sourced aggregate does
not get one (its event stream orders the changes), nor does a model that already has a field
called `version`.

### Operations

See [Operations](/manual/operations/) for details on defining commands and queries on an aggregate.

An operation's `preconditions` (comma-separated) use the same comparison language as the
invariants below: each one that reads as a comparison over the aggregate's fields becomes a
guard that runs before the operation and answers 409 («operation: condition») when it does not
hold. The rest stay as `// TODO precondition` for the developer.

```yaml
operations:
- {name: ampliar, type: CUSTOM, preconditions: "adultos < 4, estado == 'CONFIRMADA'"}
```

### Invariants

Invariants are the business rules that must always hold for the aggregate, and the reason it
exists. An aggregate without any gets the `aggregate-invariants` lint finding. Each invariant has a name (the rule, stated for humans) and
conditions — boolean expressions over the aggregate's fields that the generator
turns into guard assertions.

A condition written as a **comparison** is checked by the generated aggregate itself
(every create, update and operation), no hand-written code needed:

```yaml
invariants:
- name: Fechas
  conditions:
  - {expression: "salida > entrada", errorMessage: "La salida es posterior a la entrada"}
  - {expression: "adultos >= 1 and adultos <= 4"}
  - {expression: "estado != 'ANULADA' or motivo is not empty"}
```

The language: the aggregate's plain fields (text, integer, decimal, yes/no, date, date-time,
time), one of an enumeration (compared with one of its values: `status == CONFIRMED`), literals (`3`, `2.5`, `'text'`, `true`, `null`, dates as `'2027-01-31'`), `today` (the
[business date](/manual/business-date/) of the row's scope, not the server's clock), `== != < <= > >=`,
`is [not] empty`, `is [not] null`, `and`, `or`, `not` and parentheses. An ordering with an
empty side holds (requiring a field is a validation); equality is exact. A violated condition
answers 400 with its `errorMessage` (or «Invariant: expression»). Anything else — prose, a
value object's insides, a function, a uniqueness rule — is left to the developer's
`<Aggregate>Invariants` hook, as are conditions marked `custom: true`.

Invariants are first-class in the **graphical editor**: the aggregate's chip counts
them (`⚖n`) on the context map, they **orbit the aggregate** in the Agregados view,
and you declare one by dropping **«Invariante»** from the palette onto the
aggregate. Supr retires it, F2 renames it, and double click opens the aggregate's
form, where the conditions are detailed.

### State machine (lifecycle)

If your aggregate has a state field, declare its lifecycle and the generator enforces it:

```yaml
lifecycle:
  stateField: estado          # the model field that holds the state (default: status)
  initialState: BORRADOR      # where every new one is born
  states: [BORRADOR, EN_REVISION, RECHAZADA, PUBLICADA, RETIRADA]
  editableStates: [BORRADOR, RECHAZADA]   # see «editable» below
  transitions:
    - { fromState: BORRADOR, toState: EN_REVISION, operationId: op-solicitar }
    - { fromState: RECHAZADA, toState: EN_REVISION, operationId: op-solicitar }
    - { fromState: EN_REVISION, toState: PUBLICADA, operationId: op-aprobar }
```

- A new aggregate starts in `initialState`.
- Each operation runs only from the states its transitions leave — from any other it answers
  `409 Conflict` (*Cannot approve: the order is draft*) — and, once it has run, the aggregate is
  in the transition's `toState`. The operation's own code never moves the state.
- Mark the state field `readOnly`: nobody types it.
- An operation that only moves the state (`type: CUSTOM` with no input, body, sets, preconditions,
  events or intent — *annul*, *archive*) is the aggregate's own method: it checks the state and moves
  it, and nothing is left for a hook in the custom zone.

#### Guards: one operation, several outcomes

A transition can carry a `guard`, written in the [comparison language of invariants](#invariants).
Several transitions of the same operation from the same state are tried in order. The first whose
guard holds wins, and a transition without a guard always holds. When every one is guarded and
none holds, the operation is refused (`409`, with their `description`s):

```yaml
transitions:
  - {fromState: NEW, toState: CONFIRMED, operationId: op-confirm, guard: "paid >= total", description: "paid in full"}
  - {fromState: NEW, toState: ON_HOLD,   operationId: op-confirm, guard: "paid > 0",      description: "partly paid"}
```

Guards read the aggregate after the operation ran, so an operation can decide its own outcome
(*pay* → `PAID` or `PARTIALLY_PAID`). As in invariants, a comparison with an empty side holds. To
require a value, write `paid is not empty and paid >= total`. A guard can also ask what the
operation receives, as `input.<field>`: with `guard: "input.broken"`, a tool that comes back broken goes to one state and
any other to the next. A guard outside that language, such as one with a sum, is an error of `modux:validate`
(`transition-guard`).

#### States and moves as configuration data

When the states and the moves between them are configuration that users maintain, put them in
[code tables](/manual/code-tables/) instead of the model:

```yaml
lifecycle:
  stateField: status
  initialState: NEW
  statesFrom: ct-order-status        # its active codes are the states; extra fields are attributes
  transitionsFrom: ct-order-flow     # rows with fromState / toState: the allowed moves
  changeOperationId: op-change-status
```

- **`statesFrom`**: the state must be one of the table's active codes (`400` otherwise). Its extra
  fields are the state's **attributes**, readable in guards, invariants and preconditions as
  `state.<field>`: `guard: "state.allowShipping"`, `not state.reservesStock or lines > 0`.
- **`transitionsFrom`**: a code table with the fields `fromState` and `toState`. Every change of the
  state, whether by an operation, a guarded transition or an edit, must be one of its active rows
  (`409 Order cannot go from CANCELLED to NEW`). Deactivating a row forbids that move from the next
  operation on.
- **`changeOperationId`**: a `CUSTOM` operation whose input names the target (a field `target`,
  else its first field). It moves to that state if the flow allows it. Its hook in the custom zone
  has nothing to do, so it is generated empty instead of throwing.

The tables are read in the caller's transaction through `{Aggregate}StatusFlow`. A test can
install its own lookup with `{Aggregate}StatusFlow.use(...)`. Transitions declared in the model
still apply on top of the table.

### Editable, with operations

An aggregate with operations changes only through them ([see why](/manual/operations/#an-aggregate-with-operations-has-no-generic-update)).
A document that is written freely and then moves on — a draft that is requested, approved,
published — needs both: set `editable: true`. Its form keeps **Edit**, and with
`lifecycle.editableStates` the edit is accepted only in those states (a request in review is
locked). Read-only fields keep their stored value on every edit.

### Born and kept only by its use cases

An invoice is issued by a use case, with its rules and its number, and is never deleted. Say so and
its screen only lists it, and the generated create and delete refuse any other caller (403):

```yaml
id: invoice
creatable: false   # no New: only a use case creates it
deletable: false   # no Delete
```

Both are `true` when missing. The use cases that create it with a `CREATE` operation are not affected.

### Deleting, in the words of the domain

*Delete* is rarely what somebody means. Say how the button is called, what it asks before
deleting, and which use case tells what is about to change:

```yaml
deletion:
  title: Withdraw
  confirm: Withdraw this assignment?
  previewUseCaseId: uc-withdrawal-preview
```

The listing gets a **Withdraw** button. With a preview, pressing it runs that use case for each
chosen row and shows its answer in the confirmation, before anything is deleted: what is lost, what
stays and why. The use case takes one field of type `string` (the id of the row), has an output,
and is in the same bounded context; `mvn modux:validate` says so otherwise. It decides nothing:
deleting asks for the aggregate's delete permission, whatever the preview said.

When the row must stay for its history, do not delete it: give the aggregate a
[lifecycle](#state-machine-lifecycle) with a `DISABLED` state, and offer the operation as a row
action whose use case has `confirm: "Disable this account?"`.

## What gets generated

For each aggregate, Modux generates:

### Domain layer
- `{Aggregate}.java` — aggregate root class
- `vo/{Aggregate}Id.java` — strongly-typed ID value object
- `vo/{Field}.java` — value object for each field of type `ValueObject`
- `events/` — domain event classes

### Application layer
- `usecases/Create{Aggregate}UseCase.java`
- `usecases/Update{Aggregate}UseCase.java`
- `usecases/Delete{Aggregate}UseCase.java`
- `query/{Aggregate}QueryService.java`
- `query/{Aggregate}Dto.java`
- `query/{Aggregate}Row.java`
- `out/{Aggregate}Repository.java` (port interface)

### Infrastructure layer
- `infra/out/persistence/{Aggregate}Entity.java` — JPA entity
- `infra/out/persistence/{Aggregate}EntityRepository.java` — Spring Data repo
- `infra/out/persistence/{Aggregate}DBRepository.java` — port implementation
- `infra/out/persistence/{Aggregate}DBQueryService.java`

For an **event-sourced** aggregate (`persistenceType: EVENT_SOURCED`), the repository is event-sourced:
the JPA port implementation is replaced by `{Aggregate}EventSourcedRepository`, backed by an append-only
event store (`{Aggregate}EventEntity` + `{Aggregate}EventStore` + `{Aggregate}EventAppender`). Saving
appends the change's domain events (the source of truth) and keeps a current-state snapshot for reads;
loading folds the event stream back into state. The two un-derivable parts — which events an operation
produces and how the stream folds into state — are a [two-zone hook](/manual/generating-code/#generated-code-vs-your-code-two-zones)
`{Aggregate}EventSourcing` you implement. See the
[event sourcing design](https://github.com/miguelperezcolom/modux/blob/main/docs/design/event-sourcing.md).

### UI layer

Only when a UI consumes the aggregate: an app has it in its menu, a page is bound to it, or a UI
shell federates its service. With no UI consumer the aggregate has no pages and is reached through
its APIs.

- `infra/in/ui/{Aggregate}CrudAdapter.java`
- `infra/in/ui/{Aggregate}CrudOrchestrator.java`
- `infra/in/ui/{Aggregate}ViewModel.java`
- `infra/in/ui/{Aggregate}IdOptionsSupplier.java`
- `infra/in/ui/{Aggregate}IdLabelSupplier.java`

## Example

A `Booking` aggregate with fields `reference`, `customer`, `startDate`, `endDate`, and a `status` enum generates all of the above artefacts, giving you a fully working CRUD application ready to customise.

## Fields nobody types

A field of the aggregate's model with `computed` is worked out from others of the same model:

```yaml
- {id: "h-back", name: "back", basicType: true, type: "date", computed: "start + days"}
- {id: "h-price", name: "price", basicType: true, type: "number", computed: "days * pricePerDay"}
```

- It takes fields, numbers, texts, `+`, `-`, `*` and parentheses; a date plus or minus days, and the days
  between two dates (`departure - arrival`). There is no division: how it rounds is a decision.
- It can use other computed fields. The order does not matter.
- If something it needs is empty, it is empty.
- It is kept in the row and worked out again on every change, so it can be searched and sorted. It is
  read-only in the forms, and a value that comes in a call is ignored.
- It cannot use `today`: it would be wrong tomorrow.

Whatever cannot be worked out is an error of the validation. Rows that were already there get theirs the
next time they are saved.

## Numbers the system gives

A field of the aggregate's model with `systemValue: SEQUENCE` takes the next number when the row is saved for
the first time, from a form, a use case or an API. `numbering` says how it is written and what counts on its own:

```yaml
- id: "r-number"
  name: "number"
  basicType: true
  type: "string"
  systemValue: "SEQUENCE"
  numbering: {pattern: "{scope}-{yyyy}-{n:6}", per: ["SCOPE", "YEAR"]}     # NORTH-2026-000001
```

- **`pattern`**: `{n}` is the number, `{n:6}` with zeros up to six; `{yyyy}`, `{yy}`, `{MM}` and `{dd}`, the
  [business date](/manual/business-date/); `{scope}`, the [scope](/manual/scopes/) of the row; `{kind}`, what
  another field of it says. Without a pattern, it is the number alone, in a text or an integer.
- **`per`**: what starts from 1 on its own: `SCOPE`, `YEAR`, `MONTH`, or a field. Without it, each scope when
  the aggregate has them, or a single series.
- There are no gaps: a save that is undone gives its number back. For that, two of the same series wait for
  each other.
- Nobody types it: it is read-only in the forms, and what comes in a call is ignored.
- When the pattern has a field, or the series is per field, that field is required.

It needs a database with `on conflict do nothing`, such as PostgreSQL. In an operation's input,
`systemValue: SEQUENCE` still gives [a plain number](/manual/operations/).

## Who changed what

`audited: true` writes down each change of an aggregate: who did it, when, and every field before and after.
It goes in the table `modux_history`, in the same transaction, so there is never a change without its entry
nor an entry of something that was undone. It stays after the row is deleted.

- **Personal data** (`piiClassification`): that the field changed is written down, never what it said. A list
  with personal data inside is treated the same.
- **Nobody signed in** (an event, a scheduled job): the entry has no user.
- What is copied from a system that is [being taken over](/manual/taking-over/) is not written down: it was
  not done here.
- An event-sourced aggregate does not need it: its events are its history.

The generated `History` bean of the context reads it, with `of("Customer", id)`. It is not published by any
endpoint or screen yet: whoever shows it has to check who may see it.

## Next steps

- Add [Operations](/manual/operations/) for custom commands and queries
- Define [Domain Events](/manual/domain-events/) emitted by this aggregate
- Add [Entities & Value Objects](/manual/entities-and-value-objects/) for richer modelling
