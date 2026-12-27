# SQLite retention and recovery

Run these commands from `integration-hub/` with Node 22.23.4 as the trusted Hub service account. They operate directly on SQLite, outside the HTTP API. The operator can access every tenant. A snapshot contains the entire database. Keep all paths in private directories on encrypted storage, separate from the checkout and public assets. Only restore trusted snapshots. Run the new Hub once to install its additive schema before starting maintenance. Allow time and free space for the first startup to index existing event history. All writers must understand event fingerprints before the first cleanup. Downgrading to a version that ignores fingerprints can accept duplicates. If that happens, fence old writers, reconcile effects and restart with the current version. Compaction accepts a repeated attempt only if its digest matches. A fingerprint mismatch rolls back the batch. Keep writers fenced, preserve a snapshot and reconcile both records with independent evidence before proceeding.

## Take a consistent snapshot

Choose a fresh destination each time. The parent must exist. The SQLite backup API reads a consistent image from a running database, including committed WAL changes. A read transaction pins one snapshot across all backup steps. Commits after that read stay in the live database. Monitor WAL growth and leave headroom for incoming writes until the backup finishes. The command normalizes the copy to a standalone file, checks SQLite integrity, then writes a SHA-256 checksum. Confirm exit status zero before archiving the directory.

```sh
node retention.mjs snapshot /private/hub.sqlite /backups/hub-001
```

Archive both files together in access-controlled, immutable storage away from the host. A checksum detects accidental damage. Anyone with write access to both files can replace both. Define and test backup frequency, storage limits and maximum acceptable recovery time. Include configuration and the corresponding Hub version in the recovery plan. Store credentials separately. On failure, isolate any incomplete directory, investigate disk capacity and locks, then use a new destination.

## Preview and schedule one bounded batch per tenant

```sh
node retention.mjs compact /private/hub.sqlite --tenant north --keep-days 30 --limit 500
node retention.mjs compact /private/hub.sqlite --tenant north --keep-days 30 --limit 500 --apply
```

Only `--apply` changes the database. Start with a snapshot and review the preview. Each invocation computes its own UTC cutoff from the current clock. Counts may change between preview and execution. Keep days must be an integer from 1 to 36500. Limit counts attempts, defaults to 500 and accepts 1 to 1000. Explicitly schedule each tenant for which retention is permitted. Omit tenants subject to a hold. For example, a daily cron entry with a dedicated service account and fixed absolute paths is

```cron
15 2 * * * /usr/bin/node /opt/modux/integration-hub/retention.mjs compact /private/hub.sqlite --tenant north --keep-days 30 --limit 500 --apply
```

Each result reports tenant, cutoff, apply, attempts and runId. A nonempty commit records a UUID, timestamp, cutoff and attempt count in `retention_runs`. Export maintenance output and operator identity to protected logs. Alert on nonzero exit, repeated full batches or falling free space. If the count reaches the limit, schedule another batch with time for normal traffic. One writer lock covers selection, fingerprints, cleanup and the run record. Large scans of retained history can delay writers, even with a small deletion limit. Use a single maintenance job during low traffic and measure contention.

An ID becomes eligible when all its attempts have an event timestamp strictly before the cutoff, its latest status is delivered with no active fault, and no requested, approved or running retry references it. A newly received backdated event may be eligible immediately. A partial batch leaves the latest record until the final attempt expires. Active messages, pending observations and recovered failures remain available because another attempt can still arrive. The most recent hour of metrics stays intact.

For each expired attempt the Hub keeps the tenant, opaque ID, attempt and digest of the canonical observation. Reposting the same attempt still returns a duplicate. Different content for that attempt still returns 409. Actions, request keys, leases, receipts, controls, incidents, recovery watermarks and audit records remain. These records and fingerprints continue to consume space. This policy reduces operational history and preserves replay safety. It does not impose a total disk quota or securely erase data from storage, WAL or backups. SQLite can reuse freed pages. Monitor file growth and retained tables separately.

## Restore into an isolated directory

```sh
node retention.mjs restore /backups/hub-001 /private/recovery-001
```

Restore checks the source checksum, refuses unexpected SQLite sidecars and verifies the recovered database. Both snapshot and restore refuse an existing destination directory. Never point a server at the backup. A successful restore yields `/private/recovery-001/hub.sqlite`.

1. Fence the original writer, inbound telemetry and worker polling before switching over. During a drill keep the copy isolated from production.
2. Start the compatible Hub against the restored path with worker traffic blocked. Inspect state, audit and controls for each tenant. Check the snapshot time against the last committed work. Measure the actual loss window and recovery time.
3. Reconcile every uncertain decision, action ID and external receipt with independent records. An earlier snapshot may contain approvals that were later revoked or no record of an effect that already happened. An expired lease can cause redelivery. Keep affected integrations stopped until downstream idempotency and decision history are verified.
4. Switch traffic to one authoritative writer, replay missing telemetry with its original IDs, then reconnect workers. Confirm incident counts and receipts before declaring recovery complete.

Run `node --test retention.test.mjs` to rehearse a live WAL snapshot, isolated restore, conflict and duplicate detection, active retry protection, rollback and a damaged backup. This fixture uses synthetic data. Also repeat a timed restore of an actual protected backup under your operational controls.
