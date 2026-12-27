---
title: Subscriptions
description: How a bounded context consumes events published by other bounded contexts
---

A **Subscription** is how a bounded context consumes an **integration event** published by another bounded context (or by an external system). It defines:

1. *where* to read from (topic, event, consumer group),
2. *what to do* with each incoming event (one or more **actions**).

This is the **entry point** for cross-context event-driven integration. Within a single bounded context, domain events are consumed in-process — no Subscription needed.

## Creating a subscription

Add `modux/subscriptions/{id}.yaml` and list the id in its bounded context's `subscriptionIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Configuration

### Source

An event, by its topic:

| Field | Description |
|---|---|
| **Name** | Subscription name (PascalCase) |
| **Topic** | Kafka topic to consume from |
| **Event name** | Event type expected on the topic |
| **Source service** | Service that publishes this topic |
| **Consumer group** | Kafka consumer group ID |
| **Input model** | What the event says |

Or the changes of a table of somebody else, when nobody publishes an event about them:

| Field | Description |
|---|---|
| **External table** (`externalTableId`) | A table of an external system with `changeCapture` ([how it is captured](/manual/projections/#change-by-change-cdc)) |
| **Include existing** | The rows that were already there the first time the table is read are told too. Without it, only what changes from then on |

The row is a model like any other: the table says which one (`modelId`), and its fields find their
columns whatever the case and the underscores (`codCli` is `cod_cli`). Two fields of it may say
something that is not in the row, with `systemValue`: `CHANGE_KIND` (`CREATED`, `UPDATED`, `DELETED`,
`EXISTING`) and `CHANGED_AT`.

```yaml
externalSystems:
- id: "erp"
  name: "ERP"
  tables:
  - {id: "tbl-customers", name: "customers", changeCapture: "POSTGRES", modelId: "model-customer-row"}
models:
- id: "model-customer-row"
  name: "CustomerRow"
  fields:
  - {id: "c-code", name: "custCode", basicType: true, type: "string"}
  - {id: "c-kind", name: "whatHappened", basicType: true, type: "string", systemValue: "CHANGE_KIND"}
subscriptions:
- id: "sub-customers"
  name: "ErpCustomers"
  externalTableId: "tbl-customers"
  idempotencyEnabled: true
  actions:
  - {id: "act", name: "note", type: "CallUseCase", useCaseId: "uc-note", modelMappingId: "map-customer"}
```

- Without a `CHANGE_KIND` field, deletions are not told: nothing would tell them from the rest.
- Postgres does not send a long text that did not change. A projection keeps the one it had; a
  subscription says so in its log. To receive it always: `ALTER TABLE customers REPLICA IDENTITY FULL`,
  which also brings the whole row, and not only its key, when it is deleted.

### Filtering

| Field | Description |
|---|---|
| **Filter expression** | Only what meets it is done, in SpEL over the fields of what arrives: `type == 'CHARGED' and #num(amount) > 100` |

### Batching

| Field | Description |
|---|---|
| **Batch size** | Max number of messages per batch |
| **Batch timeout** | Max time to wait before processing a partial batch |

### Resilience

| Field | Description |
|---|---|
| **Retry count** | Max delivery retries before dead-lettering |
| **Dead-letter topic** | Topic where unprocessable messages are sent |
| **Offset reset strategy** | `EARLIEST` (replay from beginning) or `LATEST` (only new messages) |
| **Consumer timeout** | Max time to process a single message |
| **Scaling strategy** | How consumers scale under load |

A message that fails three times goes to the dead-letter topic exactly as it came, with its key; the
next ones go on. Without a topic of its own, a subscription to a table uses
`cdc.{system}.{table}.dlq.{service}`.

### Idempotency: once, whatever arrives twice

Kafka delivers **at least once**: a retry, a rebalance or a replay sends the same message again. With
`idempotencyEnabled` (on by default) the subscription keeps an **inbox**: that a message was done is
written down in the same transaction as what it does. Either both happen or neither does, whatever the
moment the service stops, and two copies at once wait for each other.

| Field | Description |
|---|---|
| **Idempotency enabled** | Keeps the inbox |
| **Idempotency key field** | The field (or header) that identifies the *event*: the same event, however many times it is published. Without it a message is known by its place in the topic, which only covers redeliveries |

A configured key is read from the payload first, then from the corresponding header.
Binary headers use their exact bytes. For example, an event ID sent as the UTF-8 bytes
of `receipt-42` is the same key as the text `receipt-42`, even at another Kafka offset.
If the key is missing, the subscription falls back to the delivery identity.

When broker coordinates are unavailable, the fallback uses payload content. A redelivered
binary payload matches even when the binder allocates a fresh array. Two separate events
with identical payload bytes also match in this fallback, so supply a unique event key
when both must take effect. Regenerate the subscription and inbox together. Previously
stored identities based on Java array instances cannot be matched reliably after upgrade.

:::caution
The key is the id of the event, not of what it is about. With the id of the order, its second event
would count as repeated and would never be done. The lint warns when the field looks like one of those.
:::

What a use case does outside the database (an HTTP call, a mail) is not part of that transaction: if the
service stops after it and before the end, it is done again.

### Order

Within a partition Kafka keeps the order it receives, but a producer that retries, several of them, or a
topic whose key is another one can bring version 4 before version 3. With `ordering` the messages about
the same thing are done by their number:

```yaml
ordering: {keyField: "warehouse", sequenceField: "number", mode: "CONSECUTIVE", waitSeconds: 60}
```

| Field | Description |
|---|---|
| **Key field** | What they are about: the order is kept among those of the same one |
| **Sequence field** | Its number: a version, a sequence; with `LATEST` a moment will do |
| **Mode** | `LATEST`: only what is newer than the last one done, for messages that say how something is now. `CONSECUTIVE`: one after another, without gaps; what comes early is kept (`modux_inbox_held`) until what is missing arrives |
| **Starts at** | With `CONSECUTIVE`, the number of the first one; 1 without it |
| **Wait seconds** | With `CONSECUTIVE`, how long a missing one is waited for. Then it goes on without it, and says so in the log; if it comes later, it is ignored. Without it, it waits for ever |

The time that counts is that of the topic, not that of the clock: one is given up for lost when
everything published during the wait has been read and it was not there. A service that has been stopped
for an hour, or that has a long queue, loses nothing. One of the kept ones that keeps failing for as long
as the wait is put aside in the same table, with its error, and the next ones go on.

See [Protect ordered inboxes](/manual/inbox-protection/) to encrypt held messages and pseudonymize order keys.

## Actions — what the Subscription does with each event

A Subscription has one or more **actions**, each defining how the event is dispatched into your domain logic. The action type decides which integration pattern applies:

| Action type | What it does | Pattern |
|---|---|---|
| `CallUseCase` | Invokes a use case, which executes a command on an **Aggregate** | Subscription + UseCase → Aggregate (the destination has commands/invariants) |
| `UpdateProjection` | Drives a **Projection** that writes to a **ReadModel** | Projection → ReadModel (the destination is read-only) |
| `KeepAggregate` | Keeps an **Aggregate** as a copy of what another system has, until it is [taken over](/manual/taking-over/) | Replacing an old system part by part |
| `StartSaga` | Triggers a saga to coordinate a long-running process across services | Saga orchestration |
| `Custom` | Custom handler when none of the above fits | — |

Each action can have a [model mapping](/manual/model-mappings/) (`modelMappingId`), from what arrives to what its use case is asked. Without it, each field takes the one of the same name.

:::note
`StartSaga` and `Custom` leave a `TODO` in the generated code.
:::

### Choosing between `CallUseCase` and `UpdateProjection`

Use the decisive question: *does the destination need to react to commands?*

- **Yes** → the destination is an **Aggregate** with its own behavior. Use `CallUseCase`.
- **No, only read** → the destination is a **ReadModel**. Use `UpdateProjection`.

See [Projections & Read Models](/manual/projections/) for the read-side pattern and [Aggregates](/manual/aggregates/) for the write-side pattern.

## What gets generated

For a `PaymentCharged` subscription:

- `infra/in/async/PaymentChargedSubscription.java` — the consumer: it filters, translates and calls each action
- `infra/out/inbox/Inbox.java` and its tables, when it is idempotent or ordered
- `infra/in/arrival/Arrivals.java`, when something is waited for: how far the topic has been read
- `application/mappers/` — the mappings of its actions, and how the fields of a payload are read
- The binding, its consumer group and its dead-letter topic in `application.yaml`

## Drawn

A line from the event, or from the external table, to the subscription says what it listens to; from the
subscription to a use case, what it does; and from a mapping to the subscription, how what arrives is
translated. The order, the filter and the key are in the panel.

There is a whole example, with a table and an ordered topic, in `sample/patterns/traduccion`.

## Next steps

- Configure a [Projection](/manual/projections/) if your action is `UpdateProjection`
- Define a [Use Case](/manual/use-cases/) if your action is `CallUseCase`
- Use Subscriptions as saga triggers in [Sagas](/manual/sagas/)
