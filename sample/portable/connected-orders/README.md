# A shipping correction across six runtimes

An order owns its lines, allocations and lots. Customers has an independent
PostgreSQL database. The warehouse corrects a lot by ID while another line
has a lot with exactly the same ID. Only the addressed branch may change.

The [complete model](model-driven-store.yaml) opts in to child edits on
PlaceOrder and declares a customer observation valid for at most 60 seconds.
The six native implementations in [the test](verify_connected.py) reject
nonpositive lot units and mismatched line totals. The generated default
implementations deliberately return 501 until implemented.

After installing both Maven artifacts from this checkout, run from the project root:

```sh
sample/portable/connected-orders/verify.sh
# Check authenticated commands and exact replays on isolated tenant deployments
sample/portable/connected-orders/verify.sh --tenants
# Or choose specific runtimes
sample/portable/connected-orders/verify.sh java-quarkus python-fastapi
```

This needs the [portable toolchains](../README.md), Python 3.12 and Docker.
It builds generated Orders servers, seeds Customers with generated SQL,
runs the generated reference worker and checks the OpenAPI schemas with a
JSON Schema 2020-12 validator. All data, including the public HTTP commands,
is synthetic. No external service credentials are required.
The tenant variant uses disposable identities. Both the initial submission
and its receipt replay require the same tenant and permission. A request
from the wrong tenant or without the correct scope must have no effect.

The [remote reference guide](../remote/README.md) explains how to deploy and
monitor the worker. Follow the [edit protocol](../patch/README.md) to issue
a correction. The path in this model is:

```json
{
  "id": "order1",
  "commandId": "fix-lot-1",
  "expectedVersion": 1,
  "edits": [{
    "op": "update",
    "path": ["lines", "z", "allocations", "s1", "parcel", "lots"],
    "id": "l1",
    "values": {"units": 2}
  }]
}
```

The test invalidates the receiver heartbeat and confirms a fresh edit is
refused. After refresh, the original key succeeds. It then expires the
heartbeat again and routes the exact retry to the next runtime. The receipt
must be the same and row counts must be unchanged. Compensation restores
both siblings, their ordering and every nested value. Rebuilding the projection
must reproduce that full image. The test also checks overlapping edits, an
unknown path and failed business rules without consuming the command key.

See the [deep model](../deep/README.md) for depth limits. Application code and
the replication worker are trusted. Use a single database transaction when a
decision requires a lock on the customer. An independently refreshed observation
can lag behind the source even within the validity period.
