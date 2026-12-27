---
title: Confirm AI commands
description: Bind a human approval to a verified caller and a specific mutation, with durable replay protection in Spring Boot.
---

An assistant proposes cancelling two seats from ticket 7. A person reviews the actual booking and approves that exact change. A network retry must leave the customer with six seats, even if a different replica receives the retry.

:::caution[Baton does not offer commands to agents yet]
Baton's `api-mcp` turns every parameter of an OpenAPI document, headers included, into an argument
the model fills in. It cannot attach an approval receipt without the model seeing it, so Modux leaves
every COMMAND out of `baton/catalogue/` and records `NO_TRUSTED_CONFIRMATION_CHANNEL` in
`baton/governance/contract.json`. The generated service is guarded all the same: a trusted client of
yours (a review screen, a backend) calls it with the approval, outside any model's context.
:::

## Model the mutation

Declare `aiOperationType: COMMAND` on an authenticated Spring Boot REST use case. Assign a role backed by an identity provider or an explicit Modux Access permission. Generate Flyway migrations. List it in `allowedUseCaseIds` of the agents that may propose it: the [governance report](/manual/ai-agents/) records the request and why it is withheld.

```yaml
id: cancel
name: CancelTickets
exposedAsRest: true
restPath: /tickets/cancel
aiOperationType: COMMAND
allowedRoles: [STAFF]
inputModelId: command
steps:
  - {id: cancelStep, name: cancel, type: Custom}
```

The generated use case enforces this policy on every call, including direct REST requests and aliases. It requires a mutation request, a validated JWT and a writable transaction. Calls without this request context fail closed. Keep background workers and UI-only actions separate unless they can supply the same verified context. Public, cached, read-only HTTP and derived CRUD operations cannot opt in.

## Implement a trusted human approval path

The generated service refuses commands until **exactly one** Spring bean implements the module's `application.out.BatonCommands.ConfirmationAuthority`. Implement it in the custom module. Keep this authority and approval issuance outside the model's tools. Never grant the agent an operation that can create approvals.

1. In a separate authenticated review flow, validate the original actor, permissions, tenant, scope, resource and expected version against authoritative data. Show the reviewer the actual typed command and its effect. Apply any required separation of duties and step-up authentication.
2. After an explicit decision, use `BatonCommands.intent(actor, "cancel", "v1", command, target, key)` with the original authenticated actor, generated command record and idempotency key. Store an immutable `Approval` containing this intent, the verified reviewer's identity and a short expiry. Associate it with a unique, unpredictable opaque receipt. Keep receipts and approval records out of prompts and logs. Support revocation.
3. In `authorizeAndLock`, recheck current resource access for **every** attempt. Resolve tenant and scope from trusted grants, verify the resource belongs to them and lock it in the command transaction. Return a `Target` with its current version. For creation, lock the parent or reservation. Return null when unauthorized. Never take tenant, role, version or approval from an unchecked header or the model's answer.
4. In `approved`, look up the exact receipt in the trusted approval store. Return null for missing or revoked decisions. Ensure receipt issuance and lookup cannot be spoofed by callers. For strict revocation guarantees, lock the authoritative decision in the same transaction.

Use stable nonempty target values, including an explicit server-owned scope for single-tenant services. The generated guard compares service, module, use case, API version, verified issuer and subject, target, typed payload digest and key digest. Changing any bound field requires a fresh decision. The generated intent factory must use the same command type and serialization contract at approval and execution.

## Submit and retry

A trusted client attaches `Idempotency-Key` and `X-Modux-Confirmation` after approval. Each header appears exactly once and contains 16 to 200 characters matching `^[A-Za-z0-9._~-]{16,200}$`. Use independent random values, such as UUIDs. Send them over authenticated TLS. Never declare these headers as tool parameters of an agent, nor pass the receipt through a prompt, a tool result or a log.

| Outcome | HTTP response |
| --- | --- |
| First execution | Normal use-case response |
| Same authorized retry, including after a replica restart | 204 with `Idempotency-Replayed: true` and no stored response body |
| Missing, malformed or duplicate header | 400 |
| Missing or expired JWT | 401 or rejection by the security filter |
| No authority, rejected target, expired approval or changed intent | 403 |
| Stale version on first execution, reused key or receipt for a conflicting approved intent | 409 |

The existing role or Modux Access check runs before the guard on every attempt. A retry may see a later resource version because the first execution advanced it. It still needs the original unexpired approval and current access. Read current state through a separate authorized query.

## Deploy and test

Apply the generated `modux_command_receipt` migration before serving requests. All replicas need one PostgreSQL database and the same transaction manager for the receipt and domain writes. A successful transaction commits the hashes and the mutation together. A rollback releases the claim. Keep receipt records beyond all approval lifetimes and retry windows. Protect the ledger and approval store from deletion and unauthorized writes.

The transaction covers local database effects. Use a transactional outbox for external delivery and idempotent downstream consumers. Direct network calls cannot roll back with this ledger.

After packaging the generator, run `generated-quality/baton-commands/check.sh`. The fixture uses Spring MVC, method security, synthetic authenticated principals, the generated migration and H2 in PostgreSQL mode. It confirms one cancellation, retries the request and removes the role. The generated guard tests also exercise concurrent attempts and rollback. Validate real JWT exchange, approval issuance, PostgreSQL locking and recovery in your deployment.
