# Recovering an event-sourced aggregate

The [model](model-driven-store.yaml) uses the [durable order protocol](../durable/model-driven-store.yaml)
with two additional settings on the aggregate. Use the existing aggregate editor fields or set them in the model.

```yaml
persistenceType: EVENT_SOURCED
snapshotFrequency: 2
```

The alternative flag `eventSourcingEnabled: true` selects the same storage mode.
Omit the frequency for full replay on every write. If supplied, use a positive interval in aggregate versions.
Keep optimistic locking, `dataAccess: STORED_PROCEDURE`, the shared command model and all four event types.

## Why keep history?

A pending order can still be refused. A participant reply must restore the previous accepted image,
even if the service restarted and the current-state cache was lost. Here the **append-only outbox
is also the authoritative aggregate stream**. It contains complete state images with one schema version.
The generator embeds the chosen event names and schema version in PostgreSQL functions.
All six generated adapters submit the same JSON command. PostgreSQL serializes changes to one stream
and commits its events, write cache and command receipt in one transaction at READ COMMITTED.

| Transition | Version | State after replay |
| --- | --- | --- |
| OrderSaved | Next | Replace the image, retain the previous image and mark the command pending |
| ReservationRequested | Same | Confirm the matching request is present |
| OrderCompleted | Same | Clear the pending command |
| OrderCompensated | Next | Restore the previous image or a null tombstone after a refused creation |

A checkpoint references the immutable terminal event that carries a complete image. Once the interval
has elapsed, resolution saves the pointer in the same transaction. An unresolved command still needs
its undo image, so it cannot produce a checkpoint. Snapshots can be removed or the interval changed
without changing the history contract. Selecting a different persistence mode changes the contract
fingerprint and requires a reviewed migration or a fresh database.

## Verify the example

Use a checkout containing this example, JDK 21, Maven, Python 3.12 with venv and Docker.
Install both candidate Maven artifacts as in [the workflow](../../../.github/workflows/portable-history.yml).
The full run also needs .NET 10, Rust with Cargo and Node 22+ with npm. From the repository root run

```sh
sample/portable/history/verify.sh
# Or choose a subset
sample/portable/history/verify.sh python-fastapi typescript-fastify
```

The script generates each adapter from this model, compares OpenAPI and SQL, starts disposable
PostgreSQL 17 and checks actual HTTP operations. It tests rollback, concurrent retries, conflicting
writes, restart with a missing cache, compensation after losing the cached undo image, invalid event
sequences, replay with and without checkpoints, and a separate projection rebuild.

## Inspect the state

For manual use, follow the [durable command walkthrough](../../../doc/src/content/docs/manual/portable-runtime-parity.md#generated-postgresql-commands)
using this directory's model and a fresh database. After sending a command for order `one`, inspect it in psql.

```sql
SELECT * FROM mx_orders.rehydrate('one');
SELECT * FROM mx_orders.rehydrate('one', false);
SELECT mx_orders.restore_aggregate('one');
SELECT * FROM mx_orders.aggregates WHERE id = 'one';
```

The first query applies the tail after a checkpoint. The second validates the entire stream.
Both return no row for an unknown order. A compensated creation keeps its version and a null
payload. The third query serializes with writers and repairs the write cache, returning any pending
undo image. Rebuilding the read projection is a different operation, `mx_orders.rebuild()`.

## Operational limits

Use synthetic, unclassified data in a single-tenant loopback environment. Retain the full outbox,
including already delivered events. Back up the database including the saga and receipt ledger.
Aggregate replay recovers the write cache only. It cannot replace lost idempotency records, recover
external side effects or convert old schema versions. A trusted participant still resolves the
reservation and a worker still feeds projections. Other aggregate shapes, delta events, remote
brokers and automated schema upgrades remain outside this example.
