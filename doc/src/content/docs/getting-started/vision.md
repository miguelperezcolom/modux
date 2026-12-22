---
title: Vision — one model, every projection
description: Design a system or an integration between systems once, and derive its documentation, code, tests, deployment and governance from it
---

Modux keeps **one model** as the single source of truth for a system — or for the integration between several
systems — and treats everything else as a **projection** of that model. Nothing that can be derived is written or
maintained by hand.

| Projection | What comes out of the model | Status |
|---|---|---|
| **Design** | Domain (aggregates, invariants, lifecycles, commands, events), APIs, workflows, external systems and their mappings, edited as YAML or in the graphical editor, with views to work on large models | Available |
| **Documentation** | Catalogue of APIs and events (who publishes, who consumes), OpenAPI and AsyncAPI, design document; aggregates, invariants, state machines, dependency graph and changes between model versions | APIs and events available; the rest in progress |
| **Code** | Services (hexagonal, CQRS, event sourcing, outbox), screens with [Mateu](https://mateu.io), long-running processes with [EventConductor](https://eventconductor.io), integrations (anti-corruption layers), migrations | Available, improving with each validation system |
| **Tests** | Unit, contract and end-to-end tests, doubles of external systems | Available |
| **Deployment** | Docker, docker-compose, Kubernetes, CI/CD | Available; workflow engine on Kubernetes, environment promotion and observability in progress |
| **Governance** | Lint rules on the model (e.g. no secrets in the model), scorecards | Lint available; scorecards in progress |

Because all code comes from audited templates, a fix (a security patch, a new convention) is applied once in the
templates and reaches every service when it is regenerated. The parts that cannot be generated live in a separate,
hand-written zone, and the goal is to keep that zone as small as possible.

## How we validate it

We build complete business systems mostly from the model, measure how much code still has to be written by hand,
and fix the gaps in Modux, Mateu and EventConductor as we find them. See the
[validation plan](https://github.com/miguelperezcolom/modux/blob/main/VALIDATION-PLAN.md).
