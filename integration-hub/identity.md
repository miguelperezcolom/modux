# Integration Hub single sign-on

Enable OpenID Connect (OIDC) for all human users of one Hub deployment. A machine still authenticates
with its integration-scoped agent or worker token. Without the top-level `oidc` object, existing
configuration and the demo keep their token-based login.

## Configure a workspace

1. Serve the Hub on a dedicated HTTPS origin through a trusted reverse proxy. Forward the original
   `Origin` header and preserve cookies and `X-Hub-Session`. Keep the Hub listener private. Disable
   cross-origin access, response caching, and logging of query strings, cookies, authorization and
   session headers at every hop. Keep the provider's MFA and unique-person enrollment policies enabled.
2. Register a confidential web client with the provider. Select code flow, PKCE S256, client secret
   basic authentication, RS256 ID tokens and the single exact redirect URI
   `https://hub.example.org/auth/callback`. Use the default query response mode. The Hub requests
   only `openid`. Copy the issuer and three HTTPS endpoints from trusted provider metadata.
3. From `integration-hub/` run `npm ci --prefix identity --ignore-scripts` using Node 22.23.4 or newer.
   Configure `HUB_CONFIG` with the absolute path to the deployment JSON. Example with two distinct
   humans and a managed route follows.

```json
{
  "oidc": {
    "issuer": "https://id.example.org/realms/company",
    "authorization_endpoint": "https://id.example.org/realms/company/protocol/openid-connect/auth",
    "token_endpoint": "https://id.example.org/realms/company/protocol/openid-connect/token",
    "jwks_uri": "https://id.example.org/realms/company/protocol/openid-connect/certs",
    "origin": "https://hub.example.org",
    "clientId": "hub"
  },
  "tenants": [
    {
      "id": "north",
      "integrations": [
        {"id":"erp","source":"CRS","target":"ERP","owner":"Sales","version":"1","sloMs":500}
      ],
      "principals": [
        {"role":"operator","subject":"person-1"},
        {"role":"approver","subject":"person-2"},
        {"role":"viewer","subject":"person-3"},
        {"role":"agent","actor":"reporter","integrationId":"erp","tokenEnv":"HUB_TOKEN_AGENT"},
        {"role":"worker","actor":"executor","integrationId":"erp","tokenEnv":"HUB_TOKEN_WORKER"}
      ]
    }
  ]
}
```

4. Inject `HUB_OIDC_CLIENT_SECRET`, `HUB_OIDC_COOKIE_KEY` and the machine credentials from the
   deployment secret store. Use an independent random 32-byte value encoded as unpadded base64url
   for the cookie key. Use separate keys per deployment. Every serving replica needs the same
   configuration, synchronized clocks and current key. Never reuse a key as a machine credential.
5. Start `node server.mjs`, open the public origin and choose **Sign in with SSO**. Check the tenant
   and role in the console, then have the second person review a test proposal. Test a denied user
   before admitting operators. On a shared computer also sign out of the identity provider.

## Identity and operations

- Each human subject is the exact OIDC `sub` for this client, assigned once across the deployment
  to one tenant and one human role. Human token credentials are rejected at startup in this mode.
  The provider must issue a single audience matching `clientId` and a fresh ID token. The Hub checks
  the issuer, signature, audience, time, state and nonce. The configuration supplies the role and
  tenant. Email addresses, display names and arbitrary role claims have no authority.
- Audit actors are `oidc.` plus the lowercase SHA-256 digest of the UTF-8 JSON array
  `[issuer,subject]` serialized with JavaScript `JSON.stringify`. The ID is stable across role changes,
  so a role reassignment cannot turn the requester into a second reviewer. Protect this pseudonymous
  identifier as personal data. Enforce one account per person in the provider. Before migrating
  legacy accounts or changing issuer or subject identifiers, drain outstanding approvals and
  reconcile actor history. The Hub cannot detect two accounts belonging to one person.
- The callback uses a five-minute encrypted login cookie and exchanges the code on the server.
  Provider tokens are discarded. An encrypted, host-only, Secure, HttpOnly cookie lasts at most
  15 minutes or until the ID token expires, whichever is earlier. Reloading restores an active
  session. Requests require a per-session header held in memory and writes require an exact
  origin match. A previous tab cannot submit using a replacement identity.
- **Disconnect** clears the Hub cookies in this browser. It does not end the provider session or
  revoke an already issued cookie elsewhere. No refresh or back-channel logout is implemented.
  Disable access by removing the subject on every replica and rolling out the updated configuration.
  Each request rechecks the current assignment. Rotating the cookie key on all replicas ends all
  sessions and in-flight sign-ins. Drain old replicas during changes to avoid mixed policies.
- If the provider is unavailable, new logins fail. Existing Hub sessions continue until their
  expiry. A provider-only disablement may therefore take up to 15 minutes to take effect.
  No sticky sessions are required for sign-in. Multiple replicas still require shared Hub storage.

## Verify

```sh
npm ci --prefix identity --ignore-scripts
node --test identity/oidc.test.mjs
# With the editor dependencies and Chrome installed
HUB_PLAYWRIGHT="$PWD/../editor/node_modules/playwright-core/index.mjs" node --test identity/browser.mjs
```

The tests use ephemeral signing keys, a simulated issuer and local Hub servers. Chrome exercises
HTTPS with a temporary test certificate. Validate the real provider, proxy and MFA policy in staging.
For protocol details see [OpenID Connect Core](https://openid.net/specs/openid-connect-core-1_0.html),
[OAuth security best current practice](https://www.rfc-editor.org/rfc/rfc9700.html) and
[openid-client ID token signature checks](https://github.com/panva/openid-client/blob/main/docs/functions/enableNonRepudiationChecks.md).
