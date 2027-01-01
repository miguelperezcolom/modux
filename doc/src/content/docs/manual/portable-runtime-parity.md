---
title: Portable Runtime Parity
description: Choose an experimental HTTP runtime, reproduce the shared contract tests, and distinguish generated behavior from sample code.
---

Can a caller send the same request after you switch a service from Quarkus to FastAPI?
For the two operations in the portable sample, the tests compare the response status,
JSON values and generated OpenAPI contract. **Parity applies only to the behavior
exercised by those tests.** Spring Boot remains the default for the wider Modux model.

:::caution[Experimental profiles]
These profiles are experimental and can change between releases. They need modux 0.8.1 or later.
The evidence below comes from a combined local run.
:::

## Compare against generated Spring Boot

Run `python3 sample/portable/verify.py` from the repository root after installing
both candidate Maven artifacts. The suite generates the same sample on
`java-spring-boot`, builds its app, messages module and custom module, then
starts it on loopback with an ephemeral port. **Both comparisons activate
`local,modux-strict-json`.** The default Spring configuration can accept extra
properties or convert a numeric string like `"1"` to an integer.
The `local` profile uses H2 and
disables external consumers. The optional `modux-strict-json` profile rejects
unknown JSON properties and scalar conversions such as a numeric string for
an integer. Enable it with `--spring.profiles.active=modux-strict-json` on a
generated service that already has compatible clients. Combine it with
`local` only for local testing. This is a service-wide Jackson configuration.
Check every API and any other consumers of that mapper before switching it on.

The runner checks the Spring responses against independent expectations and
then replays the same requests against the portable backends. It changes the
model mapping and supplies a developer-owned greeting implementation before
regenerating. The 38 reference cases compare HTTP status and successful JSON
bodies across both builds, including required fields, integer bounds, false,
zero, Unicode and malformed values. Error documents, pending hooks, all Unicode
blank classifications and deployment infrastructure are outside this comparison.
The separate PostgreSQL tests compare the six experimental runtimes with each other.

## Choose a service profile

Set `targetProfile` on a [service](/manual/services/#generation-target). Its
`moduleIds` share that choice. To put two modules on different runtimes, deploy
them in separate services. An omitted profile selects `java-spring-boot`.

| Profile | Generated HTTP application | Public POST | Scoped Modux Access | Handwritten retry sample |
| --- | --- | --- | --- | --- |
| `java-quarkus` | Java with Quarkus | Yes | Yes | Untested |
| `java-micronaut` | Java with Micronaut | Yes | Yes | Untested |
| `csharp-aspnetcore` | C# with ASP.NET Core | Yes | Yes | Untested |
| `rust-axum` | Rust with Axum | Yes | Yes | Untested |
| `python-fastapi` | Python with FastAPI | Yes | Yes | Handwritten hook |
| `typescript-fastify` | TypeScript with Fastify | Yes | Yes | Handwritten hook |

Choose a portable profile for a standalone HTTP service with simple request and
response models or the [generated PostgreSQL command](#generated-postgresql-commands) below.
For other designs keep services that need generated aggregates, database migrations,
outbox infrastructure, messaging, projections, workflows or UI shells on a backend
that supports those capabilities. The examples below use YAML files and the Maven plugin.

## Generated PostgreSQL commands

Use a checkout containing the [durable example](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/durable).
*Since 0.8.8.* All six experimental profiles generate a native
HTTP adapter, the same OpenAPI contract and the same PostgreSQL 17 functions. The adapter
calls one function in a transaction. Changing the runtime leaves the data in place.
This is a public, single-tenant exercise for synthetic data on loopback. Keep protected
operations on a backend that supports their policies.

### Enforce aggregate invariants

An HTTP request can be valid JSON and still describe an impossible state.
Define conditions on the aggregate, for example `quantity > 0 and quantity <= capacity`.
The portable compiler checks the expression against the model and generates
PostgreSQL comparisons before a new write. The subset accepts up to 64 comparisons
of required integer fields to integer fields or int32 literals, joined by AND.
The [invariant example](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/invariants)
tests rejected commands, receipts, compensation and projection recovery. A
rejection returns `invalid` without writing an event or consuming the command key.
Changing a rule changes the protocol fingerprint. Review the migration first.

### Model owned lines and customer references

*Development branch.* Use the [complex order sample](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/complex)
to distinguish three kinds of relationship. A delivery address has value
semantics. A line has an identity within its order. A customer exists independently
and can be referenced by many orders. These choices determine which changes
must commit together.

| Field | Model declaration | Behavior on a new order |
| --- | --- | --- |
| shipping | Required model-backed RECORD via valueObjectId | Replace the whole address |
| lines | collection and entityId, with isCollection and parentAggregateId on OrderLine | Replace 1–100 ordered lines with unique string IDs of up to 256 characters |
| customerId | Required string with referenceAggregateId | Check that the independent customer has committed and has no pending edit |

List the children and value objects in the bounded context. Give each child a
required string field named `id`. Set basicType to false on the two structured
fields. Use required unclassified scalar leaves. Portable services accept up to six
structured levels per path and 256 expanded nested fields. The compiler rejects
deeper nesting, child-level invariant declarations, indirect references and cycles.
The HTTP schema exposes the collection key and target aggregate as
`x-modux-key` and `x-modux-reference`. The ID uniqueness check also runs in code.

A POST replaces the complete aggregate under one expectedVersion. Reordering
lines changes the command. Compensation restores the previous document,
including the original order of its lines. There is no child table, cascade,
separate endpoint for line edits or automatic join to the customer.
The aggregate, its events and its projection all carry the complete image.
Keep personal data out of this example. The synthetic address has no recipient.

### Navigate a six-level order

Open an aggregate or its use case in the visual editor. Under **All fields**
expand **Relationships**. Follow a target to its definition. A path such as
`lines[].allocations[].parcel.lots[].origin.region` combines collections with
records. A reference ends the path because the referenced aggregate owns its
own state. Missing definitions and cycles are marked. The preview has its
own display budget. Generation enforces the portable limits.

1. In the bounded context add Line, Allocation and Lot as collection entities
   with the order as parent. Give each a model with a required string ID.
2. On the command model add a collection field for Line. In Line's model
   select Allocation as a collection. In Allocation select a Parcel record.
3. Give Parcel a collection of Lot. Add the Origin record to Lot and Region
   to Origin. Register each value object with the bounded context. Each
   collection accepts 1–100 elements with distinct IDs **within that parent**.
4. Generate and inspect the nested request in `orders/openapi.json`. Set an
   HTTP body limit appropriate to your workload. Per-list limits multiply.
   A depth bound alone cannot limit the size of the submitted document.

The [connected orders model](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/connected-orders)
includes a native invariant that rejects zero units in **any** lot. Run
`sample/portable/connected-orders/verify.sh` after installing the generator
and plugin from the same revision. The test uses two independent PostgreSQL
17 servers, generated SQL for Customers and six live HTTP implementations of Orders.

### Correct one child by ID

On the durable REST use case, enable **Child edits** in **All fields**
(`childEdits: true`). Regenerate, review the storage migration and use the
new PATCH operation on the POST path. The permission and tenant scope are
the same as for POST. Keep the option off for creation-only endpoints.

Suppose two lines have a lot called l1. To correct only the one under line z,
send the following body to `PATCH /v1/orders`:

```json
{
  "id": "order1", "commandId": "correct-lot", "expectedVersion": 1,
  "edits": [{
    "op": "update",
    "path": ["lines", "z", "allocations", "s1", "parcel", "lots"],
    "id": "l1", "values": {"units": 2}
  }]
}
```

Each path ends at a collection. At each array boundary use the existing
parent's ID. This remains stable if another command changes the order of the
array. The aggregate version still protects against conflicting writes.
Use **add** with all fields except the ID, **update** with changed fields
only, or **remove** without values. An update can replace a child record in full if it contains no arrays.
Use POST to replace a root record such as shipping or a record containing
collections. Address the nested collections themselves by path. Use the optional root `changes` object for coupled
scalars such as the order total. Include the tenant for isolated deployments.

One batch accepts 1–100 edits. Duplicate or overlapping targets invalidate
the entire batch. The service validates the complete candidate and applies
all rules before accepting a new version. Read the receipt even for HTTP 200.
Retry an uncertain result with the identical command ID and payload. After a
version conflict, refresh the state and submit the revised intent with a new
key. POST and PATCH share the command key space. A successful edit still
writes complete event images and participates in the compensating saga.
Keep `child_edits` alongside the original receipts for replay and recovery.
See the [edit protocol](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/patch).

### Reference a customer on a separate database

Choose the consistency requirement before picking a deployment. If the
customer must be locked until the order commits, keep the same-database
reference or design a reservation workflow with compensation. If the
warehouse can accept a bounded delay, set **Reference max age seconds**
on the customer ID field alongside **Reference aggregate**. The allowed
range is 1–3600 seconds. Leaving it empty retains the local check.

For example, set `referenceMaxAgeSeconds: 60`. Generate both services together
and install each SQL script on its own PostgreSQL primary. Schedule the
generated `orders/sync_references.py mx_customers` with dedicated database
roles and the connection settings in the
[operations guide](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/remote).
Run an initial refresh before accepting orders. Start with a ten-second
schedule and monitor refresh duration and observation age. Retain the source
outbox entries needed to reconstruct the latest state of every key.

The worker publishes a complete observation and its timestamp atomically.
A stopped worker leaves the prior observation in place. A customer change
can therefore remain invisible until the next successful refresh. Once the
observation expires, new orders and edits requiring that reference return
`invalid` without consuming the key. An already committed retry retains its
receipt. The worker does not provide distributed transactions or permission
to access the customer.

### Implement a rule that spans lines

A positive total alone permits a negative line to offset another line. In the
order invariant, retain the declarative `quantity > 0` and add a condition
with `id: line-total`, `custom: true`, a description and no executable expression.
On generation, open the operation's file under `orders-custom` in the generated
Orders service. Edit the native rules file for each target you ship. The
generator preserves existing files. For Python the implementation can be:

```python
def check(rule_id: str, candidate: dict) -> bool | None:
    if rule_id != "line-total":
        return None
    units = [line["quantity"] for line in candidate["lines"]]
    return all(q > 0 for q in units) and sum(units) == candidate["quantity"]
```

Use a wide accumulator in fixed-width languages. A rule only validates a
candidate. Keep it deterministic, bounded and free of side effects, including
network and database calls. It may run again on retry. For a new command,
a negative decision returns 422, a missing implementation 501 and an ordinary
rule exception 500. Invalid structure returns 400. A failed declarative check
or unresolved reference yields an HTTP 200 receipt with status `invalid`.
This status does not distinguish an absent customer from a pending edit.
Resolve the cause before trying again. An accepted command retried unchanged
retains its receipt even when the current rule would reject it. Replaying a
projection does not execute today's rules.

Run `sample/portable/complex/verify.sh` after installing the generator and plugin.
This checks the six portable runtimes against each other on temporary PostgreSQL
17, including a restart with stricter policy. It tests Orders over HTTP and
Customers through generated SQL. It does not certify Spring Boot parity,
arbitrary object graphs, or automatic Evolve scenarios for this two-service model.

### Deploy related aggregates safely

Deploy Customers first. Use one project and tenancy strategy. For local
references share one trusted PostgreSQL database per deployment
(or per tenant). Use READ COMMITTED and the generated mutation functions.
A current-state reference locks the customer row FOR SHARE. This requires
read access and UPDATE privilege on at least one column. An event-sourced
reference takes the stream lock and rehydrates from history. These checks
establish validity at write time. For independent databases choose the bounded observation above or a workflow
with explicit outcomes and compensation.

Only a trusted service may supply the decision to `submit_checked` or
`submit_edit`. The `prepare_edit` function returns the full candidate.
Restrict schema and function access to the intended service principals. Never expose
these functions as client APIs. Shape and rule declaration changes affect
the contract fingerprint, even when reordering structured fields or editing
a custom condition description. Enabling or disabling child edits also changes
the fingerprint. The generated installation script refuses an incompatible
contract. Stop old writers before migration. Never run old and new writers
against the same changed schema. Plan an explicit migration of stored images,
receipts and history before switching versions. Retire the obsolete
`submit(jsonb,text)` path when moving to checked commands and verify grants
before reopening writes. Native implementation edits alone do not change the
fingerprint. Review and test them like any business policy release.

### Isolate tenant writes

The protected [database-per-tenant example](https://github.com/miguelperezcolom/modux/blob/main/sample/portable/durable/TENANTS.md)
deploys one instance per tenant. Each instance has a fixed PostgreSQL database.
A signed `tenantId`, the `tenant` request scope and a local Modux Access
permission must all match before a write. Test it with
`sample/portable/durable/verify.sh --tenants`. The two example deployments reuse
the same order ID and idempotency key and reach different saga outcomes.
The default public example below keeps tenancy disabled.

### Model the consistency boundary

Start with the invariant that an order may have **one pending reservation**. Its
aggregate owns the current version and pending command. A command ID identifies a
single attempt even if its HTTP response is lost. A separate read model can lag.
The durable saga records the decision still needed from a participant.

1. In a single project choose tenancy `NONE` and JSON events. Choose a portable
   service profile, PostgreSQL and outbox enabled. Use one module with one public
   REST POST. Keep the operation free of classified data, UI and authorization rules.
2. Use a string aggregate ID, optimistic locking and `STORED_PROCEDURE`. For this first example share a flat
   model between the aggregate, command input, events and read model. Require
   `id` and `commandId` as nonblank strings of at most 256 characters and
   `expectedVersion` as an integer from 0 to 2147483645. The upper bound leaves
   room for the write and a compensation. Add required business fields such as
   quantity and label. Set idempotency on `commandId`. Return exactly
   `id` (string), `version` (integer) and `status` (string).
3. Add `SaveAggregate` then `PublishDomainEvent`. Name four replayable events
   with distinct PascalCase names and a common positive schema version. In this
   example they mean saved, reservation requested, completed and compensated.
4. Trigger a persistent Saga on saved. Give it three publish steps in request,
   completion and compensation order. Link the request to its compensating step.
   Use an eventual relational read model with a REPLAY projection and two Upsert
   handlers for saved and compensated. Check reports `portable-durable` for this plan.
   The public access and legacy Saga warnings are intentional. The portable protocol
   implements one decision with a local undo. Use Workflow and EventConductor on a
   compatible backend for multi-participant orchestration, timers and retries.

### Run and inspect the transaction

After installing both Maven artifacts from the same revision, copy
`sample/portable/pom.xml` and `sample/portable/durable/model-driven-store.yaml`
to an empty directory. From that directory run `mvn modux:validate modux:generate`.
Use a fresh local PostgreSQL 17 database with READ COMMITTED. Set `PGHOST=127.0.0.1`,
`PGPORT`, `PGUSER`, `PGDATABASE` and `PGPASSWORD` in your environment. Keep
credentials out of the model. Install as the schema owner using one transaction.

```sh
psql -X -1 -v ON_ERROR_STOP=1 -f generated/orders/durable.sql
```

Start the service from `generated/orders` using the command in `generated/README.md`.
In a second terminal send a command.

```sh
curl -sS http://127.0.0.1:18102/v1/orders -H 'Content-Type: application/json' \
  -d '{"id":"one","commandId":"attempt1","expectedVersion":0,"quantity":2,"label":"Coffee"}'
```

| HTTP | Receipt or error | What to do |
| --- | --- | --- |
| 200 | `accepted`, version 1 | The aggregate, pending saga and first two events committed. Wait for the participant. |
| 200 | `pending` | Another command is in flight for this order. Check its outcome first. |
| 200 | `conflict` | Check the version and whether a command ID was reused for a different payload. |
| 200 | `invalid` | Correct a rejected value such as a negative expected version. |
| 400 | Invalid HTTP input | Correct the request shape or field types. PostgreSQL text cannot contain U+0000. |
| 500 or lost response | Unknown outcome | Retry the identical body with the **same command ID**. |

An accepted retry returns the original receipt even after resolution. Query
`sagas` for the business outcome. A new command requires a new key and the current
version. Keep the outbox history and command records for deduplication and recovery.

### Drive the projection and participant

Run the following in psql with the same database. Use one trusted projection worker to avoid
lock-order conflicts between overlapping batches. Have it call
`project_batch` repeatedly in separate short transactions. Each call handles
a batch of up to 1000 unseen events. The search for unseen rows grows with
history. Measure it on representative data before planning higher volumes. Poll again even after an empty batch because event IDs
can commit out of order. An inbox deduplicates deliveries, and aggregate versions
prevent old snapshots from overwriting newer ones.

```sql
SELECT mx_orders.project_batch(100);
SELECT * FROM mx_orders.projection_live;
SELECT command_id, status FROM mx_orders.sagas WHERE status = 'pending';
-- Simulate an explicit reservation refusal.
SELECT mx_orders.resolve('attempt1', false);
SELECT mx_orders.project_batch(100);
SELECT * FROM mx_orders.projection_live;
SELECT version, payload FROM mx_orders.aggregates WHERE id = 'one';
SELECT mx_orders.rebuild();
```

The first query of the live view shows the pending order. Compensation restores
the previous snapshot at a new version. A refused creation leaves a tombstone at
version 2 so that a stale create cannot resurrect it. Repeat with a fresh command
ID, expected version 2 and a successful decision (`true`). The first terminal
decision wins. A timeout alone cannot establish that the participant rejected a
request. Reconcile any unknown outcome with that participant using the command ID.
External delivery and remote side effects remain the participant's responsibility.

`rebuild()` temporarily serializes projection delivery and replays the outbox.
Drain new events after it returns. Reapplying the same script preserves history.
The fingerprint in `x-modux-durable` binds the generated adapter to the stored
protocol. Plan a reviewed data migration if the payload or event vocabulary
changes. A different service slug selects another schema. No automatic history
migration, broker, background dispatcher, failover or production credentials are provisioned.

### Verify runtime changes

From the repository root run `sample/portable/durable/verify.sh` with Docker,
JDK 21, Maven, Python 3.12 with venv, Node 22+ with npm, .NET 10 and Rust stable.
The test builds every service, compares SQL and OpenAPI, forces failures before
and after commit, retries across restarted runtimes, races commands, compensates
changes and rebuilds the projection after interrupted and out-of-order delivery.
To focus on two profiles, pass `python-fastapi typescript-fastify` as arguments.

### Trace a failed reservation across runtimes

The following exercises use the same order contract with different failure points.
Run them independently with synthetic data. Each README lists the required tools.

1. [Rehydrate an aggregate](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/history)
   from versioned full-state events. Compare checkpoint recovery and full replay.
2. [Deliver through Kafka](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/relay)
   and interrupt delivery after the producer acknowledgement and after the
   consumer transaction. Check the inbox and projection for duplicate effects.
3. [Resume an EventConductor workflow](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/flows)
   with a payment decision after a coordinator restart. A refusal reverses the
   synthetic invoice before releasing inventory.
4. [Restore a logical backup](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/restore)
   with pending work in a second database. Retry an acknowledged command from
   a different runtime and check that new writes can continue.

These tests use shared infrastructure. They do not establish online failover,
general orchestration support or equivalence with every Spring Boot module.

## Run portable checks from Evolve

:::note[Availability]
For the six profiles in this guide use version 0.8.8 or later. In 0.8.7 Evolve
runs for Spring Boot and blocks portable service tests. If building from source,
install both the generator and the Maven plugin from the same revision.
:::

A project may contain several portable services using different profiles. Keep Spring Boot in a separate project for this workflow. Mixed generation
only supports source output and cannot supply a full Evolve run.

### Specify an independent answer

Give each POST operation a scenario. In the use case, set the input values
in **when** and the expected response in **result**. Include every field by name.
Use strings for the model values. The verifier sends typed JSON based on the input
model and interprets the expected values using the output model.

For example, add this list under the FormatItem use case in the portable sample.

```yaml
scenarios:
  - id: empty-stock
    name: Keep zero and false
    when: {label: "Café", count: "0", active: "false"}
    result: {title: "Item: Café!", total: "0", enabled: "false"}
```

Include a second scenario under Greet and implement its hook in the active custom
directory. For input `{name: "Ada"}`, require `{message: "Hello Ada"}`. Leaving the
scaffold untouched makes that scenario fail with HTTP 501. A hook returning HTTP
200 with the wrong greeting also fails. Choose the expected results from the
business rule independently of the mapping or implementation.

Use synthetic data. Integers must be canonical signed 32-bit values and booleans
must be `true` or `false`. A description can accompany a complete example.
Text alone, given/then facts and context BDD block advanced verification.

### Verify Modux Access locally

For protected portable operations, keep the generated authorization
guard enabled. An operation with `allowedScopes: ["modux-access:sales:orders.cancel:store"]`
needs a concrete scenario value such as `store:palma` in the input field named
`store`. A global rule names `*` in the rule itself. Never put a wildcard in the
request field.

Each temporary service gets a fresh test identity, public key and permission catalog.
The signing key stays in the Maven process. For each protected example Evolve
requires HTTP 401 without a token, 403 with a valid identity lacking the applicable
grant, then 200 and the exact expected answer with the appropriate permission.
For one denial the permission applies only in another scope. For the other,
the scope matches but only a different permission is granted. A scoped permission alone
must also fail when the operation requires a global grant.
These checks exercise local enforcement. They do not test a live issuer, deployed
gateway, production key rotation or the actual permission assignments of a user.

### Run and interpret the checks

From the editor, choose **Evolve**, preview the impact and select **Apply, save and
verify**. From the trusted Maven module, use one of these commands.

```sh
mvn -N modux:evolve -Dmodux.evolve.level=LOCAL
mvn -N modux:evolve -Dmodux.evolve.level=COORDINATED
mvn -N modux:evolve -Dmodux.evolve.level=CRITICAL
```

1. **LOCAL** refreshes source, OpenAPI and the release catalog without starting a service.
2. **COORDINATED** also compares the [released catalog](/manual/change-management/),
   builds each service in a fresh directory, starts it on a temporary loopback
   port and runs its scenarios. Every route needs a complete example because
   these services have no separate generated Spring test suite. Each successful
   response must be HTTP 200 with exactly the expected JSON fields, types and values.
3. **CRITICAL** also sends an empty object to each route and requires HTTP 400.
   Every use case needs coverage and accepted breaking changes need rollout records.

Check the exit code and the **tests** and **changes** steps in the new
`target/modux-evolve.json`. A passing test run can coexist with a blocked release
comparison. For example, changing a route in the model also moves the scenario
request to the new route. Existing clients still depend on the released path.
Review the change with the consumer before accepting it. A run never publishes
a baseline or deploys the service.

### Prepare the build environment

Use macOS or Linux with JDK 21 and Maven for the goal, plus the service's own toolchain on the IDE
or terminal PATH. Quarkus and Micronaut use Maven, ASP.NET Core requires .NET 10,
Axum uses Cargo, Fastify needs Node and npm, and FastAPI requires Python with
venv and pip. Set `PORTABLE_PYTHON` to an absolute interpreter path if needed.
Keep virtual environments with symbolic links outside the generated tree.
Child processes start with a limited environment. They do not inherit Maven CLI
arguments, proxy variables or credentials from the launching shell. Configure
mirrors in the tool's own settings. For offline Maven runs, prepare dependencies in advance. For Python, point
`PIP_FIND_LINKS` at an absolute local wheel directory.

For the generated PostgreSQL command, COORDINATED and CRITICAL require Docker
on `unix:///var/run/docker.sock` and a locally cached `postgres:17` image. Prepare
it with `docker pull postgres:17` before going offline. Evolve checks that the
manifest and OpenAPI agree, stages `durable.sql` and installs it in one transaction
on a disposable database per service. Scenarios in the same service share state
in model order. Use distinct command IDs for distinct writes. The verifier
uses new credentials and a temporary loopback port. Remote Docker contexts and
the application's database settings are ignored. Run
`sample/portable/durable/evolve.sh` to exercise CRITICAL on all six runtimes
with synthetic baselines in temporary directories. The independent `verify.sh`
suite checks the actual events, recovery and replay.

Evolve stages generated build files, the active custom tree and supported lock
files. Keep helpers in that tree. It runs build tools and developer code under
your account. A temporary directory is not a sandbox. Use a disposable environment
without production access and avoid concurrent edits. The verifier does not
reuse earlier binaries or execute pending AI proposals. Portable evidence belongs
to this Evolve run. The standalone `modux:test-report` goal still reads Spring
test results only.

## Check implementation readiness

Run **Check** before generation. For each portable service, `portable-capabilities`
describes the generated HTTP layer and the limits on persistence, migrations and
outbox delivery. Each operation reports its route and whether it is public or
uses generated scoped authorization.

- `portable-durable` identifies the generated PostgreSQL protocol.
- `portable-mapping` identifies generated model mappings.
- `portable-hook` points to the developer-owned file. A fresh hook produces HTTP
  501. Check reads the model only, so the notice remains after you implement the
  hook. Run the endpoint tests to verify the behavior.
- `portable-unsupported` reports the first blocking reason from the generation
  planner for each rejected service. Resolve it and run Check again.
- `portable-unresolved` indicates that Check could not build a plan. Review the
  service references and other diagnostics before generating.

## Run the sample

Use JDK 21 and Maven 3.9 or later. Install the generator and plugin from the same
checkout into the same Maven repository. From the repository root, run

```sh
mvn -B -f model-driven-generator install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
mvn -B -f plugin install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
cd sample/portable
mvn modux:targets -Dmodux.targets.report=target/modux-targets.json
mvn modux:validate
mvn modux:generate
```

The [targets report](/reference/maven-plugin/#goal-targets) lists the selected
profiles and modules. Generation checks whether each operation fits the profile.
The default [sample model](https://github.com/miguelperezcolom/modux/blob/main/sample/portable/model-driven-store.yaml)
uses Quarkus. In `sample/portable/model-driven-store.yaml`, change only the
`demo` service's `targetProfile` to try another row of the table. Regenerate
and run the startup command from `generated/README.md` inside `generated/demo/`.
Stop the previous server
before reusing its port. The sample listens on loopback at port 18101 and accepts
a `PORT` override.

In a second terminal, call the public endpoints.

```sh
curl -i -H 'Content-Type: application/json' \
  -d '{"label":"Coffee","count":2,"active":true}' http://127.0.0.1:18101/v1/format
curl -i -H 'Content-Type: application/json' \
  -d '{"name":"Ana"}' http://127.0.0.1:18101/v1/greet
```

The first call returns 200 with `{"title":"Item: Coffee!","total":2,"enabled":true}`.
On a fresh generation the second returns 501 because the developer has yet to
implement the greeting. Implement and test the hook before deploying that operation.

## Operation contract

A portable operation exposes a versioned REST POST on a literal path. Give it a
unique PascalCase name. For stateless operations use one step. Choose `ApplyModelMapping` to bind each
output to a matching input type, optionally wrapping a single string placeholder
in a template such as `Item: {label}!`. Choose `Custom` for handwritten logic.

- Stateless inputs and outputs are flat JSON objects. Every declared field is required.
  Extra fields, missing values, nulls and wrong input types return 400.
- String inputs require `NotBlank`. The empty string and strings made
  entirely of the 25 Unicode `White_Space` characters fail. For example,
  `{"name":"\u00a0"}` fails. Spaces around a real name survive unchanged.
  Zero-width space U+200B falls outside this property. A visible-text rule
  needs separate business validation.
- Integers and booleans require `NotNull`. Zero and false are valid. Use JSON
  integers between −2,147,483,648 and 2,147,483,647. JavaScript normalizes a
  spelling such as `1.0` to `1`, so avoid depending on the numeric spelling.
- Output strings may be empty. A success body must include exactly the
  declared fields and scalar types.

Inspect `generated/demo/openapi.json` for the static OpenAPI 3.1 contract.
It describes each operation, its required body and response statuses.
The framework's own documentation endpoint may differ.

### Custom responses

All six profiles distinguish three outcomes after the request passes
validation and any access check.

| Hook outcome | HTTP result |
| --- | --- |
| Complete, correctly typed result | 200 with the declared JSON object |
| Entire result is null or None | 501, implementation pending |
| Invalid result or ordinary hook exception | 500 with `{"detail":"Invalid custom response"}` |

A null property inside a result is invalid. The fixed error response excludes the
hook's output and exception text. Server logs can still contain diagnostics.
An abort that kills the process cannot produce this response.

## Regeneration and ownership

Generate the whole project. For a mix of Spring Boot and portable services use
`mvn modux:generate -Dmodux.sourceOnly=true` in a separate output directory.
Portable generation omits the shared Spring deployment stack.

| Location under `generated/` | What happens when you regenerate |
| --- | --- |
| `demo/openapi.json`, entry point, build files and `demo/.modux/portable.json` | Modux regenerates these files from the plan. |
| `demo/.modux/scaffolds/` | Modux refreshes the reference implementation skeletons. |
| `demo/demo-custom/{profile}/` | Modux creates a missing hook once. You own subsequent edits. Axum uses the directory `rust`. |
| `demo/.modux/proposals/{profile}/` | An explicit [AI completion request](/manual/ai-completion/#portable-proposals) can leave a proposal for human review. Generation preserves it. |

Switching profiles selects a different implementation directory. Review each
hook against the current scaffold when the model changes. The test runner
changes the title prefix and implements the greeting in temporary copies,
regenerates twice in separate JVMs and compares the generated manifest and
tracked files byte for byte. It also checks that the hook, developer notes
and review files remain unchanged.

## Scoped permissions

All six portable profiles can verify a Modux Access grant locally for stateless POST operations.
For an operation whose required string input `store` identifies its target,
use these fields on the use case.

```yaml
exposedAsRest: true
publicAccess: false
allowedScopes: ["modux-access:sales:orders.cancel:store"]
```

The four parts identify the convention, permission context, permission name
and input field. The request supplies a value such as `store:palma`. Use a
final `*` in the **model** for a global-only permission. A caller cannot
supply `*` as the field value. The planner rejects unsupported profiles,
multiple rules, role combinations and public operations with scopes.
An ordinary OAuth scope does not grant a Modux permission.

For example, the access test uses a sales catalog with `orders.view` at
position zero, a retired position at one and `orders.cancel` at two. This
fragment of a signed token grants cancellation in Palma.

```json
{"perm":{"sales":{"v":2,"store:palma":"BA"}}}
```

The service looks up the permission name in its local catalog. The first
byte of the decoded grant has bit two set. Keeping retired positions empty
preserves the meaning of older tokens. The fragment above omits the rest of
the JWT and cannot authenticate a request by itself.

The generated service reads `MODUX_ISSUER`, `MODUX_AUDIENCE`, `MODUX_PUBLIC_KEY`
and `MODUX_PERMISSIONS` at startup. The last two point to a gateway public key
and the matching append-only permission catalog. The gateway holds the signing
key. The guard verifies the RS256 signature, issuer, audience, expiry and subject.
It combines global grants with the exact requested scope locally. It makes no permission API call or database
query. A token carries its existing grants until expiry. Key or catalog changes
require coordinated worker restarts. See the [runtime setup and claim format](https://github.com/miguelperezcolom/modux/blob/main/sample/portable/ACCESS.md).

For a well-formed body, a missing or invalid token gives 401. A valid token with
a Palma-only grant passes the check for Palma and gets 403 for Madrid. Body
validation can return 400 first. The protected OpenAPI operation declares
bearer security and `x-modux-access`. The test uses a mapping and a pending
hook. It never cancels a real order.

**Check resource ownership in the application.** When acting on an existing
order, constrain the lookup and update to the authorized store in the same
transaction. The guard alone cannot establish that the submitted order ID
belongs to that store.

## Retrying an order across runtimes

The separate [orders sample](https://github.com/miguelperezcolom/modux/tree/main/sample/portable/orders)
starts one generated FastAPI server and one generated Fastify server against
a shared PostgreSQL 17 database. This public, loopback-only experiment runs
independently of the permission example.

| Supplied by | Responsibility |
| --- | --- |
| Modux generator | HTTP entry points, request validation, OpenAPI documents, build files and initial hook stubs |
| Sample author | `PlaceOrder.py`, `PlaceOrder.ts`, driver setup and the transaction in `schema.sql` |
| Sample consumer | `consumer.sql` reads a durable event by ID and updates its inbox and totals in one transaction |

Send `{"orderId":"one","quantity":1}` to `POST /v1/orders`. A successful
response contains `{"orderId":"one","outcome":"accepted"}`. On retry, keep
the same order ID and quantity even when sending the request to the other server.
Changing the quantity for that ID returns HTTP 200 with outcome `conflict`
and leaves the stored order untouched.

The test forces an outbox write failure and checks that the transaction rolls
back. It then overlaps eight requests for a single order and checks that only
one order and one event commit for that key. After both servers restart, the
test interrupts the consumer before commit, reconnects and redelivers the
events in reverse order. Across the complete run, the expected state is
**three orders, three events, three inbox receipts and six units**.

Both hooks call the same SQL function. The sample demonstrates recovery with
that shared implementation. Generated persistence, broker delivery, database
failover and upgrades remain outside this test.

## Reproduce the checks

After installing the Maven artifacts, run these commands from the repository
root. The full set uses Python 3.12 with virtual environments, Node 24 with
npm, the .NET 10 SDK and stable Rust with Cargo. Ensure `python3` resolves
to Python 3.12. The orders wrapper also uses OpenSSL and Docker to start
a disposable PostgreSQL 17 container.

```sh
python3 sample/portable/verify.py
python3 sample/portable/verify_outputs.py

python3 -m venv .venv-access
.venv-access/bin/python -m pip install 'PyJWT[crypto]==2.15.1'
unset PORTABLE_PYTHON
.venv-access/bin/python sample/portable/verify_access.py

sample/portable/orders/verify.sh
```

| Local verification | Observed result and scope |
| --- | --- |
| Public HTTP and OpenAPI | 206 checks per portable runtime across two builds, including 38 against Spring Boot with `local,modux-strict-json`. The same two sample operations run on six backends. |
| Custom output contract | 47 cases across six runtimes, including pending, valid and defective hooks. The case counts vary because static types exclude some malformed results. |
| Order recovery | FastAPI and Fastify passed the rollback, retry, restart and consumer replay checks on PostgreSQL 17. |
| Modux Access | 27 decisions per server, 162 in total. All six services used the same fixtures, including signed tokens and a missing-token case. |

These counts describe the tested examples. They do not measure feature coverage
of the full Spring Boot generator or certify a deployment for production.

## Episode sources

Each link opens the episode source and capture scripts for review. The scripts
reproduce the English and Spanish editions using the [series tools](https://github.com/miguelperezcolom/modux/tree/main/media/video-series).

| Episode | What the recording demonstrates |
| --- | --- |
| [22 · One HTTP contract on six runtimes](https://github.com/miguelperezcolom/modux/tree/main/media/video-series/episodes/22-portable-http) | Blank inputs and regeneration |
| [23 · Eight requests, one order](https://github.com/miguelperezcolom/modux/tree/main/media/video-series/episodes/23-order-recovery) | Concurrent requests and consumer recovery |
| [24 · When a hook breaks its contract](https://github.com/miguelperezcolom/modux/tree/main/media/video-series/episodes/24-hook-contracts) | Pending, invalid and valid hook responses |
| [25 · Permission checks in Palma and Madrid](https://github.com/miguelperezcolom/modux/tree/main/media/video-series/episodes/25-scoped-access) | Scoped and global grants |
