# One order across FastAPI, Fastify and PostgreSQL

Can a client send an order to one service and safely retry it on another after a timeout?
This sample sends real HTTP requests to two independently generated services that share
one PostgreSQL 17 database. It checks the stored order, outbox event and consumer totals
after failures, concurrent requests and restarts.

## Run locally

Use JDK 21, Maven 3.9+, Python 3.12 with venv, Node 24 with npm, OpenSSL and a local
Docker daemon. From the repository root, install both Maven artifacts into the same
repository used for the sample.

```sh
mvn -B -f model-driven-generator install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
mvn -B -f plugin install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
sample/portable/orders/verify.sh
```

The [CI workflow](../../../.github/workflows/portable-orders.yml) uses the same commands.
The script generates both projects in temporary directories, installs the drivers locally,
and starts a disposable database with a random password and a loopback port. It stops
the servers, removes its container and clears the working directory on exit. Use the
wrapper to run the test. The SQL files expect an empty, disposable database.

## Contract and ownership

The public, loopback-only sample accepts `POST /v1/orders` with
`{"orderId":"one","quantity":1}`. The response is
`{"orderId":"one","outcome":"accepted"}`. The client assigns the immutable order ID.
Use that same key and quantity on every retry.

| Input | Response | Committed effect |
| --- | --- | --- |
| New order with positive quantity | 200, `accepted` | One order and one `OrderPlaced` event |
| Identical retry | 200, `accepted` | No change |
| Existing ID with a different positive quantity | 200, `conflict` | No change |
| Nonpositive quantity or ID longer than 128 characters | 200, `invalid` | No change |
| Blank ID or mistyped quantity | 400 | No change |
| Injected failure writing the event | 500 | Transaction rolls back |

The portable custom hook returns a success body, so business outcomes are fields of
that body. The injected database failure is an unhandled server error. Its body can
differ by runtime.

- **Modux** generates the HTTP entry points, request validation, OpenAPI contracts,
  build files and initial Custom stubs from [the model](model-driven-store.yaml).
- **The sample** supplies [Python](PlaceOrder.py) and [TypeScript](PlaceOrder.ts)
  implementations, database drivers and [transaction logic](schema.sql). The runner
  copies each hook into its developer-owned directory and generates again, checking
  that the hook survives unchanged. Both implementations issue the same parameterized
  call to `place_order`. The PostgreSQL primary key arbitrates concurrent inserts at
  the default READ COMMITTED isolation level. The order and its outbox record commit
  together before either service returns success.
- **The sample consumer** calls [consume_order](consumer.sql) by event ID. It reads
  the durable outbox locally and updates a single consumer's inbox and totals in one
  transaction. The inbox primary key prevents repeated increments.

## What the test proves

[The runner](exercise.py) compares both OpenAPI documents and checks responses and
database contents independently. It forces an outbox constraint failure on each server
and retries each order on the other server. It then holds a database lock until both
HTTP servers are waiting to insert the same order. Eight requests must succeed with a
single committed event. Conflicting quantities must leave the original order intact.

Both servers restart against the same database and replay all three orders. The
consumer disconnects after changing its inbox and totals, before commit. A fresh
connection processes each event, then receives the same events in reverse order.
The final state must contain three orders, three events, three inbox receipts and
six units.

This is evidence for one shared SQL implementation behind two HTTP adapters. It does
not establish automatic persistence generation, independent database implementations,
broker delivery, authentication, upgrades, failover or production readiness.
