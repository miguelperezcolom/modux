---
title: Integration observability
description: Connect gateway observations, Hub metrics, OpenTelemetry traces and logs, Prometheus and Grafana.
---

When a payment appears to be missing, first ask which evidence you have. A trace shows execution. The Hub records delivery attempts and approved actions. The payment receipt establishes whether the destination committed. Neither a missing span nor an HTTP timeout authorizes another debit.

## Connect the operational dashboard

Use a Hub build containing the [metrics endpoint and dashboard](https://github.com/miguelperezcolom/modux/tree/main/integration-hub/observability). No monitoring account is created automatically.

1. In the model configure an integration policy with an opaque ID, owner, source, destination, version and latency objective. Export it into the Hub tenant. Use different IDs for observation-only traffic and managed delivery.
2. Follow the [Spring gateway setup](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/gateway.md) to enable the optional telemetry publisher on a generated REST adapter. Its machine token belongs to the integration. A gateway observation cannot execute a replay. Use a separate worker for managed actions.
3. Add a dedicated metrics principal and configure the secret mount as described in the [collector guide](https://github.com/miguelperezcolom/modux/tree/main/integration-hub/observability). Use one authorized backend per security boundary. A dashboard selector only filters data already accessible to the viewer.
4. Scrape the Hub through the OpenTelemetry Collector Prometheus receiver. Point Prometheus at the collector exporter. Keep both loopback endpoints private. Import the Grafana dashboard and select the correct job and integration. Run a synthetic success, then a failure and retry. Compare counts against [Integration Hub](/manual/integration-hub/).

![Grafana with attempts, failure ratio, latency objective, unresolved faults, pending messages and confirmed pause for four synthetic integrations](/ipaas/integration-health.png)

The screenshot uses synthetic contracts, reservations, invoices and payments. Attempts, error fraction and reported p95 cover a rolling hour. They are gauges. A successful retry clears the current fault while the earlier failure remains in the historical ratio. Pending and unresolved counts can overlap. A zero pending count on an observation-only route does not prove that the destination processed every message.

## Instrument service calls

Project observability fields describe intent. Inspect the built image and deployment. For a compatible JVM service, one option is the [OpenTelemetry Java agent](https://opentelemetry.io/docs/zero-code/java/agent/getting-started/). Pin and verify the agent in the build. With the agent mounted and an OTLP HTTP receiver available in the same network namespace, add these settings to the deployment. Preserve existing JVM options. Scope JAVA_TOOL_OPTIONS to the service container because every JVM inheriting it loads the agent.

```sh
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -javaagent:/opt/otel/opentelemetry-javaagent.jar"
export OTEL_SERVICE_NAME=reservation-adapter
export OTEL_RESOURCE_ATTRIBUTES="service.version=1.2.0,deployment.environment.name=staging"
export OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf
export OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:4318
export OTEL_TRACES_EXPORTER=otlp
export OTEL_METRICS_EXPORTER=otlp
export OTEL_LOGS_EXPORTER=otlp
```

The Hub scrape example provides only a metrics pipeline. For application signals, [configure Collector receivers, processors and exporters](https://opentelemetry.io/docs/collector/configuration/) for traces, metrics and logs separately. Provision authenticated destinations. Check that the selected logging framework is supported and avoid exporting the same log twice. Other runtimes need their own compatible instrumentation.

## Follow one reservation across transactions

1. Send a synthetic confirmation. Inspect the server span, outbound client span and supplier response. Verify [context propagation](https://opentelemetry.io/docs/concepts/context-propagation/) over HTTP. Test actual message headers at the broker and on the consumer. Add instrumentation at custom boundaries where automatic propagation ends.
2. Carry an opaque workflow correlation reference through the start, wait and completion events. Use span links for independent asynchronous work as appropriate. Record the operation version, outcome and attempt number in structured logs. Check that the trace and span identifiers resolve in the tracing backend. Do not assume a gateway-generated Hub trace reference equals an active OpenTelemetry trace ID.
3. Drop the reply after a synthetic payment commits. Confirm the transport error in traces and the ambiguous business state in the operator view. Recover the receipt and count the resulting ledger entries. Keep customer names, payment details, secrets and raw payloads out of telemetry. Never use booking or trace identifiers as metric labels.
4. Have the operator configure an alert for missing observations against the expected publishing schedule. Pause the telemetry publisher and check that alert. Separately test an unavailable collector and a quiet but healthy integration. Set a freshness objective for each. A scrape succeeding with stale source data is different from a failed scrape.

## Measure capacity

Use [the recovery lab](https://github.com/miguelperezcolom/modux/tree/main/integration-hub/preproduction) to assess Hub ingestion. Measure actual end-to-end business latency separately. Record per-tenant p95 and p99, accepted commands, rejected commands, queue age, duplicate suppression, database lock waits and time to the first fresh acknowledgement after promotion. Repeat with the dashboard enabled because percentile queries consume database resources. The six panels above cover only the Hub gauges. Queue age, database health, application latency and infrastructure alerts require their own sources.
