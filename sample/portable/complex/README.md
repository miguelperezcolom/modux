# Order lines, shipping and a registered customer

This is a synthetic, public PostgreSQL 17 example. Use a disposable database.
Install the generator and Maven plugin from this checkout as described in
[portable samples](../README.md), then run from the repository root:

```sh
sample/portable/complex/verify.sh
# Faster feedback with a subset
sample/portable/complex/verify.sh python-fastapi rust-axum
```

The runner uses Docker, JDK 21, Maven, Python 3.12 and the native build tools
for the selected profiles. Set MODUX_TEST_VERSION to test a different locally
installed plugin version. Using a released plugin that predates this model will fail.
The runner creates a separate project per runtime, builds and runs the untouched scaffold (501 without writes), regenerates, compares
the contracts and builds the Orders applications. It seeds Customers using
the generated customer SQL functions. It does not start a Customers HTTP server.
Only the runner inserts test-only failure switches in the handwritten code.

## Try the business rule yourself

Copy this YAML and the parent pom.xml into an empty directory. Run
`mvn -N modux:validate modux:generate` with the matching plugin. The public access
and legacy saga warnings are expected for this example. Look at
`generated/orders/openapi.json` and the stub in
`generated/orders/orders-custom/java-quarkus/app/rules/PlaceOrderRules.java`.
Replace the body of check with the following code and regenerate.

```java
if (!"line-total".equals(ruleId)) return null;
long total = 0;
for (var line : candidate.path("lines")) {
    int units = line.path("quantity").asInt();
    if (units <= 0) return false;
    total += units;
}
return total == candidate.path("quantity").asInt();
```

The accumulator is wider than a line quantity. Even 100 maximum int32 values
cannot wrap back to a small positive total. See [the runner](verify_complex.py)
for the corresponding native implementations. Keep these files in source control.

Install the customer and order durable.sql files in that order, each in a
transaction. Follow the [durable service setup](../../../doc/src/content/docs/manual/portable-runtime-parity.md#generated-postgresql-commands). In a
test database create a customer with the command below. Supply the fingerprint
from the customer operation's x-modux-durable.contract as a psql variable.

```sql
SELECT mx_customers.submit(
  '{"id":"c1","commandId":"register1","expectedVersion":0,"creditLimit":100,"label":"Demo"}',
  :'customer_contract');
SELECT mx_customers.resolve('register1', true);
```

After the customer is committed, send this body to POST /v1/orders.

```json
{
  "id": "o1", "commandId": "buy1", "expectedVersion": 0,
  "customerId": "c1", "quantity": 3, "label": "Demo",
  "shipping": {"city": "Palma", "postalCode": "07001"},
  "lines": [
    {"id": "z", "sku": "Coffee", "quantity": 2},
    {"id": "a", "sku": "Tea", "quantity": 1}
  ]
}
```

Expect an accepted receipt at version 1. Submit it unchanged to recover that
receipt. Reversing the array with the same key yields conflict. Resolve buy1
before another write. With a fresh key and expectedVersion 1, set quantity to
4 while retaining the two lines. The service returns 422 without a new event.

See the [portable manual](../../../doc/src/content/docs/manual/portable-runtime-parity.md)
for operational limits, migration and the trusted application boundary.

## STRIDE review

Untrusted HTTP JSON enters a generated adapter. It checks structure, then passes
a candidate to trusted application code. The adapter supplies a decision to
PostgreSQL, where the generated function checks the durable receipt and inputs
and reads a second schema within the same trust boundary. Model IDs and names
are checked during generation. The request cannot select a schema or rule ID.
Only deploy reviewed rule code. Do not mix independent trust domains.

| Threat | Control and evidence | Operator responsibility |
| --- | --- | --- |
| Spoofing | Public fixture has no caller identity. Protected deployments use the existing [tenant checks](../durable/TENANTS.md). | Supply caller authentication and authorize access to the referenced resource. Existence alone does not grant access. |
| Tampering | Strict nested validation, immutable receipt payload comparison and target locks. See verify_complex.py and PortableNestedSqlTest. | Review migrations and protect the database connection. |
| Repudiation | Command ID and event versions track accepted changes across retries. | Audit authenticated actors, rule revisions and rejected requests separately. |
| Information disclosure | PortableStructureTest rejects classified fields. The runner checks sanitized rule failures. | Avoid sensitive inputs. Limit schema visibility and review application logs. |
| Denial of service | One level, 100 children per collection, 64 custom conditions, tested shape limits. | Bound body sizes, statement time and rule cost. A blocking callback can stall a request. |
| Elevation of privilege | Only the trusted application supplies the decision. Missing implementations fail closed. | Restrict schema use and execution to trusted service roles. Retire obsolete submit functions. A database writer is trusted and could bypass application checks. |
