---
title: Using Modux as an iPaaS
description: Design an integration, generate and deploy its services, coordinate transactions and assess platform coverage.
---

A hotel receives a reservation. The supplier must confirm availability now. Invoicing can finish later and a disputed payment may need a person. Model those decisions separately. A supplier call belongs in a service. A process that survives a restart and waits for another business transaction belongs in a workflow.

Start with the [reservation lab](/manual/ipaas-reservations/) or go directly to [instrumentation and dashboards](/manual/ipaas-observability/). Here iPaaS means using Modux to build and operate an integration platform on infrastructure you manage.

## What runs where

| Decision | Artifact | When it runs |
|---|---|---|
| Translate a provider request, call a REST operation and translate the reply | Typed DTOs, mapping code, gateway adapter and use-case method in the supported Spring path | Compiled into a service and invoked per call |
| Choose an endpoint, credential or timeout | Deployment configuration and secret references | Resolved in the target environment |
| Wait for another transaction, a deadline or a person | Workflow definition and event bindings | EventConductor advances workflow instances at runtime |
| Present an application form or review screen | Generated Mateu application UI on the supported stack | Service and browser renderer |
| Review health and approve a control | Integration Hub, its own web console and an optional executor | Independent operations service |
| Collect traces, measurements and logs | Instrumentation, Collector pipelines and backends | Operators configure and run these alongside the application |

The Spring use case calls generated methods directly. It does not load the Modux design file to decide each mapping and gateway call. Change the mapping, regenerate, compile, test and roll out a new version. Keep environment values and credentials outside generated source. The workflow engine still evaluates the generated process definition. A Mateu business page, an EventConductor task form and the Hub console have different owners and lifecycles.

This removes a generic mapping interpreter from that particular path. Network latency, connection pools, contention, serialization and acknowledgements can dominate. Measure a real integration before making a performance claim. The Hub ingestion benchmark measures metadata writes. It cannot rank integration engines or predict reservation throughput.

## Build a first route

1. **Agree on the outcome.** In [functional analysis](/manual/functional-analysis/) give each use case an actor, success condition and failure outcome. Record the owner of every write, maximum acceptable delay, retention and data classification. Separate technical consumers from interactive roles.
2. **Draw the boundaries.** In the [graphical editor](/manual/graphical-editor-guide/) create a system view with external systems, contexts and services. Use a detail view per integration. Assign each module to its deployable service. A boundary adapter, also called an anti-corruption layer, translates one external vocabulary into the one the context owns.
3. **Choose the contract direction.** Add a [gateway](/manual/gateways/) for calls out. For a contract-first route use [importers](/manual/importers/). The Maven goal `import-openapi` creates a gateway, whereas `import-api` creates an API. Review the diff, types, error responses and authentication before generation. A schema import cannot determine which system owns a field.
4. **Build the pipeline.** Create input and response models, then [model mappings](/manual/model-mappings/). In the [use case](/manual/use-cases/) add `ApplyModelMapping`, `CallGateway`, and another `ApplyModelMapping` for the reply. Give each step an explicit operation and check where every required field comes from. Use a custom step for logic the generator cannot express.
5. **Choose the transaction boundary.** Return an immediate outcome for a short request. For long-running or multi-transaction work, publish a versioned domain event and model a [workflow](/manual/workflows/). Specify correlation, completion events, waiting states, bounded retries, compensation and who can resolve ambiguity. A local database rollback cannot undo a remote charge.
6. **Expose only the intended actions.** Use [Mateu pages](/manual/pages/) for business users. Keep system-to-system commands out of menus. Enforce roles, tenant and resource checks in the service. Decide separately whether a human step needs a workflow form.
7. **Build and inspect.** In the project containing the Maven plugin, run the commands below. Inspect generated adapters, use cases, hooks and workflow files. Compile and test the generated build from its own root. Review generated or AI-assisted custom code as application code. Regenerate twice and ensure the custom implementation survives.

```sh
mvn modux:validate modux:generate
```

8. **Release deliberately.** Use [deployment environments](/manual/deploying/). For a disposable local target, run `mvn modux:deploy -Dmodux.env=local` after reviewing ports and dependencies. For shared environments, version the generated build, migrations and workflow definitions together. Keep compatible consumers while old instances drain. Verify the actual deployed version before and after rollback.
9. **Operate the route.** Enable observation explicitly. A gateway publishing telemetry cannot replay a payment. Register a [managed connector](/manual/integration-hub/) only after testing how the destination deduplicates actions and how a worker recovers receipts.

## Check coverage before replacing another platform

Use the following as a migration checklist. The comparison covers functional families, not feature parity with every product, edition or connector. Confirm the [runtime matrix](/manual/portable-runtime-parity/) before choosing a language. Evidence on the Spring path does not transfer automatically.

| Capability to assess | What to use in Modux | What the team still needs to prove or supply |
|---|---|---|
| Visual design and [API lifecycle](https://docs.mulesoft.com/api-manager/latest/) | Views, imports, contracts, governance checks and generated gateways | Provision an edge gateway for policies, consumer onboarding, quotas and analytics as required |
| [Connectors](https://docs.mulesoft.com/connectors/) and [managed triggers](https://learn.microsoft.com/en-us/azure/logic-apps/logic-apps-overview) | REST adapters, scheduled triggers, subscriptions, external models and custom ports | Verify each protocol, pagination, credential renewal, rate limits and schema changes. Budget for proprietary SaaS adapters |
| [DataWeave-style transformation](https://docs.mulesoft.com/dataweave/latest/) | Typed mappings and reviewed custom code | Port templates individually. Test every format, cardinality, null, precision and timezone rule. There is no assumed DataWeave compatibility |
| Routing and [runtime processing](https://docs.mulesoft.com/mule-runtime/latest/) | Generated steps, events, [subscriptions](/manual/subscriptions/) and EventConductor dependencies | Test fan-out, partial success, ordering, recovery, deadlines and compensation under the selected broker and persistence profile |
| [Batch processing](https://docs.mulesoft.com/mule-runtime/latest/batch-processing-concept), ETL and CDC | [Projections](/manual/projections/), scheduled use cases and external ingestion adapters | [ETL flows](/manual/etl-flows/) currently document intent. Supply execution, streaming limits, checkpoints and rejected-record handling where needed |
| [Partner management](https://docs.mulesoft.com/partner-manager/) and file exchange | Boundary services plus custom adapters | Supply EDI envelopes, AS2 receipts, file transfer, partner certificates and onboarding if required |
| Shared assets and [Exchange](https://docs.mulesoft.com/exchange/) | Versioned models, generated API documentation, catalog and source control | Define publication, discovery, dependency approval and deprecation. Assess any external marketplace needs |
| [Integration testing](https://docs.mulesoft.com/munit/latest/) | Gateway doubles, [consumer contracts](/manual/gateways/#consumer-contract-tests), scenario tests and physical Hub recovery drills | Run provider verification and end-to-end fault injection against actual dependencies |
| [Runtime management](https://docs.mulesoft.com/runtime-manager/) and [monitoring](https://docs.mulesoft.com/monitoring/) | Deployment definitions, Hub incidents, approved commands and telemetry integrations | Provide hosting, scaling, backups, alert delivery, service instrumentation and on-call ownership |
| Security and governance | Roles, identity integration, [data protection](/manual/data-protection/) and change records | Validate tenant boundaries, rotation, audit retention, data residency and segregation of duties in the target installation |

For each row, record **required**, **proved**, **custom**, **external** or **missing** for the specific route. Attach a reproducible test and an owner. An external dependency is an architecture decision. An untested mandatory requirement remains a release blocker.
