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

4. Probe GET /livez for process health and GET /readyz for writer connectivity. Remove unhealthy replicas from rotation. Give SIGTERM at least 20 seconds to drain. Budget eight database connections per process plus maintenance and failover headroom. Alert on readiness loss, HTTP 503s, pool saturation, lock waits, storage and replication lag. Verify both probes, login, telemetry ingestion, an approval and a duplicate receipt through the load balancer before admitting traffic.

This is a new shared store. The migration command creates tables and indexes. It does not import an existing SQLite file. Do not mix the two stores behind a load balancer or start an empty database as a failover target. For an existing installation, keep SQLite authoritative until a separate reviewed data transfer and reconciliation have been performed. Never revert to an old SQLite snapshot after a PostgreSQL write.

## Concurrency and recovery

Writes serialize per tenant using transaction-scoped advisory locks. Reads use a consistent snapshot. Lock hash collisions only add contention. The database supplies the lease clock. The service fails closed when the writer is unavailable. After a lost reply repeat the same event, operation key or receipt. An expired lease can issue the same action ID again. The connector must deduplicate business effects at the destination.

Set capacity limits from a load test using the busiest tenant. A single hot tenant can exhaust the pool. Monitor database latency and limit traffic at the proxy. This design does not provide active-active database writes. A partitioned former writer must be fenced by the database platform before promotion. After restoring to an earlier point, stop workers, compare receipts with the destination and reconcile missing actions before replay.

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
