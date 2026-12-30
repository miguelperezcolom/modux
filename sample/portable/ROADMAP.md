# Modux enterprise roadmap

**Decision proposed for review.** Keep one business model, one set of observable contracts and explicit implementation profiles. A service selects a runtime. A UI, workflow engine or broker can be shared across languages if the same contract tests pass. A runtime may use a native adapter where that is simpler. Never silently omit a modeled guarantee.

## What the starting evidence means

Spring Boot is the existing reference implementation. Assess its capabilities with the same tests as every other target. The six experimental profiles demonstrate a limited public POST contract with flat strings, signed integers, booleans, direct and template mappings, and one custom step. The HTTP comparison exercises two operations and compares 38 cases per portable backend against Spring Boot with the local and strict JSON profiles.

Production readiness is decided **per capability, runtime, provider and version**. Do not report a single platform completion percentage. An editor feature such as a workshop needs one round-trip suite. An order projection needs tests for every supported execution path, including any shared engine.

## Current transactional evidence

[The durable fixture](durable/model-driven-store.yaml) exercises one PostgreSQL 17 protocol shared by the six experimental HTTP profiles. Run `sample/portable/durable/verify.sh` for direct state checks and `sample/portable/durable/evolve.sh` for the six isolated CRITICAL runs. See the [walkthrough](../../doc/src/content/docs/manual/portable-runtime-parity.md#generated-postgresql-commands) for prerequisites.

| Capability | Covered by this fixture | Remaining evidence |
| --- | --- | --- |
| Persistence | Versioned writes, rollback, lost receipts, contention, incompatible contract refusal | Approved migrations, point-in-time recovery and shared-schema tenancy |
| Events | Atomic append, versioned JSON, retries from a different runtime after restart | Multiple brokers, consumer contracts, retention and schema evolution |
| Projections | Snapshot upsert, late commits, duplicate delivery, interrupted transaction, replay and tombstones | Multiple consumers, lag budgets and large online rebuilds |
| Sagas | One durable decision, replayed replies, compensation of creation and update | Remote effects, deadlines, human decisions and multi-step workflows |

Use these independent exercises to inspect the specific guarantees in each layer.

| Exercise | Evidence | Important boundary |
| --- | --- | --- |
| [Permissions](ACCESS.md) | Local JWT decisions on each backend | One permission per operation |
| [Tenant commands](durable/TENANTS.md) | Identical IDs and divergent outcomes in two databases | Dedicated deployment per tenant |
| [Invariants](invariants/) | Rejected candidate state leaves no new receipt or events | Integer comparisons joined by AND |
| [Event sourcing](history/) | Rehydrate state after cache loss | Versioned full-state events |
| [Kafka delivery](relay/) | Retry after interruption on both sides of the broker | Single trusted broker and one source |
| [EventConductor](flows/) | Two decisions after process restart and ordered compensation | Embedded coordinator, synthetic business effects |
| [Restore](restore/) | Continue on a different runtime after logical backup and restore | Planned outage, one ring of six transitions |

The shared PostgreSQL functions own the transactional semantics. The parity claim is limited to this fixture. Spring Boot needs its own comparison against the same assertions.

## Milestones and acceptance criteria

These are proposed priorities and exit tests. Time boxes describe the first experiments, not delivery commitments.

| Order | Accountable role | Deliverable | Evidence required to advance |
| --- | --- | --- | --- |
| 0 · First two weeks | Model and QA leads | Versioned capability inventory, neutral operation plan and test runner | Every modeled construct classified. Unsupported requests fail before writing. Run the same fixtures on a clean worker and preserve all owned files through two regenerations. |
| 1 · Next two weeks | Runtime and access leads | A protected store operation in Spring and a second runtime | Match scoped allow and deny decisions, validation, status codes, OpenAPI and error bodies. No external lookup from the downstream permission checker. Test upgrades from the previous catalog. |
| 2 · First transactional slice | Data lead | Create, update and cancel an order on PostgreSQL | Race two writers, retry the same request and inject a rollback. One committed change and one durable business event. Verify migrations on populated data and restore from backup. |
| 3 · Asynchronous behavior | Messaging lead | Outbox, inbox, subscriptions, CQRS projections and event-sourced aggregate | Replay historical events, force duplicate delivery, interrupt the consumer and rebuild an empty projection. Live broker and database tests establish equivalent state and no duplicate business effects. |
| 4 · Coordination | Workflow lead | Refund saga and approval workflow with a human deadline | Restart at every durable boundary. Test timeout, compensation, duplicate callbacks, cancellation and manual recovery. Compare the transition trace and external effects. |
| 5 · Usable applications | UI and accessibility leads | Store console with generated forms, lists, actions and a shell | Complete the same job from desktop and mobile, keyboard only and two locales. Compare visible actions, row scope, field validation and server-side decisions. |
| 6 · Breadth | Integration and platform leads | Remaining model families, transports, providers and integrations in the inventory below | Require a documented adapter or a clear rejection for each requested capability. Run provider-specific fixtures, including failure and migration, before marking a combination supported. |
| 7 · Release qualification | Operations and product owners | Reproducible release, supported upgrade path and a limited production pilot | Agree service objectives first. Measure load, latency, errors, backlog, cost, recovery time and tolerated data loss. Rehearse rollback and disaster recovery, then obtain operator and business acceptance. |

**Sequence.** Start UI and projection fixtures alongside the first write operation. Run operations, custom ownership and compatibility checks from the first milestone. Prove a difficult feature first in Spring and one contrasting runtime, then extend that exact contract to every other profile before claiming parity. Reserve one implementation team for fixing gaps discovered in existing Spring features.

## The order cancellation acceptance test

1. Seed an order in Palma, a second tenant, a Madrid order and an operator who can cancel only in Palma. Give the operator a global read permission. Check direct access, team access and grant removal. Use a configured identity provider and trusted resource scope.
2. Submit the same cancellation twice with one idempotency key and race a different request with a stale revision. Check the defined responses and one state transition. Confirm the denied operation writes no business state.
3. Interrupt the service after commit and before broker acknowledgement. Recovery can deliver an event twice. Each consumer applies one logical effect. Check correlation IDs across HTTP, storage, broker and traces.
4. Force a refund failure after inventory release. Verify compensation, subsequent approval after a restart and an auditable final state. A permanently failing dependency enters a visible recovery queue.
5. Empty the projection, replay from the beginning and compare the normalized read model. Rehydrate the event-sourced order from a snapshot plus later events and compare it to a full replay. Include a previous schema version.
6. Verify that UI, API and export agree for each role and tenant. Regenerate after adding a field and again after renaming an operation. Verify migration behavior and preservation of reviewed code.

## Coverage inventory

Each workstream owns a set of collections and an acceptance test. Nested definitions inherit the workstreams and test plans of all collections that reach them. Ownership means responsibility for evidence. It does not imply that any runtime passed the test.

### Review schema changes

From the repository root run `python3 sample/portable/inventory.py`. CI compares the editor schema with [the reviewed inventory](inventory-baseline.json) and prints a diff on failure. The separate `EditorSchemaTest` checks that the editor schema matches the Java generator. The inventory covers collections, definitions, nested properties, types, required fields, constraints, references and enum members. It ignores descriptions, titles, examples, comments and ordering within enums or required lists. It follows local references to top-level definitions, including cycles, and rejects broken references and unreachable definitions.

1. Review the diff with the affected workstreams. Add each new collection to exactly one row. Check the acceptance test for each new field or enum value, including any required runtime rejection. Update the test plan and add the relevant behavioral tests.
2. Run `python3 sample/portable/inventory.py --write` to refresh the baseline deliberately. This command checks ownership and test-plan completeness before writing. It cannot verify the adequacy of the plan.
3. Inspect `git diff -- sample/portable/inventory-baseline.json`, install `defusedxml==0.7.1` in a virtual environment, run `python3 -B sample/portable/test_inventory.py` and rerun the inventory without `--write`. Commit the reviewed baseline alongside the schema change and tests. CI never refreshes it.

| Workstream | Model collections | Required test |
| --- | --- | --- |
| Requirements and design | requirements functionalAnalyses hlas workshops stories solutions systems notes areas decisions | Trace a requirement through the design to a passing and then deliberately failing scenario. Verify exports, search, stable links and revision history. |
| Architecture and editor | projects boundedContexts contextMapRelations externalSystems archimateElements archimateRelations views diagrams interactions | Round-trip YAML, split files and JDBC through all editing surfaces. Compare IDs, links, visual layout and semantics. Test imports, large views, undo and concurrent changes. |
| Packaging | services modules | Reassign a module, regenerate one service and switch runtime twice. Keep omitted services untouched on partial runs. Reject incompatible assignments before file writes. |
| Domain and persistence | aggregates entities valueObjects domainServices invariants businessRules enums | Test CRUD, references, lifecycle guards, unique keys, collections, optimistic locking, soft deletion and transactions. Treat relational, document, memory and event-sourced persistence as different contracts. |
| Fields and rules | models modelMappings transformations codeTables featureSwitches | Exercise each validation and transform. Include money rounding, currencies, nulls, dates, time zones, business calendars, sequences, enums, localized labels and scoped defaults. Check computed fields and number patterns per scope, year and field, and that a portable service refuses both until it can apply them. |
| Operations and ownership | useCases customCodes bddScenarios | Execute every legal step on each supported carrier. Reject illegal combinations. Verify changed signatures, deleted hooks, reviewed AI changes, failures, retries and developer edits. |
| Event history | domainEvents applicationEvents integrationEvents | Test stream versions, expected revision, snapshots, schema evolution, upcasting and recovery. Replay a previous release against the current model. Compare JSON, Avro and Protobuf where selected. |
| Read side | projections readModels queryServices eventAggregations | Test create, update, delete, upsert and custom projection handlers. Compare rebuilds, lag, checkpoint recovery, missing events, late updates and aggregation windows. Verify document, relational, key-value and in-memory stores separately. |
| Delivery and data movement | subscriptions flows etlFlows scheduledTriggers | Exercise capture, transformations, offsets, redelivery, dead letters, jobs per scope and after a day is closed, overlapping triggers, aggregates kept from another system until they are taken over, backfills and daylight-saving transitions. Verify each broker and change-capture connector separately. |
| Long-running work | sagas workflows workflowGateways processes | Test retries, durable timers, parallel paths, human tasks, compensation failure and a safe resume. Preserve old process IDs and compare execution traces when moving to workflows. |
| Channels | apis proxyApis gateways mcpGateways | Run consumer and provider contracts, timeouts, retries, rate limits, pagination and compatibility checks across REST, async, SOAP, gRPC and MCP where applicable. |
| User experience | pages components buttonGroups uiAdapters uiShells uis | Test lists, queries, component binding, navigation, master-detail, validation, forms, uploads, responsive layout, localization, accessible keyboard interaction and state after refresh. |
| Identity and access | identityProviders roles | Test user provisioning, scoped grants, revocation behavior, service identities, tenant boundaries, field visibility, row filters, audit history and personal-data lifecycle. |
| Content and communications | contentTypes contentStores documents notifications | Round-trip a document with attachments. Verify retention, versions, delivery retries, templates, locale, missing media, deduplication and permission changes. |
| Runtime AI | aiAgents rags | Evaluate retrieval relevance, source attribution, tenant filtering, provider failure, latency, cost and human approval of side effects on a fixed evaluation set. |
| Deployment | deployments domains urls | Verify environment overlays, DNS and TLS configuration, infrastructure plans, secret references, tenancy modes, health, scaling, logs, metrics, tracing, migrations, scheduled and checked backups, and recovery from one. |

## Contracts that apply everywhere

- **Behavior first.** Give each example a fixed input, observable result, effects, failure mode and expected trace. A test that passes after a deliberate wrong result cannot qualify a feature. Normalize generated IDs and clocks only where the contract permits variation.
- **Code ownership.** Hash generated files, compare clean builds, preserve every developer-owned byte and never silently delete orphaned custom work. Treat AI output as a review candidate. Keep model version, target, contract hash, diff, tests and reviewer with each accepted change. Fail on stale signatures instead of guessing at business logic.
- **Compatibility.** Keep representative databases, events, UI models and clients from supported releases. Exercise rolling upgrades with mixed versions, including schema changes and rollback. Require a reviewed migration plan for breaking changes.
- **Human workflow.** Test the editor, CLI, plugin, diagrams, imports, generated manuals and executable examples against the same schema. Maintain language-specific debugging and extension guides.
- **Evidence.** For every capability record the profile and provider versions, model revision, test name, build URL, date, owner and outstanding limits. Use planned, experimental, verified and supported states. Supported requires verified behavior, runbook, upgrade and rollback evidence, monitored pilot and a named maintainer. A failed gate removes the claim until resolved.

## First delivery backlog

1. **Model team** — diff the schema inventory in CI, including nested fields and enum additions. Require an owner and test for every new semantic construct.
2. **Runtime team** — move transport-independent validation and mapping into a shared typed operation plan. Test schema parity, error envelopes and nullability before expanding transports.
3. **QA team** — run the six portable profiles, Spring baseline, Modux Access and a stateful order reference in isolated CI. Save logs and contract results by runtime. Publish skips with reasons.
4. **Access team** — add scoped policy bindings to the plan and verify the same local authorization outcomes in Spring and a non-Java service. Preserve catalog bit positions.
5. **Data and operations teams** — add the PostgreSQL cancellation fixture with contention, replay and restart probes. Define service objectives and failure budgets with the operator before running a pilot.

Review priorities after each milestone based on observed failures and actual adoption. Do not fund seven separate copies of the business semantics.
