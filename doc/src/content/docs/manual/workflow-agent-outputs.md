---
title: Workflow agent answers
description: Bound Baton output contracts and use deterministic EventConductor choices.
---

An agent may classify an order. The workflow decides which fixed step handles that
classification. Put the authorization checks and business invariants in the receiving
use case. Even a structurally valid answer can be wrong.

## Declare a small response contract

Give an internal [agent](/manual/ai-agents/) an explicit output model. This example
keeps the result to one decision and a short explanation.

```yaml
models:
- id: assessment
  name: Assessment
  fields:
  - {id: f1, name: decision, basicType: true, type: string}
  - id: f2
    name: explanation
    basicType: true
    type: string
    validations: [{id: length, type: Size, params: "max=240"}]
aiAgents:
- id: assessor
  name: OrderAssessor
  outputModelId: assessment
  systemPrompt: Classify this order for review.
```

Modux writes a self-contained Draft 2020-12 `outputSchema` in the Baton catalogue.
Baton validates the actual JSON response. EventConductor receives a successful result
as one JSON string under the declared output variable. Publish the catalogue and its
matching workflow together. Re-run contract tests whenever a model changes.

Every property is required. Each object rejects extra fields. Use explicit models
for nested objects and arrays. Names must be ASCII identifiers of at most 64
characters. Generation rejects empty, unresolved, duplicate, recursive and over-budget
shapes, plus mixins, enum references, entities, value objects and UI-only types.
Flatten these into an explicit response model first.

| Limit | Generated contract |
| --- | --- |
| Object nesting | Root plus five nested levels |
| Properties | Up to 128 across the expanded schema |
| Scalar values | Up to 1,024 at maximum collection cardinalities |
| Strings | Up to 4,096 characters |
| Lists | Up to 32 entries per list |
| Integers | Signed 32-bit range |
| Numbers and money | Between −9,007,199,254,740,991 and 9,007,199,254,740,991 |

A smaller `Size` maximum reduces the string or list limit. Dates, times and statuses
are strings. The response contract does not implement all domain validations, decimal
precision or transport byte limits. Configure provider token budgets and message
size limits separately. Keep the final business checks in your service.

## Route only to declared steps

Add the following steps to a workflow. Connect an exclusive split to the agent in
the editor. Give the `accept` link a condition and leave `review` unguarded. Use
an existing review task with a role and an existing acceptance use case in your system.

```yaml
steps:
- {id: assess-order, agentId: assessor, description: Assess the submitted order}
- {id: accept, targetUseCaseId: accept-order}
- {id: review, roleId: reviewer, type: USER_TASK, formPageId: order-review}
```

Declare the gateway in the model's `workflowGateways` collection.

```yaml
workflowGateways:
- id: route-assessment
  type: SPLIT
  semantics: EXCLUSIVE
  sourceIds: [assess-order]
  targetIds: [accept, review]
  branchConditions:
  - {targetId: accept, expression: "json:parse(assessOrder).decision == 'accept'"}
```

The generated `CHOICE` tests distinct literals on a single declared field and requires
exactly one default route. A different valid string takes the default. A schema
failure fails the agent step before routing. Boolean outputs accept `true` or `false`.
String and status outputs accept single-quoted ASCII letters, digits, underscores
and hyphens, up to 64 characters. Use a direct split with step targets. A model
answer cannot supply a destination, URL or new expression through this mapping.

The generated `AGENT` step uses zero retries, one successful execution per process
and a five-minute timeout. A custom ISO duration must be between one second and
one hour. Model paid iterations as separate steps. An agent step cannot also run a
use case, human task, timer, 404 branch or multi-instance iteration.

A downstream HTTP input named `decision` reads `${json:parse(assessOrder).decision}`
when that answer is guaranteed by dependencies. Reordering steps in YAML has no
effect. At an ANY join an answer must be present on every input path. Trigger fields
remain available if there is no guaranteed agent producer. Give overlapping answers
distinct field names. Dependency chains used for binding are limited to 256 nodes.

## Verify the result

Run lint and generation. Inspect the agent YAML under `baton/catalogue` and the
active definition under `procesos/workflows`. In a test deployment, try an allowed
decision, a different decision, a missing field, an oversized explanation and an
unavailable agent. Verify review routing, error handling and no repeated paid call.
The local generator tests exercise the JSON Schema validator and generated definition.
A live Baton worker and EventConductor deployment require their own integration run.
