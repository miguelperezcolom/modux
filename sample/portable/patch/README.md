# Partial child edits

This sample extends the [complex order](../complex/README.md). It requires the
compiler that emits `childEdits: true` in the durable protocol. Enabling edits
is an explicit decision on the owning use case. Existing POST-only models
retain their original HTTP surface and storage contract.

## Try it

Install the matching generator and Maven plugin as in [portable samples](../README.md).
The runner uses disposable orders, customers and PostgreSQL 17 on loopback.
It exercises Orders over HTTP and seeds Customers through its generated SQL.

```sh
sample/portable/patch/verify.sh
sample/portable/patch/verify.sh --history
sample/portable/patch/verify.sh python-fastapi rust-axum
```

For manual generation add `childEdits: true` to PlaceOrder next to
`idempotencyEnabled`. Follow the complex sample through the first order
and resolve buy1 successfully. The order must exist and have no pending saga.
Send this JSON to **PATCH /v1/orders** with Content-Type application/json.

```json
{
  "id": "o1", "commandId": "edit1", "expectedVersion": 1,
  "changes": { "quantity": 4 },
  "edits": [
    { "op": "remove", "path": ["lines"], "id": "z" },
    { "op": "update", "path": ["lines"], "id": "a", "values": { "sku": "Green tea" } },
    { "op": "add", "path": ["lines"], "id": "b", "values": { "sku": "Coffee", "quantity": 3 } }
  ]
}
```

Line a keeps its original quantity of 1 after the first line is removed.
Line b is appended. The native total rule sees 4 units. An accepted receipt
reports version 2. A compensation via `SELECT mx_orders.resolve('edit1', false)`
restores the original two lines and total at version 3. Replaying edit1 returns
the original version 2 receipt. It cannot undo the compensation.

## Edit semantics

- Use 1–100 ordered edits and 1–16 string segments per path. An object segment
  selects a field. In a collection the next segment selects an existing
  child by its string ID. For example, on a model with nested allocations,
  `["lines", "a", "allocations"]` targets the allocations owned by line a.
  The final segment must resolve to a collection. No positional indexes.
- The separate id identifies the child at that path. Add supplies all
  other fields in values. Update supplies only changed fields. A record
  value is replaced in full and an update cannot provide an array, even
  inside a record. Address nested collections separately. Remove omits values.
  A batch cannot target the same child twice or both an ancestor and descendant.
- Optional changes adjusts root scalars in the same version. Identity, tenant,
  version, command ID, records and collections cannot be overridden through it.
  The final state must satisfy the complete model, including minimum sizes,
  native rules, declarative invariants and required references.
- The endpoint uses the same access rule as POST. For an isolated deployment
  include the tenant field and authorize the request for that tenant.
  Submit a positive expectedVersion. Inspect the HTTP 200 receipt for
  accepted, conflict, pending or invalid. Invalid paths and malformed
  edits return invalid. Malformed transport may return 400. A rejected
  native rule returns 422, a missing rule 501 and an ordinary rule failure
  500. On an uncertain outcome retry the exact request with the same key.
  A successfully used command ID is shared between POST and PATCH.
- One batch commits one aggregate version, a pending saga and the normal
  pair of complete events. Partial input reduces wire size. It does not
  produce independent child transactions or delta events.

## Consistency and operations

Install durable.sql as a transaction. The application reads a candidate via
prepare_edit, evaluates native rules on a copy, then calls submit_edit.
The second call rechecks the command key, version and candidate before
entering the existing durable submit function. Any changed state wins the
version race. Rule code must be deterministic and side-effect free. The
database stores accepted edit requests in child_edits in the same transaction
as the command. Keep those rows with the corresponding saga receipts for
recovery. Retain the same safeguards and backups as for the aggregate.

Restrict schema access to the trusted service and maintenance roles.
prepare_edit can read full candidates, and submit_edit trusts the application's
native rule decision. Never expose either directly as a client API. Apply
the [complex sample trust boundary](../complex/README.md#stride-review).
An edit capability change updates the fingerprint. Plan migrations of the
contract, receipts and grants before reopening traffic. Retire obsolete
functions and grants when disabling the capability.
