# Modux Integration Hub

Use [PostgreSQL for multiple replicas](postgres/README.md) or SQLite for one process. The demo below requires Node 22.23.4 or newer with built-in SQLite and no package install. Run from this directory.

```sh
node --test *.test.mjs
node server.mjs --demo
```

With the companion console installed, open http://127.0.0.1:8193/ and use a temporary token printed on startup. Otherwise use the HTTP API. The sandbox uses an in-memory database, synthetic deliveries and an explicitly simulated worker. Restart to reset. Never use demo credentials for real data.

See [OpenTelemetry Collector, Prometheus and Grafana](observability/README.md) for the optional metrics role and dashboard.

## Connect a service

Supply a private JSON file via HUB_CONFIG. Put the normalized policy array exported by the Modux editor in integrations. The server reads it on startup. Each credential is unique across tenants and references an environment variable with a randomly generated 32–256 character base64url value, without padding. Assign a stable actor per person across all their roles. The server cannot tell if one person holds credentials for two different actors.

```json
{
  "tenants": [{
    "id": "north",
    "integrations": [{"id":"erp","source":"CRS","target":"ERP","version":"1.0","sloMs":250,"owner":"Connectivity","runbook":"OPS/ERP"}],
    "principals": [
      {"role":"agent","actor":"sender","integrationId":"erp","tokenEnv":"HUB_TOKEN_AGENT"},
      {"role":"viewer","actor":"support","tokenEnv":"HUB_TOKEN_VIEWER"},
      {"role":"operator","actor":"operator1","tokenEnv":"HUB_TOKEN_OPERATOR"},
      {"role":"approver","actor":"supervisor1","tokenEnv":"HUB_TOKEN_APPROVER"}
    ]
  }]
}
```

Run `HUB_CONFIG=/private/config.json HUB_DB=/private/hub.sqlite node server.mjs`. The process binds to IPv4 loopback on HUB_PORT (8193 by default). Keep the DB, WAL and configuration in a private directory on encrypted storage outside the checkout. Use an authenticated TLS reverse proxy for remote access with request limits. Restart to rotate credentials. Never reuse tenant IDs or integration IDs for different customers or systems. One database per environment. SQLite mode is single-node. The Hub does not host an identity provider. Schedule [retention, snapshots and recovery drills](retention.md) with an external scheduler. All are opt-in. Plan disk capacity and test restoration before sending telemetry. The state endpoint is a bounded operational snapshot, not a bulk exporter.

## HTTP v1

All endpoints require an Authorization header containing Bearer and the role token. POST uses application/json, maximum 8192 bytes. Times use UTC ISO instants. Tenant is derived from the credential.

- Agent POST /api/events with the following exact metadata. No payload, HTTP headers, raw exception, URL or customer reference. IDs must be random UUIDs or 16–64 lowercase hex characters, operation a fixed model identifier. First attempt is 1. Submit subsequent observations with the next attempt number and the same integration, operation, message and correlation IDs. Exact duplicates are safe. Conflicts return 409. A delivered message is terminal.
- Viewer, operator or approver GET /api/state returns metrics for the last hour, unresolved counts across all history, and up to 500 records each for attempts, incidents, actions and audit. Active incidents and actions sort first. Error rate counts failed and dead attempts. P95 uses nearest rank. A pause reflects the last successful control receipt. Version is configured metadata, not deployment discovery.
- Operator POST /api/actions with a stable UUID Idempotency-Key header and JSON fields type and resourceId. Use acknowledge with an incident ID for immediate assignment, retry with a failed or dead message ID, or pause and resume with an integration ID. Keep the same key across network retries. A 202 response records the proposal. It does not confirm delivery.
- A different approver POSTs {} to /api/actions/{id}/approve or /reject. A stale proposal fails on approval or claim. Open incidents group by tenant, integration and error code and resolve when their last affected message clears.

```json
{"integrationId":"erp","id":"ea6f5c2a-7910-487c-92f0-778ba9d51496","operation":"submitOrder","correlationId":"89669b05589c45848c5ecacd421710de","traceId":"987c56eb85a8467d94b79a83e9636ace","status":"dead","attempt":1,"durationMs":5000,"errorCode":"TIMEOUT","occurredAt":"2026-12-27T12:00:00Z"}
```

Status pending or delivered requires an empty errorCode. Failed or dead uses TIMEOUT, UPSTREAM_5XX, UPSTREAM_4XX, TRANSPORT, REJECTED or UNKNOWN. Only opaque operational metadata belongs here. Label validation cannot establish that an identifier is free of personal data.

## Connect an execution adapter

By default integrations are observational. A telemetry-only gateway has no replay payload or pause hook. **Only register a worker for a connector that implements all three controls** and can resolve a message ID to its own protected source record. Add a worker principal scoped like an agent with its own token. Use worker.mjs in that connector, polling with backoff and jitter. Never expose the worker token to a browser.

```js
import { processOne } from './worker.mjs';
await processOne({
  origin: 'http://127.0.0.1:8193',
  token: process.env.HUB_TOKEN_WORKER,
  execute: async ({id, integrationId, type, resourceId, attempt}) =>
    connector.executeOnce({id, integrationId, type, resourceId, attempt})
});
```

Worker POST /api/claim with {} returns null or a leased job. Enforce the expected attempt and pause state at the target. Commit the effect and receipt atomically using the action ID, or use downstream idempotency with that key. Return {ok, durationMs, errorCode} only for known outcomes. On ambiguity throw and recover the same result on redelivery. A lease lasts 60 seconds. Multiple workers can receive the same action over time. Do not start a second effect. The adapter sends the lease and result to POST /api/actions/{id}/finish. A successful retry records the next attempt automatically. Do not separately publish that attempt. Never assume that the Hub itself guarantees exactly-once delivery.

### Interpreting recovery

For a monitored gateway without a worker, every exchange is a distinct observation. Failed observations count toward the hourly error rate and open an incident. They do not represent a replay queue. A subsequent successful exchange of the same operation clears prior faults up to its event time. The incident resolves after the last fault in the group clears. The original failed message remains failed in history. This does not establish that the business request succeeded. Late events older than the recovery watermark cannot reopen the alert.

For a managed integration, a successful attempt on the same message is required. A pending attempt keeps the fault open. A pause can take priority over outstanding retries. It does not recall an in-flight call. Paused integrations hold unclaimed retries until resume. A successful independent delivery invalidates an expired retry lease before the Hub offers it again. Keep observation-only gateways and managed connectors on separate integration IDs, including across configuration changes.

## Reproduce the delivery boundary

Run `node --test connector.test.mjs` to exercise a synthetic booking with three separate SQLite databases and two loopback HTTP servers. The connector sees a 503, the operator repeats the same proposal, and a distinct approver permits the retry. The destination commits the posting and drops the response. After lease expiry the same action returns, the destination deduplicates by the original message ID, and the Hub receives one successful result. The test checks the posting total and confirms the private reference stayed out of the console. This is an executable example of a retry adapter, not a production PMS client.

## Threat model

The browser, telemetry agents and control workers cross separate boundaries at the Hub. Its operational database holds operational metadata and decisions. Only the connector may access the original payload or execute business effects. Treat all API data and model labels as untrusted. The loopback server and deployment configuration belong to the trusted operator.

| STRIDE | Exposure and mitigation | Operator responsibility |
|---|---|---|
| Spoofing | Unique role tokens select a server-side identity in server.mjs. | Protect tokens with TLS, rotate credentials and assign distinct people. |
| Tampering | hub.mjs checks field sets, monotonic attempts, conflicting duplicates and leases. SQL statements bind input as parameters. | Restrict access to configuration, database and backups. |
| Repudiation | Each decision and lease writes an audit record in the same transaction. An identical decision by the same reviewer returns current state without a second event. | Export audit records to protected storage before any retention cleanup. Local administrators can alter a local database. |
| Information disclosure | Only opaque IDs and bounded metadata enter the API. CLI exports an explicit field list. The console retains credentials in memory. | Keep PII out of identifiers and labels, protect logs and encrypt disks. |
| Denial of service | Requests are limited to 8 KiB. State lists are capped, active faults are indexed, and telemetry sends use a bounded queue. | Limit traffic and database growth. Monitor dropped observations. |
| Elevation of privilege | Tenant and integration scopes come from credentials. Operator proposals require a distinct approver and a scoped worker. hub.test.mjs exercises these boundaries. | Keep execution privileges local to the connector. Enforce expected attempts, idempotency and authorization at the target. |

While paused, new retry proposals and approvals are refused. A reviewer can approve an existing request after resume. Repeating the same decision as the same reviewer returns the current action. A conflicting decision is rejected.
