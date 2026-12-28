# Integration Hub console

The Hub serves `public/` directly at its root. The console uses the same origin as the
API, with no build step, external fonts or runtime packages. It requires the Hub core
(`server.mjs`, `hub.mjs`, `metrics.mjs`) and a modern browser on localhost or HTTPS.

## Try it locally

1. From `integration-hub/`, run `node server.mjs --demo` with Node 22.23 or later.
   Open the loopback address printed by the server.
2. Connect with the temporary viewer token. The app keeps the token in memory.
   **Disconnect**, reloading or leaving the page clears the session. Use your own
   console credential in a configured environment. Agent and worker credentials
   are for other interfaces.
3. **Overview** shows per-integration metrics. The traffic chart groups available
   attempts into five-minute bins over the last hour. The snapshot can be truncated,
   so the chart may contain fewer observations than the volume counter. Pending
   counts unresolved messages on managed routes. Monitoring-only routes count only explicit pending reports and track failures separately as incidents. A dash indicates a missing or
   invalid metric. Totals also show a dash when a contributing value is missing.
4. Choose a health status or open **Topology** to follow a source to a target.
   Select an integration ID for its owner, runbook reference, latency objective,
   messages and incidents. Runbook references are plain text.
5. In **Messages**, filter by status and integration or paste a message, trace or
   correlation ID into Search. Open an operation to compare the available attempts.
   **Same correlation** matches that exact correlation ID. The filter appears
   only if the message has a correlation ID. Remove the filter with **×**. Timestamps are UTC.
   The console displays telemetry metadata. It has no payload editor.

## Exercise the two-person flow

1. Reconnect as the demo operator. In **Incidents**, open the timeout and
   **Acknowledge** it. Confirmation assigns the incident to your account immediately.
   **Matching attempts** filters the snapshot by integration and exact error code.
   This action requires both fields. Search and status filters further narrow results.
2. Open a dead booking attempt and choose **Request retry**. Confirm and check
   the requested action under **Approvals**. Only the latest visible failed or dead
   attempt on an active managed integration offers a retry. The server verifies
   eligibility and handles conflicts.
3. Reconnect with the separate approver token. Under **Approvals**, inspect the
   request, resource and audit history. Choose **Approve** or **Reject** and confirm.
   Approval allows a worker to run the action. Wait for **Completed** and inspect
   **Latest attempt**. The demo worker simulates delivery in memory.
4. Try **Request pause** and **Request resume** from the CRM integration in
   **Topology**. Each needs its own decision. The demo ERP route is monitoring-only.

The console refreshes every 15 seconds while visible and idle. Close detail dialogs
and select **Refresh** for an immediate snapshot. Filters and pagination cover the
records returned by the API. Audit history can also be limited. If a request loses
its response, retrying in the same confirmation dialog reuses the request key for proposals. Approval decisions are deduplicated by reviewer, action and decision.
After closing that dialog, inspect **Approvals** before submitting another request.

## Browser verification

The optional smoke test starts its own ephemeral demo server and uses temporary
identities. It checks read-only access, filters, confirmation cancellation, incident
acknowledgement, retry delivery, audit history, rejection, pause and resume. It
also checks the layout at desktop, tablet and phone widths.

With Chrome installed and the editor's development dependencies available, run
the following from `integration-hub/`.

```sh
HUB_PLAYWRIGHT="$PWD/../editor/node_modules/playwright-core/index.mjs" node --test browser/console.mjs
```

Alternatively install `playwright-core` in your development environment and run
`node --test browser/console.mjs`. Set `CHROME` to an alternate Chromium executable
if needed. Set `HUB_SCREENSHOTS` to an existing local directory for optional
screenshots of the synthetic demo.
