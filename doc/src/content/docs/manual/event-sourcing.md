---
title: Event Sourcing
description: How an event-sourced aggregate is generated — event store, event-sourced repository and the two-zone fold hook
---

Mark an aggregate `persistenceType: EVENT_SOURCED` (or set its event-sourcing flag) and Modux generates
an event-sourced persistence model instead of plain JPA CRUD: every change is an **event** appended to an
append-only log (the source of truth), and the aggregate's state is **rebuilt by folding** that log.

For the design and the staged plan see the
[event-sourcing RFC](https://github.com/miguelperezcolom/modux/blob/main/docs/design/event-sourcing.md).

## What gets generated

For an event-sourced aggregate `Account`, in addition to the domain aggregate and the repository **port**
(`AccountRepository`), Modux generates:

| File | Zone | Role |
|---|---|---|
| `AccountEventEntity` | generated | The append-only event log table (`aggregateId`, `sequenceNumber`, `eventType`, `payload` JSON, `occurredAt`), included in the Flyway migration |
| `AccountEventStore` | generated | Spring Data access, ordered by sequence |
| `AccountEventAppender` | generated | Append plumbing: assigns the next sequence, serializes the event, stores it; reads the ordered stream |
| `AccountEventCodec` | generated | Decodes a stored payload back to its **typed** domain event, by the stored event type |
| `AccountEventSourcedRepository` | generated | The repository **port implementation** (replaces the JPA `DBRepository`) |
| `AccountEventSourcing` | generated | The two-zone hook (port) |
| `DefaultAccountEventSourcing` | **custom (write-once)** | Where you implement the hook |

The JPA port keeps a **single implementation** — the event-sourced one — so the CRUD UI, query service
and menu are untouched.

## How it works

- **`save(account)`** appends the change's domain events via the appender (the source of truth) and also
  writes a **current-state snapshot** (the JPA entity), so reads, queries and the CRUD UI keep working.
  When the hook returns no events — the default — it records the **state the aggregate was saved in**
  (`AccountGuardado`), so the history is complete from the first day without writing any code.
- **The history has a screen**: an event-sourced aggregate in an app's menu brings «Historial de …», a
  read-only listing of its event store in order (aggregate, number, what happened, when, who, the
  state), searchable by the aggregate's id. «Who» is the signed-in user (or calling service) that
  recorded it — an audit trail with no code. The payload is stored as `text`: no length limit.
- **`findById(id)`** loads the event stream, decodes it to typed domain events via the codec, and **folds
  it** through the hook to rebuild the aggregate — falling back to the snapshot until the fold is
  implemented.

## The two-zone hook

The two parts that can't be derived from the model are a [two-zone hook](/manual/generating-code/#generated-code-vs-your-code-two-zones)
you implement once in the `{service}-custom` module:

```java
public interface AccountEventSourcing {
    // which domain events the aggregate's latest change produces (appended to the log)
    List<Object> eventsOf(Account aggregate);

    // how the decoded, typed event stream folds back into aggregate state
    Account replay(AccountId id, List<Object> events);
}
```

`replay` receives the events **already decoded to their domain types** (via the codec), so you fold with
`instanceof` over real events instead of parsing JSON. Returning `null` falls back to the snapshot.

## Replay and recovery

The generated appender validates the complete per-aggregate history before replay and before
either kind of append. A nonempty stream must start at sequence 1 and advance one number
at a time. A gap, duplicate or missing number raises an `IllegalStateException` containing
the expected and observed sequence. Invalid JSON also stops replay before the fold is called.
The repository never substitutes the current-state snapshot for these failures.

Before upgrading, check imported streams for zero-based numbering, duplicate positions and
missing prefixes. On failure, pause writes for that stream and compare its history with an
authoritative backup. Restore the original entries and try the read again. Renumbering events
to conceal a missing change would alter the meaning of the history.

Run `mvn test` from the generated service. Each event-sourced aggregate has nested replay tests.
They run the generated repository, appender and JSON codec against an in-memory mock store and
a test double for the developer's fold. They check the ordered input to the fold across fresh
repository instances and after recovery from unreadable data. Add a custom test with your
historical domain events and expected business state to verify your own fold.

## Status and limits

The current-state snapshot still serves the CRUD UI and queries. Replay reads the entire stream.
Periodic snapshots and replay of a suffix after a checkpoint remain future work.

The sequence check inspects existing rows. It cannot detect a missing tail or a totally missing stream.
Two concurrent writers may read the same last sequence. A unique index on the aggregate and its
sequence makes the later one fail when it commits, so its change is rolled back and can be retried.
A service that already runs gets the index in its next migration, which fails if a stream already
holds a duplicate. Look for them before upgrading:

```sql
SELECT aggregate_id, sequence_number, count(*) FROM account_event
GROUP BY aggregate_id, sequence_number HAVING count(*) > 1;
```

## Protect event history

Spring Boot generators include a protection component for each event-sourced aggregate.
Use it for event payloads, the saved-state fallback written **inside the event log**, and
the actor who made the change. The live JPA table used for filtering, access checks and
CRUD remains a separate copy. Secure its database, replicas, backups and exports
independently. Review the [other copies of personal data](/manual/data-protection/)
before enabling replay or state publication.

### Configure a deployment

New deployments can enable protection from the first write. Supply these Spring properties
from deployment configuration, including when running under the local profile.

```yaml
modux:
  event-store:
    mode: encrypted
    keyring: /run/secrets/event-store.json
```

Mount a read-only JSON keyring with the same format as the [outbox keyring](/manual/data-protection/).
Use independent keys for each service, environment and purpose. The file contains an
`active` alias and a `keys` object mapping aliases to standard Base64 encodings of
32 random bytes. Keep the keys outside version control. The default `plain` mode preserves
existing installations. Invalid modes, a keyring in plain mode, and missing or malformed
keys in encrypted mode prevent startup. Pin both settings in deployment policy so a new
stream cannot start in plain mode after a configuration omission.

The appender stores an AES-256-GCM envelope in `payload` and leaves `recorded_by` null.
It authenticates service ID, module slug, aggregate type, aggregate ID, sequence, event
type, timestamp, format version and key alias. Keep these stable. Identifiers, event names,
times and approximate sizes remain observable. Generated timestamps use microsecond
precision. Verify this precision survives a database round trip before rollout.

The appender validates the stream before replay or another write. It decrypts into
separate objects so JPA cannot flush cleartext back into a tracked row. The generated
history screen authenticates visible rows and hides protected state and actor. Custom
code using the raw Spring Data repository sees the stored representation. Use the
appender for reads and writes. Row authentication cannot detect removal of a complete
stream or its final suffix. Keep an independent reconciliation record.

### Migrate and rotate

1. Stop all writers and readers. Back up the log and test restoration. Keep all old
   deployments offline during conversion.
2. In an isolated migration job, load each plain event entity, call the generated
   `AccountEventProtection.protect(row)` for the corresponding aggregate with encrypted
   settings, and store the returned copy in a staging table. Preserve the row ID,
   timestamp, aggregate ID, sequence and type. Never add a plaintext fallback to replay.
3. Verify counts, call `open` on each staged row, compare payload and actor in memory
   and replay representative streams. Switch tables atomically. Activate encrypted
   settings on every replica before resuming writes. Apply retention rules to old tables,
   snapshots of the database and migration backups.
4. To rotate, first restart every instance with both old and new keys available.
   Then change the active alias and restart again. History can outlive a deployment by
   years. Keep the original key for each retained event and restorable backup, or
   re-encrypt offline by opening with the old configuration and protecting with the new
   one. Test recovery before retiring any key. Key retirement affects all rows using it.
5. On authentication failure, stop that stream and restore the correct keys or recover
   from a trusted copy. Never skip a row or log its decrypted contents.

Generated replay tests cover rotation across appender instances, saved states, actor
redaction, changed metadata, missing keys and refusal to append to damaged history.

## Subject-specific event keys

Use `subject` mode only for an aggregate whose **entire stream belongs to one person**.
Deleting a key makes every event in the stream unreadable, including saved-state records
and actor identity. Shared orders, household accounts and multi-party histories need a
different model. Keep identifying data out of shared events and reference a separately
erasable personal record instead.

### Provision an aggregate

Override the service default for one module slug and lower-case aggregate name. For
example, a `Customer` aggregate in the `customers` module could use the following
configuration. Use a separate trusted directory for each service, environment and
aggregate type.

```yaml
modux:
  event-store:
    mode: encrypted
    keyring: /run/secrets/service-events.json
    aggregates:
      customers:
        customer:
          mode: subject
          subject-directory: /run/secrets/customer-events
```

The volume is managed externally. The service needs read access only. For each person,
provision a random version 4 UUID in canonical lower-case form and a file named
`<uuid>.json` with that person's own keyring. Use fresh independent key bytes for every
person and every active key version. Never reuse the service key. An appender stream
already identified by the UUID looks it up directly. The generated repository uses
numeric IDs. For ID 42, also provision a regular file named `aggregate-42.subject`
containing just that UUID. Enforce an immutable one-to-one binding in the provisioning
system. A new numeric ID must have a mapping before the first append. If IDs are
allocated during insertion, provide a provisioning hook in your custom transaction
or choose the service-wide mode. Never guess the next sequence value.

Mount a real, absolute directory under trusted parent directories. The two data files
must be regular files. Symlink-based projections require a materialization step.
Keep private volumes and mapping changes under the control of the key manager. The
generated code never generates a missing key, falls back to the service key or caches
subject keyrings between operations. Missing, invalid and unavailable keys all prevent
reads and writes. The generated history screen also fails closed when its selection
includes an unreadable stream. Plan how the UI will exclude retired streams.

### Rotate or retire a key

- For rotation, replace the subject's file atomically with a new primary alias and retain
  all previous keys still needed by that person. The next operation reads the new file.
  A replay opens the keyring for each event. Measure the cost with production history sizes.
- For erasure, first verify authorization and retention obligations. Quiesce in-flight
  operations across all replicas and prevent reprovisioning. Destroy **all versions**
  of that subject's keys at their source, including recoverable copies, exports and
  backups. Revoke mounted copies on every replica. Verify that replay and append fail
  for the retired stream and succeed for an unrelated subject. Record the outcome
  without storing secret material.
- Removing one mounted file demonstrates loss of access on that replica. Recovery is
  still possible if the manager retains a copy. Account for secrets still in process
  memory and restart replicas as part of retirement. The generated application has no
  key deletion endpoint or automatic erasure trigger.
- Independently address the live JPA table, projections, prior plaintext or service-key
  backups, external consumers, mappings, identifiers and timestamps. Subject mode covers
  only the protected event log. Migrate old streams offline before switching modes.
