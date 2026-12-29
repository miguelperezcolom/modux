---
title: Organic-Driven Development
description: Use Evolve to scope a change to an existing model, inspect prior decisions, review a small edit and choose verification steps.
---

A refund completes, but the client never receives the receipt. Someone suggests adding a Retry button. Is that a screen change? The answer depends on what the payments service does with a second request.

[Spec-Driven Development](/getting-started/spec-driven-development/) gives the team a precise account of intended behavior. **Organic-Driven Development (ODD)** helps decide how much investigation, documentation and verification each change deserves. Start with the system as it stands. Follow the evidence and revise the scope as you learn. A one-line change to a payment rule can deserve more scrutiny than moving twenty labels.

Modux adapts the proportional workflow described in [Gentle AI's ODD guide](https://github.com/Gentleman-Programming/gentle-ai/blob/main/docs/usage.md#organic-driven-development-odd). Evolve works locally in the graphical plugin. It uses explicit model links and your choice of intent. It sends nothing to an agent and does not infer a risk level from the wording of your request.

## Investigate before editing

1. Open a model view in the IDE. Select a requirement, use case, model field or another catalog item and click **Evolve**. With no selection, search by name, kind or ID. The selector shows the first 40 matches. Narrow the search if yours is missing.
2. Choose **Intent**. For this example choose **Sensitive operation**. Write “Prevent duplicate refunds after a lost response” in **Desired change**. This sentence stays in the plan.
3. Click **Analyze**. Read the reasons beside the level, the affected elements, the related functional analyses (AF), high-level designs (HLA), architectural decision records (ADR) and scenarios. Expand an ADR to see its status, decision and rationale. A question mark flags a possible relationship. Confirm it with the owner before changing a consumer.
4. Check for omissions. A consumer outside the model, an undocumented data flow or an unlinked acceptance test can escape detection. Inspect the released contract, telemetry and owners. If you picked the wrong intent, **Discard draft** removes the proposed edits so you can analyze again.
5. For a small investigation, close the dialog here. For substantial work, open **Copy plan as Markdown** and select and copy its contents into the issue. Add the baseline revision, owner, acceptance examples and evidence links. Review any private text before sharing.

### How to read the level

| Level | Examples of signals | What to do next |
| --- | --- | --- |
| LOCAL | Isolated presentation or business rule | Run Check and inspect regenerated output. Compare the screen or test the invariant at its boundaries. |
| COORDINATED | Stored data, shared contexts, deployment changes or uncertain dependencies | Confirm the owners, review relevant documents and prepare rollback and approval. Rehearse migration for persisted changes. |
| CRITICAL | Declared architecture change, external contract, sensitive action or protected payload | Review the specific reasons. Check compatibility for exposed operations and isolation for sensitive data. Obtain independent approval when required. |

Higher-risk signals take precedence. For example, a presentation intent can still lead to a critical review if the target exposes a protected payload. Evolve follows linked request and response models, including nested fields and mixins. It can flag missing scenarios or missing design links. A low level never waives organizational controls.

## Review a small change

Suppose requirement RF-07 currently says “Issue a receipt”. The requirement is resolved by RefundBooking and the related design already records a decision to keep the original receipt.

1. In **Acceptance criterion**, enter “Repeat the same authorized request and return the original receipt without another refund.” A use case offers **Use case description** instead.
2. Expand **Propose a decision** if the implementation needs a recorded choice. Enter a unique name, the decision and the rationale. Select the payments HLA to append the decision there. For example, require lookup by tenant, booking and request key because a timeout leaves the outcome unknown.
3. Click **Preview**. Compare the old and new text, new decision and changed links. Editing the proposal invalidates the preview. If the catalog changes, choose **Analyze again** and compare your draft with the current catalog value. A removed target cannot receive the draft. Copy your text before discarding it. Closing with unsaved edits asks for confirmation. The draft lives only in this dialog.
4. **Apply** stages one undoable edit in the IDE. Save normally when ready. **Apply, save all edits and run Check** also saves other pending editor edits and invokes the existing validator. Check reports findings separately. A failure there does not roll back a saved edit.

## Refresh linked artifacts and verify

**Refresh linked model artifacts in this preview** is selected by default. It follows explicit IDs and compares the text before and after the edit. Clear it to limit this batch to your own edits. You can also preview an existing element without changing its text.

| If the source changes | What Evolve can refresh | What stays for review |
| --- | --- | --- |
| Requirement criterion | A resolving use case description that mirrored the linked criteria, a text-only scenario that copied the old criterion, matching local API operation descriptions | Custom wording, structured test inputs and expected results, external contracts and existing evidence |
| Use case description | A matching operation description on a bound local API | HTTP paths, payloads, permissions and implementation decisions |
| Requirement with an unambiguous owner | Missing resolving cases in the owning functional analysis when its scope permits | Overlapping scope or links to a governed design |
| Proposed ADR | An eligible single HLA through the directly linked analysis, or the HLA you select | Approval and selection between competing designs |

Read **Refresh** lines for exact changes and **Review** lines for unresolved questions. Initializing missing use case descriptions requires a separate checkbox. The single-project catalog edit is undoable as one batch. Decisions start as **PROPOSED**. Evolve appends a native decision link where available and otherwise records the exact target ID in the ADR source as `modux:target:<id>`. Keep IDs stable. Reopening the target retrieves linked decisions and their rationale.

### Run the checks

Use a trusted Maven module with a plugin build that includes [the evolve goal](/reference/maven-plugin/#evolve). Both IDE extensions and the Maven plugin need the new functionality. The published 0.8.6 Maven artifact predates this goal. If you have a source build, install the generator and plugin from the same revision and select that build in the module POM.

1. In **Preview**, inspect **Verification level**. The editor uses the higher risk of the original and proposed models. Linked scenarios raise the minimum to COORDINATED and a proposed decision raises it to CRITICAL. You can increase the level when external consumers, data handling or other edits require more checks.
2. Choose **Apply, save and verify**. If the preview has no changes, choose **Save and verify**. This saves the current editor batch and starts Maven for the module. Save any other unsaved documents in the module first. With an older host, save your work and use the displayed command in a trusted checkout.
3. If saving fails, the applied changes remain in the editor. Resolve the cause and reopen Evolve to review the current state. The same editor keeps the previous minimum until the IDE accepts a verification request. After a reload or a failed build, select at least the original level yourself.
4. Watch the IntelliJ Run window or VS Code terminal. Inspect the new run ID, level, status and individual results in `target/modux-evolve.json`. Read validation warnings in `target/modux-evolve-findings.json`. A launch notification alone proves nothing about completion.
5. If the result is BLOCKED, resolve the reported prerequisite. If it is FAILED, reproduce the failing step and correct the cause. Run again and check for a new run ID. Generated files may already have changed. Review them in version control before committing.

For Quarkus, Micronaut, ASP.NET Core, Axum, FastAPI or Fastify, [prepare executable HTTP scenarios](/manual/portable-runtime-parity/#run-portable-checks-from-evolve) before choosing an advanced level.

The Maven build regenerates the outputs for the whole module. The preview describes the source model changes. Undoing that batch in the editor does not undo the files produced by Maven. Save the corrected model and regenerate. No level approves a decision, creates a release or deploys a service.

## Complete the change and prove it

Use the plan to update only the affected artifacts. Review the [functional analysis](/manual/functional-analysis/) for acceptance and the HLA for ownership. In technical design (DT), specify the request key, persisted outcome, response and error behavior. Model any change in behavior explicitly and update the independent consumer tests. A criterion alone never implements a refund rule.

| Synthetic trial | Required observation |
| --- | --- |
| First authorized refund of EUR 40 | One economic effect and a stored receipt |
| Response lost after commit, identical request repeated | Same receipt and still one effect across both attempts |
| Same key with a different amount | Conflict with no additional effect |
| Same identifier from another tenant | No disclosure of the original receipt |
| Lookup fails or gives an ambiguous response | Keep the outcome unresolved and reconcile before any new write |

Regenerate and inspect the diff. Keep [generated code and custom extensions](/manual/generating-code/#generated-code-vs-your-code-two-zones) separate. Review AI-assisted changes as owned code and test them against the same examples. Run the linked scenarios, contract tests and applicable migration and recovery drills. The checklist records **pending work**. Check validates the model and does not execute this entire test matrix.

Compare against the released baseline with [change management](/manual/change-management/). Attach the test run, revision, decision, approval and observed deployment to the [lifecycle trace](/manual/lifecycle-trace/). If the trial reveals a second refund, keep the failing case, correct the model or implementation and repeat the trial. A later reviewer can then see both the reason for the change and the evidence that it worked.
