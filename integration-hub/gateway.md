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
`http://127.0.0.1:8193/api/events` when the JVM uses IPv4 loopback. Redirects
are disabled. Agent tokens follow the Hub format of 32 to 256 ASCII letters,
digits, underscores or hyphens. Configuration is read at startup. An enabled
adapter with invalid settings logs a warning and leaves telemetry disabled.
In memory mode a rejected report, full queue or connection failure logs a
warning on the first drop, every thousand drops and again after recovery.
Warnings identify the gateway without logging the token, URL, request,
response or exception. Verify receipt in the Hub after setup.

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

By default each enabled adapter uses one daemon worker with a queue of 64 pending
reports and a two-second HTTP timeout. When full, it drops the newest report.
Shutdown can discard queued reports. Hub failures never trigger a business
retry or change the upstream response or exception. There is no pause control
or business replay worker in this adapter. Use these measurements for
operational insight. Counts can understate traffic when reports are dropped.

## Keep reports across restarts

Enable this option only where a synchronous local disk write fits the latency
budget. Provision a private, persistent POSIX directory owned by the service
account with mode `0700` on a trusted encrypted volume. Use a different directory
for every gateway, tenant and replica. Ensure the filesystem supports file
locks, atomic rename and directory sync. Keep the same volume across restarts.
Start with an empty subdirectory dedicated to the sender. On Kubernetes
create it with the service UID after volume mount. Avoid the volume root
because `lost+found` and `fsGroup` permission changes can prevent startup.
Reserve the volume for this service. Do not mount it through multiple aliases.
A leftover staging file from an interrupted initial binding is discarded
only after acquiring the writer lock.

Add these settings to the enabled Shipping adapter.

```properties
modux.gateway.shipping.hub.spool-directory=/var/lib/shop/hub/shipping
modux.gateway.shipping.hub.spool-tenant=north
modux.gateway.shipping.hub.spool-capacity=4096
```

The tenant setting is a local binding label using the integration ID character
rules. The Hub derives the actual tenant from the agent credential. Provision
the correct pair together. The sender checks the local binding against the
configured gateway, tenant label, integration ID and endpoint on each restart.
A mismatch or a second writer disables telemetry with a warning. A token can
rotate without changing the binding. Drain the queue before changing endpoint
or identity. Never move a volume between tenants.

The sender reserves the canonical directory in the JVM's platform MBean
server before opening the operating system lock. This works across modules
and class loaders. Use a Java runtime including `java.management`. Failure to
reserve the directory disables that sender. The read-only `Pending` attribute
of `io.modux.hub:type=Spool,directory="<real path>"` measures queue depth.
Access to management tooling reveals technical paths. Restrict management
access and do not unregister live senders. No remote JMX listener is needed.

The caller persists one metadata file, forces its contents to disk, renames
it atomically and syncs the directory before returning. A single background
sender processes files in admission order. Only HTTP 200 from the Hub confirms
a committed report. Preserve the Hub response code through any proxy. Lost
responses, timeouts and all other codes keep the file and trigger backoff
from one to sixty seconds plus up to one second of jitter. The same IDs,
completion time, outcome and attempt are used every time. The Hub treats a
matching duplicate as success. A restarted sender drains existing files
even when the upstream is idle.

### Operate the queue

- Capacity counts reports including the one being sent. The default is
  4096 and the allowed range is 1 through 100000. Size it for peak exchange
  rate times tolerated outage, with enough space and inodes for one small
  file per report. Lowering capacity preserves existing files.
- Measure mean acknowledged throughput under load before rollout. For a
  single sender, one HTTP round trip plus local read, removal and sync
  takes one delivery slot. A 25 ms average per slot caps throughput near
  40 reports per second before contention. File admission and removal
  share a lock. Measure caller latency during catch-up. Keep peak sustained
  traffic below drain capacity and budget headroom to empty the backlog.
- Monitor file count, oldest `.event` age, available space, inodes and
  write latency. Alert on `disabled`, `delayed` and `dropped` warnings.
  Delay logs include queue depth, a process-local drop counter and the
  HTTP status when available. A `resumed` message means one report was
  acknowledged. An unexpected worker exit schedules a restart after five
  seconds if the executor is still running. Investigate repeated restarts.
- A persistent rejection or damaged file holds up later reports. Check
  configuration, permissions, free space and receiver health. If necessary
  stop the sender, preserve the volume for diagnosis and have an operator
  explicitly record any loss before isolating a damaged head file. Never
  edit records or remove the binding or lock to force startup.
- A full queue drops the newest report. Storage failures can lose reports
  and a failed directory sync can leave an uncertain write. Local I/O
  stalls can delay callers. There is no shared transaction with the business
  exchange. A crash before local persistence, loss of the volume, or a full
  queue can leave gaps. Never derive financial balances from these counts.

### Threat model (STRIDE)

The queue crosses a local storage boundary. Scoped credentials and TLS
address spoofing. Restrict writes to the service account. Format validation
and a CRC detect accidental damage without authenticating the writer.
Stable IDs support reconciliation but provide no proof of business effects.
The directory contains technical metadata and a binding, without credentials
or business payloads. Treat backups as sensitive. Limit availability impact
with a dedicated volume, quotas and queue monitoring. The sender reconstructs
allowlisted telemetry only and cannot execute commands from a queue entry.

## Read incidents for a telemetry-only integration

Use a dedicated integration without a registered worker for gateway telemetry.
A failed exchange contributes to the recent error rate and opens an incident.
It does not create a pending delivery or offer a retry. A later successful
exchange of the **same operation** clears that operation's open errors. A
success on another operation cannot clear them. If other operations still
have open errors for the same incident, the incident remains open.

For example, a 503 followed by a 204 for `submitOrder` creates two different
event IDs. The first record remains failed, the second is delivered, and the
incident resolves if no other errors remain. The recent error rate is still
50% for those two observations, so the integration can remain degraded.
The 204 shows that the endpoint responded successfully to the second call.
It says nothing about whether the original order was processed. Reconcile
business outcomes at the source before deciding whether to repeat an operation.

## Reproduce the adapter checks

From the repository root with Java 21 and Maven, run

```sh
mvn -f model-driven-generator/pom.xml test -Dtest=GatewayHubTelemetryTest,GatewayCredentialsGenerationTest
```

The test generates and compiles a gateway and calls local HTTP doubles. It
compiles all five authentication modes and checks opt-in, sanitized warnings,
metadata isolation, upstream errors, a stalled receiver, Hub rejection and
a full queue. It needs no external credentials.

On a POSIX host with the Hub server and Node.js 22.23.4 or later, run the combined
smoke test from the repository root.

```sh
node integration-hub/gateway-smoke.mjs
```

It opens a loopback Hub with in-memory SQLite and disposable credentials,
runs the generated gateway against a synthetic upstream, then reads the
viewer API to verify the 503 and 204 scenario above on a POSIX host. The test
stops a producer JVM after the Hub commits and before it receives a reply.
A restarted sender handles a 202, then recovers the committed duplicate.
A third upstream call exercises overflow. The viewer sees two events.
No existing Hub instance or deployment configuration is used.
