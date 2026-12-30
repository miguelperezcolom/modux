# Portable PostgreSQL outbox through Kafka

This optional worker connects the [generated durable service](../durable/model-driven-store.yaml)
to one local Apache Kafka destination. Quarkus, Micronaut, ASP.NET Core, Axum,
FastAPI and Fastify share the generated transaction and event protocol. The
worker runs as a separate Python process. The Spring relay deletes sent rows,
whereas this protocol keeps the event history available for rebuild and uses
a separate delivery ledger.

**Scope** — use synthetic, unclassified data in an isolated, trusted local
environment. The fixture has a public endpoint, a single tenant and a plaintext
broker. The generated service neither starts the worker nor provisions Kafka.
There is no remote broker authentication, encryption or production deployment in this example.

## Run the experiment

From the repository root, install the candidate generator and plugin as in
[portable-relay.yml](../../../.github/workflows/portable-relay.yml). Use JDK 21,
Maven, .NET 10, Python 3.12 with venv, Node 22+ with npm, Rust stable and local
Docker at `/var/run/docker.sock`. Durable generation needs version 0.8.8 or later.
Set `MODUX_TEST_VERSION` to an installed snapshot version when needed.

```sh
sample/portable/relay/verify.sh
# Faster iteration on selected runtimes
sample/portable/relay/verify.sh python-fastapi typescript-fastify
```

The test builds native applications from the same model and compares SQL
and OpenAPI. It starts disposable PostgreSQL 17 and Apache Kafka 4.1.1 with
three partitions, one replica and loopback ports. Every profile submits a
create over HTTP. The next profile updates the same aggregate. A synthetic
participant confirms creation and compensates the update. A separate
transaction commits earlier event IDs late.

The test interrupts the publisher after a broker acknowledgement and the
consumer after the projection commit. It reopens clients, reads real Kafka
messages, compares each aggregate's received sequence to PostgreSQL, and
checks the rebuilt state including a compensated creation. Six profiles
produce 39 distinct events, one extra delivery and 39 inbox entries. A final
conflicting message must remain unacknowledged on a second consumer restart.
The test exercises process boundaries through exceptions at the two commit
windows. It does not simulate power failure or broker failover.

## Operate a local worker

1. Follow the [durable walkthrough](../../../doc/src/content/docs/manual/portable-runtime-parity.md#generated-postgresql-commands)
   to generate the service, install `durable.sql` and set `PGHOST=127.0.0.1`,
   `PGPORT`, `PGUSER`, `PGDATABASE` and `PGPASSWORD` in your environment.
   Use one trusted local database for the service and its projection worker.
   Keep the source history intact. Stop any direct projection poller during this test.
2. Use an isolated local Kafka broker advertising a loopback listener. Create
   a dedicated `mx_orders.events` topic with three partitions, one replica and
   delete retention long enough for recovery. Keep the partition count fixed
   and compaction off. Never share this topic between databases or reuse it
   for a new history. For another schema the name is `<namespace>.events`.
3. Install the two Python dependencies in a dedicated environment. Point
   `API` to the generated OpenAPI file. Run the install action once after the
   database schema exists. It checks the generated fingerprint, event names
   and version before creating the delivery ledger.

```sh
cd sample/portable/relay
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
export API=/absolute/path/to/generated/orders/openapi.json
.venv/bin/python relay.py install "$API"
```

Start the following commands in separate terminals with the same environment.
Use one publisher and one consumer. The generated HTTP service can restart
independently. A trusted participant still resolves pending sagas.

```sh
.venv/bin/python relay.py publish "$API" --port 9092
.venv/bin/python relay.py project "$API" --port 9092
```

Each message has a UTF-8 aggregate key, an ASCII `eventId` header and a JSON
value with `contract`, `eventId` (decimal string), `aggregateId`, `commandId`,
`eventName`, `schemaVersion`, aggregate `version` and `payload`. A null
payload is a compensation tombstone. Treat `(source, eventId)` as the
deduplication identity and aggregate version as the state revision.
There is no global commit order.

## Recovery

- **PostgreSQL to Kafka.** A transaction takes the stream lock and selects
  the oldest visible event without a delivery receipt. The publisher waits
  for Kafka acknowledgement before committing the new receipt. A failure
  can deliver the same event twice. Restart the publisher against the
  same topic and database. Do not truncate `kafka_delivery` or infer progress
  from the largest ID.
- **Kafka to PostgreSQL.** The `mx_orders.projection` group validates the
  exact key and canonical message against local immutable history. The
  generated `project(event_id)` updates the inbox and projection atomically.
  Only then does the consumer commit the offset. A redelivery can safely
  complete the offset commit. An invalid message stops the process. Inspect
  the affected partition and repair the source or restore a consistent
  history before resuming. Never skip a record without reconciliation.
- **Retention gaps.** Kafka may discard older records before consumption.
  Compare the pending counts below. Stop the consumer and use
  `SELECT mx_orders.rebuild()` to restore the local projection from the
  retained outbox, then resume. This cannot recover an independent downstream
  subscriber. A fresh topic or database needs its own recovery plan.

```sql
SELECT count(*) AS waiting_for_broker
FROM mx_orders.outbox o LEFT JOIN mx_orders.kafka_delivery d USING (event_id)
WHERE d.event_id IS NULL;

SELECT count(*) AS waiting_for_projection
FROM mx_orders.outbox o LEFT JOIN mx_orders.inbox i USING (event_id)
WHERE i.event_id IS NULL;
```

The publisher holds one database transaction per acknowledged record. The
unseen-row scans grow with history. Measure lag, storage, broker message
limits and transaction time before considering higher volumes.
