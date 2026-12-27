# Observe generated Spring REST gateways

A Spring outbound gateway can report each modeled REST exchange to Integration
Hub. This is disabled by default. Regenerate the project with this generator,
then configure the running service. No new dependency or change to the model
is required.

## Connect a gateway

1. Register an integration in the Hub tenant. Create a dedicated `agent`
   principal scoped to that integration and provision its token as a secret.
2. Use the same gateway key as for its `base-url` property. For example, put
   these settings in the service's **external** Spring configuration for a
   gateway named `Shipping` and an integration named `erp`.

   ```properties
   modux.gateway.shipping.hub.enabled=true
   modux.gateway.shipping.hub.endpoint=https://hub.example.org/api/events
   modux.gateway.shipping.hub.integration-id=erp
   modux.gateway.shipping.hub.agent-token=${SHIPPING_HUB_AGENT_TOKEN}
   ```

3. Supply `SHIPPING_HUB_AGENT_TOKEN` through the deployment secret manager
   and restart the service. Keep the agent credential separate from the
   upstream gateway credentials and the console user token.
4. Trigger a synthetic operation and inspect the integration as a viewer.
   Check its volume, latency, message status and incidents. To disable the
   publisher, remove the opt-in flag and restart.

The endpoint must use HTTPS and the exact path `/api/events`, with no user
information, query or fragment. For a local test on the same host you can use
`http://127.0.0.1:8193/api/events`. Redirects are disabled. Configuration is
read once per adapter at startup. Missing or invalid settings can leave the
publisher inactive, so always verify receipt in the Hub.

## Data and delivery

The sender posts JSON to the configured endpoint with its own bearer token.
Only the configured integration ID, modeled operation name, fresh UUIDs for
the event, correlation and trace, status, attempt (always 1), duration in
milliseconds, error code and UTC completion time are sent. The IDs are local
to a single exchange and do not link back to a business record. Use stable
technical names without customer data. Integration and operation names must
match `^[A-Za-z][A-Za-z0-9_.-]{0,119}$`. Unsupported operation names are skipped.

No upstream headers, URLs, payloads, exception text or business identifiers
are forwarded. The measurement covers the business REST exchange, excluding
credential acquisition and request preparation. HTTP 2xx is delivered.
Failures use `UPSTREAM_4XX`, `UPSTREAM_5XX`, `TIMEOUT`, `TRANSPORT`,
`REJECTED` or `UNKNOWN`.

Each enabled adapter uses one daemon worker with a queue of 64 pending
reports and a two-second HTTP timeout. When full, it drops the newest report.
Shutdown can discard queued reports. Hub failures never trigger a business
retry or change the upstream response or exception. There is no durable
delivery, telemetry retry, pause control or replay worker in this adapter.
Use these measurements for operational insight. Counts can understate actual
traffic when reports are dropped.

## Reproduce the adapter checks

From the repository root with Java 21 and Maven, run

```sh
mvn -f model-driven-generator/pom.xml test -Dtest=GatewayHubTelemetryTest,GatewayCredentialsGenerationTest
```

The test generates and compiles a gateway and calls local HTTP doubles. It
checks opt-in, metadata isolation, upstream errors, a stalled receiver, Hub
rejection and a full queue. It needs no external credentials.
