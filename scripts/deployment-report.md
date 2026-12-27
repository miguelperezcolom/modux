# Import a deployment snapshot

Use Python 3.10+ and the standard library. The collector reads an existing export from stdin. It runs no commands and makes no network requests. Keep raw exports outside the model repository because pod specifications and Compose metadata may contain sensitive configuration.

## Try both formats

Run from the repository root. These commands use the synthetic [mapping](tests/runtime/mapping.json) and exports. They leave the project unchanged.

```sh
fixtures=scripts/tests/runtime
tmp=$(mktemp -d)
python3 scripts/deployment-report.py --mapping "$fixtures/mapping.json" \
  --environment DEV --observed-at 2026-12-01T10:00:00Z \
  < "$fixtures/compose.jsonl" > "$tmp/dev.json" &&
python3 scripts/deployment-report.py --mapping "$fixtures/mapping.json" \
  --environment PROD --observed-at 2026-12-01T10:00:00Z \
  --merge "$tmp/dev.json" < "$fixtures/pods.json" > "$tmp/report.json" &&
cat "$tmp/report.json"
```

For real data, copy and edit the mapping. Each top-level key is an environment. Each key under `services` is an exact workload name. Set `serviceId` to the corresponding model ID. Optional `desired` comes from your release plan. Optional `source` is a short provenance label. Supply the actual export time including a timezone.

- **Kubernetes** expects a complete `kubectl get pods -o json` PodList or List. Set `namespace`, a workload `label` key, and the application `container` for each workload. Only running, Ready pods with a ready, running named container contribute observed tags. Sidecars are ignored. A terminating or unready matching pod makes the whole observation unknown. Paginated input is rejected.
- **Compose** expects the complete `docker compose ps --all --format json` export as a JSON array, single object or JSON lines. Match the exact `project` and service. Running containers must be healthy when health is reported. Exited replicas contribute no running version. Only a workload with exclusively exited containers yields an empty array, confirming it was stopped at snapshot time.

Missing workloads, untagged images, `latest`, and incomplete observations omit both `versions` and `observedAt`. Absence alone never proves a service stopped. Distinct reported tags are sorted and deduplicated. A pinned SHA-256 digest takes precedence over its tag. Tags describe the reported image reference and may be mutable. A filtered export or an incorrect mapping can hide replicas. The collector cannot detect either condition.

## Publish the reviewed report

Use `--merge` to add a distinct environment. Rebuild from fresh exports to refresh an environment. Do not send stdout directly to an existing report because a shell redirect truncates it even when input is rejected. After a successful run and review of your **real** report, publish it for the editor and `modux:deployments` from the model project root.

```sh
mkdir -p .modux/changes &&
cp "$tmp/report.json" .modux/changes/deployments.json.tmp &&
mv .modux/changes/deployments.json.tmp .modux/changes/deployments.json
```

Run the offline tests with `python3 -B -m unittest discover -s scripts/tests`.
