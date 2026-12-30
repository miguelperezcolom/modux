# Aggregate rules on portable services

An invariant describes a condition that must hold after a successful change.
An order with a nonpositive quantity violates this rule even when its HTTP
request has the correct shape. The generated PostgreSQL command checks the
candidate aggregate before changing state. This keeps a rejected command
from creating a receipt, starting a saga or publishing any events.

## Define the rule

Open the order aggregate in the durable example. Add a required integer
`capacity` to its shared model and example requests. In the aggregate's
invariants, add a condition requiring a positive quantity within capacity.
For example, the following snippet belongs under the aggregate.

```yaml
invariants:
  - id: capacity-check
    name: WithinCapacity
    conditions:
      - id: bounds
        expression: "quantity > 0 and quantity <= capacity"
      - id: excluded
        expression: "quantity != 13"
```

All conditions must hold. The second condition demonstrates a separate
exclusion. This example compares two values in the submitted state. For
authoritative stock limits held by another service, obtain a reservation
from that service before confirming the order.

The portable subset uses the existing comparison language.

- Start with a required integer field. Compare it to another required integer
  field or a signed 32-bit decimal integer literal without leading zeros.
  The compiler also accepts the integer protocol field `expectedVersion`.
  Keep business conditions on domain fields and let optimistic locking check the version.
- Use `=`, `==`, `!=`, `<>`, `<`, `<=`, `>` or `>=`. Join comparisons
  with `and` or `&&`, up to 64 comparisons per aggregate and 4096 characters
  per expression. The declarative subset excludes custom hooks, parentheses,
  OR, functions, arithmetic, other types and references outside this model.
  Unsupported combinations block generation before writing service files.
- The generator validates field names, types and operators and compiles
  normalized checks into `durable.sql`. The OpenAPI extension
  `x-modux-durable.invariants` includes the checks. Use only public rules
  and unclassified values. Rule descriptions and error messages stay out of
  SQL and receipts.
- Adding or changing a comparison changes the protocol fingerprint. Review
  existing state and retained history before migrating. Reordering conditions,
  repeating one or changing equivalent operator spelling preserves the
  fingerprint. Models without rules keep their original protocol.

## Handle responses

A shape-valid command that violates a rule returns HTTP 200 with
`{"id":"one","version":0,"status":"invalid"}`. Zero indicates a refusal
and does not report the aggregate's current version. Correct the request.
The same key remains available because the refused attempt stored nothing.

A retry of a previously accepted command returns its original receipt.
Reusing that key for a different well-formed payload returns `conflict`
before evaluating the new candidate. Existing malformed-input and tenant
checks still apply first. Compensating a write restores the previous state
or a creation tombstone.

## Reproduce the checks

Install the generator and Maven plugin from the same revision as in
[portable-invariants.yml](../../../.github/workflows/portable-invariants.yml).
Use local Docker at `/var/run/docker.sock`, JDK 21, Maven, Python 3.12 with
venv, Node 22+ with npm, .NET 10 and Rust stable. From the repository root run

```sh
sample/portable/invariants/verify.sh
# Focus on two generated adapters
sample/portable/invariants/verify.sh python-fastapi typescript-fastify
```

The test derives its fixture from the existing public and
[tenant-bound models](../durable/TENANTS.md). It exercises a public
current-state aggregate and a JWT-protected event-sourced aggregate with
snapshots in a dedicated database. It compares all generated contracts,
submits requests over HTTP and directly through PostgreSQL, checks that
rejections leave the state, saga and outbox untouched, then verifies
retries, compensation and projection recovery. All data is synthetic.
