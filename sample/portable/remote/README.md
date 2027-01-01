# References between independent PostgreSQL databases

Orders can require a recently confirmed customer without a database link or a synchronous network call on each order. Customers publishes a narrow read-only view over its committed outbox. A generated worker periodically brings the latest reference state into Orders. The generated order transaction consults this local replica on **new writes**. It returns an existing receipt first on an exact retry.

This provides a bounded observation age at validation time. A customer update or compensation committed after that observation can be invisible until the next refresh. Choose this design only when that window is acceptable. For scarce resources, payment, revocable entitlements or a decision requiring current remote consent, obtain a reservation or approval from the owner and drive an explicit workflow including compensation. There is no distributed transaction.

## Model and generate

Start from [the complex order](../complex/README.md) with the matching generator and plugin. In the root command model replace its customer field with the following.

```yaml
- id: customer-ref
  name: customerId
  basicType: true
  type: string
  referenceAggregateId: customer
  referenceMaxAgeSeconds: 60
  validations: [{id: required-customer, type: NotBlank}]
```

Generate both services together using `mvn -N modux:generate`. Keep the referenced aggregate independent, with a single portable owner, one hop and no outgoing references. Both services must be in the same project and use the same tenancy strategy. Either can use event sourcing. Both must keep their outboxes. The six experimental profiles share the same protocol.

The age must be an integer from 1 through 3600. Omitting it retains the existing shared-database reference with a target lock. The OpenAPI property exposes `x-modux-reference` and `x-modux-reference-max-age-seconds`. Introducing the age or changing it changes the Orders fingerprint. Plan the data and contract migration before changing an existing deployment. Regenerate and redeploy the worker whenever either service contract changes.

## Deploy and operate

1. Install each service's `durable.sql` on its **own** PostgreSQL 17 primary with `psql -X -1 -v ON_ERROR_STOP=1 -f durable.sql`. The Customers side publishes `mx_customers.reference_feed`. The Orders side creates `mx_orders.reference_state` and `mx_orders.reference_refresh`.
2. Run the generated `orders/sync_references.py` as a trusted scheduled job. Use a separate worker identity on each database. Supply the connection strings through SOURCE_DSN and RECEIVER_DSN in the job environment. Use authenticated, certificate-verified TLS across hosts. Keep these credentials out of generated services and source control.
3. For each declared origin, run a refresh before admitting traffic and then more frequently than the shortest age for that origin. With 60 seconds, start with a 10-second period and measure end-to-end duration. In DATABASE_PER_TENANT mode use a separate job and grants for each tenant. Both databases must have the tenant's slug as their name. Use distinct clusters for equally named databases.
4. Implement the native order rule as in the complex sample. Start Orders using only its own database credentials. Check the returned status before continuing. A missing, expired, pending or tombstoned customer gives an `invalid` receipt without consuming the key. An already committed request retains its receipt during outages.

```sh
python3 -m venv .worker
.worker/bin/python -m pip install 'psycopg[binary]==3.2.9'
.worker/bin/python generated/orders/sync_references.py mx_customers
```

Grant schema USAGE, database CONNECT and the following privileges to the indicated roles. Keep all write grants on replica tables away from application principals.

| Role | Required grants |
| --- | --- |
| Source worker | SELECT on contract and reference_feed |
| Receiver worker | TEMP on database, SELECT on contract, SELECT/INSERT/UPDATE on reference_state and reference_refresh |
| Orders runtime | SELECT on reference_state and reference_refresh in addition to the base durable application grants |

Monitor non-zero worker exits, missed runs and observation age on the receiver. An empty result here means no successful refresh yet.

```sql
SELECT origin, receiver, clock_timestamp() - observed_at AS age
FROM mx_orders.reference_refresh;
```

Every run opens a read-only repeatable source snapshot on the primary. It reads one row per aggregate in bounded batches through a cursor, choosing the highest version and preferring terminal decisions over a pending save at the same version. A compensated first command is a tombstone. A compensated edit can restore a previous live state. The view omits all business payload columns. No maximum event ID acts as a commit offset, so late commits are included in a subsequent pass.

On the receiver an advisory lock serializes refreshes of one origin. The job records receiver time **before** opening the source snapshot. It stages the feed via COPY and commits only changed rows together with the observation time. An interrupted or duplicated run can be retried from the beginning. A missing previously observed key, regressing version or conflicting decision aborts the refresh. Keep tombstones, investigate restores and verify the authoritative history before rebuilding replicas. A stale copy eventually stops accepting new references. Do not repair freshness by manually advancing the timestamp.

This is a full snapshot sync with a full source outbox scan and receiver staging space proportional to the number of keys. Size the refresh period, timeouts, worker resources and retention policy accordingly. The job sets a 60-second statement timeout and a five-second lock timeout. Use the local locking protocol or a dedicated integration for workloads whose freshness budget cannot accommodate a complete refresh.

## Verify

Run `sample/portable/remote/verify.sh` after installing the Maven artifacts as described in [the portable samples](../README.md). Append a profile such as `python-fastapi` for a shorter check. The harness provisions disposable PostgreSQL servers and generates the example from the shared complex fixture.

The public scenario exercises Orders over HTTP, using generated Customers SQL to control commit order. It covers late source commits, repeated deliveries, an interrupted COPY, stale snapshots, unavailable source, pending edits, compensation and exact receipt replay. A separate database-per-tenant SQL scenario checks the tenant boundary and an event-sourced source whose write cache has been removed. The tenant scenario does not test HTTP authentication.

## STRIDE review

HTTP callers supply the reference ID but cannot choose a database, schema, approved worker source or observation timestamp. Model authors choose the reference and age at generation. The worker trusts the configured deployment endpoints and the integrity of their generated contracts. The replica describes existence only. Applications remain responsible for resource authorization.

| Threat | Control and verification | Operator responsibility |
| --- | --- | --- |
| Spoofing | Generated source allow-list and fingerprints, deployment tenant checks. The isolated test rejects another database name. | Verify endpoints and isolate database and worker credentials. A contract fingerprint is a compatibility check, not an identity credential. |
| Tampering | Read-only committed source snapshot, atomic receiver publish, version and completeness checks. The runner injects a stale feed and interrupted copy. | Keep feed definitions, worker and replicas under separate grants. Review restores. |
| Repudiation | Worker reports changed counts and exits unsuccessfully on failure. Receiver stores last observed time and origin. | Audit job runs, principals and deployments. |
| Information disclosure | Export only ID, version, decision flags and scope validity. Worker omits connection strings from errors. | Use opaque unclassified IDs, limit read access, protect transport and logs. |
| Denial of service | Advisory serialization, cursor, timeouts and explicit expiry. The test simulates an unreachable source. | Alert before expiry, size staging storage and budget for full scans. |
| Elevation of privilege | Only the trusted worker writes replicas. The services need no remote credentials. | Grant minimum permissions, audit service-specific authorization and restrict access to worker configuration. |
