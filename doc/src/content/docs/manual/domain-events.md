---
title: Domain Events
description: Events emitted by aggregates in Modux
---

**Domain Events** represent something that happened in the domain. They are facts — immutable records of a state change that already occurred.

A domain event can be consumed in two ways:

- **Inside the same bounded context** — by **Projections** (which write to ReadModels) and **Sagas** (which coordinate long-running processes). No Subscription is needed for in-context consumers.
- **From another bounded context or external system** — only after the event is promoted to an **integration event** (see below). Cross-context consumers receive it through a [Subscription](/manual/subscriptions/), which then dispatches it to a use case, projection or saga via its configured action.

Before publishing, [review classified fields and routing keys](/manual/data-protection/).

## Creating a domain event

Add `modux/domainEvents/{id}.yaml` with its payload model (`modelId`) and list the id in its bounded context's `domainEventIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Configuration

| Field | Description |
|---|---|
| **Name** | Event name in past tense (e.g. `BookingConfirmed`, `PaymentFailed`) |
| **Aggregate** | The aggregate that emits this event |
| **Fields** | Data captured in the event payload |
| **Version** | Event schema version (used for evolution) |

### Fields

Event fields capture the relevant state at the time the event occurred. Common fields include:

- The aggregate ID
- Key attributes that changed
- Timestamp (usually added automatically)
- Actor or user who triggered the change

## What gets generated

For a `BookingConfirmed` event:

```java
public record BookingConfirmed(
    BookingId bookingId,
    String reference,
    String customer,
    Instant occurredOn
) {}
```

Events are plain Java records — immutable and serialisable.

## How events flow

```
Aggregate operation
    → domain event emitted
        → in-context: consumed by Projections / Sagas in the same bounded context
        → cross-context (if promoted to IntegrationEvent):
              → published to Kafka topic
                  → Subscription in the consuming bounded context
                      → CallUseCase | UpdateProjection | StartSaga
```

If the **Outbox Pattern** is enabled on the service (`outboxEnabled: true`), events are written to an outbox table in the same transaction as the aggregate state change, and then published to Kafka by a background relay. This guarantees at-least-once delivery without distributed transactions. Without it, events are sent directly: a crash between saving and sending loses the event. See [Outbox Pattern](/reference/patterns/#outbox-pattern).

## Integration events

A domain event lives inside its bounded context. When you need to notify **other domains or external systems**, you can promote a domain event to an **integration event** — an event designed to cross domain boundaries.

To mark a domain event as an integration event, enable the **Publish as integration event** toggle. This unlocks a set of additional fields that control how the event is published to the message broker.

### Why separate domain events from integration events?

Domain events are internal implementation details — they drive projections, sagas, and invariant checks within the same bounded context. Integration events are part of your public API: once published, other teams or services depend on their schema and semantics. Keeping them separate lets you:

- Evolve the internal domain model without breaking external consumers.
- Choose an explicit integration model (a dedicated DTO) that hides domain internals.
- Apply different reliability settings (retries, DLQ) to cross-domain communication.

### Integration event configuration

| Field | Description |
|---|---|
| **Publish as integration event** | Enables publishing this event to the message broker for external consumers |
| **Integration model** | DTO model used as the event payload. If different from the domain event's own model, a mapping is applied before publishing |
| **Topic name** | Kafka topic where the event is published (e.g. `booking.confirmed`), and where projections and notifications listen for it. Without one, its name in lower case |
| **Partitions** | Number of Kafka partitions for the topic |
| **Retention (ms)** | How long messages are kept in the topic |
| **Serialization format** | Payload format: `JSON` or `AVRO` |
| **Compression type** | Message compression: `NONE`, `SNAPPY`, `LZ4`, or `ZSTD` |
| **Dead letter queue** | Enable a DLQ to capture messages that fail to be processed |
| **Dead letter queue name** | Name of the DLQ topic |
| **Max delivery attempts** | Number of delivery retries before a message is sent to the DLQ |
| **Schema version** | Explicit version tag for the integration event schema |
| **Routing key field** | Event field used as the Kafka message key (controls partition routing) |
| **Replayable** | Whether consumers can request a replay of past events from this topic |

### Example

```
BookingConfirmed (domain event)
    publishAsIntegrationEvent = true
    integrationModel          = BookingConfirmedEvent   ← public DTO
    topicName                 = booking.confirmed
    partitions                = 3
    serializationFormat       = JSON
    deadLetterQueueEnabled    = true
    deadLetterQueueName       = booking.confirmed.dlq
    maxDeliveryAttempts       = 3
    routingKeyField           = bookingId
    replayable                = true
```

In this setup, when a `BookingConfirmed` domain event is raised, Modux maps it to the `BookingConfirmedEvent` DTO and publishes it to the `booking.confirmed` Kafka topic. Failed deliveries go to `booking.confirmed.dlq` after 3 attempts.

## Event versioning

When you change an event's structure, increment the **version** field. Modux will generate separate classes for each version, allowing consumers to handle old and new event formats during migration.

## Next steps

- Use events to trigger [Sagas](/manual/sagas/)
- Build [Projections](/manual/projections/) that listen to events
- Configure [Subscriptions](/manual/subscriptions/) to react to events in other services

## JSON or Avro on the wire

Events travel as **JSON** unless the model says otherwise. The project sets the default and an
event may override it:

```yaml
projects:
  - id: reservas
    eventFormat: AVRO          # the default for every event: JSON (if absent) or AVRO
domainEvents:
  - id: ev-reserva-recibida
    serializationFormat: JSON  # this one stays JSON
```

An **AVRO** event:

- has an Avro schema generated from its model (`avro/<Event>.avsc` in its module, and
  `docs/avro/` in the generated system): a record of **optional** fields (`["null", T]`, default
  null), so adding a field is a compatible change; dates travel as ISO strings, as in JSON;
- is written in the Confluent wire format (a 0 byte, the schema id, the Avro binary), its schema
  registered under `<topic>-value` in the **schema registry** the first time it is published.
  The registry is **Apicurio** (Apache-2.0), through its Confluent-compatible API: the generated
  `docker-compose.yml` runs it (`schema-registry`, UI at http://localhost:8085) and points the
  services at it (`MODUX_EVENTS_SCHEMA_REGISTRY_URL`, property `modux.events.schema-registry-url`).
  It keeps the schemas in the system's own Kafka, next to the messages that need them, and refuses
  a schema that cannot read what the previous one wrote.

In Kubernetes the deploy installs that registry too. To use one you already have (Confluent Cloud,
your platform's), name its Confluent-compatible API in the environment:

```yaml
deployments:
  - id: reservas
    environments:
      - environment: PROD
        schemaRegistryUrl: https://registry.example.com
```

Its user and password never go in the model. Create the Secret `{project}-schema-registry` with the
keys `username` and `password`.

For a domain event published directly as an integration event, the generated AsyncAPI 2.6
document includes the Avro record from `docs/avro/<Event>.avsc`, its binary content type and
`x-schema-registry-subject` (`<topic>-value`). An integration payload model takes precedence over
the internal event model. A modeled subscription can reuse this schema when its topic and event
name match the publisher. An explicit JSON override keeps the JSON schema reference. External
publishers without a matching model are not discovered by querying the registry.

Consumers read **both** formats: a payload that starts with the 0 byte is Avro (its schema fetched
by id), anything else is JSON. So a consumer keeps working while its producer moves to Avro, and
events from outside systems (JSON) still arrive.

Two checks in `modux:validate`:

- an event a **workflow** starts on or waits for must be JSON — EventConductor reads JSON;
- **compatibility**: keep the released schema of an event next to the model, in
  `modux/schemas/avro/<Event>.avsc` (copy it from `generated/docs/avro/` when you release). The
  build fails if the current schema cannot read what the released one wrote (BACKWARD) — a type
  change, a removed default. Add optional fields, or publish a new event.

## Who may put a message on the bus

In a system that declares roles or an identity provider, every message a generated service
publishes is signed with the system's key (`MODUX_AUTH_SECRET`), in the `modux-identity` header.
The signature covers who the message was sent on behalf of, the payload, the topic, a fresh message
id and the time it was signed. Every generated consumer (subscriptions, use cases taken from the
bus, projections, email notifications and event aggregations) checks it before acting, and refuses
a message that:

- carries no signature, or one made with another key;
- has a payload different from the one that was signed;
- is read from a topic other than the one it was signed for;
- was signed more than `MODUX_BUS_MAX_AGE` ago (an ISO-8601 duration, `P7D` by default; `PT0S`
  turns the limit off), or more than 5 minutes in the future.

A refused message is logged and never run, and it is not retried: a bad signature never turns
good. Where the consumer has a dead-letter topic (event aggregations, change feeds, and the
subscriptions that name one), the message is put there at once, exactly as it came; elsewhere it is
logged and dropped. A genuine message can be refused too — services that briefly ran with different
`MODUX_AUTH_SECRET` values during a deployment, or a message older than `MODUX_BUS_MAX_AGE` — and
then its dead letter is how you get it back: fix the secret or raise the limit, and reprocess it to
the original topic.

Redeliveries, retries and reprocessing a dead-letter topic back to the original topic keep the
original signature, so they pass as long as they fall within `MODUX_BUS_MAX_AGE`. Raise it if you
reprocess older dead letters.

**What it does not stop.** Within that window, someone who can write to the broker can put a copy
of a signed message back on its own topic. A consumer with idempotency (an inbox) runs each message
id once, so the copy is skipped there; a consumer without one runs it again. Turn on idempotency
for the subscriptions where running twice matters, and restrict who can write to the broker (ACLs,
SASL).

Events from outside the system — those that no module of a service of the project emits — arrive
unsigned. Their consumers accept them and log a warning. So do the changes a table's change feed
(Debezium) brings to a subscription, a projection or an aggregation: they cannot carry the
signature, so who may write to those topics is for the broker to restrict. An aggregation that
joined anything unsigned publishes its event under the name `external-input`, so the signature of
what it publishes says that part of it came from outside the system. An aggregation that joins an
event published under that name counts it as unsigned too, so the mark carries on through every
further aggregation. A subscription reacts to such an event as it reacts to one from outside the
system: as the system's work, on behalf of `external-input`.

A message that fails and is put aside in a dead-letter topic keeps the signature it came with: the
dead letter is never signed again, so what arrived unsigned stays unsigned when it is reprocessed.
