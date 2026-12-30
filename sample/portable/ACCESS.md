# Local gateway permission checks

All six experimental portable profiles support one explicit Modux Access rule per protected stateless operation. Build the generator and Maven plugin from the same revision containing the native guards. The 0.8.7 release predates this extension. For durable PostgreSQL commands use the [database-per-tenant variant](durable/TENANTS.md). Both durable examples require unclassified data. The default sample remains public. To protect a POST operation that creates a resource in the store specified by its required string input `store`, use the following fields on that use case.

```yaml
exposedAsRest: true
publicAccess: false
allowedScopes: ["modux-access:sales:orders.create:store"]
```

The four parts are the reserved prefix, a permission context, an active permission name and an input field name. Set the last part to `*` to require a global grant. This is a Modux Access convention in the portable planner. It does not interpret OAuth scopes as grants. The planner rejects combinations with public access, roles, multiple permissions or unsupported profiles. It also rejects scope fields that are missing or have a non-string type.

The field must identify the actual target of the operation. For existing orders, constrain the lookup and update to the authorized store in the same transaction. The generated guard cannot establish that an arbitrary order ID belongs to a caller-supplied store.

## Set a rule in the IntelliJ editor

1. In the service's **All fields** tab, choose `java-quarkus`, `java-micronaut`, `csharp-aspnetcore`, `rust-axum`, `python-fastapi` or `typescript-fastify` as the **Target profile**.
2. Select a use case and open **Main**. Enable **REST**. The **Modux Access** section appears under the endpoint.
3. Enter a **Permission context** such as `sales` and a **Permission** such as `orders.create`. Suggestions come from rules in this model. Use names from your deployed gateway catalog. The editor does not connect to it.
4. Choose **Global grant only** or a **Scope** input field. To offer `store` in the list, open the input model and give that string field the **NotBlank** validation. Leave the separate **Required** checkbox alone because it adds `NotNull`, which this profile rejects on strings.
5. Click **Require permission**, or **Replace permission rule** to change an existing one. Save the project. Verify the operation's `x-modux-access` and gateway security entry in the generated OpenAPI file.

The editor protects the operation in one command. It never automatically switches a missing field to global or makes the endpoint public. A rule change can alter who has access. Review the current rule before replacing it. Existing role policies, unrelated scopes, multiple rules and conflicting public settings stay intact and are read-only here.

### Reproduce the visual test

After installing this branch's Maven artifacts, run in `editor/` with Chrome available:

```sh
MODUX_VERIFY_GENERATOR=1 npm run e2e -- access.e2e.ts
```

The test starts with an empty IDE harness. It creates a project, context, service, use case, fields and rules using editor controls. It exports the two saved models to `e2e/.out/access-global` and `e2e/.out/access`. With the flag set, Maven generates both services and the test checks their OpenAPI documents. The sample POM supplies the Maven plugin. No sample model is loaded.

## Runtime configuration

Set the following environment variables before starting the generated service. All six implementations load the public key and permission catalog locally at startup.

| Variable | Value |
| --- | --- |
| `MODUX_ISSUER` | Internal gateway issuer, for example `https://gateway.example.test` |
| `MODUX_AUDIENCE` | Audience of this service, for example `sales` |
| `MODUX_PUBLIC_KEY` | Path to the gateway RSA public key in SPKI PEM format, at least 2048 bits |
| `MODUX_PERMISSIONS` | Path to the same append-only catalog used by Modux Access |

Keep signing keys at the gateway. Deploy a new catalog and restart the workers before introducing new permissions. Preserve retired positions as nulls. The following example assigns creation to bit 2.

```json
{"sales":{"v":2,"bits":["orders.view",null,"orders.create"]}}
```

A gateway token can carry this claim.

```json
{"perm":{"sales":{"v":2,"*":"AQ","store:palma":"BA"}}}
```

The user can view orders globally and create in Palma. A creation request for Madrid returns 403. The guard checks a positive grant version and resolves names against the local catalog. It combines global grants with the exact selected scope. The field value must have the form `store:palma`. A literal wildcard in that field is invalid. The example uses unpadded base64url and counts bits from the least significant bit of the first byte.

Each guard verifies the bearer JWT locally using RS256, issuer, audience, expiry and subject. It performs no permission API or database lookup. Existing tokens keep their snapshot until expiry. Key rotation requires a coordinated restart. The implementation uses one public key per process.

On a valid request body, missing or invalid authentication returns 401 with a Bearer challenge. Missing grants return 403. Body validation can return 400 before the guard runs. The generated `openapi.json` declares bearer security and `x-modux-access` per operation.

## Run the same decisions on all six services

With the candidate Maven artifacts installed and JDK 21, Maven, .NET 10, Rust stable with Cargo, Python 3.12 and Node 24 available, run from the repository root

```sh
python3.12 -m venv .venv-access
.venv-access/bin/python -m pip install 'PyJWT[crypto]==2.15.1'
.venv-access/bin/python sample/portable/verify_access.py
```

Leave `PORTABLE_PYTHON` unset to let the runner install the generated service requirements. The script creates an ephemeral signer, uses the same signed fixtures on all six services and checks a scoped mapping plus a global-only custom hook. The pending hook returns 501 after authorization. The fixture uses the existing sales catalog where bit 2 means `orders.cancel`. It performs no actual cancellation and contacts no identity provider.

To check just one runtime, append its profile name to the command. Each service runs on a temporary loopback port. The shared matrix covers scalar and list audiences, validity times, key selection, global and exact scope grants, retired permission positions and malformed bitmaps. Keep the system clock synchronized.
