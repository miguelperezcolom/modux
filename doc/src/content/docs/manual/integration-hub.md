---
title: Integration Hub
description: Monitor integration attempts, assign incidents and operate an approved retry.
---

Integration Hub is an operations service that runs on SQLite for a single instance or [PostgreSQL for multiple replicas](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/postgres/README.md). Generated integrations can run while the Hub is offline. The Hub stores delivery metadata. Business payloads stay at the connector.

## Walk through an incident

With Node 22.23.4 or newer and the console installed, start the sandbox from the repository root.

```sh
node integration-hub/server.mjs --demo
```

1. Open http://127.0.0.1:8193/ using the temporary operator token. Find the booking integration with timeouts. Compare P95 to its configured latency objective and check pending deliveries.
2. Open the timeout incident. Acknowledge it to take ownership. One incident can represent several failed messages.
3. Inspect a dead message and request a retry. The proposal waits for approval. Retrying the HTTP submission with the same idempotency key returns the existing proposal.
4. In a separate tab use the approver token. Check the message and approve or reject the request. The sandbox worker simulates a successful delivery after approval.
5. Refresh the original view. Confirm a second attempt for that message, one fewer unresolved delivery and an audit entry. The incident resolves automatically after the last affected message recovers. The one-hour error rate still includes the failed attempts.

## Operating boundaries

The example uses synthetic data and temporary credentials. Real connectors must register a scoped executor before controls become available. An agent publishing metrics alone cannot replay a business operation. Pause applies after the executor confirms it. Clock skew, delayed ingestion and missing telemetry can affect observed health. An idle integration may have lost its publisher.

See the [service setup and worker protocol](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/README.md) for role assignment, the HTTP contract, duplicate handling, retention limitations and local deployment.
