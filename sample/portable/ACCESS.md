# Local gateway permission checks

The experimental `python-fastapi` and `typescript-fastify` targets understand one explicit Modux Access rule per protected operation. The default sample remains public. To protect a POST operation that creates a resource in the store specified by its required string input `store`, use the following fields on that use case.

```yaml
exposedAsRest: true
publicAccess: false
allowedScopes: ["modux-access:sales:orders.create:store"]
```

The four parts are the reserved prefix, a permission context, an active permission name and an input field name. Set the last part to `*` to require a global grant. This is a Modux Access convention in the portable planner. It does not interpret OAuth scopes as grants. The planner rejects combinations with public access, roles, multiple permissions or unsupported profiles. It also rejects scope fields that are missing or have a non-string type.

The field must identify the actual target of the operation. For existing orders, constrain the lookup and update to the authorized store in the same transaction. The generated guard cannot establish that an arbitrary order ID belongs to a caller-supplied store.

## Runtime configuration

Set the following environment variables before starting the generated service. Both implementations load the public key and permission catalog locally at startup.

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

## Run the same decisions on both servers

With the candidate Maven artifacts installed and Node 24 available, run from the repository root

```sh
python3.12 -m venv .venv-access
.venv-access/bin/python -m pip install 'PyJWT[crypto]==2.15.1'
.venv-access/bin/python sample/portable/verify_access.py
```

Leave `PORTABLE_PYTHON` unset to let the runner install the generated service requirements. The script creates an ephemeral signer, uses the same signed fixtures on both servers and checks a scoped mapping plus a global-only custom hook. The pending hook returns 501 after authorization. The fixture uses the existing sales catalog where bit 2 means `orders.cancel`. It performs no actual cancellation and contacts no identity provider.
