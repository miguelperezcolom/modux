# Rehearse a PostgreSQL restore across service runtimes

An order has been accepted, the participant has yet to confirm it and the projection
has received only part of the outbox. Can a different runtime pick up from a logical backup
without accepting the same command twice?

[This test](verify_restore.py) generates the [durable model](../durable/model-driven-store.yaml)
for each selected profile. It compares the SQL and OpenAPI contracts before building a ring
of cold cutovers. Each profile is the source once and the destination once. Each cutover
uses two distinct, disposable PostgreSQL 17 instances. The source server and database are
gone before the destination service starts.

## Run locally

Use a trusted checkout, JDK 21, Maven, Python 3.12 with venv and a local Docker Engine
at `/var/run/docker.sock`. The six-profile run also needs .NET 10, Rust with Cargo and
Node 22+ with npm. Install the matching generator and Maven plugin from the same revision
as in [the CI job](../../../.github/workflows/portable-restore.yml). From the repository root run

```sh
sample/portable/restore/verify.sh
# Focus on just two profiles in both directions
sample/portable/restore/verify.sh python-fastapi typescript-fastify
```

Set `MODUX_TEST_VERSION` when testing a locally installed snapshot.
`PORTABLE_PYTHON` selects the interpreter used for the test driver. The script creates
a temporary environment, builds services in temporary directories, uses random database
credentials and binds PostgreSQL and HTTP to loopback. It accepts no dump file, database
address or service URL. The archive contains only synthetic data and stays in memory.

## Recovery procedure exercised

1. **Establish the recovery point.** Confirm the initial version of order A. Accept
   a change to A and a new order B, leaving both participant decisions pending.
   Deliver two save events with gaps in the event sequence. Advance the identity sequence
   in a rolled-back transaction. Stop the service and pause delivery before taking the backup.
2. **Capture the entire schema.** Run PostgreSQL 17 `pg_dump` in custom format for
   `mx_orders`. Keep the contract, aggregates, saga and receipt ledger, outbox,
   inbox, projection, identity sequence and database functions together. Reconstructing
   just the current orders loses idempotency and the pending undo images.
3. **Restore into an isolated empty database.** Use `pg_restore` in one transaction
   with exit on error. The fixture skips ownership and ACL restoration because its
   local database owner is disposable. The script never reinstalls the generated SQL
   on the target. Compare every table and sequence position with the frozen source.
   Abort the cutover on any difference.
4. **Resume writes on one service only.** Start another generated runtime. Retry
   acknowledged commands with their original keys and bodies, including an already
   completed command. Check that the database is unchanged. Reject a reused key with
   a different body and a competing command against a pending order.
5. **Reconcile the participant.** Simulate a refusal of the change to A and approval
   of B. Deliver opposite replies again and verify the first decisions stand. A is now
   version 3 with its original payload. A stale write fails. A new accepted and confirmed
   change advances A to version 4. Verify the first new outbox ID continues from the
   restored sequence, including the gap.
6. **Recover reads.** Drain unseen events, check idempotence, then discard the projection
   and rebuild it from the restored history plus new events. Both paths must show the
   same two orders, twelve receipts and no pending participants. Verify that the
   append-only trigger survived restoration.

## Limits

This exercise covers the ordinary portable PostgreSQL command protocol on one schema,
one tenant and synthetic, unclassified data. Each run checks a ring of runtime transitions,
not all ordered pairs. It uses a planned pause and a controlled participant.
Any commit after the backup would require independent reconciliation. Keep the original
writer fenced until the recovery point and external effects are known. A terminal reply
from a real participant must be verified before compensating or retrying a side effect.

This test does not establish a recovery time or data loss objective. Production recovery
also requires backup retention and access controls, protected archives, explicit roles
and grants, tested dependencies outside the schema, external delivery reconciliation,
and a separate plan for failover, point-in-time recovery and schema upgrades. A logical dump
is executable database input. Restore only trusted archives into a suitable isolated target.
