# Six levels of owned data

An order line is allocated to a parcel. Each parcel records the lots it ships.
The warehouse needs the origin region for each lot so a correction cannot
silently replace the origin of another lot. The order owns the entire image.
A single version protects the lines, allocations and lots together.

The [model](model-driven-store.yaml) uses the usual entity and value object
selectors inside other models. Each field adds a level to the path.

| Level | JSON path | Model selection |
| --- | --- | --- |
| 1 | lines[] | OrderLine, child collection |
| 2 | allocations[] | Allocation, child collection |
| 3 | parcel | Parcel, RECORD |
| 4 | lots[] | Lot, child collection |
| 5 | origin | Origin, RECORD |
| 6 | region | Region, RECORD |

For example, send this command to POST /v1/orders on a fresh deployment.

```json
{
  "id": "o1", "commandId": "create-o1", "expectedVersion": 0,
  "label": "Demo", "quantity": 3,
  "lines": [{
    "id": "b",
    "allocations": [{
      "id": "a",
      "parcel": {
        "lots": [{
          "id": "z", "units": 3,
          "origin": {"region": {"code": "ES-IB", "insular": true}}
        }]
      }
    }]
  }]
}
```

All members are required. A collection has 1–100 ordered members. Give each
member a string ID unique among its siblings. A different parent can reuse
the same ID. List each entity type once in the bounded context and set
its parentAggregateId to the root. Use each entity type at a single field
path. Value records can appear on multiple sibling paths. Aggregate references
are restricted to root fields. Data must be unclassified.

The compiler rejects cycles, paths beyond six structured fields and shapes
exceeding 256 expanded nested fields. Every occurrence of a reused record
counts toward that budget. This is a schema limit. Deployment body limits
still apply to the actual payload. The contract fingerprint includes the
expanded shape. Review changes and migrate stored images before upgrades.

## Verify

Install the generator and plugin as in the [portable samples](../README.md).
Use Docker, Java 21, Maven, Python 3.12 and the native tools for the selected
profiles. From the repository root run

```sh
sample/portable/deep/verify.sh
# Or select a subset
sample/portable/deep/verify.sh java-quarkus python-fastapi
```

This disposable test uses a public endpoint, the portable saga sample and
synthetic data. Expect the public access and legacy saga warnings. The
runner compares the generated SQL and OpenAPI across profiles. It tests
malformed input at the native HTTP boundary and directly in PostgreSQL 17.
It then retries a write on the next runtime, verifies array order matters,
updates a region, compensates the update and reconstructs the projection
from stored events.
