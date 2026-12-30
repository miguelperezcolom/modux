---
name: modux-model
description: Author a modux domain model by editing its YAML files directly — the metamodel in brief, the JSON schema, the referential rules the schema cannot express, and the validate/generate loop. Use when creating or changing a model in a repo's modux/ directory (aggregates, bounded contexts, use cases, relations, workflows), or when `mvn modux:validate` fails.
---

# Authoring a modux model

A modux model is **a directory of YAML files in the repository**, one file per element,
versioned next to the code it generates. You edit it with Read/Edit/Write like any other
source. There is no server to call and no tool surface in front of the files.

```
mi-proyecto/
├── .modux/                         ← the model. The directory's name is what makes this a
│   │                                 modux project (`mvn modux:*` also accepts `modux/`).
│   ├── model-driven-store-schema.json
│   ├── projects/{id}.yaml
│   ├── boundedContexts/{id}.yaml
│   ├── aggregates/{id}.yaml
│   └── …                           ← one directory per element type
└── src/main/java/                  ← generated + hand-written
```

**One repository is one project.** There is no "current project" to select.

## Start here: the schema is the metamodel

`.modux/model-driven-store-schema.json` defines every element type and every field — what
can be said at all. **Read it before inventing a field**; a field that is not in the schema
does not exist, and the generator will ignore it silently.

Regenerate it after upgrading modux:

```bash
mvn modux:schema
```

## The shape of the metamodel

Three layers that are easy to conflate:

| Concept | What it owns |
|---|---|
| **Bounded context** | **Meaning.** The domain language: aggregates, use cases, domain events. |
| **Module** | **Packaging.** How a context's elements are distributed into buildable units. |
| **Service** | **Deployment.** A service deploys modules; it is what becomes a runnable app. |

A bounded context is born with a **main module** (`{contextId}-main`), and a service deploys
that module. If you add a context by hand, add its main module too, and add the module's id to
a service's `moduleIds` — otherwise the context exists but nothing deploys it.

A service's optional `targetProfile` applies to every module it deploys. The default is `java-spring-boot`.
Quarkus, Micronaut, ASP.NET Core, Axum, FastAPI and Fastify profiles cover public scalar HTTP
operations only. Never change access policy to satisfy a target. Review portable AI proposals
before manually adopting code into a custom hook. Inspect the deployment with `mvn modux:targets`.
Keep an explicit target when editing a service, even when it is unavailable in this build.

### Notes of a workshop

`workshops/{id}.yaml` holds notes in the order things happen: `notes: [{id, kind, text, elementId?, together?}]`, `kind` one of
`EVENT | COMMAND | POLICY | ACTOR | AGGREGATE | READ_MODEL | EXTERNAL_SYSTEM | HOTSPOT`. `together: true` puts a
note at the same moment as the one before it. They generate nothing. When you turn
one into an element, write the element and its id in `elementId`; use the one that is already there if there is one.
What the source does not settle is a `HOTSPOT`: never decide it yourself.

`stories/{id}.yaml` tells how the work is done: `notes` (who and what, each once; `kind` one of `ACTOR | EXTERNAL_SYSTEM |
WORK_OBJECT | AGGREGATE`) and `sentences: [{id, actorNoteId, activity, objectNoteId?, then?: [{activity?, noteId}], elementId?}]`
in the order they are told; every `*NoteId` is a note of the same story. A sentence becomes a use case, except when an
external system does it. Add it to `allowedUseCaseIds` of the role only if you create the use case: never widen who may
use one that was already there because a story says so.

### Writing down a functional analysis

From a document of the business (an «AF»), write one `functionalAnalyses/{id}.yaml` (`objective`,
`outOfScope`, `source`, `requirementIds`, `useCaseIds`) and a `requirements/{id}.yaml` per requirement:
`code` as the document has it, `name` in a line, `kind` (`FUNCTIONAL` | `NON_FUNCTIONAL`), `description` in its
own words, `criterion` with its figures. When reading a newer version, match by `code` and keep the ids.

- Never invent a requirement, a figure or a criterion the document does not give: leave it out and say so.
- Its use cases are `useCases` with `name` and `description`, in no bounded context until they are designed.
- `resolvedByIds` is for what is designed: any elements. Fill it when designing, not when reading.
- A scenario of a use case proves requirements with `requirementIds`. Name only those its test really checks;
  the state (`Proven`, `Fails`…) is worked out by `modux:af` from the last `modux:test-report`.
- `systems/{id}.yaml` is one of our systems seen from outside, or a part of one (`parentSystemId`); an `archimateRelations` line of type
  `association` with `label: uses` says who uses it. Drawn and documented, never generated.
- `hlas/{id}.yaml` tells the design over views (`summary`, `analysisIds`, `views: [{view, comment}]`, `decisionIds`):
  `view` is the file of a view that exists (`views/x.modux-view.yaml`), not its `viewId`. `mvn modux:hla` writes `docs/hla/`,
  with the image of each view the editor saved (`x.modux-view.svg`): never write or edit that file by hand.
  Optional `reviewProfiles` selects printable HTML reviews per HLA (default `[TOGAF]`, also `ISO_42010`, `ISO_21502`,
  `ISO_29148`, `ARC42`, `LIFECYCLE`). Capture known facts only in `revision`, `stakeholders`, `constraints`, `baseline`,
  `target`, `gaps`, `roadmap`, `risks`, `governance`, `runtimeNotes`, `acceptance`, `maintenance` and `retirement`.
  LIFECYCLE also writes a scoped `*.lifecycle.json` with stable IDs, scenario results and review gaps.
  Leave unknowns blank. These are tailored review aids. Never infer approval or standards compliance from a rendered file.
- `decisions/{id}.yaml` is an ADR (`name`, `decision`, `rationale`, `status`); elements cite it in `decisionIds`. To change a decision
  already taken, never rewrite it: add another with `supersedesDecisionIds: [old]`, and cite the new one where the old one was
  (`stale-decision` says where). A decision is `ACCEPTED` only when somebody took it; yours are `PROPOSED`. `mvn modux:adr` writes `docs/adr/`.
  `rules: [{kind, fromIds, toIds, exceptIds}]` makes it checked: `NO_CALLS`, `NO_DEPENDENCY` or `ONLY_FROM`, between contexts, services or external
  systems. If `decision-broken` stops you, change the design; never add an exception, or change or withdraw the decision, unless the person says so.
- `evidence` is for people to give. `mvn modux:af` writes the documents in `docs/af/`.

### Describing what modux does not build

Any system can be described, not only the parts modux generates. What has no modux concept —
a database or a cache (`SystemSoftware`), a topic (`Artifact`), a server (`Node`), a business
process, a data object, a location… — is an **ArchiMate element**, one file in
`archimateElements/` with its concept in Archi's spelling:

```yaml
id: pagos-db
name: pagos-db
concept: SystemSoftware
description: The payments database
```

It relates to anything (modux elements included) through an **ArchiMate relation** in
`archimateRelations/` (`sourceId`, `targetId`, `type`: composition, aggregation, assignment,
realization, serving, access, influence, triggering, flow, specialization, association), valid
when Archi's relationship matrix allows it for the two concepts. Both are documentation: they
are drawn and they generate no code. Reach for them only when no modux concept fits — an API, an
external system or a use case still says more than its ArchiMate equivalent. An actor is never
a relation's source: it is only ever served.

### What is planned, and what is on its way out

`state: FUTURE` on a system, external system, context, service, aggregate, use case, event, API, workflow, process or
page: it is drawn and checked, and the system is generated as if it were not in the model. What is inside it, the links
to it and the data only it uses follow without a mark. Something of today that needs it is an error (`needs-future`):
mark that one too, or take the state out. Building it is deleting the line. Never leave something half-modelled as
present to «finish later»: mark it.

`state: DEPRECATED` on the same elements: generated as always and marked (`@Deprecated`, OpenAPI). What stays and uses it
is a warning (`uses-deprecated`). Mark it before deleting something other systems call.
Use cases, APIs and events also take `sunsetDate: "2027-06-30"`, the day they are withdrawn: callers are told, and from that day deleting them is a safe change.

## The rules the schema cannot express

The schema guards shape. These are the ones that break a model while still validating:

1. **Every id reference must resolve.** Any field ending in `Id` or `Ids` must name an element
   that exists in the model. This is the single most common breakage from a hand edit.
   The one exception is `referencedRepositoryId`, which is legacy and points outside the model —
   see «Referencing another project» below. The schema says so on the field itself.
2. **Back-references are two-way.** An aggregate declares nothing about its context; the
   *context* lists it in `aggregateIds`. Adding `aggregates/agg-x.yaml` without adding `agg-x`
   to its context's `aggregateIds` produces an orphan the editor will not draw.
   The same holds for `useCaseIds`, `valueObjectIds` and `services.moduleIds`.
3. **An aggregate exists to preserve its invariants.** It is a set of entities bound by business
   rules that must always hold; with no rule to protect, use a plain model. Aggregates carry `modelId` pointing at a `models/`
   element. The convention is `model-{aggregate id without the `agg-` prefix}`.
4. **Deletion has preconditions.** A bounded context with aggregates, or an aggregate with
   entities, cannot be deleted until those go first.
5. **A module is deployed by exactly one service.** Do not list the same module id under two
   services.
6. **Invariants are nested, and polymorphic.** They live inside their owner's `invariants`
   list, and the owner may be an aggregate, a value object *or* an entity — not in a
   top-level directory.
7. **Sagas and workflows have an execution ceiling per step.** A cycle without a bound is
   rejected: the build refuses workflows that can loop forever.
8. **A workflow must be startable from a bounded context.** It lives outside every context, but
   its generated definition has to end up on some running service's classpath — so it needs a
   trigger (`triggerAggregateId`, `triggerDomainServiceId` or `triggerUseCaseId`) naming
   something a context owns, or at least one step with a `targetUseCaseId`. Without that it
   generates nothing at all. `triggerEvent` alone is NOT enough: it says what starts the
   workflow, not from where.

9. **Scope is declared once, not as a field per model.** Rows that belong to a branch, a company
   or a tenant: put `scope: {field: branchId, claim: …}` (and `tenancyStrategy: SHARED_SCHEMA`) on
   the project. Every aggregate gets the column, stamped and enforced; list shared tables in
   `scope.globalAggregateIds`. Do not add `branchId` to every model by hand. Which rows a user may
   see beyond that is an `accessPolicies` entry on the context
   (`resource.deskUser == subject.username or subject.hasRole('MANAGER')`): it is generated.
   Event-sourced aggregates and child rows follow too. A read model is scoped only when its
   model declares the scope field, so declare it there (the projection fills it in). The app's
   header gets the scope selector for free.

   **Permissions of the system's own** (`authorization.mode: LOCAL_PERMISSIONS` on the project; see
   `doc/src/content/docs/manual/own-permissions.md`): the provider only says who somebody is. Each
   context declares its `permissionCatalog` (concrete actions, `orders.cancel`, never a role); a use
   case names one with `permissionId`, an aggregate's screens with `permissions`, a query service
   with `permissionId`; the kind of scope is `scope.grantType`. `allowedRoles` does nothing there.
   A field that only some of those who see the row may see (a margin) goes in the aggregate's
   `permissions.fieldPermissions` (`{fieldId, permissionId}`); only for a value nobody types.
   What asks for no permission is refused to everybody, and validate says so. Never edit or delete
   `permissions.lock`: it says which bit is whose, forever. Renaming a permission is retiring it and
   adding another.

10. **A period is one `dateRange` field, not two dates.** `validity: dateRange` becomes
   `validityFrom`/`validityTo` columns, a `DateRange` value, a from ≤ to check and
   `findOverlappingValidity(from, to)`. «No two overlap» is an invariant condition
   `validity does not overlap within roomTypeId` (no `custom`): generated, not a hook.

11. **An amount names its currency; it is not two loose fields.** `price: money` with
   `currencyField: priceCurrency` adds that column next to it. If the model already has the field
   (`currency`), several amounts share it. The project's `money` (`defaultCurrency`, `rounding`,
   `currencies: [{code, scale, rounding}]`) sets the rules. The aggregate fills the default
   currency (per scope: `modux.money.default-currency.<scope>`), refuses unknown codes and rounds
   each amount to its currency on every change. Do not write rounding hooks.
12. **Counts that must not lag are a `counter`, not a Custom projection handler.** Stock,
   availability per class × day, seats: a projection with `sourceAggregateId` and
   `counter: {key: {vehicleClassId: ""}, days: {field: day, from: pickUp, to: dropOff, exclusive: true},
   measures: {booked: units, bookings: "1"}, when: "status != 'CANCELLED'"}`. The aggregate's
   repository updates the read model in the saving transaction (old contribution out, new in,
   locked rows), `{ReadModel}Counts.find(key…, from, to)` reads it, `rebuild()` recounts.
   The read model must be in the aggregate's context.
13. **Configuration the business changes is a feature switch, not a constant or a Setting
   aggregate.** `featureSwitches/{id}.yaml` (`name`, `boundedContextId`, `type`
   bool/integer/string/choice, `defaultValue`, `levels`). Read it as `feature('key')` in
   invariants, preconditions and guards, and as `visibleWhen` / `requiredWhen` on a field. Values
   are set per USER → UNIT (scope) → GROUP → GLOBAL on the `feature-settings-<context id>`
   screen (put it in a menu).
14. **A file is a content, not a URL in a text field.** Contract PDFs, photos, videos: a
   `contentTypes/` element (`boundedContextId`, `accept`, `maxBytes`, `access`, `sharing`) and a
   `type: file` field with its `contentTypeId`. Without it the field is a plain text. Who sees it is
   whoever reaches the row and matches `access`; per-file lists and links that expire are runtime
   data within `sharing`'s limits, not model. Where it is kept is a `contentStores/` name, bound in
   each environment's `contentStores` (S3-compatible). Never write its keys in the model.
15. **A domain is modelled when it needs more than its hosts.** Mail, SPF, DMARC, a verification:
    `domains/` with `name`, `provider` (NETLIFY, CLOUDFLARE, HETZNER, GODADDY; none = by hand) and
    `records` (`name` relative, `type` A/AAAA/CNAME/MX/TXT, `value`, `purpose`). The hosts of `urls/`
    are not records: the deploy points them. `mvn modux:dns` shows the difference and only
    `-Dmodux.apply` acts. modux never changes nor removes a record it did not create. Never write the
    provider's token in the model.

## Fields that become selectors on a screen

- **A state with fixed values is an enum**: `basicType: false` plus `enumId` naming an `enums/`
  element. The screen shows a select and the domain gets a Java enum. The enum constants come from
  each value's `id`.
- **A field named `{aggregate}Id` picks an instance of that aggregate** (`libroId` is a Libro) when
  the aggregate is in the same context and has CRUD pages. The screen shows a searchable list.
  Any other name references it with `referenceAggregateId` (`returnsTo` → `agg-warehouse`, a self
  reference such as `replacedBy`): same picker, the label in listings, loaded by `ReadAggregate`.
- **A list of codes is a code table, not an aggregate.** `codeTables/{id}.yaml` with `name`,
  `boundedContextId`, optional `scoped: true` and extra `fields`: code, description, active,
  sequence (+ `scopeId`), a unique code, its CRUD screen and `GET /lov/{name}`. Reference it with
  `referenceAggregateId: <code table id>`. Descriptions users read in their own language: `translatable: true`
  (translations edited per code, `/lov` answers by `?locale=` / `Accept-Language`).
- **Fields several models share go in a mixin**: a model listed in `mixinModelIds` adds its fields
  before the model's own (audit fields, a scope). Never copy them into every model.
- **A code unique within a scope is a unique key**, not a hook: `uniqueKeys: [[region, code]]` on
  the aggregate gives a unique index, `findByRegionAndCode` and a 409 on a repeated key.
- **`validations` make a field required on screen**: `NotEmpty` for text, `NotNull` otherwise.
  The others (`Size` `max=20`, `Min`/`Max` `0`, `DecimalMin` `0.01`, `Digits` `7,2`, `Pattern` regex,
  `Email`, `Positive`…, `Future`/`Past`…) are checked by the form and by the domain (400); a rule
  across fields is a model-level `validations: [{condition: "validTo >= validFrom", message: …}]`.
- **Lines that must be queried on their own are a child collection, not a list.** A list of a model
  (`type: array` + `modelId`) is one JSON column. Rows to search by date or code (daily lines,
  dated prices) are an entity with `parentAggregateId` + `isCollection: true`, named by a field
  with `entityId` + `collection: true`: a child table with a foreign key, `@OneToMany`, queries by
  parent and by any column (`{Entity}QueryService`), and the same inline grid on screen.

9. **A lifecycle is enforced, not documented.** With `lifecycle` on an aggregate (`stateField`,
   `initialState`, `transitions` naming `operationId`s) the generated aggregate is born in the
   initial state, each operation runs only from the states its transitions leave and moves the
   state itself — so an operation's `intent` must NOT set the state again. Mark the state field
   `readOnly: true`. Every `fromState`/`toState` must be one of `states`. One operation with
   several outcomes is several transitions from the same state with a `guard` each (invariant
   language, tried in order, 409 when none holds), not a hook that sets the state. States and
   allowed moves that users configure go in code tables: `statesFrom` (attributes read as
   `state.<field>` in rules), `transitionsFrom` (rows with `fromState`/`toState`), and
   `changeOperationId` for one generic «change status» operation.
    To say what a deletion does, give the aggregate `deletion: {title, confirm, previewUseCaseId}`:
    the listing's button has that `title` and the dialog shows what the use case answers for the
    chosen row (one input field of type `string`, an output, same bounded context). A use case that
    is a row action asks first when it has `confirm: "Disable this account?"`. What must keep its
    history is not deleted: a lifecycle state and an operation.
10. **An aggregate with operations loses its generic edit** — unless `editable: true`, and then only
    in `lifecycle.editableStates` (a draft). `readOnly` fields keep their stored value on that edit.
    What only a use case may create, or nobody delete (an invoice, a payment), says `creatable: false`,
    `deletable: false`. If an operation adds to what it read (`paid + input.amount`), also set
    `optimisticLockingEnabled: true`, or one of two at the same time is lost.
11. **What the caller must not give, the system supplies.** An operation's input field with
    `systemValue` (`CURRENT_USER`, `CURRENT_USER_NAME` to show who, `NOW`, `TODAY`/`BUSINESS_DATE`, `BUSINESS_NOW`, `SEQUENCE`) is filled
    by the use case, never taken from the command (`TODAY` is the business date of the caller's scope,
    rolled by the night audit; `today` in an invariant or precondition too): «approved by», «requested at», an issue number without gaps. A «whoever asked
    cannot approve» rule is then an invariant over two such fields — invariants are checked after
    every operation.
12. **What the caller must not see goes in the event, not the output.** A use case's `outputModelId`
    is what the caller gets back; the event it publishes has its own model. Fields the event needs
    and neither the result nor the command has (a confirmation link, a token) are handed over by the
    last custom step in a generated `{UseCase}Outcome`. Never reuse the event's model as the output
    when it carries a secret.
13. **Every border needs a signed-in caller.** In a model with roles or an identity provider, a use
    case's REST, SOAP, gRPC and MCP borders answer only authenticated callers. `publicAccess: true`
    opens that use case to anonymous callers: set it only for what is meant to be public, never as a
    way round a 401. A model with neither roles nor an IdP declares no authorization, and the linter
    warns (`no-authorization-declared`).
14. **A role is granted a use case one of two ways, and both are enforced.** Either the use case
    lists the role in `allowedRoles`, or the role lists the use case in `allowedUseCaseIds`. The
    roles that may run it are the union of both. A use case granted only through roles also lets in
    the system identity (workflows, subscriptions, scheduled triggers). One that lists its own
    `allowedRoles` must add `SYSTEM` if the system runs it. Use role names (`PROMOTORA`) in
    `allowedRoles` and role ids (`role-promotora`) in references such as a notification's
    `recipientRoleIds`.
    A person who does not sign in is an actor too (`roles`), with `anonymous: true`: no login is
    generated for them, and a use case drawn only to them is public.
15. **Values the generated code hands to Spring or to SQL are checked.** A scheduled trigger's
    `cronExpression` is a Spring cron expression (six fields, or a macro like `@daily`), its
    `timezone` a zone id (`Europe/Madrid`), and an external system's table name a plain identifier.
    Anything else is an `unsafe-name` error and the model is not generated.
16. **Settings are environment variables, not the model.** The generated systems read secrets and
    deployment choices from the environment: `MODUX_AUTH_SECRET` (login and message signatures),
    `MODUX_USER_<ROLE>_PASSWORD`, `MODUX_TRUSTED_ORIGINS` (browser pages of other origins that may
    call the API), `MODUX_TRUSTED_PROXY_HOPS` (proxies in front of the gateway),
    `MODUX_BUS_MAX_AGE` (how long a message signature holds, `P7D`), `MODUX_KAFKA_AUTO_CREATE_TOPICS`,
    `KAFKA_SECURITY_PROTOCOL` / `KAFKA_SASL_*`, `MODUX_LOGIN_URL` (the IDP catalogue's login
    page). Never put them, or a password, in the model.

## Query use cases are Mateu page templates

A use case exposed as UI is a form unless it names a `pageTemplate` — and for a query it almost
always should: `DASHBOARD` (numbers as KPIs, `html`/`markdown` fields as tiles, lists as tables;
`templateFields.items/chartLabel/chartValue` for a chart), `TODO_LIST` (`id`, `title`, `group`,
`caption`), `CALENDAR` (`id`, `title`, `date`), `SMART_SEARCH` (the input as facets) and
`ITEM_OVERVIEW` (one item, opened by id; `title`). Lists are output fields of type `array` of a
model. `itemUseCaseId` names the `ITEM_OVERVIEW` (same bounded context) a row opens. A field with
`stereotype: html|richText|markdown` is edited with an editor, shown rendered and stored whole.

## Workflows speak EventConductor's language

A workflow is run by [EventConductor](https://eventconductor.mateu.io/), and modux generates its
definition — so the engine's vocabulary is the one the model uses. A step's `type` is one of
EventConductor's own:

`START` · `ACTION` · `JOIN` · `FORK` · `END` · `USER_TASK` · `PROCESS` · `TIMER` ·
`WAIT_FOR_MESSAGE` · `SEND_MESSAGE` · `RULE`

Two things follow that are easy to get wrong by hand:

- **A step with a `roleId` or a `formPageId` is a `USER_TASK`**, not an `ACTION`. Leave `type`
  out and it is inferred from exactly that; write `ACTION` on a step with a role and you have
  told the engine a person's task is automated work.
- **modux says `dependsOnStepIds`, the engine says preconditions.** Same edge; the translation
  happens at generation, so declare dependencies the modux way.

- **Wait for a date / do it per element** → a `type: TIMER` step with `timer: {duration: P3D}` or
  `timer: {date: "${depositDueDate}", offset: "-P3D", at: "09:00", zone: "${propertyZone}"}`; a step
  with `forEach: {items: installments, as: installment}` runs its use case once per element (the use
  case field named like `as` receives it). Both are EventConductor's own TIMER / `forEach`.
- **An event about something that may never have reached this service** (a cancellation of a
  booking never projected) → the step that looks it up gets `whenNotFound: END`: its use case's
  404 ends the workflow completed instead of failing after retries. `compensationUseCaseId`
  undoes a step when a later one fails (e.g. reactivate what was cancelled when the PMS refuses).

An older model saying `TASK` or `SPLIT` is migrated on load (`SPLIT` → `FORK`). The schemas
themselves live in `model-driven-generator/src/main/resources/eventconductor/`, copied from
EventConductor — when the two disagree, the one that is wrong is modux.

## Referencing another project

A repository holds one project, so referencing another project is referencing another repository.
It appears in this model as an `externalSystems/` element carrying two different things, and the
difference is the whole point:

- a **snapshot** — the other project's name and its exposed use cases, copied in. This is what
  generation reads, which is why a build never needs the other repository present. Do not
  hand-maintain it; it is refreshed from the source.
- a **coordinate**, `referencedProject`, saying where that source is:

```yaml
referencedProject:
  gitUrl: git@github.com:acme/checkin.git   # the identity — means the same to everyone
  branch: main                              # optional
  path: ../../checkin/modux                 # optional: only when the checkout is not a sibling
```

Prefer `gitUrl` alone. A sibling checkout is found from it with no network and nothing configured,
and unlike a path it does not encode where *your* machine keeps things. `path` is an override.

`referencedRepositoryId` on the same element is the old form — an id into `~/.modux/repositories.yaml`,
a file that lived on one machine. Never write it. A model still carrying it is migrated on load
where that registry survives; where it does not, the snapshot still stands and only refreshing is
lost.

## The loop

Always, after editing:

```bash
mvn modux:validate     # references, duplicate ids, generation conflicts and the lint catalog
mvn modux:generate     # checks again, then generates into the project's declared outputPath
mvn -q test            # the generated code has to build
```

If Git stops with the model in conflict, run `mvn modux:merge` before touching the markers: it merges by id and
leaves only what both sides changed. Validate after any merge.

`modux:validate` reports every dangling reference with the element and field that carries it.
It also stops on declarations that collide once generated — two elements of a context that become
the same class (case aside), two contexts that become one package, two services with the same name
or port, a field named `class` or declared twice — and on the ERROR rules of the lint catalog.
`modux:generate` runs the same checks and generates nothing while any remains.
Fix the model, not the generated code.

## Use cases: what becomes code, what becomes a hook

A step the generator can write for real is generated (publish an event, the CRUD of an aggregate).
Anything that needs a business decision becomes a **hook** in `{service}-custom`: a `Custom` step
(its `intent` is the spec), and also an aggregate operation, saving an aggregate nothing loaded, or
calling another use case. Reject from a hook with `BusinessRuleException.invalid/notFound/conflict`
(400/404/409 with that message).

**A step's inputs come from what the use case has at hand**, matched by field name, newest first:
the command, then what each earlier step produced — a mapping's target, a gateway's answer, another
use case's response, an aggregate it created or loaded (and, once saved, its `{aggregate}Id`). When
every input is at hand the step is real code; when one is missing it becomes a hook. So name fields
alike across the models a pipeline chains (`codigoBloqueo` in the response and in the aggregate).

A field with no origin is generated empty (`null`): `modux:validate` warns with `field-without-source`,
says which element and field, and suggests the one at hand with a similar name. Give it a source; do
not leave the warning.

- **A `Custom` step declares what its code does**: `publishesEventIds`, `changesAggregateIds`, and `readsIds`
  (aggregates, read models, query services it only looks at). `modux:validate` compares it with the custom
  zone (`custom-code-differs`): when it warns, make the model or the code true, whichever is wrong.
- **A new aggregate is born, not hand-built.** A `SaveAggregate` of an aggregate nothing loaded, or a
  `CallAggregateOperation` of a `type: CREATE` operation (the aggregate's factory), builds it with
  `X.of(...)` from what is at hand — no hook, as long as every field of its model is there (the
  lifecycle's state field may be missing: the factory sets it) and none is a value object or list.
- **An aggregate is loaded by its id or by a natural key.** `ReadAggregate` finds by the command's
  `id` / `{aggregate}Id`, or else by a model field marked `identifier: true` (a basic string: a
  locator, an invoice number) that the command carries under the same name — the repository port gets
  `findBy{Field}`. What it holds is then at hand for later steps and for the result.
- **An operation that is only a lifecycle transition needs no hook.** A `CUSTOM` operation with no
  input, body, sets, preconditions, events or intent, run by a lifecycle transition, is the
  aggregate's own method (it checks the state and moves it): no operation class, nothing in the
  custom zone; a `CallAggregateOperation` of it on a loaded aggregate is a plain call.
- **Mapping rules transform with the closed catalog, not with Java**: `expressions: [{transform:
  FORMAT_DATE|PARSE_DATE|SCALE|TEMPLATE|CONSTANT|DEFAULT|LOOKUP|UPPER|LOWER|TRIM, argument: …}]` (a date
  pattern, a power of ten, `"Hola {nombre}"`, a value, a code table `"DBL=DBLK; *=ROH"`).
  `outputExpression`/`inputExpression` are Java in the model: the lint warns (`mapping-embedded-code`);
  use them only when the catalog cannot say it.
- **Nested bodies are mapped by path**: `targetPath: "reservations[].roomStay.arrivalDate"` /
  `sourcePath: "reservationIdList[].id"` instead of `targetFieldId`/`sourceFieldId` (`[]` is a list: a
  list of one when written, its first element when read). Import big specs with only what is used:
  `mvn modux:import-openapi -Dmodux.operations="opId,DELETE /path/{id}"`. Gateway credentials never go
  in the model: they are configuration (`modux.gateway.{name}.client-id`…, see the gateways manual).
- **A domain event is emitted by its aggregate** (DEC-02): put a `PublishDomainEvent` step in the
  aggregate operation that causes it, not in the use case. The use case dispatches what the operation
  registered right after it saves that aggregate. A `PublishDomainEvent` step in a use case is for
  application events.

**CRUD pages exist only if a UI consumes the aggregate**: an app with it in its menu
(`menuItems[].aggregateId`), a page bound to it, or a UI shell federating its service. With no
consumer there are no pages, menu or Home, and the aggregate is reached through its APIs (a use
case an external system calls through an inbound ACL gets `POST /v1/{name}`).

`mvn modux:ai-complete` implements the pending hooks of the custom zone from each step's `intent`, with the local `claude` CLI. Write intents that say the rule, the outcome and where each value comes from.

A page with `layoutFile: x.ui.yaml` is drawn in Mateu's visual editor (`specs/ui/x.ui.yaml` next to the model,
created by the first generation, then the user's). `content` keeps saying what it shows and fires; the
drawing binds by the `id` of its fields and the `actionId` of its buttons (`run-{use-case-name}`).

A use case's `scenarios` (`id`, `name`, `text`) say in plain words what it must do in a concrete case,
with its values. Text scenarios start as pending custom tests. For purely declarative mapping use cases,
prefer just scalar `when` and `result` with every required input and the actual expected answer. These
examples regenerate as executable JUnit tests unless a custom test already owns the marker. Never
remove a developer test automatically. Run `mvn modux:test-report -Dmodux.test.strict=true` after
generation to require passing scenarios and fresh, complete service test runs. Keep the ids. `mvn modux:test-report` writes `docs/tests.md`.
Prefer naming the elements: `given` and `then` are lists of `{eventId | aggregateId | invariantId, values}`
(one id each; `invariantId` only in `then`: the rule that refuses it), `when` and `result` are values of
the input and output models. `values`, `when` and `result` are maps of field name to text.

`mvn modux:changes` fails while a change that breaks a consumer or data since the last release has no
record in `changes/` next to the model. Start one with `-Dmodux.changes.record=<name>`; its `why` and
`approvedBy` are for people to give: never make them up, and never edit what is in `changes/released/`.

`mvn modux:hla` writes `HLA.generated.md`, the design document derived from the model; declare
the project's `objective` so its first section says what the system is for.
`mvn modux:arc42` writes the architecture document of the whole system in `docs/arc42/`: `template.md` once, for people to
write in around the `{{modux:…}}` marks, and `architecture.md` every time. Never edit `architecture.md`.

## Do not edit generated code

Generation has two zones (see `docs/design/two-zone-codegen.md`):

- **Generated zone** — overwritten on every run. Never edit it; the change is lost on the next
  `modux:generate`.
- **Custom zone** (`{service}-custom`) — scaffolded once, never overwritten. Business logic
  goes here, implementing the hooks the generated zone declares.

If you want different generated code, change the model or the template — not the output.

## The catalogue reads the model

Generation writes the system's IDP catalogue (`docs/catalog.json`, `docs/catalog.md`; design in
`docs/design/idp-catalog.md`): services, aggregates with their invariants, lifecycle and commands,
workflows and who depends on whom. Nothing in it is written by hand, so what it shows is only as
good as the model: give services an `owner` and a `description`, aggregates and operations a
`description`, invariant conditions an `errorMessage`, and personal-data fields their
`piiClassification` (`PII` or `SENSITIVE`) — the catalogue shows them, and shows the gaps empty.

The same descriptions are the definitions of `docs/glossary.md`, per bounded context. Write what the word
means in that context, not what the element does technically.

## Conventions that keep diffs small

- **File names come from ids**, sanitized (`[^A-Za-z0-9._-]` → `_`). Two ids differing only by
  a special character collide in one file.
- **The store never writes empty values**: no nulls, no empty strings, no empty lists, and
  `false` booleans are omitted. Do not add `aggregateIds: []` — leave the field out.
- **Element order inside a type is not meaningful.** Files load alphabetically. Order *within*
  an element (a use case's steps) is meaningful and preserved.
- Ids are conventionally prefixed by type: `bc-`, `agg-`, `ent-`, `vo-`, `uc-`, `model-`.

## Worked examples

`sample/patterns/` in the modux repository holds hand-authored didactic models, one per
pattern — BFF, ACL, CQRS, event-driven, saga, event sourcing, human process, integrations and
**iPaaS** (one ACL per external system + EventConductor workflows, zero hooks). Read the one that
matches the shape you are building before writing from scratch.
`sample/hla-booking/` is a full realistic model.

## When the editor is the better tool

Geometry (`diagrams/`) is written by the graphical editor in the IntelliJ plugin. You can edit
it by hand, but positions you invent will look arbitrary — prefer leaving the diagram alone and
letting auto-layout place new elements. A model with no geometry at all needs nothing: the editor
lays out every view nobody has placed the first time it shows it.
