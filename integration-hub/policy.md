# Gateway policies for Integration Hub

A policy tells operators which team owns an outbound integration and how to interpret its latency. Set the P95 objective in milliseconds. If 95% of the calls should finish within 750 ms, enter `750`. The objective does not change gateway timeouts, retries or routing.

## Edit and export visually

1. Open a Modux diagram. Select an outbound **Gateway** from the catalog or add one from the Integration palette.
2. Open **Main → Integration Hub policy**. Choose a stable **Integration ID** matching the telemetry agent's configured ID. The gateway's internal model ID can remain a UUID.
3. Enter source and target display names, a version, the P95 objective and the owner team. An optional runbook reference such as `OPS/BOOKING-1` identifies an internal document. Use team names and short references. Never enter customer data, URLs or credentials.
4. Choose **Apply policy** and save the model. Apply validates all fields together. **Remove policy** clears this metadata while keeping gateway operations, connectivity and authentication intact.
5. Review **Applied policies**. **Export JSON** downloads `integration-policies.json` with all configured outbound gateways in the loaded model. In embedded browsers that block downloads, select and copy the read-only JSON. The export only includes applied values.
6. Review the array for the destination tenant. Use it as that tenant's `integrations` array in the Hub configuration. Configure principals and agent credentials separately. Match agent and worker integration IDs to the exported IDs. Exporting does not upload data, deploy the gateway or start an agent.

The visual panel and CLI share validation. Catalog export fails for duplicate IDs or an invalid configured policy. Gateways without a policy are skipped. The export fails if none are configured. In a partially loaded project, check that the export contains all intended gateways before replacing tenant configuration.

## CLI for a JSON model

Use Node.js 22.23 or later. No package installation is required. The CLI accepts one JSON gateway file or a catalog object with a `gateways` array. Use the visual workflow for a normal YAML catalog.

```sh
node integration-hub/policy.mjs - <<'JSON'
{
  "gateways": [{
    "id": "gw-42",
    "integrationPolicy": {
      "integrationId": "booking.search",
      "source": "CRS",
      "target": "PMS",
      "version": "1.0.0",
      "sloMs": 750,
      "owner": "Reservations",
      "runbook": "OPS/BOOKING-1"
    }
  }]
}
JSON
```

For file input, run `node integration-hub/policy.mjs model.json`. The CLI prints the sorted array on success. A failure returns a nonzero exit code and prints a diagnostic on stderr without echoing model contents.

```json
[
  {
    "id": "booking.search",
    "source": "CRS",
    "target": "PMS",
    "version": "1.0.0",
    "sloMs": 750,
    "owner": "Reservations",
    "runbook": "OPS/BOOKING-1"
  }
]
```

The Hub imports `validatePolicy(input)` from `policy.mjs` to validate one exported entry. IDs start with an ASCII letter and contain up to 120 letters, digits, dots, underscores or dashes. Version labels accept up to 64 ASCII letters, digits and version punctuation. The SLO is an integer from 1 to 86,400,000. Omitted runbooks become an empty string. Unknown policy fields are rejected. Only the seven output fields above are exported. Review display labels for sensitive information before sharing them.

## Verification

Run `node --test integration-hub/policy.test.mjs`. With editor dependencies installed and Chrome available, run `npm run e2e -- integration-policy` from `editor/`. The browser test applies an objective, saves, reopens, checks the export and removes the policy. The generator test `GatewayPolicyTest` verifies that OpenAPI re-import and subsequent gateway saves retain the policy.
