---
title: Planned and deprecated elements
description: Draw what is coming next to what is there, and tell everybody what is on its way out.
---

An element is in use unless its **State** says otherwise: planned, or deprecated.

## Planned

The second phase of a system can be drawn next to the first one. Mark what is not there yet as **planned**: it shows up in the diagrams and it is checked, and the system is generated as if it were not in the model.

In the editor, select the element and choose **Planned** as its **State**. In the file it is one line:

```yaml
id: earn-points
name: EarnPoints
state: FUTURE
```

When it is time to build it, set it back to **In use** (or delete the line) and generate again.

### What can have a state

Systems, external systems, bounded contexts, services, aggregates, use cases, events, APIs, workflows, processes and pages. A single field or operation has none: the state belongs to an element with its own file.

When something is planned, these follow without being marked:

- **What is inside.** Everything in a planned context is planned.
- **What joins two elements**, when one of them is planned: a relation, a scheduled trigger, a subscription that only starts planned use cases, a menu entry.
- **The data only they use.** The input of a planned use case is left out too, unless something else mentions it.

### What is checked

- What is planned may use what is there. The other way round is an **error**, because the generated code would call something that does not exist. Either mark the element that needs it as planned too, or take the mark off the one it needs.
- What is missing in a planned element is a **warning**. It does not stop `modux:validate` or `modux:generate`.

### Where it shows

- In the diagrams, with a white background and a dashed border.
- In the documents of `modux:hla`, in a section of its own, **Planned**. The printable HTML reviews do not have that section yet.
- Nowhere else: code, tests, database, deployment and the catalog of the system are those of today.

### Planned or a branch?

Use a planned element for what you want to see together with the current system. Use a Git branch for an alternative that may never be built, or for a change to something that already exists: an element cannot be of today and planned at the same time.

## Deprecated

Something that still works and that nothing new should use:

```yaml
id: register-order
name: RegisterOrder
state: DEPRECATED
```

It is generated exactly as before, and it says so wherever somebody may meet it:

- **In the code**, `@Deprecated` on the class of the use case, its controller and page, the aggregate, the event, the page or the controller of the API. Your IDE crosses it out in your own code too.
- **In the contracts**, `deprecated: true` on its OpenAPI operations, and in words in the AsyncAPI document. A deprecated service or external system has the `deprecated` life cycle in Backstage.
- **In the diagrams**, with its name crossed out, and in the documents of `modux:hla`, in a section called **Deprecated**.
- **In `modux:validate`**, a warning for every element that stays and still uses it (`uses-deprecated`). When there are none left, it can be deleted.

Everything in a deprecated context is deprecated. No table or column is deleted.

Services generated for other targets than Spring do not carry the mark in their code, nor the `Sunset` header below.

### The day it is withdrawn

A use case, an API or an event is a contract: somebody you may not know depends on it. Say until when they can:

```yaml
id: register-order
name: RegisterOrder
exposedAsRest: true
sunsetDate: "2027-06-30"
```

In the editor it is **Until**, below the **State** of what is deprecated. An element with a date is deprecated without saying so.

| Step | What happens |
|---|---|
| **Announce** | Every REST answer carries the date in the `Sunset` header (RFC 8594). The OpenAPI and AsyncAPI documents and `docs/catalog.md` say it, and `uses-deprecated` tells who in your model has to move. |
| **Wait** | Moving the date later is safe. [`modux:changes`](/manual/change-management/) reports an earlier date as a breaking change: somebody planned for the first one. |
| **Withdraw** | From that day, `modux:validate` warns that it is still there (`contract-overdue`). Delete it: `modux:changes` reports it as safe, because it was announced. |

The date that counts is the one in your **last release**, which is what its users saw. Deleting it before that day, or with no date announced, is a breaking change that somebody has to accept.

gRPC, SOAP and MCP callers are not told the date in the answers.
