---
title: Projections & Read Models
description: The CQRS read side in Modux — two roles, one pattern
---

The **read side** of CQRS in Modux is built from two roles that work together:

- A **ReadModel** — the denormalized table or document the UI reads from.
- A **Projection** — the process that keeps a ReadModel up to date by consuming domain events.

They are **two roles of the same pattern**, not rival concepts. A Projection without a ReadModel has nothing to write to; a ReadModel without a Projection is an empty table.

```
DomainEvent → IntegrationEvent → Projection → ReadModel → QueryService → UI
                                  └── writes ──┘  └── reads ──┘
```

## When to use this pattern

When data needed in one bounded context originated in another, and the destination is **read-only** — no commands, no domain invariants, no behavior.

If the destination needs commands or invariants, it is an **Aggregate**, not a ReadModel. Use **Subscription + UseCase → Aggregate** instead (see [Subscriptions](/manual/subscriptions/)).

| Destination has commands / invariants? | Pattern |
|---|---|
| **Yes** | Subscription + UseCase → Aggregate |
| **No, only read** | Projection → ReadModel |

The decisive question: *does the destination need to react to commands?* If not, it's a ReadModel.

---

## ReadModel

A ReadModel is a denormalized view designed for a specific query or screen. It can join data from multiple aggregates, across bounded contexts.

### Properties

- **No commands.** It exposes no operations or use cases.
- **No invariants.** Truth is whatever the events say.
- **Optimized for read.** Schema follows the query shape, not the domain.
- **Owned by the consuming bounded context.** It lives where it is read, not where the source data originates.

### Creating a ReadModel

Add `modux/readModels/{id}.yaml` and list the id in its bounded context's `readModelIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

### Configuration

| Field | Description |
|---|---|
| **Name** | ReadModel name (PascalCase) |
| **Model** | Data model that defines the ReadModel's schema |
| **Consistency** | `Eventual` (asynchronous, via projection) or `Strong` (synchronous with the producing transaction: what a [counter](#counts-kept-in-the-same-transaction) gives) |
| **Storage type** | `Document`, `Relational`, `KeyValue`, or `InMemory` |

### What gets generated

- A persistence entity for the ReadModel table/document
- A repository for read access
- A **QueryService** wired to expose the data to the UI

---

## Projection

A Projection is the **event handler** that keeps a ReadModel up to date. When a configured event arrives, the projection writes to the target ReadModel.

### Creating a Projection

Add `modux/projections/{id}.yaml` and list the id in its bounded context's `projectionIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

### Configuration

| Field | Description |
|---|---|
| **Name** | Projection name (PascalCase) |
| **Target ReadModel** | The ReadModel this projection writes to |
| **Event handlers** | For each domain event handled: handler type (`Create`, `Update`, `Delete`, `Upsert`, `Custom`) and an optional `ModelMapping` to translate the event payload into the ReadModel shape |
| **Error handling strategy** | What to do when an event cannot be processed |
| **Max retries** | Maximum delivery attempts before giving up / dead-lettering |
| **Rebuild strategy** | How to rebuild the ReadModel from scratch (see below) |
| **Snapshot enabled** | Whether snapshots are persisted to speed up rebuilds |
| **Snapshot frequency** | Take a snapshot every N events |

### What gets generated

- `<Name>Projection.java` — event handler class
- Handler methods for each configured event type
- Write logic against the target ReadModel's repository

### Rebuilding

If the projection logic changes, you can rebuild the target ReadModel by replaying past events:

| Strategy | Description |
|---|---|
| `REPLAY` | Process all events from offset 0 |
| `SNAPSHOT` | Restore from a snapshot, then replay only newer events |
| `FULL_REBUILD` | Drop the ReadModel data, then replay from scratch |

---

## Alternative sources

Folding domain events (the `handlers` above) is the default source, but a projection
can also declare that it materializes something else entirely.

| Source field | Meaning | Canvas gesture |
|---|---|---|
| `sourceAggregateId` | Project an **aggregate's whole state** into the read model — even into another bounded context | Drag the aggregate onto a read model or a context |
| `sourceExternalUseCaseId` | **Poll an external system's operation** — the classic scheduled pull | Drag the external operation onto a read model or a context |
| `sourceExternalTableId` | **Poll a legacy system's table** (external systems declare their [tables](/manual/graphical-editor/)) | Drag the external table onto a read model or a context |

### An aggregate's state, in one line

A projection whose source is an **aggregate** (and that declares no handlers of its own)
is generated end to end, in any context — draw the aggregate onto the read model, or onto
the context that should keep the copy:

- the aggregate's repository publishes its whole state on **every** save
  (`{Aggregate}Estado`, topic `{aggregate}estado`) and its id on every delete
  (`{Aggregate}Borrado`) — whatever saved it: the CRUD screen, a use case, an operation;
  event-sourced aggregates too. With an [outbox](/manual/services/) the send is part of the
  transaction;
- the projection gets an upsert handler for the first and a delete handler for the second;
- the read model takes the aggregate's fields (enums as text, the model's labels kept) unless
  it declares its own shape.

The read model is then a plain read side of that context: its query service is what its use
cases read (`mvn modux:ai-complete` is told so), and a menu entry on a query whose output is
the aggregate's model lists it, labels and amounts formatted. A projection added later catches
up by itself: its consumer group is new, so it reads the topic from the beginning.

It also gives that context's forms a **picker**. An input field named after the aggregate —
`concertId` in a Sales use case, Concert living in Catalog — is shown as a lookup over the read
model Sales keeps of it, each concert by its first text field (its artist), instead of an id to
type. Inside the aggregate's own context the same field is a lookup of the aggregate itself.

### Counts kept in the same transaction

Some read models must never be behind. Examples: stock per item, availability per class and day,
seats per show. A booking has to check them before it commits. A projection whose source is an
aggregate and that declares a **`counter`** is not fed by events. The aggregate's repository
updates it **in the transaction that saves or deletes the row**:

```yaml
projections:
- id: proj-class-day
  name: ClassAvailability
  readModelId: rm-class-day          # vehicleClassId, day, booked, bookings, revenue
  sourceAggregateId: agg-booking
  counter:
    key: {vehicleClassId: ""}        # read-model field: aggregate field ("" = the same name)
    days: {field: day, from: pickUp, to: dropOff, exclusive: true}
    measures: {booked: units, bookings: "1", revenue: amount}
    when: "status != 'CANCELLED'"
```

- **`key`**: the read-model fields that identify a row, each filled from a field of the aggregate.
- **`days`** (optional): one row per day of the aggregate's range, `from` to `to`. With
  `exclusive: true` the last day does not count, as with a night or a rental returned that
  morning. A [`dateRange`](/manual/business-date/#date-ranges) field can be named alone as `from`.
- **`measures`**: read-model field → what one row adds to it: an integer or decimal field of the
  aggregate, or a number (`"1"` counts rows). With `days`, the value is added on every day.
- **`when`**: the condition under which a row counts, written in the comparison language of
  invariants. Without it, every row counts.

On every save, the repository takes the row as it was stored and the row as it is now. It
subtracts what the old row counted and adds what the new one counts. So a creation, a change of
dates or class, a cancellation and a deletion each move exactly the right cells. Each changed
read-model row is locked while it is updated, in key order, so concurrent bookings of the same
cell wait for each other instead of losing an update. If the transaction rolls back, the counts
roll back with it.

What is generated:

| Piece | What it does |
|---|---|
| `{Aggregate}.countsIn{Projection}()` | The `when` condition, on the aggregate |
| `infra.out.persistence.{Projection}Projection` | `apply(before, after)`, called by the repository. `rebuild()` sets this projection's measures to zero and counts every stored row again, reading every scope as the system identity. Set `modux.rebuild.{projection}=true` to rebuild on start |
| `application.query.{ReadModel}Counts` | Reads by key. With `days`: `find(key…, from, to)`, day by day, both ends included. Without: `find(key…)` |
| The read model's repository | `findLockedById` and the finder by key and day range |

Rules: the read model must be in the **same bounded context** as the aggregate (one database, one
transaction), and the aggregate must not be event-sourced. Several counters may write different
measures of the same read model, for example bookings adding `booked` and a block adding `held`.
They then need the same key. Anything that does not fit is reported when generating and the
counter is not generated. Examples are a field that does not exist, a measure that is not a
number, or a `when` outside the invariant language.

### An external operation or a legacy table, polled

A projection whose source is an **external system's operation** or one of its **tables** is a
mirror, refreshed every `modux.poll.interval` (one minute by default, `PT30S` style): it reads
all the rows, upserts them by their `id` and drops the ones that are gone. Columns and JSON
properties match the read model's fields by name, ignoring case and underscores
(`aforo_maximo` is `aforoMaximo`).

The poller reads the remote snapshot first. It then applies all local upserts and removals in a
single transaction. If a row lacks a usable ID, two rows in the same response share an ID, or
a database write fails, the transaction rolls back. The next poll starts from the complete source
again. Delivering the same complete snapshot twice yields the same rows.

The custom zone can inject the poller. `lastSuccess()` records the time of the last committed
refresh. A failed attempt leaves it unchanged and sets `lastError()` to a failure category.
A successful retry clears the error. Both values belong to the running instance.

| Source | How it reads | Where, from the environment |
|---|---|---|
| Operation (`sourceExternalUseCaseId`) | `GET {path}` (default `/{name}`): a JSON array, or an object carrying it as `items`, `content` or `data` | `{SYSTEM}_URL`, default the system's `baseUrl` |
| Table (`sourceExternalTableId`) | `SELECT * FROM {table}` over JDBC | `{SYSTEM}_JDBC_URL`, `_USER`, `_PASSWORD` (the driver of another database goes in the service's pom) |

The HTTP source must return **one complete snapshot** with status 200. An explicit empty array
clears the mirror. No content, an unknown envelope, a non-object item, HTTP partial content or
pagination metadata indicating more rows fails the poll. The poller does not fetch further pages.
A source that silently truncates a valid array is indistinguishable from a genuine removal.
Use a single refresh writer per mirror when deploying multiple instances.

The compose file passes those variables through (`LEGADO_JDBC_URL=… mvn modux:deploy`); on
Kubernetes they come from the optional secret `{project}-external`.

### Change by change (CDC)

A table that says whose log to read is not polled: every insert, update and delete reaches the read
model as it happens, and nothing is lost while the service is down.

```yaml
tables:
- {id: "tbl-orders", name: "sales.ORDERS", changeCapture: "POSTGRES"}   # or MYSQL, MARIADB, SQLSERVER, ORACLE
```

What is generated, with [Debezium](https://debezium.io/):

- `cdc/{system}-{database}.json`: the connector. The first time it sends the rows that are already there.
- In the compose file, Kafka Connect with that connector. Where the database is and who reads it come
  from `{SYSTEM}_DB_HOST`, `_PORT`, `_NAME`, `_USER` and `_PASSWORD`; no secret is written.
- The projection listens to `cdc.{system}.{table}`. A change that fails three times is kept in
  `cdc.{system}.{table}.dlq.{service}`.

A row that is not said as the read model says it needs no code: give the table a model (`modelId`) and
the projection a [mapping](/manual/model-mappings/) (`modelMappingId`). The key is then the field that is
mapped to `id`. When a change has to *do* something, and not only be shown, listen to the table with a
[subscription](/manual/subscriptions/); when several are one event, with an
[event aggregation](/manual/event-aggregations/).

What the other side has to give: a user allowed to replicate, an `id` column and, in Postgres,
`wal_level=logical`. SQL Server needs CDC enabled on the table, and Oracle needs its driver in the
Kafka Connect image. On Kubernetes, send the same connector to your Kafka Connect: modux does not
install one.

### Text search: a query says where it looks

```yaml
operations:
- id: "qop-books"
  name: "findBooks"
  outputModelId: "model-book"
  cardinality: "Page"
  searchLanguage: "ENGLISH"        # without it, the language of the project
  searchFields:
  - {field: "title", weight: "HIGH"}
  - {field: "summary", weight: "LOW"}
```

Every word has to be somewhere in those fields, whatever its accents and its ending («library» finds
«libraries»); the last one may be unfinished; the best matches come first. The listing in the menu and
the API operation that use the query (`?search=`) use it. Drawn: a line from the query to the field.

- **Postgres** answers with its own text search and a GIN index (`db/migration-pg/R__search_indexes.sql`,
  rebuilt when the search changes: on a big table, plan when).
- **H2**, in the `local` profile, looks for the words inside the fields: close enough to try it.
- Only text fields. An aggregate has one search, the one of the first query that declares it.

### Panels: a grouped query

A query operation with `groupBy` lists **one row per value** of that field, with how many rows it
stands for and the sum of every numeric field; `filter` keeps only the rows that match
(`field=value`, several joined by `,`):

```yaml
operations:
- id: "qs-panel-compras"
  name: "compras"
  outputModelId: "model-compra"
  groupBy: "conciertoId"
  filter: "estado=CONFIRMADA"
```

When the key names another aggregate (`conciertoId`) and the same service keeps a view of it (one
more line: that aggregate onto a read model of this context), the row shows its name instead of
the id.

Exactly **one** source is allowed per projection (handlers, aggregate, operation or
table). Dropping on a context (instead of an existing read model) creates a stub read
model there — named `<Source>View`, shaped after the aggregate's state model when the
source is an aggregate. The linter's `projection-source` rule warns when a projection
has no source at all: its read model would never be fed.

---

## Next steps

- Use [Subscriptions](/manual/subscriptions/) when the destination is an aggregate (not a ReadModel)
- Set up [Domain Events](/manual/domain-events/) — projections need events to consume

## A list or a model inside

A field of a read model that is a list, or a whole model of its own (an address), is kept in one
column as JSON, under its own name and without a length limit. The API answers it as that JSON text,
and a listing leaves it out: a row has no room for it. A field whose model is another aggregate's is
a reference, and is called `<field>Id`.
