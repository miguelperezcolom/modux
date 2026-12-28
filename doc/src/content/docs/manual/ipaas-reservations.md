---
title: Reservation integration lab
description: Integrate a CRS, PMS, CRM and legacy back office through contracts, reservations, folios, invoices and payment receipts.
---

A travel distributor wants to sell a two-night stay without replacing its back office. Work with synthetic fixtures only. The architecture below is a design exercise. The [repository sample](https://github.com/miguelperezcolom/modux/tree/main/sample/patterns/ipaas) implements a smaller supplier, accounting and CRM scenario. It does not implement this full settlement workflow.

## Start with four decisions

* The **CRS** owns reservation revisions. A request to change dates is a new revision. Store the accepted price and the contract revision that produced it.
* The **PMS** owns the stay, room assignment and folio windows. A folio groups charge lines and payments. Separate windows let a company pay for the room while the guest pays for extras.
* The **legacy back office** owns the published contract terms, invoice series and payment postings in this example. Its provider confirms money movement. Store the provider receipt and reconcile it to the posting.
* The **CRM** owns the customer relationship. It receives only authorized contact and stay facts. A CRM outage should leave a pending notification without reversing a valid invoice.

Create analysis, architecture and detailed design views under the same functional folder. Use one view per route and a shared system view. Connect requirements to use cases. Record why these owners were selected and who may override a decision.

## Translate one booking

Use tenant T1, property H1, booking B7 revision 3, contract C9 version 4, two nights at EUR 120 each and folio window A. Assume the nightly prices include all charges in this exercise. Repeat the test at property H2 with the same local booking number.

| Incoming value | Canonical value | Check |
|---|---|---|
| Contract C9, version 4 | Agreement reference and immutable price snapshot | Reject a stale offer and ask for acceptance of the new one |
| Arrival and departure | Two property-local business dates, departure excluded | Preserve two nightly lines in the response |
| EUR 120.00 per night | Two lines of 12000 minor units with currency EUR | Sum to 24000 without binary floating-point conversion |
| External booking number B7 | Tenant, property, source and booking reference | H2 cannot update H1 |
| Settlement instruction | Invoice reference, window and payment operation ID | A retry retains the same key and payload |

In the editor create a boundary context for each external vocabulary. Give it a module, a service assignment and a gateway. Add a request mapping, a typed gateway operation and a reply mapping to a technical use case. Keep external identifiers in a translation table. If the legacy system has only tables, use [schema import](/manual/importers/) and a read-only projection for lookup. Route changes through an authorized application command or an owned adapter with a durable receipt.

## Draw the process and its exceptions

1. **Quote and hold.** The CRS asks the contracts adapter for the applicable rate and the PMS for availability. Attach the quote version and hold expiry to confirmation. If the quote changes, return the replacement for review. If the hold expires, release it and recompute.
2. **Confirm locally.** Persist the reservation revision and arrange durable publication of `ReservationConfirmed`. Verify outbox behavior on the chosen runtime. Do not mark the stay synchronized until the PMS acknowledges that revision.
3. **Coordinate with EventConductor.** In Workflows choose the start event. Add a PMS synchronization step with its completion event. Branch to an authorized CRM notification and to a wait for `FolioClosed`. Model explicit timeout, rejection and manual review paths. Correlate each PMS acknowledgement to its reservation revision. Record gaps and ignore stale updates. Create the settlement instance idempotently and keep a single wait per tenant, property, stay, folio and window, independent of price or date revisions. When revision 4 supersedes revision 3, retire the earlier synchronization wait and associate the new revision with the same stable stay ID. Explicitly cancel any obsolete window wait if the stay is replaced. A late acknowledgement must never reopen a closed window.
4. **Invoice before collection.** Require the closed window and an issued invoice before posting payment. Serialize the dependent operations by tenant, property, ledger, stay, folio and window. Hold a window with a tax discrepancy. Allow another window to advance independently. A later correction uses a linked credit or adjustment according to the accounting policy.
5. **Recover a lost acknowledgement.** Let the destination commit the EUR 240 payment, then discard the response. Persist an uncertain outcome. Ask for the receipt with the same scope and operation ID. A matching receipt completes the step. Only authoritative absence allows another submission with the original key, and only if the destination enforces idempotency. An ambiguous lookup, mismatch or generic 404 goes to reconciliation.
6. **Handle changes and cancellations.** A date change obtains new terms before replacing the previous hold. On cancellation, close obsolete waits and retain settlement for outstanding charges, uncertain payments and pending credits or refunds. A cancellation releases capacity and starts any required credit and refund steps against their original references. A compensation is a new business action. Keep its own authorization, idempotency key and receipt.

## Give the operator a Mateu screen

Build a projection joining reservation revision, PMS acknowledgement, window, invoice, payment outcome and last authorized CRM delivery through events. Show the watermark of each source. A lagging projection cannot authorize collection. Add a Mateu review page with actions to request reconciliation, inspect a redacted receipt and submit an exception for a different approver. Recheck the latest state and permissions on the server. Keep raw payment instruments, personal contact details and credentials out of operational telemetry.

Use [Integration Hub](/manual/integration-hub/) for connector health and controlled retries. Link a support case to the business page through an opaque reference. The operator must be authorized again when opening it.

## Prove the design

| Inject | Required evidence |
|---|---|
| Denied plan with HTTP 403 | Preserve the business reason and correlation, no automatic retry or consumption |
| Temporary 503 before confirmation | Bounded retries with the original key, no invented confirmation |
| Duplicate reservation events and out-of-order revisions | Apply each revision at most once per tenant, property and canonical reservation ID. Resolve external numbers with the source system included in the lookup. Record gaps before advancing |
| Charge committed before the connection breaks | One provider charge and one ledger posting after recovery |
| CRM unavailable during settlement | Retry only the CRM branch and retain the issued invoice |
| Invalid invoice data in A | Payment in A waits for correction while B continues |
| Folio closes before the wait is registered | Reconcile against a durable close record when entering the wait and handle concurrent notifications idempotently |
| Cancel while payment is in flight, then deliver a late receipt | Reconcile the original operation once, apply any necessary refund once and leave the reservation cancelled |
| Restart while waiting for approval | Durable pending state and no duplicate decision or financial effect |

## Compare with the executable example

Open the [sample model](https://github.com/miguelperezcolom/modux/blob/main/sample/patterns/ipaas/model-driven-store.yaml). Follow the supplier mapping through the synchronous hold, then inspect the event and accounting and CRM workflow. Read the [end-to-end script](https://github.com/miguelperezcolom/modux/blob/main/sample/patterns/ipaas/e2e.sh) before running it on a disposable Docker host with the generator executable JAR available.

```sh
sh sample/patterns/ipaas/e2e.sh
```

The sample deliberately compensates an invoice after CRM retries fail. The exercise above keeps the invoice. Write that choice as a business requirement before copying any compensation chain.
