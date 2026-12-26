---
title: Sagas (fusionadas en Workflows)
description: Sagas were fused into workflows — compensation now travels on the workflow step
---

**Sagas are no longer a separate concept**: they were fused into
[Workflows](/manual/workflows/), together with Processes. What made a saga a saga —
the compensation chain — now travels **on the workflow step**: each step may declare
a `compensationUseCaseId`, the use case that *undoes* it when the workflow
compensates.

| Before (Saga) | Now (Workflow) |
|---|---|
| Saga step with compensation action | Workflow step with `compensationUseCaseId` |
| Central orchestrator | The workflow itself (events in, events out) |
| Choreography | Plain [subscriptions](/manual/subscriptions/) between contexts — no orchestrator needed |
| `USER_TASK` step bound to a form | Human step: `roleId` + `deadline` + `formPageId` |

The runtime story is unchanged: the generator emits
[EventConductor](https://eventconductor.mateu.io/) workflow definitions — see
[Workflows → Runtime](/manual/workflows/#runtime).

A model that still has them generates the same: a process, and a saga whose steps are all use
cases, become a workflow of the engine, started by their event. So does an
[`ORCHESTRATES` flow](/manual/flows/) that names the use case it goes to. What undoes a step is
published over REST like the step itself, so the engine can call it. A saga with steps of another
kind runs inside its service: its subscription calls it, and each step is a method of
`Default<Saga>Steps` in the custom module, which fails — loudly, into the dead letters — until it is written.

## Migrating an old store

Stores that still hold `sagas` (or `processes`) migrate with one click — the
**⇪ Migrar** button appears on the Workflows view whenever there is something to
migrate — or through the commands:

```
migrate-sagas-to-workflows
migrate-processes-to-workflows
```

Ids are preserved, so every reference survives: a saga becomes a workflow with the
same id, its steps become a dependency chain, and each compensation action lands on
its step's `compensationUseCaseId`.
