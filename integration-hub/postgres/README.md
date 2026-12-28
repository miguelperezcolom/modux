# Running Integration Hub replicas

Use one PostgreSQL writer shared by all Hub processes. Each process can accept any request. Use a load balancer with one private reverse proxy per replica, HTTPS at the edge and loopback between proxy and Hub. Keep the probes internal. Each replica needs identical tenant configuration, worker assignments and identity settings. Roll out changes to these boundaries together.

## Provision and start

1. Provision a dedicated PostgreSQL 17 database with a fenced writer endpoint, automated failover, tested point-in-time recovery and a synchronous standby if acknowledged writes must survive writer loss. Keep clocks synchronized. Set a trusted schema search path for both database roles. Restrict schema creation to the migration role. Configure the standard PGHOST, PGPORT, PGDATABASE, PGUSER and password via the deployment secret manager. Use certificate-verified TLS for remote connections, for example PGSSLMODE=verify-full with a trusted CA via NODE_EXTRA_CA_CERTS.
2. Run the following from the repository root with Node 22.23.4 or newer. Use the migration role for the schema command only.

```sh
npm ci --prefix integration-hub/postgres --ignore-scripts
node integration-hub/postgres/migrate.mjs
```

3. Grant the runtime role schema usage, SELECT on the Hub tables, INSERT and UPDATE on the operational tables and sequence usage. Reserve DELETE on events and latest and INSERT on event_fingerprints and retention_runs for the maintenance role. Restrict application access to audit to SELECT and INSERT. Configure [principals](../README.md) and give each replica the runtime database settings. Run at least two instances in separate failure domains.

```sh
HUB_STORE=postgres HUB_CONFIG=/run/secrets/hub.json node integration-hub/server.mjs
```

4. Probe GET /livez for process health and GET /readyz for writer connectivity. Remove unhealthy replicas from rotation. Give SIGTERM at least 20 seconds to drain. Budget eight database connections and one dedicated probe connection per process plus maintenance and failover headroom. Alert on readiness loss, HTTP 503s, pool saturation, lock waits, storage and replication lag. Verify both probes, login, telemetry ingestion, an approval and a duplicate receipt through the load balancer before admitting traffic.

This is a new shared store. The migration command creates tables and indexes. It does not import an existing SQLite file. Do not mix the two stores behind a load balancer or start an empty database as a failover target. For an existing installation, keep SQLite authoritative until a separate reviewed data transfer and reconciliation have been performed. Never revert to an old SQLite snapshot after a PostgreSQL write.

## Concurrency and recovery

Writes serialize per tenant using transaction-scoped advisory locks. Reads use a consistent snapshot. Lock hash collisions only add contention. The database supplies the lease clock. Statement timeouts are ten seconds. A client timeout of twelve seconds bounds each query during network loss. Readiness uses a separate pool with a two-second query timeout. Both pools time out connection attempts after three seconds. The service fails closed when the writer is unavailable. After a lost reply repeat the same event, operation key or receipt. An expired lease can issue the same action ID again. The connector must deduplicate business effects at the destination.

Set capacity limits from a load test using the busiest tenant. Dashboard reads, maintenance, control operations and simultaneous traffic from many tenants can still saturate the pool. Monitor database latency and limit traffic at the proxy. This design does not provide active-active database writes. A partitioned former writer must be fenced by the database platform before promotion. After restoring to an earlier point, stop workers, compare receipts with the destination and reconcile missing actions before replay.

### High-volume event ingestion

Each Hub process allows one active event submission transaction per tenant. Other submissions wait in arrival order without reserving connections. The first request starts immediately. A subsequent transaction groups up to 32 waiting successful first attempts with distinct IDs. Repeated IDs, failures, pending messages and retries form boundaries so ordinary transitions remain ordered. The shared writer lock still serializes replicas. There is no global arrival order across replicas.

The HTTP contract stays unchanged. Each request is validated separately and receives its own result after commit. A database failure can affect all requests in a group. On a lost response or HTTP 503, back off and submit the same event with the same ID, attempt and contents. Never replay a business operation to resend telemetry. Each tenant can have 256 queued requests per process. A full queue or a queue wait of three seconds returns HTTP 503. These limits exclude work already dispatched to the database. Memory queues hold unacknowledged observations only. Use durable sender storage when restarts must not lose reports.

Compare the one-tenant and four-tenant stages of the [extended rehearsal](../preproduction/README.md) at the same concurrency. Watch p95 latency, rejected submissions and connections waiting for locks. The timed stages exercise successful first attempts. Test a representative mix of retries and errors before sizing a deployment.

### Maintenance

Schedule bounded retention per tenant using the maintenance role. Omit --apply for a preview. Run until the preview reports zero eligible attempts. [Retention safeguards](../retention.md) also apply here. Use the database platform for backups and recovery drills.

```sh
node integration-hub/postgres/compact.mjs --tenant north --days 90 --limit 500
node integration-hub/postgres/compact.mjs --tenant north --days 90 --limit 500 --apply
```

## Verification

Run the following only against a disposable test database. It creates tables, starts two real Node processes, kills a lease holder and advances a synthetic lease expiry. It checks replay after process replacement, tenant isolation, concurrent cleanup, pause and recovery. It does not promote a database standby.

```sh
node --test integration-hub/postgres/*.test.mjs
```

For a separate physical replication drill, run `sh integration-hub/postgres/failover.sh` from the repository root with Docker and the PostgreSQL driver installed. It switches live probes and reads to a read-only replica and back through a local TCP proxy. It creates a private network and two disposable PostgreSQL 17 containers, checks that the standby is synchronous and rejected as a writer, records a proposal, kills the primary, promotes the standby and reconnects. A repeat submission must find the original proposal and accept a second-person decision. Promotion and writer routing are explicit in this test. Rehearse your platform's routing, recovery time and fencing in staging before launch.

## STRIDE review

| Threat | Control and operational check |
| --- | --- |
| Spoofing | Keep the listener private, verify the database endpoint and restrict access to the application role. |
| Tampering | Bind query values. Serialize changes in one writer transaction. Fence the old primary before promotion. |
| Repudiation | Write decisions and audit entries together. Archive evidence outside the database administrator's control. |
| Information disclosure | Scope queries by tenant and omit business payloads. Treat the runtime, backups and database administration as trusted across tenants. |
| Denial of service | Bound pool size, lock waits and statement duration. Monitor hot tenants, storage, WAL growth and lag. |
| Elevation of privilege | Separate migration, runtime and cleanup grants. Restrict PostgreSQL schema creation and access to deployment configuration. |

After a writer route change the readiness pool can recover before all eight application connections have been reused. A stale connection can cause one 503 as it is discarded. Retry with the original identity and key. The Hub never retries an ambiguous transaction on a second writer automatically.

## Sequential traffic

A single successful first delivery on a managed integration takes four database exchanges on an existing connection. The Hub starts a transaction and checks writer mode, takes the tenant lock and samples the database clock, inserts the event and current state, then waits for commit. The clock comes after the lock. The data statement has its own snapshot so it observes the preceding writer's commit. The single-row path uses scalar parameters and the same conflict and retention checks as a batch.

A fresh managed message cannot resolve a different message's fault. Successful retries still check for open incidents, and observation-only integrations still update their recovery watermark. Retry lookups read the attempt, retention fingerprint and previous state together. The HTTP API, queue bounds and durability requirements are unchanged.
