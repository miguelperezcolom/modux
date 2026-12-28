---
title: Integration Hub
description: Monitor integration attempts, assign incidents and operate an approved retry.
---

For the complete route, see [Using Modux as an iPaaS](/manual/ipaas/) and [integration observability](/manual/ipaas-observability/).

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

## Roll out a shared Hub

1. Assign an owner to every integration and define the allowed backlog, recovery time and tolerated data loss. Confirm that each control worker and destination can deduplicate an action after a lost reply.
2. Provision the [shared PostgreSQL store](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/postgres/README.md) before introducing a second replica. Test writer fencing, standby promotion, restoration and reconnect through the real routing layer. Measure lock waits and throughput with your busiest tenant.
3. Configure [OpenID Connect](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/identity.md) and enforce MFA at the provider. Test the actual HTTPS proxy with two different people. Check that the requester cannot approve, including after a role change. Keep agent and worker tokens separate.
4. Decide which [generated gateways](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/gateway.md) need persistent telemetry. Give each publisher a dedicated private volume. Alert on queue depth and drops. Simulate an outage, restart the publisher and verify that the same observation appears only once.
5. Set a retention period per tenant. Preview a bounded batch, verify an independent backup and confirm a duplicate remains recognizable after compaction. Track disk growth from fingerprints, audit and outstanding incidents separately.
6. Admit traffic gradually. Monitor readiness, database replication lag, rejected requests, telemetry gaps and approval latency. Stop admission on discrepancies and reconcile worker receipts before resuming.

## Rehearse before deployment

Run the [Keycloak, load and failover rehearsal](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/preproduction/README.md) with synthetic identities and disposable databases. Compare the single-tenant and four-tenant stages at the same concurrency. Check the recovery interval, event reconciliation and approval history before repeating the exercise on your target infrastructure.
