# Integration Hub metrics

Use a separate machine principal per tenant. Add this object to the tenant's principals in the [Hub configuration](../README.md).

```json
{"role":"metrics","actor":"collector","tokenEnv":"HUB_TOKEN_METRICS"}
```

Generate a unique token using the same secret policy as the other Hub machines. Inject it into the Hub environment and mount the same value as a read-only secret file for the collector. Keep it out of dashboards and Git. This role works alongside OIDC and only reads the tenant-wide aggregate feed. It cannot inspect state, ingest events or operate controls. Omit the role to leave scraping disabled.

## Wire the dashboard

1. Run [OpenTelemetry Collector Contrib](https://opentelemetry.io/docs/collector/configuration/) with [collector.yaml](collector.yaml) in the same network namespace as the Hub. Validate it with `otelcol-contrib validate --config=collector.yaml`. Mount the token at `/run/secrets/hub-metrics`. The two loopback endpoints are private. For a remote collector, use an authenticated TLS proxy. Keep separate tenants in separate authorized backends. A dashboard filter is not access control.
2. Scrape the collector output with Prometheus in the same namespace. The example uses a single collector and scrape target for one logical Hub store. Avoid double counting replicas. For a direct Prometheus scrape, use the receiver's scrape_configs instead and omit the collector.
3. [Import](https://grafana.com/docs/grafana/latest/dashboards/build-dashboards/import-dashboards/) [dashboard.json](dashboard.json) in Grafana. Choose the authorized Prometheus datasource. Select the scrape job and integration. Check the time range and ingestion delay before acting on missing traffic.

```yaml
scrape_configs:
  - job_name: modux-hub-collector
    honor_labels: true
    scrape_interval: 30s
    static_configs:
      - targets: ["127.0.0.1:9464"]
```

For file provisioning, replace `${DS_PROMETHEUS}` in the dashboard with the provisioned datasource UID. Use a distinct job name per logical store and environment.

## Read the signals

GET /api/metrics accepts the metrics bearer credential and returns Prometheus text 0.0.4. The only application label is the configured integration ID. Use opaque IDs. No actor, payload, tenant, trace ID or message ID is exported. Each series is a gauge.

- Attempts and error fraction use distinct attempts over the last hour. A successful retry leaves the earlier failure visible. Do not apply rate() to these rolling values.
- The reported duration p95 and configured objective use seconds. Error ratio and duration disappear when volume is zero. The exporter may keep the last sample until expiration. Alert separately on scrape failure and stale data.
- Pending follows the [console](../CONSOLE.md) management policy. Unresolved counts messages retaining an error, across all history. A confirmed pause remains visible until an executor confirms resume.
- Snapshot reads reuse console calculations, including the percentile sort. They skip message, action, incident and audit lists. Measure read cost before increasing scrape frequency or enabling many tenants. Track database saturation separately.

This pipeline covers operational metrics. It does not instrument the generated services or export application traces or logs. Configure service instrumentation and OTLP delivery independently. A Hub trace reference alone does not establish distributed context propagation.
