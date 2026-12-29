---
title: Functional analysis and requirements
description: Write what is asked for next to what is designed, and see what resolves each requirement
---

A **functional analysis** says what is asked for, before and apart from how it is built: an objective, the
functional and non-functional requirements, and the use cases. Each requirement says **what of the design
resolves it**. None of it generates code, and all of it is optional.

## In the model

```yaml
functionalAnalyses:
  - id: af-payments
    name: Order payments
    objective: Charge on the web without anybody's help.
    outOfScope: Refunds.
    source: https://acme.test/af-payments-v3
    requirementIds: [req-once, req-fast]
    useCaseIds: [uc-pay]

requirements:
  - id: req-once
    code: RF-07
    name: An order is paid only once
    resolvedByIds: [uc-pay]
  - id: req-fast
    code: RNF-02
    name: Paying is quick
    kind: NON_FUNCTIONAL
    category: performance
    criterion: 95 % of the payments answer in under 500 ms.
    resolvedByIds: [svc-payments, adr-async-receipt]
    evidence: https://acme.test/load-test-march
```

- **Requirements can be pasted.** Copy the list from the document into *+ new requirement* and there is one per
  line. A code at the start (`RF-01. Lend a tool`) goes to `code`, and one that starts with `RNF` or `NFR` is
  non-functional.
- **The use cases are those of the model**, not copies. While no bounded context lists one, it is still to
  be designed and generates nothing.
- **`resolvedByIds` takes any element**: a use case, a rule, a service, a gateway, a decision. An ArchiMate
  *realization* drawn from an element to the requirement counts too.
- **`criterion`** says how it is known to be met, with its figures.
- **`evidence`** links to a proof made outside, such as a load test. modux does not check it.

## In the editor

Create it with **+ New element of any type → Functional analysis**. Its properties hold the objective, the
requirements and the use cases; write the name of a new one, or choose one that is already in the model.
Choose a requirement to say its code, its kind and what resolves it.

Requirements are drawn as in ArchiMate. One that was only a drawing becomes one of these with **Make it a
requirement**, and stays in its views. Those imported from Archi with `modux:import-archimate` already are.

In a scenario of a use case, **Proves** says which requirements it proves.

**Where it is used**, in any element, shows the requirements it resolves.

## Proving a requirement

A [scenario](/manual/tests/) says which requirements it proves:

```yaml
useCases:
  - id: uc-pay
    name: Pay order
    scenarios:
      - id: twice
        name: It is not paid twice
        text: Paying an order that is already paid is refused.
        requirementIds: [req-once]
```

Its use case then counts as resolving the requirement, with no need to repeat it in `resolvedByIds`.

The state of a requirement is worked out. Nobody can write it:

| State | What it means |
|---|---|
| **Fails** | The test of one of its scenarios fails |
| **Unresolved** | Nothing resolves it |
| **Pending** | One of its scenarios is not written, or has not run since the code last changed |
| **Designed** | Something resolves it, and no scenario proves it |
| **With evidence** | No scenario proves it, and somebody linked a proof made outside |
| **Proven** | The tests of all its scenarios pass |

modux does not notice that the words of a scenario changed after its test was written: review that test
with the change.

## From a document

Ask an AI agent with the `modux-model` skill to read the document and write these files, and review them in
the pull request. Requirements are recognised by their `code` when the document changes.

## The document

```bash
mvn modux:test-report   # runs the tests; leave it out while there is no code
mvn modux:af
```

It writes one document per analysis in `docs/af/`, in the language of the project, with a **traceability
matrix**: each requirement, its state, what resolves it and the scenarios that prove it, with what needs
attention first. `modux:af` does not run the tests: it reads what the last run answered. It needs no design and generates
no code, so it works from the first day.

Above the matrix there is an **impact map**: what the analysis is for, who gets it (the roles that may run each use case), what they ask
for, and the use case that gives it to them. A dotted line is something no use case gives yet. It is drawn from what you
already wrote, so there is nothing to keep up to date.

## What is checked

`mvn modux:validate`, and **Check** in the editor, warn about a requirement nothing resolves, a
non-functional one without a `criterion`, and two with the same `code`. If there are designs of the analysis, they also warn about
a requirement none of them explains.

## The design that answers it (HLA)

A **high-level design** tells how one or more analyses are answered, over the views you have already drawn:

```yaml
hlas:
  - id: hla-payments
    name: Payment with an external gateway
    summary: Paying is synchronous; the receipt goes out later.
    analysisIds: [af-payments]
    views:
      - {view: views/payment.modux-view.yaml, comment: The happy path.}
    decisionIds: [adr-async-receipt]
```

- **`view`** is the file of the view, from the folder of the project. If you rename or move it, change it here too.
- **`comment`** says what to see in that view.

In the editor, create it with **+ New element of any type → Hla**. **Where it is used** shows which designs an
element appears in.

`mvn modux:hla` writes one document per design in `docs/hla/`, besides the one of the whole system:

1. The summary, and each view with its comment, its image and what it shows.
2. How each requirement is resolved **in this design**, and its state. What the views do not show goes first.
3. The decisions, and what the model says of the elements in those views: structure, responsibilities,
   lifecycles and contracts.

The image is the view as you drew it. The editor writes it next to the view (`payment.modux-view.svg`) when you save a
view some design tells; commit it with the view. For a view drawn before the design, open it and press **Ctrl+S**.
The document says so when a view has no image, or when what it shows has been added, removed or renamed since. It
does not notice other changes, such as a new relation: save the view again after those.

`modux:validate` warns about a view that is not there.

## The matrix

**Matrix**, in the editor's toolbar, puts one type against another: requirements × use cases, use cases × domain
events, or any two you choose. A mark is a relation, whichever of the two says it; choosing one goes to the element that
says it. The rows and columns with nothing are highlighted: a requirement no use case resolves, an event nobody emits.

A use case counts as related to the event emitted by an operation it calls. The matrix is only to be read: change the
relations in the elements or on the canvas.

### Explore a large matrix

Search either axis by name or ID. The arrows page through up to 40 rows and 32
columns at a time. **Linked matches only** narrows both axes to elements with
a partner anywhere in the opposite search results. For example, find a single
requirement and enable this option to see the use cases linked to it without
paging through the full catalog. Related elements can land on different pages.

Use **Unlinked only** on either axis to investigate missing coverage. The
highlight and totals always refer to the entire selected pair of types.
Filtering a linked use case out of sight never turns its requirement into a gap.
**Clear filters** returns to the first page without changing the types or model.

## Print a review from a design

Select the HLA in the catalog. In **Main → Print profiles**, select one or more
outlines, then record the owner, revision and decisions that need human judgement.
Select a second profile before clearing the current one. Link the analyses, decisions
and ordered views in the same HLA. Use each view comment to identify the reader
and the question the diagram answers. Save each linked view to refresh its SVG.

Run `mvn modux:hla`. Alongside the existing Markdown files, each named design
produces one self-contained HTML file per selected outline under `docs/hla/`
(or `-Dmodux.hlas.output=...`). Open it locally, print on A4 or choose **Save as PDF**.
Disable browser headers and footers. If a design has no selection, it gets the
TOGAF outline. A project with no named HLA keeps its existing project Markdown.
These are scoped reviews of one design, not project-wide inventories. Use a clean
output folder for each revision so removed profiles cannot be mistaken for current reports.

| Model key | Purpose and review evidence |
| --- | --- |
| TOGAF | Compare baseline, target and gaps. Inspect business, data, applications, technology, transition and decisions. |
| ISO_42010 | Review the system of interest, stakeholders, concerns, correspondences, rationale and selected views. |
| ISO_21502 | Check the scope, milestones, risk ownership, governance and acceptance of this project slice. |
| ISO_29148 | Trace the linked analyses to sources, exclusions, use cases, criteria, evidence and requirement states. |
| ARC42 | Inspect solution strategy, building blocks, API operations, runtime, recovery, risk and diagrams. |
| LIFECYCLE | Track quality criteria, evidence, transition, acceptance, maintenance and retirement. |

For example, add these fields to an existing HLA:

```yaml
reviewProfiles: [TOGAF, ISO_29148, LIFECYCLE]
revision: "2.1 / Reservations team"
stakeholders: "Reception needs a receipt even during a CRM outage."
baseline: "Checkout waits for CRM."
target: "Record the receipt and an outbox message in one transaction."
gaps: "Receipt lookup and a queue-age alarm."
roadmap: "Pilot one property, reconcile and review before expansion."
retirement: "Drain messages, reconcile receipts and revoke the old connector."
```

Missing review inputs remain visible. A criterion or evidence reference is not
proof that a test passed. The report uses the same scenario results as the
Markdown generator. Missing, stale or oversized (over 8 MiB) view images are
omitted with a warning. The saved member names cannot detect a changed edge or
layout. Always save after edits and inspect the diagram before sharing. A report
can contain sensitive information from your model and saved images.

These original, partial outlines take inspiration from
[TOGAF](https://www.opengroup.org/togaf), [arc42](https://arc42.org/overview),
[ISO 21502](https://www.iso.org/standard/74947.html),
[ISO/IEC/IEEE 29148](https://www.iso.org/standard/72089.html),
[42010](https://www.iso.org/standard/74393.html),
[12207](https://www.iso.org/standard/90219.html),
[15289](https://www.iso.org/standard/74909.html) and
[ISO/IEC 25010](https://www.iso.org/standard/78176.html).
They are review aids. They do not reproduce the standards, implement all clauses,
evaluate conformance or approve a release.

## Trace a lifecycle review across revisions

Select **LIFECYCLE** in the HLA print profiles, record the revision and run
`mvn modux:hla` after testing the generated system. Next to the printable
review, `<design>.lifecycle.json` contains a `modux.lifecycle/v1` index.
Other profiles keep their original outputs. Use a fresh output directory for
each revision and archive both the report and the underlying test results.

* Use `designId` and requirement `id` to compare revisions even after renames.
  A requirement shared by several linked analyses appears once with every
  `analysisIds` entry. The report lists each declared resolver, whether it
  exists and is in scope, and which saved view paths contain it or its owner.
  A decision can be in scope without appearing on a diagram.
* Check `scenarios[].key` (use-case ID / scenario ID) against the test run.
  Results are PASSES, FAILS or PENDING. The state comes from the same
  trace as the AF. An evidence reference alone never proves a scenario.
  The state is global to the requirement. A passing scenario can coexist
  with a NOT_IN_DESIGN gap in a particular HLA.
* Review `gaps` by kind and subject. Missing design references, criteria,
  proof, pending or failed scenarios and absent lifecycle records remain
  separate. The index omits free-text evidence, acceptance and plan contents.
  Treat IDs, revision, codes and paths as project data when sharing reports.

For example, list concrete work for the review meeting with jq:

```sh
jq -r '.gaps[] | [.kind, .subject] | @tsv' docs/hla/payments.lifecycle.json
```

Compare `serviceIds` with the delivery snapshot used by **Deployment matrix**.
This is the set of services in the design scope, not a per-requirement
deployment claim. Inspect environment, source, observation time and versions.
For a release decision also consult the archived change records and the
approver. The index never assumes that the revision was deployed, that
a recorded plan was executed, or that a document constitutes approval.
