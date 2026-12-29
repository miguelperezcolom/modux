---
title: Generating Code
description: How to run the Modux code generator — the Maven plugin, from the project that holds the model
---

<div style="max-width: 920px; margin: 1.5rem 0; aspect-ratio: 16 / 9; border-radius: 14px; overflow: hidden;">
  <iframe src="https://www.youtube-nocookie.com/embed/m6yMS5Ad4uA?rel=0" title="Two zones: the code that is yours" loading="lazy" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" referrerpolicy="strict-origin-when-cross-origin" allowfullscreen style="width: 100%; height: 100%; border: 0; display: block;"></iframe>
</div>

*Two zones: the code that is yours* — generation, the custom zone and ai-complete, recorded. [The whole series: modux in N minutes](https://www.youtube.com/playlist?list=PLUJRhYAO8b3U)

Generation is a goal of the [Maven plugin](/reference/maven-plugin/), run from the project
that holds the model:

```bash
mvn modux:validate    # check the model
mvn modux:generate    # check it again, then generate
```

`generate` reads the model directory (`modux/`, or `.modux/`), refuses to generate while the
model has errors — reported on the element that causes them, not as compiler errors in the
output — and writes the system to the project's `outputPath`. The project, its output path and
its package come from the model; `-Dmodux.outputPath`, `-Dmodux.packageName` and
`-Dmodux.sourceOnly=true` (Maven projects and Java only, no DevOps artifacts) override them.

To regenerate on every build, bind it to `generate-sources`:

```xml
<plugin>
    <groupId>io.mateu.modux</groupId>
    <artifactId>modux-maven-plugin</artifactId>
    <version>0.8.7</version>
    <executions>
        <execution>
            <goals><goal>generate</goal></goals>
        </execution>
    </executions>
</plugin>
```

What generation guarantees:

- **A README, always.** Every project generates `README.md` — name, objective,
  services and contexts, how to build and run locally, how to regenerate. An **empty
  project** generates exactly its folder with that README, nothing else.
- **A default service when none is declared.** A project with contexts but no
  services generates (and [deploys](/manual/deploying/)) through an in-memory service
  named after the project that deploys every context — nothing is persisted into
  your model.
- The output path may use `~` for your home directory; a relative one is resolved from
  the directory Maven runs in.

## Fields with no source

A field has to come from somewhere. `modux:validate` reports (`field-without-source`) the ones the
generated code would leave empty, with the element, the field and how to fix it:

```
[field-without-source] UseCaseEntity 'ConfirmBooking': Nothing gives a value to total of the event
BookingConfirmed: it is left empty. Is total the 'totalAmount' it already has? Use the same name or a mapping. …
```

| What | Where a value can come from |
|---|---|
| A field of an event, or of a call to a gateway or another service | the command, an aggregate read before, the answer of an earlier call, a mapping |
| A field of the answer of a use case | the same; without all of them it answers `null` |
| A field of a read model | any of the events its projections hear, or their mappings |
| A field of a use case a subscription calls | the message, or its mapping |

It is a warning: the model still generates. For a call or a subscription, a field that is not required
(`NotNull`, `NotEmpty`, `NotBlank`) is only advice, printed with `-X`. A `Custom` step that works the
values out counts as their source, and a use case with no steps yet is not checked. Fields are matched
by name, not by type.

### From the editor

In IntelliJ, **Check** in the toolbar of a view runs `modux:validate` and lists everything it finds, not
only this. Choose an element to select it. A field with no source has a button for each model that could
bring it (the command, the message, an event): it adds the field there, and can be undone. **Check again**
tells whether that was all. Lists, enums and nested models are added by hand. The project needs a
`pom.xml` with the `modux-maven-plugin`, as for **Run**.

**Check** reports Maven execution, model diagnostics and whether a navigable report was
loaded separately. A successful Maven process can still report model errors because Check
uses validation-only mode. If the report is missing or incompatible, read the counts from
the notification and open **Run** for details. Counts are unavailable when the Maven plugin
provides neither a usable report nor a model summary. Check the version in the project's POM
before running Check again.

## What happens during generation

For each aggregate, Modux:

1. Processes the aggregate definition and all its fields, operations, events, and invariants
2. Renders each Freemarker template with the aggregate's data model
3. Tidies the Java it writes: braces always, no unused imports. With a JVM that lets it (`--add-exports jdk.compiler/…`, as the development server does), it also formats it with **Google Java Format**
4. Writes each file to the correct location within the output directory

## Generated project structure

```
{output-path}/
├── README.md
├── .gitignore                       # build output, .env, IDE files (never the *-custom modules)
├── docker-compose.yml               # every service + PostgreSQL (+ Kafka, if it uses messages)
├── docker-compose.host-ports.yml    # optional: publishes PostgreSQL and Kafka on your machine
├── up.sh / down.sh                  # the same, without compose
├── deploy/targets.json              # what mvn modux:deploy can target
├── terraform/main.tf
├── e2e/                             # Playwright suite over the running apps
└── {service}/                       # one Maven reactor per service
    ├── pom.xml
    ├── Dockerfile
    ├── k8s/{service}.yaml
    ├── {module}/                    # one per deployed module
    │   └── src/
    │       ├── main/java/{package}/{module}/
    │       │   ├── domain/aggregates/{aggregate}/
    │       │   │   ├── {Aggregate}.java
    │       │   │   └── vo/
    │       │   ├── application/
    │       │   │   ├── usecases/
    │       │   │   ├── query/
    │       │   │   └── out/
    │       │   └── infra/
    │       │       ├── in/ui/
    │       │       └── out/persistence/
    │       └── test/java/{package}/{module}/
    │           ├── domain/aggregates/{aggregate}/{Aggregate}Test.java
    │           ├── application/usecases/…           # one test per use case
    │           └── e2e/                              # Playwright tests
    ├── {service}-app/               # the Spring Boot application (+ application.yaml)
    └── {service}-custom/            # yours: hook implementations, never overwritten
```

Each deployed [module](/manual/modules/#modules) becomes a Maven submodule of its service's reactor — the module lends its name, its bounded context lends the meaning. For a context with only its main module, the output is identical to a context generated whole.

## DevOps & operability artifacts

Beyond application code, Modux emits the operability scaffolding a service needs to run — derived
from the project's and services' configuration:

| Artifact | Location | Driven by |
|---|---|---|
| **Dockerfile** | `{service}/Dockerfile` | multi-stage build; `service.javaVersion`, `service.port` |
| **docker-compose** | `docker-compose.yml` | one entry per service + Postgres (+ Kafka, if the system uses messages) |
| **Kubernetes manifests** | `{service}/k8s/{service}.yaml` | Deployment + Service + optional HPA; replicas, CPU/memory requests & limits, probes, HPA thresholds |
| **CI workflow** | `.github/workflows/ci.yml`, `.modux/quality/` | builds and tests every service, then checks the API contracts (Spectral, oasdiff), the layering (ArchUnit), the code (SpotBugs, Checkstyle), the SBOM (CycloneDX) and the history for secrets (gitleaks); see [Security of generated applications](/reference/generated-app-security/#the-generated-ci) |
| **Terraform skeleton** | `terraform/main.tf` | `project.terraformProvider`, `terraformBackendType` |
| **Code coverage** | inherited in every module pom | JaCoCo (prepare-agent + report) |

These follow the same conventions as the rest of the model: configure the fields on your project
and services, and the artifacts reflect them on the next generation.

## Catalogue and AsyncAPI

Generation also writes what the system **offers and exchanges**, from the same model:

- `docs/catalog.md` (for people) and `docs/catalog.json` (for tools): every API — the use cases
  exposed over REST, per service, with method, path, version and roles — and every topic: the event
  on it, who publishes it (or "outside the system", for events an ACL consumes from an external
  system) and who consumes it (a service's subscription, a workflow it starts);
- `docs/asyncapi/{service}.asyncapi.yaml`: an AsyncAPI 2.6 document per service that sends or
  receives events — `subscribe` for what it publishes, `publish` for what it consumes — with the
  payloads as JSON schemas from the models.

They are regenerated with the code, so they cannot drift from it.

### The glossary

`docs/glossary.md` is the language of the system: for each bounded context, its aggregates, entities,
value objects, enumerations, events, read models and domain services, with their `description` as the
definition. Those nobody has described are listed as *Not defined*. Operations and use cases appear only
when they have a description. A word that several contexts use is also shown at the top, side by side,
because each may mean something different by it.

To define a word, describe its element: in the editor, **Description** in its properties.

### Architecture pictures and C4

`docs/architecture.md` draws, in Mermaid (GitHub and GitLab show it):

- **the containers**: the services with their database, the broker, the shells and the gateway, the workflows, the external
  systems, and who calls, tells or copies from whom;
- **each environment on Kubernetes**: what its manifest installs in the namespace, the hosts people enter through, and what
  is kept outside, such as backups. It never writes credentials.

They come from what is generated and deployed, so they are never out of date. `mvn modux:arc42` puts them in chapters 5 and
7 of its document; generate first.

If you think in [C4](https://c4model.com), its levels are here:

| C4 | In modux |
|---|---|
| System context | The `context` diagram of `mvn modux:arc42`; the system in the [graphical editor](/manual/graphical-editor-guide/) |
| Containers | `docs/architecture.md`; the services of the system in the editor |
| Components | A context opened in the editor: its use cases, aggregates and events |
| Code | The code modux generates |
| Deployment | `docs/architecture.md`, one per environment |

### The IDP catalogue

`docs/catalog.json` and `docs/catalog.md` also describe the system for an internal developer
platform — derived from the model on every generation, never maintained by hand:

- **services**: their owner (`owner`), description, port and the bounded contexts they deploy (with
  the subdomain type);
- **aggregates**: their fields (type, required, identifier, collection and data classification —
  `PII`/`SENSITIVE` from `piiClassification`), invariants (of the aggregate and of its entities, with
  the condition and the error message), lifecycle (state field, initial state, states and the
  transitions with the command that makes each one), commands (the aggregate's operations: type,
  input, output, the domain events they register) and the events they register;
- **workflows**: the event or use case that starts them, the use cases they run and their steps
  (type, use case, compensation, the role of a human task, the agent of an agent step, what each
  waits for);
- **read models**: their bounded context, storage and consistency, the aggregate they are a view of
  and the projections that feed them (from events, an aggregate's state, an external system's
  operation or table, with the rebuild strategy); **query services** with their operations;
- **external systems**: owner, protocol, direction, gateway (base URL, auth, operations with their
  timeout and retries), the WireMock double generated for it, the services that use it and its
  **ACLs** — each bounded context whose use cases call it, with the mappings they translate with;
- **mappings**: source and target model, every rule (copied or transformed: `FORMAT_DATE`,
  `SCALE`, `LOOKUP`…), the use cases that apply it and the external systems it talks to;
- **code tables**: the model's `codeTables` (context, per scope, extra columns), its enumerations
  (values and the fields typed with them) and the **code translations** of every `LOOKUP` (each
  code, what it becomes, and the fallback — or "error: no equivalent");
- **personal data**: every field classified `PII` or `SENSITIVE`, nested ones included
  (`cliente.email`), in aggregates, APIs (input and output), events and read models, with its
  anonymization strategy — where personal data travels, never the data;
- **dependencies**: who depends on whom — `calls` (a use case calls another service's), `uses` (an
  external system, through a gateway or an external use case), `consumes` (a subscription to a topic
  another service publishes), `orchestrates` and `triggered-by` (a workflow and the services it runs
  and starts from) and `context-map` (the relations of the context map).

The existing keys (`project`, `apis`, `topics`) keep their shape; the new ones (`services`,
`aggregates`, `workflows`, `dependencies`, `readModels`, `queryServices`, `externalSystems`,
`mappings`, `codeTables`, `enums`, `lookups`, `personalData`) come next to them, with
`catalogVersion`. The Markdown draws each lifecycle as a state diagram and the dependencies as
a graph (Mermaid, which GitHub renders).

#### The browsable catalogue

`idp-catalog/` is a small standalone Mateu app (no database, no Kafka) over the same catalogue: one
read-only listing per table — services, APIs, events, aggregates, fields, invariants, commands,
lifecycles, workflows, dependencies — and a **Search** listing that holds every row of all of them,
so one text box finds an event, a field, a role or a rule. Its rows are resources
(`src/main/resources/catalog/*.tsv`) written with the rest, so it is regenerated with the system:

```bash
cd idp-catalog && mvn spring-boot:run      # http://localhost:8099/idp-catalog (CATALOG_PORT to change it)
```

(The folder is `idp-catalog`, not `catalog`, so that it never collides with a service of that name.)

It is deployed with the system:

- **shell**: when the model has a `uiShell`, the catalogue is one more entry of its menu
  (**Catalogue**, or **Catálogo** in Spanish), a remote app reached through the API gateway at
  `/_idp-catalog` — like any other app of the system;
- **Docker Compose**: an `idp-catalog` service built from `./idp-catalog` (its own `Dockerfile`);
  behind the gateway when there is a shell, on port 8099 when there is not;
- **Kubernetes** (`deploy/k8s/<env>.yaml`): one more Deployment and Service; without a shell it gets
  its own host in the environment's domain (`idp-catalog.<domain>`);
- `up.sh` / `down.sh` start and stop it, and the generated CI builds it.

The listings of read models, query services, external systems, gateway operations, mappings, code
tables, enumerations, code translations and personal data appear only when the system has them.

#### Contracts, change log and scorecards

- **contracts** (`contracts` in `catalog.json`, the **Contracts** listing): what a consumer depends
  on — every API's request and response fields and every event's topic and payload, nested fields
  dotted (`cliente.email`), with their type and whether they are required.
- **change log** (`changeLog`, the **Changes** listing, a section of `catalog.md`): what changed
  since the last published catalogue, each change classified `BREAKING` (a consumer or existing
  data breaks: an API or event removed, a path, method or topic changed, a field a consumer reads
  removed or retyped, a new required request field, a role that may no longer call, an aggregate
  field, command or state removed), `NEEDS_DEFAULT` (a required field added to an aggregate: the
  existing rows need a value) or `SAFE`. The baseline is `docs/catalog.baseline.json` when it exists
  — copy `docs/catalog.json` there when you publish a version — or else the `docs/catalog.json` of
  the latest git tag of the repository the system lives in; with neither, there is no change log.
- **scorecards** (`scorecards`, the **Scorecards** and **Lint findings** listings, a section of
  `catalog.md`): per service, the model's lint findings on its elements (by severity and rule), a
  score — 100, minus 10 per error, 3 per warning and 1 per piece of advice — and coverage: APIs with
  roles, events with a schema version, aggregates with invariants, personal-data fields with an
  anonymization strategy, and whether the service declares its owner.

#### Backstage and OpenAPI

For whoever already runs a [Backstage](https://backstage.io), `docs/backstage/catalog-info.yaml`
holds the same catalogue as Backstage entities: a `System` (the project), a `Component` per service
(owner, `providesApis`, `consumesApis` and `dependsOn` from the dependency graph), an `API` per
service and kind — `openapi`, from `docs/openapi/{service}.openapi.yaml` (generated too: the use
cases exposed over REST and the operations of the APIs of the model, with what they take and answer,
their roles as `x-roles` and, in a version that is going away, `deprecated`), and `asyncapi`, from
`docs/asyncapi/{service}.asyncapi.yaml` — and a `Component` of type `external-system` per external
system. Register the file as a location in Backstage; an owner the model does not declare is
`unknown`.

It has no sign-in of its own: deploy it where the people who may read the system's design can reach
it. The design and what comes next — read models, external systems, code tables, change log,
scorecards, Backstage export — are in `docs/design/idp-catalog.md`.

## Test doubles

`doubles/` holds a WireMock double per gateway (see [Gateways → Test doubles](/manual/gateways/#test-doubles)).

## Generated code vs. your code (two zones)

A generated project has two zones, so you can regenerate as often as you like without losing work:

| Zone | What it is | On regeneration |
|---|---|---|
| **Generated** | Every structural module (domain, application, infra, app) | Always overwritten — **do not edit** |
| **Custom** | The `{service}-custom` module | **Never overwritten** — it's yours |

Modux never puts business logic you must write inside the generated zone. Instead, where a decision can't be derived from the model, it generates a **hook** (a port interface, with a context that exposes the relevant aggregate state) and scaffolds a **default implementation once** in the `{service}-custom` module. You fill that implementation in; the generated code calls it via Spring. The six business-logic hooks are:

| Hook | Generated when | Interface (locked) | Default impl (yours, write-once) |
|---|---|---|---|
| Aggregate invariants | an aggregate has invariants | `{Aggregate}Invariants` | `Default{Aggregate}Invariants` |
| Custom aggregate operation | an operation is marked `CUSTOM` | `{Operation}{Aggregate}Operation` | `Default{Operation}{Aggregate}Operation` |
| Custom saga step | a saga has a `Custom` step | `{Saga}Steps` | `Default{Saga}Steps` |
| Custom use-case step | a use case has a `Custom` step | `{UseCase}Steps` | `Default{UseCase}Steps` |
| Business-rule logic | an aggregate has business rules | `{Rule}Logic` | `Default{Rule}Logic` |
| Model-mapping custom part | a mapping has a custom part | `{Mapping}CustomMapping` | `Default{Mapping}CustomMapping` |

To keep the generated zone honest, every generated file's hash is recorded in `.modux/generated-manifest.json`. On the next run, a file that was edited by hand is detected, reported and overwritten — a reminder to move that logic into the custom module. Files in the custom module are not tracked and are left untouched.

If full-project generation throws an exception after writing some files, fix the cause and run
the same command again. Modux records the files it finished and keeps the previous fingerprints
for files it did not reach. A retry can still identify a real manual edit. A view-only generation
does not replace the full manifest. The recovery step requires a writable output directory and
cannot run after an abrupt process or machine shutdown.

So: regenerate freely. The structural code stays in sync with the model, and your business logic in the custom module is never touched.

## Building and running the generated project

```bash
cd {output-path}/{service}
mvn install -DskipTests
mvn spring-boot:run -pl {service}-app -Dspring-boot.run.profiles=local   # in-memory H2
```

or run the whole system on Docker with `mvn modux:deploy` from the model's project (see
[Deploying](/manual/deploying/)). A service listens on its `port`. Aggregates a UI consumes
(an app's menu, a bound page, a UI shell) get working CRUD pages under the app's path; the
rest are reached through their APIs.

## Re-generating after changes

Run the generator at any time after changing the model. Everything in the `{service}-custom` module is left untouched (see [two zones](#generated-code-vs-your-code-two-zones) above), so your custom business logic is safe; only the generated zone is refreshed from the model.

Recommended workflow:

1. Change the model (aggregates, operations, use cases…)
2. `mvn modux:validate`, then `mvn modux:generate`
3. Implement business logic by filling in the hook defaults in the `{service}-custom` module
4. When the model changes again, re-generate — only the generated zone is updated; your custom module is untouched

## E2E tests with Playwright

Every module gets a `BaseE2ETest`, and every aggregate with CRUD pages a concrete `{Aggregate}E2ETest` with canned CRUD scenarios. E2E tests are tagged `e2e` and excluded from the normal build — run them explicitly against a live app:

```bash
# Start the app, then in another terminal:
mvn test -Dgroups=e2e -De2e.base-url=http://localhost:8080

# Open browser for visual debugging
mvn test -Dgroups=e2e -De2e.headed=true
```

See [E2E Tests with Playwright](/manual/e2e-tests/) for the full guide.

## AI-assisted completion

`mvn modux:ai-complete` implements the hooks still pending in the custom zone, from the intent the model wrote on them, using your local AI command line (no API key):

```bash
mvn modux:generate
mvn modux:ai-complete
```

See [AI-Assisted Code Completion](/manual/ai-completion/) for the full guide.

## Troubleshooting

**Generated files have compilation errors**

Run `mvn modux:validate` first: `generate` refuses a model with errors unless `-Dmodux.skipChecks=true`. Cross-aggregate references must use the other aggregate's ID type.

**Output directory is empty**

Check the project's `outputPath` (a relative one is resolved from where Maven runs) and that Maven can write there.

**Fields are missing in the generated code**

A field that is not in the JSON schema does not exist and is ignored silently. Check the field's `type` (`string`, `integer`, `date`, `money`…) and, for an enum, `enumId`, against `model-driven-store-schema.json`.
