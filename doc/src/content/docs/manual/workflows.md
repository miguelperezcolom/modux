---
title: Workflows
description: Cross-context orchestrators — event-driven dependency graphs with human tasks, gateways and compensation
---

A **Workflow** is an orchestrator that lives **outside every bounded context**. It is
started by an event and advances a **dependency graph** of steps; each step starts a
task inside some bounded context — or lands on a person's worklist. The workflow never
calls anything directly: **all workflow ↔ context communication travels as events**.

Workflows absorbed what used to be two separate concepts: **Processes** (human
procedures with roles and deadlines) and **Sagas** (compensation chains) were fused
into workflows — one orchestrator, three capabilities. Old stores migrate with one
click (the **⇪ Migrar** button on the Workflows view) or the
`migrate-processes-to-workflows` / `migrate-sagas-to-workflows` commands; ids are
preserved so references survive.

```
trigger event ──▶ Workflow ──emits──▶ step A ──▶ (awaits completion event)
                     │                                    │
                     └──emits──▶ step B ◀── depends on ───┘
                                   │
                                   ▼
                          onCompletionEventName
```

## Review a walkthrough in IntelliJ

Select a workflow or a legacy process in the Archi catalog or canvas. Open **Main**
and find **Walkthrough**. Use **Next**, **Previous** or the step selector to review
the model with the people who will perform the work.

For example, consider an order that requires approval before charging a card.
The approval step shows the role, form and time limit. The charge step names
the prerequisite, the use case to run, any completion event and the use case
that compensates the charge. Click a linked name to inspect its **All fields** tab.

A warning in the selector marks steps to review. Missing prerequisites, dependency
cycles, unresolved references, human tasks without roles and automated actions
without a linked handler appear beside the affected step. Choose **Edit steps in
All fields** to open the owning process or workflow and complete its definition.
Reviewing a walkthrough leaves the model and diagram unchanged.

Press **On the drawing** to follow it on the canvas: what the current step touches stays
lit and the rest fades. Something that is not in the view is shown by what holds it, such
as the context of a use case. Press it again, or select another element, to light everything.

A **use case** with two or more steps has the same walkthrough, and
[a view exported as a web page](/manual/views-and-large-models/#show-a-view-to-somebody-without-modux)
takes its walkthroughs with it.

The walkthrough reads process steps in declaration order. It groups workflow steps
by dependency depth and uses declaration order within each group. A step that only a
deadline leads to comes after the step that had it, and says so. Independent tasks
can run in parallel. The walkthrough does not execute actions, choose branches,
calculate timeouts or replace model validation.

## Compare a synthetic trace

Select a **workflow** and open **Main → Compare synthetic trace** below the
walkthrough. Use **Import synthetic trace** to choose a local JSON fixture.
This is a manual review of one synthetic run. Do not import production logs,
identifiers of real people, tokens or payloads. Extra fields are rejected.
The editor compares the file in memory without sending it to the runtime or
changing the catalog. **Clear** or collapse the panel to discard the report.

For example, model a workflow with ID `checkout`. Give its `hold` step the
completion event `Held` and a compensation use case. Make `approve` depend on
`hold`. Save this fixture as `rejection.json`.

```json
{
  "synthetic": true,
  "workflowId": "checkout",
  "events": [
    { "stepId": "hold", "status": "COMPLETED", "eventName": "Held" },
    { "stepId": "approve", "status": "WAITING" },
    { "stepId": "approve", "status": "REJECTED" },
    { "stepId": "hold", "status": "COMPENSATED" }
  ]
}
```

Try importing just the first two observations. Approval should remain
`WAITING`. Then repeat the first observation. Row 2 should report a duplicate.
Change `Held` to `Requested` and the dependent approval will be blocked.

- Use the exact workflow and step IDs from the model. The file limit is
  256 KiB and 2,000 observations. Identifiers are limited to 256 characters.
- Array order is observation order. Independent steps may finish in either
  order. Dependencies must have completed successfully. Only a `COMPLETED`
  observation can supply `eventName`, which must match the step's
  `completionEventName` exactly. Omit it for a step without a completion event.
- A waiting step may complete or reject. A completed step may compensate if
  the model declares its compensation use case. The report keeps the last
  accepted status per step. Unobserved steps might belong to another branch.
  Zero sequence issues does not certify completion, gateway choices, timing,
  compensation order or runtime effects.
- **Local event coverage** checks trigger, emitted, step completion and
  workflow completion names against domain, application and integration
  events. It reports ambiguous or missing matches, missing schema versions
  and domain events without a projection handler. Review these as hints.
  External contracts and consumers can live outside this catalog.

## Steps

| Field | Description |
|---|---|
| `emittedEventName` | The event the workflow publishes to start the step |
| `targetUseCaseId` | The task: a use case run in its bounded context |
| `completionEventName` | The event that marks the step done |
| `dependsOnStepIds` | The dependency graph — the step starts when ALL its dependencies complete |
| `compensationUseCaseId` | The use case that **undoes** this step when the workflow compensates (the saga side) |
| `handoffWorkflowId` | The step's single outgoing link when it is ANOTHER workflow: a hand-off |

Steps' dependencies must form a **DAG** — the `workflow-dag` lint rule reports cycles.

## Human tasks

A step with a `roleId` is a **HUMAN task**: it lands on that role's worklist instead
of calling a use case. Human steps carry the whole vocabulary of people-work:

| Field | Description |
|---|---|
| `roleId` | The actor whose worklist receives the task (this is what makes the step human) |
| `deadline` | ISO-8601 duration such as `PT48H`, or a process date such as `${reviewBy}` for a hard deadline |
| `escalationRoleId` | Who the task escalates to when the deadline passes |
| `formPageId` | **The form**: the declared [page](/manual/pages/) the forms engine renders when the task is worked |

In the diagram a human step turns amber with a `👤 role · 📋 · PT48H` badge, its
**role orbits it** (dashed amber edge) and so does its **form page** (`📋 FORMULARIO`).
The gestures: **drag an actor onto a step** to make it human (Supr on the role edge
turns it automatic again), **drag the step onto a page** to declare its form (Supr on
the form edge clears it).

## Gateways: join and split

Flow control lives in **loose gateways** — they never declare which workflow they
belong to: **their links say it** (membership is inferred). The grammar is enforced:

- **Join (⨝)** — *n* inputs → **1** output. Semantics: **ALL** (waits for every
  input, the default) or **ANY** (fires with the first).
- **Split (⑃)** — **1** input → *n* outputs. Semantics: **PARALLEL** (opens every
  branch, the default) or **EXCLUSIVE** (picks one branch by condition).

A step or workflow can have only **one outgoing link**; joins accept many inputs,
splits fan out. Links across two different workflows are rejected — except a step
pointing at ANOTHER workflow, which is a **hand-off**.

For an **exclusive split**, each outgoing branch carries a **condition**
(`branchConditions`): **double click the branch edge** to edit its expression
(unguarded branches render dashed with «¿condición?»), or edit them from the
gateway's form — and from the owning workflow's form, which lists every branch of
its inferred splits. **Double click the gateway node** toggles its semantics.

## In the graphical editor

The **Workflows** view draws each workflow as its dependency DAG: trigger source
→(event, dashed)→ workflow → steps by dependency depth → completion event (green),
with roles and form pages orbiting the human steps. From the **palette**: *Workflow*,
*Paso de workflow* (drop it in the open and the only workflow adopts it; on a
workflow or one of its steps to chain it), *Join* and *Split* (born loose). The
gestures:

- **step → step** — declares the dependency (*B waits for A*).
- **actor ⇆ step** — the task becomes human (the role gets its worklist).
- **step ⇆ page** — the human task's **form**.
- **step/gateway links** — drawn like any line; the grammar validates them.
- **step → another workflow** — the hand-off.
- **Supr** deletes steps, dependencies, links, roles and forms (each edge knows what
  its deletion means); **F2** renames; everything is undoable.

In a view of the system, **Split** and **Join** are tools of the palette too: drop them in the box of
the workflow and draw a line from each step to the next. For a split that takes one branch, the panel
asks for the condition of each one, and the line shows it.

## On the context map

Workflows are strategic elements too: the context map shows each one as a lilac
dashed node with derived edges — violet **«orquesta»** to every use case its steps
target, and amber **«dispara el workflow»** from its trigger event. Drag an event
onto the workflow to set its trigger; **workflow → workflow** chains them (A's
completion event becomes B's trigger). They also appear in the
[EventStorming view](/manual/graphical-editor/#views) as lilac policies.

## Runtime

The generator emits an **[EventConductor](https://eventconductor.mateu.io/) workflow
definition** per workflow — the engine drives the orchestration: events in, state
transitions, worklists, deadlines and compensations out. FORM and WIZARD pages also
emit an **EventConductor form definition**, which is how a human step's `formPageId`
becomes the form the task presents. The distribution level of the context map shows
both engines as infrastructure the deployed services lean on.

### Running them

When the model has workflows, the generated system runs them on **EventConductor's
orchestrator, as is** — a `procesos` service in `docker-compose.yml` (image
`miguelperezcolom/orchestrator-standalone-app`, pinned to the EventConductor release modux targets,
2.55.0 — the same release as the `io.mateu.workflow:shared` library the generated services use;
`EC_ORCHESTRATOR_IMAGE` runs another build). Modux generates what the model says and
mounts it:

- `procesos/workflows/*.workflow.json` — the definitions, imported at start.
- `procesos/config/application.yaml` — the topic of every event a workflow starts on or
  waits for, and a connection to every service whose use cases its steps run.

The definition is translated so it runs on its own:

| In the model | In the engine |
|---|---|
| `triggerEvent`, a domain or an integration event — [several changes that are one](/manual/event-aggregations/), for instance (+ `triggerCondition`, a JEXL expression over the event, its payload as `data`) | A **trigger** on the event's topic; the business key is the event's id field (`reservaId`) |
| A step with `targetUseCaseId` | An **HTTP_CALL** to the use case's REST endpoint (it gets one), as the system identity |
| A step with a `completionEventName` and nothing to run | A **WAIT_FOR_MESSAGE** on that event, correlated by the same id |
| `deadline` | A duration (`PT2H`) or a moment from the process data (`${fechaLimite}`) |
| `timeoutStepId` | Where the flow goes when the step runs out of time, instead of failing |
| `whenNotFound: END` | A 404 from the step's use case is an answer: the workflow ends there, completed |
| `whenNotFound: <step>` | A 404 is an answer: that step runs instead (look it up; not there, create it) |
| `compensationUseCaseId` | The use case that undoes the step when a later one fails (the process ends `COMPENSATED`) |
| `type: TIMER` + `timer` | A **TIMER**: `timer.duration` waits from when the step starts; `timer.date` waits until a moment of the process data, moved by `offset`, at a time of day `at`, in a `zone` |
| `forEach` | The step runs **once per element** of a list from the process data (EventConductor's multi-instance `forEach`) |

The engine calls the services as the system identity: user **`system`** (**`sistema`** when the
project's language is Spanish, see [i18n](/manual/i18n/)) with role **`SYSTEM`** — a use case a
workflow runs lists a role named `SYSTEM` (or `SISTEMA`: the identity carries both) among its roles. Its password comes from
`MODUX_SYSTEM_PASSWORD` (the services only create that user when it is set). Kafka
subscriptions and scheduled triggers act as the same identity.

A **business key** names the workflow and the thing the event is about — its `localizador`
or code when the event carries one, else its id (`Prepago R5`): it is what a person reads in
the worklist, the engine keeps it unique across workflows, and the same thing can run again
once its last run ended (`businessKeyPolicy: allowAfterFinished`).

An **exclusive split** is the engine's `CHOICE`: each branch carries its condition (a JEXL
expression over the process variables — what a person submitted in a form among them) and
a branch with none is the default. When no branch is taken and nothing is left to run, the
process completes.

### Waiting for a date, and doing something per element

A **TIMER** step waits. Give it `timer.duration` (ISO-8601, counted from when the step starts) or
`timer.date`, a moment from the process data, optionally moved by `offset` (may be negative), set to
a time of day `at`, in a `zone` (an IANA zone or a template such as `${propertyZone}`). `ifPast:
timeout` makes a moment that has already passed a timeout (follow `timeoutStepId`) instead of firing
at once.

```yaml
steps:
  - {id: remind, name: Remind the guest, type: TIMER,
     timer: {date: "${depositDueDate}", offset: "-P3D", at: "09:00", zone: "${propertyZone}"}}
  - {id: send-reminder, name: Send the reminder, targetUseCaseId: uc-send-deposit-reminder, dependsOnStepIds: [remind]}
  - {id: due, name: Until the due date, type: TIMER, timer: {date: "${depositDueDate}"}, dependsOnStepIds: [send-reminder]}
```

A step with **`forEach`** runs once per element of `forEach.items` (a JEXL expression over the
process variables: `installments`, `order.lines`). Each iteration is its own task, with its own
retries and compensation, and sees its element in the variable `forEach.as` (default `item`): a use
case input field with that name receives it, one named like a field of the element (`articulo` of each
`lineas`) receives that field, and the others come from the process as usual.
`mode: sequential` runs them one at a time, `maxConcurrency` caps the parallel ones, `output` names a
variable that gets one element per item when the step completes, and `onIterationFailure`
(`failFast`, `continue`, `compensateAll`) says what a failed iteration does.

```yaml
  - {id: charge, name: Charge each installment, targetUseCaseId: uc-charge-installment,
     forEach: {items: installments, as: installment, mode: sequential, output: charges}}
```

### When the thing is not there

A use case that acts on something it looks up (an aggregate read by its id or natural key)
answers **404** when it is not there. Usually that is a failure. But a workflow started by an
event about something that **may never have reached this system** — the CRS cancels a booking
that was never projected to the frontoffice — has nothing to do, and failing after retries would
leave an incident nobody can fix. Give that step `whenNotFound: END`:

```yaml
steps:
  - {id: estancia, name: Anular la estancia, targetUseCaseId: uc-anular-estancia,
     whenNotFound: END, compensationUseCaseId: uc-reactivar-estancia}
  - {id: pms, name: Cancelar en el PMS, targetUseCaseId: uc-cancelar-en-pms, dependsOnStepIds: [estancia]}
```

The step accepts the 404 (no retries), sets `estanciaFound` (the step id + `Found`) and a
`CHOICE` after it goes on with the steps that depend on it only when it was found; otherwise an
`END` of its own ("nothing to do") completes the process. What the use case answers when it is
found becomes variables as usual.

**Look it up; not there, create it.** `whenNotFound` can also name another step of the workflow:
not found, that step runs **instead** of the ones that depend on the lookup.

```yaml
steps:
  - {id: buscar, name: Buscar el perfil, targetUseCaseId: uc-buscar-perfil-en-pms, whenNotFound: alta}
  - {id: actualizar, name: Actualizar el perfil, targetUseCaseId: uc-actualizar-perfil-en-pms, dependsOnStepIds: [buscar]}
  - {id: alta, name: Alta del perfil, targetUseCaseId: uc-crear-perfil-en-pms}
```

The same `CHOICE` sends `buscarFound == true` to `actualizar` and `false` to `alta` (which need
not list the lookup in `dependsOnStepIds`). The lint refuses a `whenNotFound` that is neither
`END` nor a step of the workflow.

A lookup through a gateway rarely answers 404 itself: a search answers 200 with an empty list.
Mark the use case `notFoundWhenEmpty: true` and an answer with nothing in it (no result, every
field empty) becomes the 404 — «not there».

### People's tasks

A human step (a `roleId`) becomes a **USER_TASK**:

- `assignment.candidateGroups` is its role: the task lands on the worklist of everyone with it;
- its `formPageId` is the form: the page's model, as an EventConductor form — what the
  person submits becomes process variables, named as the fields.

Choose what happens when the person has not responded by the deadline.

- **Close the task.** Set `deadline` to a duration such as `PT4H` or to a date
  from process data such as `${reviewBy}`. The engine times out the task and
  follows `timeoutStepId`. Without a timeout branch the timeout fails the process.
- **Keep the task open.** Set a duration and an `escalationRoleId`. Once the
  duration elapses, the original and escalation roles can both work on the task.

For example, the following review expires after four hours. Only a completed
review unlocks `record`. The engine routes a timeout to `expire`.

```yaml
steps:
  - id: review
    name: Review request
    roleId: reviewer
    formPageId: decision
    deadline: PT4H
    timeoutStepId: expire
  - id: record
    name: Record decision
    targetUseCaseId: record-decision
    dependsOnStepIds: [review]
  - id: expire
    name: Expire request
    targetUseCaseId: expire-request
```

Generation rejects a human task that combines `timeoutStepId` and
`escalationRoleId`, a timeout branch without a deadline, or reassignment
without a role and duration. **When upgrading**, review existing role-based
tasks that declare only a deadline. Earlier generators silently omitted that
limit from the mounted definition. Remove the deadline for an open-ended task.

The system then also runs EventConductor's **forms app** (`formularios`, image
`forms-standalone-app`, `EC_FORMS_IMAGE`), with the forms generated into `procesos/forms`. It
is reached only through the gateway, at `/_forms` — the shell shows it as **Tareas** — and the
gateway tells it who is signed in: it verifies the system's login cookie and forwards that user
and their roles as a token (`IdentityBridge`), dropping whatever the browser sent.

A reply that arrives before a wait is armed is lost (the engine does not buffer messages). When
what is awaited happens outside the workflow, give the wait a `timeoutStepId` that **checks
the current state** (a use case) and branch on it, rather than acting directly on the timeout.

The engine's console answers at http://localhost:8105 (user `admin`, password
`EC_ADMIN_PASSWORD`): every process, its steps, its variables and its history.
