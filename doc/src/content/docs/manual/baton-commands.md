---
title: Confirm AI commands
description: Bind a human approval to a verified caller and a specific mutation, with durable replay protection in Spring Boot.
---

An assistant proposes cancelling two seats from ticket 7. A person reviews the actual booking and approves that exact change. A network retry must leave the customer with six seats, even if a different replica receives the retry.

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

## Review in the browser

Baton's `api-mcp` turns every parameter of an OpenAPI document, headers included, into an argument
the model fills in. An approval cannot travel that way, so an agent only ever *proposes*.

Unless a second approver is required, the requester can review their own operation when enabled.
On Spring services with an OIDC identity provider, an admitted COMMAND tool makes a
proposal. Baton receives only the command body schema. Publish the regenerated manifest
and retire the old execution tool before enabling it. Check the effective tool list for
each agent. The API accepts a POST to the command path plus `/proposals` (and the verb,
`/proposals/delete`, when the command is not a POST) and returns HTTP 202 with
`status: PENDING_HUMAN_REVIEW` and a relative `reviewPath`. Treat that response as pending: Baton
reports any 2xx as a successful call, so a flow must look at `status`. Never trigger a
downstream "completed" transition from a proposal. A trusted host resolves the path
against the service's configured public origin.

1. Open the link and sign in to the service with the same identity that requested the change.
2. Check the requested effect, tenant, scope, resource, version and expiry.
3. Choose **Reject** to discard the proposal or **Approve and apply** to run the operation.
   The browser submits only the decision and a CSRF token. A bearer token by itself cannot approve.
4. Ask for a new proposal after a resource change or timeout. Use an authorized query to
   verify the result if the response was lost.

Implement `ConfirmationAuthority.authorizeAndLock` as described below. Interactive
self-confirmation requires an explicit override of `selfReview` on that authority.
Return a complete description derived from the typed command and the locked resource,
including quantities, prices and consequences where relevant. Return null for operations
that require another reviewer. The default refuses every request. Never display an
agent-generated summary as the trusted account of what will happen.

The service binds the initiating issuer and subject, command, target version and description
to the proposal. Opening the link and posting the decision both recheck that binding.
The decision and mutation commit together. The original command endpoint still requires
independent credentials. The review flow uses a single-use server-side decision inside
the current request. No approval credential travels through the model.

Apply the Flyway migration for `modux_command_review`. Pending typed JSON is stored in
the service database for up to five minutes, with a scheduled cleanup every minute
while the service runs. Decisions clear the payload immediately. Restrict database
access, backups and logging, encrypt storage and set retention for the remaining
decision metadata. Use only minimized inputs suitable for this storage policy.
The service needs an OIDC access token with its own audience and a stable subject
shared with token exchange. Serve over HTTPS. Use session affinity or shared session
and authorized-client storage across replicas. Local Modux Access installations
use the external approval path: their commands are left out of the catalogue, with
`NO_TRUSTED_CONFIRMATION_CHANNEL` in `baton/governance/contract.json`.

### Retry a proposal

A proposal can be sent again when its answer is lost. The caller is authorized again, the expiry does
not move and only one review can be pending for the same request, even if two copies arrive together.

| Submission | Response |
| --- | --- |
| Same request while its review is pending | 202 with the same `reviewPath` |
| Without a key, once that review was decided or expired | 202 with a new review |
| Same `Idempotency-Key`, once that review was decided or expired | 410. The decision stands: read the current state, and use a new key for a new request |
| Same `Idempotency-Key` with another command, resource version or approver role | 409 |
| Malformed or repeated `Idempotency-Key` | 400 |

The same request means the same person, operation, API version, command, target, resource version,
effect and approver role. `Idempotency-Key` is optional and follows the format described below. Its
hash belongs to one person, tenant and operation. A trusted client sends it: never declare it as a
tool parameter of an agent. An agent that proposes the same change twice before a decision gets one
review, so ask for the total in a single command.

Return a `version` from `authorizeAndLock` that moves with every change. Otherwise a proposal sent
again after an approval, without a key, looks like a new request for the same change.

## Require a different approver

For a private Spring REST COMMAND with OIDC, select **Second approver role** in the
use case inspector or connect the actor to the command using **independently approves**.
The saved field references the role id. The generated check uses its name.

```yaml
roles:
- {id: staff, name: STAFF}
- {id: manager, name: MANAGER}
useCases:
- id: cancel
  name: CancelTickets
  exposedAsRest: true
  allowedRoles: [STAFF]
  aiOperationType: COMMAND
  approvalRoleId: manager
```

Alice has STAFF and requests a cancellation. Send the relative review link through a
trusted channel to Claire. She must hold STAFF for command execution and MANAGER for
approval, and have access to the same tenant and resource. Assigning a reviewer grants
no execution rights. Alice cannot decide even if she also holds MANAGER. The issuer
must match and the OIDC subjects must differ. Use stable subjects shared across both
clients and one account per person. The service cannot detect two accounts belonging
to the same human.

Implement `ConfirmationAuthority.independentReview(actor, operation, command, target, requester)`.
This is a separate opt-in from `selfReview` and defaults to denial. It runs on submission,
display and decision. The actor is the authenticated person performing that step. Use the
original requester's issuer and subject to verify their **current** permission for the
operation, tenant, scope and resource against authoritative grants. Return null if either
person is ineligible. Return a stable human-readable description of the exact effect
otherwise. The target must be locked by `authorizeAndLock` and the description and
version must remain unchanged. The command runs as the reviewer, with the original
requester recorded separately. For this policy the direct API rejects external approval
headers. A browser decision is mandatory.

Deploy the Flyway migration on all replicas before publishing the offer. Drain pre-upgrade
proposals and do not mix generator versions. Pending independent proposals include the
requester's issuer and subject in the temporary payload. Decisions clear it and retain
pseudonymous requester and reviewer hashes, role, time and outcome. Treat these hashes as
restricted metadata. The UI displays a short requester reference. Set an appropriate
retention period. The generated service provides a link, without a notification transport
or a reviewer queue.

Run `sh generated-quality/baton-commands/check.sh` after packaging the generator to exercise
both policies. A role missing from the project, an anonymous role or a non-command use case
stops generation. Removing the field explicitly restores the earlier confirmation policy.

## Implement a trusted external approval path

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
