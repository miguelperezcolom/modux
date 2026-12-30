---
title: Maven Plugin Reference
description: Configuration reference for the modux-maven-plugin
---

The `modux-maven-plugin` is how a model becomes code: it validates the model, generates the
system from it, deploys it, and imports contracts into it. It reads the model directory of the
project it runs in — `modux/`, or `.modux/` when that is what exists (the directory the
IntelliJ plugin creates) — and carries the generator inside, so any template added to
`model-driven-generator` takes effect without plugin changes.

## Coordinates

```xml
<groupId>io.mateu.modux</groupId>
<artifactId>modux-maven-plugin</artifactId>
<version>0.8.7</version>
```

## Goal: `init`

Starts a project in an empty directory — no pom needed, what an archetype would do:

```bash
mvn io.mateu.modux:modux-maven-plugin:init -Dmodux.name="Biblioteca" -Dmodux.package=com.acme.biblioteca -Dmodux.locale=es
```

It writes a `pom.xml` that carries only the plugin, the model directory `modux/` with the project
element and the JSON schema (completion and validation in any editor), and a `.gitignore` that keeps
the generated code in `generated/` out of git but not its `*-custom` modules, which hold your hand-written
code (`git check-ignore -v <file>` tells which rule applies). Nothing that exists is overwritten. Then model in `modux/`, `mvn modux:validate`,
`mvn modux:generate`.

| Parameter | Default | |
|---|---|---|
| `modux.name` | `My project` | The project's name; its slug is the artifactId and the project id |
| `modux.package` | `com.example.app` | The package of the generated code (and the groupId) |
| `modux.locale` | `en` | The language of the generated UI and messages |
| `modux.dir` | the current directory | Where to start it |

## Goal: `validate`

**Default phase:** `validate`

Checks the model before anything is generated from it, and fails the build on any error:

- **Dangling references** — an `*Id` / `*Ids` field naming an element that does not exist.
- **Duplicate ids** — the same id on two elements (only an element and its backing model may share one).
- **Declarations that collide once generated** — two aggregates, entities, use cases, events or
  read models of a context that become the same class (case aside: `Pedido` and `PEDIDO` cannot
  live side by side on macOS); two bounded contexts that become the same package; two services
  that become the same project or listen on the same port; a model field named after a Java
  keyword (`class`, `default`…) or declared twice.
- **The semantic rule catalog** — a saga step without compensation, a workflow that can loop
  forever or that nothing starts, a module deployed by two services, and the rest of the lint.

Errors stop the build; warnings are printed and the build goes on.

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `ignoredReferences` | `modux.ignoredReferences` | — | Reference fields that legitimately point outside the model |
| `reportOnly` | `modux.validateOnly` | `false` | Report the problems without failing the build |
| `reportFile` | `modux.report` | — | A file to leave every finding in, as JSON: what **Check** shows in the editor |

## Goal: `targets`

Inspect the project's [service targets](/manual/services/#generation-target) without generating the application.
The goal uses the same service selection as generation, including the implicit service. It accepts
`modux.modelPath` and `modux.projectId`. To keep a JSON report, run

```bash
mvn modux:targets -Dmodux.targets.report=target/modux-targets.json
```

The report contains `projectId` and a `targets` array. Each entry gives `serviceId`, `moduleIds`,
`profile`, `defaulted` and `status` (`SUPPORTED`, `EXPERIMENTAL` or `UNKNOWN`).
Inspection succeeds even for unsupported profiles so you can inventory a planned migration.
Run `mvn modux:validate` to check profile names and model references. Generation checks operation support.

## Goal: `grpc-check`

Keep each released application's generated `docs/grpc/` directory as an immutable release artifact.
After generating the candidate in a clean workspace, run this optional release check on two separate
directories. Both paths are required and both must contain generated `.proto` files.

```bash
mvn modux:grpc-check -Dmodux.grpc.baseline=releases/v1/docs/grpc -Dmodux.grpc.current=generated/docs/grpc
```

The same comparison runs directly from a Modux checkout with JDK 21.

```bash
java plugin/src/main/java/io/mateu/modux/plugin/GrpcCompatibility.java releases/v1/docs/grpc generated/docs/grpc
```

The gate preserves file names, proto and Java packages, service names, RPC names and signatures,
message names and every field's name, number, type and cardinality. It permits new contracts,
RPCs and messages and adding fields at the end. Reordering two model fields changes their wire
numbers even when both hold the same type. Restore their order or publish a separately versioned
contract alongside the old one.

This intentionally conservative policy covers the unary proto3 format emitted by Modux.
The reader rejects unsupported layouts and syntax. Use the normal protobuf build to check
compilation and test consumer behavior separately. The CLI exits 0 for compatibility, 1 for
breaking changes and 2 for an unusable comparison. Maven fails for either nonzero outcome.

## Goal: `generate`

**Default phase:** `generate-sources`

Generates the system from the model into the project's `outputPath`. It runs the same checks as
`validate` first and generates nothing when the model has errors: a conflict is reported on the
model element that causes it, not as a compiler error in the generated code.

Everything defaults off the model itself — the project, its output path and its package are
facts the model carries; the parameters only override them.

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `projectId` | `modux.projectId` | the model's project | Only for a store that still holds several |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | Where the generated code goes |
| `packageName` | `modux.packageName` | the project's `packageName` | Root Java package |
| `sourceOnly` | `modux.sourceOnly` | `false` | Skip the DevOps/IaC artifacts; Maven projects and Java sources only |
| `skipChecks` | `modux.skipChecks` | `false` | Skip lint errors. Generation still requires supported service targets and valid file names. |

```bash
mvn modux:validate    # check the model
mvn modux:generate    # check it again, then generate
```

## Evolve

`modux:evolve` runs the [Evolve workflow](/getting-started/organic-driven-development/#refresh-linked-artifacts-and-verify) on the saved model of one trusted Maven module. The 0.8.7 tag includes the goal for Spring Boot. Advanced checks on portable profiles require a [build containing PR #391](/manual/portable-runtime-parity/#run-portable-checks-from-evolve). The CLI starts from the saved model and never silently edits a requirement to match the code.

```sh
mvn -N modux:evolve -Dmodux.evolve.level=LOCAL
mvn -N modux:evolve -Dmodux.evolve.level=COORDINATED
mvn -N modux:evolve -Dmodux.evolve.level=CRITICAL
```

Keep the generated output directory separate from the catalog, docs and build directory, including on case-insensitive disks. Keep symlinked environments such as Python virtual environments outside generated output.

Choose one command. With no level the goal uses **CRITICAL**. The CLI accepts an explicit tier, so a release pipeline should set the required tier itself. A local run is insufficient evidence for a critical change.

| Level | Automated work |
| --- | --- |
| LOCAL | Validate the model and custom steps. Regenerate the project, schema and applicable technical artifacts, check portable proposal provenance, refresh available change information and render AF, system and individual HLA, ADR and arc42 documents. No fresh service test run. |
| COORDINATED | Also compare with the released catalog, check gRPC compatibility where applicable and run clean Maven tests in Spring services or live HTTP scenarios in portable services. Enforce strict test results. |
| CRITICAL | Also require complete rollout records for breaking changes and scenario coverage for every use case. Portable POST routes must reject an empty object with HTTP 400. |

The goal accepts `modux.modelPath`, `modux.outputPath`, `modux.packageName` and `modux.grpc.baseline`. Use separate model and output directories inside the module. Do not run in parallel with another writer. Run only on trusted projects because generated service tests execute project code.

For higher tiers retain the reviewed release baseline described in [Change Management](/manual/change-management/). If the baseline is missing, restore the released catalog. Never take a snapshot of a proposed change to make a review pass. For gRPC, supply a directory of released protobuf files, including when removing the final operation. For [portable checks](/manual/portable-runtime-parity/#run-portable-checks-from-evolve), provide complete independent examples for every POST operation. FastAPI and Fastify also exercise scoped Modux Access using temporary identities. Mixed Spring and portable projects and unsupported scenario facts cannot pass these checks.

Read the process exit code and the fresh `target/modux-evolve.json` together. A required failure or blocker exits nonzero. A missing, old or RUNNING report is incomplete. A SKIPPED step carries no proof. PASSED covers the automated gates of this run only. It cannot certify external systems, manual approvals, data recovery or a deployment.

Generation uses the standard ownership rules for [custom extensions](/manual/generating-code/#generated-code-vs-your-code-two-zones). It does not invoke an AI agent. The report is replaced as the build advances. Output generation itself is not transactional. Inspect the diff after failures and rerun from a consistent checkout. The default destinations include the project output tree, `HLA.generated.md`, `docs/af/`, `docs/hla/`, `docs/adr/` and `docs/arc42/`.

### Reproduce a positive and a negative result

From the repository with JDK 21, Chrome and the matching Maven plugin installed locally, run `npm ci` and `node check-evolution.mjs` in `editor/`. Set `MODUX_TEST_VERSION` when testing a separate snapshot build. The exercise creates a temporary copy of the visual greetings sample. It uses the graphical editor in Chrome, substitutes the native launch boundary, and runs real Maven generation and service tests. The last two builds intentionally reject a moved endpoint without acceptance and a wrong service answer. The script checks the new evidence after each run and removes the temporary project.

## Goal: `ai-complete`

**Default phase:** none (run explicitly, after `generate`)

For experimental profiles, see [review-only proposals](/manual/ai-completion/#portable-proposals).

For Spring Boot, implements the pending hooks of the custom zone — use-case steps, aggregate operations — with
your local AI command line, from the intent the model wrote on them. It needs no API key, writes
only under `{service}-custom/src/main/java`, builds the service and retries with the errors (three
attempts); a service that still does not build is left as it was.

### Parameters

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | The generated system |
| `checkProposals` | `modux.ai.checkProposals` | `false` | Check portable proposal provenance without invoking the AI or build commands |
| `aiCommand` | `modux.ai.command` | `claude -p --output-format text` | Reads the prompt on stdin, answers on stdout |
| `buildCommand` | `modux.ai.build` | `mvn -q compile -DskipTests` | How a service is checked |
| `timeoutMinutes` | `modux.ai.timeoutMinutes` | `15` | Per AI call |

See [AI-Assisted Code Completion](/manual/ai-completion/) for the full guide.

## Goal: `test-report`

**Default phase:** none (run explicitly, after `generate`)

Runs the tests of the generated services and writes, in `docs/` of the generated system, what they
answered, which [scenarios](/manual/tests/) hold and how much code was run: `tests.md`, `tests.html`
and `tests-badge.svg`. A failing test does not fail the goal.

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | The generated system |
| `skipTests` | `modux.skipTests` | `false` | Only report what the last run left behind |
| `testCommand` | `modux.test.command` | `mvn -q clean test -Dmaven.test.failure.ignore=true` | How a service is tested |

## Goal: `changes`

**Default phase:** none (run explicitly, after `generate`)

Compares the generated system with its last release and writes `docs/changes.md`: what each change
breaks, who depends on it and which record accepts it. Fails while something that breaks has no
record. See [Change Management](/manual/change-management/).

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | The generated system |
| `record` | `modux.changes.record` | — | Starts `changes/<name>.yaml` with what is not accepted yet |
| `release` | `modux.changes.release` | — | Closes a version: the next changes are compared with it |
| `bindings` | `modux.changes.bindings` | — | Bind release records to service versions for [delivery tracing](/manual/change-management/#trace-a-release-into-a-running-environment). |
| `fail` | `modux.changes.fail` | `true` | Report only when false. Releases always enforce the configured checks. |
| `strict` | `modux.changes.strict` | `false` | Require migration, deployment, rollback and verification evidence on each approved breaking or data-default change. See [Change Management](/manual/change-management/). |

## Goal: `deployments`

Run `mvn modux:deployments` to compare observed versions with delivery targets.
The goal reads the model and a JSON snapshot produced by your delivery system.
It writes `docs/deployments.md` and `docs/deployments.json` under the output directory.
It requires no prior generation, cluster access or deployment credentials.

| Parameter | Property | Default |
|---|---|---|
| `modelPath` | `modux.modelPath` | The repository's model directory |
| `outputPath` | `modux.outputPath` | Project output path, falling back to `generated` |
| `snapshot` | `modux.deployments.snapshot` | `changes/deployments.json` inside the model directory or beside a single model file |
| `check` | `modux.deployments.check` | `false` |
| `environment` | `modux.deployments.environment` | All environments |
| `maxAge` | `modux.deployments.maxAge` | No age limit |

For example, the following observation captures a rolling update of Sales in production.

```json
{
  "environments": ["DEV", "PROD"],
  "deployments": [
    {
      "serviceId": "sales",
      "environment": "PROD",
      "desired": "1.3",
      "versions": ["1.2", "1.3"],
      "observedAt": "2026-12-01T10:00:00Z",
      "source": "delivery"
    }
  ]
}
```

Include one entry per observed service and environment pair. Use distinct version strings,
an ISO 8601 observation time with UTC offset, and an optional public source label.
Leave out `versions` if observation failed. Supply an empty array only when the service
was confirmed stopped. Both populated and empty arrays require `observedAt`.
Each environment must appear in the model's deployment settings or the snapshot's
`environments` array. Labels and version strings match exactly. Duplicate entries,
undeclared services and invalid snapshots fail the goal.

The matrix includes every modeled service and the union of modeled and snapshot environments.
A missing default file leaves observations unknown. A missing explicit snapshot fails the goal.

| Status | Meaning |
|---|---|
| `UNKNOWN` | No observation |
| `STOPPED` | No running versions observed |
| `MIXED` | Multiple versions observed, including a rollout in progress |
| `RUNNING` | A single observed version without a desired target |
| `MATCH` | The only observed version equals the desired target |
| `DRIFT` | The only observed version differs from the desired target |

For CI, run `mvn modux:deployments -Dmodux.deployments.snapshot=delivery.json -Dmodux.deployments.check=true`.
After writing both reports, the check requires at least one desired version, a match
for every declared target and no mixed rollout anywhere. Other cells without targets
are informational. Refresh the snapshot in the delivery pipeline before each check.

To check only production and require recent observations, run

```sh
mvn modux:deployments -Dmodux.deployments.check=true \
  -Dmodux.deployments.environment=PROD -Dmodux.deployments.maxAge=PT15M
```

Both options require `check=true` and can be used independently. The environment
name must match exactly and contain at least one desired version. Both reports
still cover all environments. A mixed rollout in DEV will not block a PROD check.

The age limit is a positive ISO-8601 duration. For each desired version in scope,
the check compares the observation instant to the build machine's clock. An age
equal to the limit passes. Older or future observations fail even when the version
matches. The report keeps the observed status and the build log explains the
failure. Services without a desired version are outside the age policy.

## Goal: `deploy`

**Default phase:** none (run explicitly, after `generate`)

Deploys the generated system to an environment of the model: `local` (the compose on your
Docker) or one of the deployment's environments, on the Kubernetes context it names — images
built and loaded (kind) or pushed (any other cluster), manifest applied, rollouts awaited and
the DNS of its hosts pointed at the ingress.

| Parameter | Property | Default | Description |
|---|---|---|---|
| `environment` | `modux.env` | `local` | `local`, `dev`, `staging` or `prod` |
| `tag` | `modux.tag` | the moment of the deploy | Image tag |
| `skipBuild` | `modux.skipBuild` | `false` | Skip `mvn install` of the generated projects |
| `platform` | `modux.platform` | `linux/amd64` | Architecture of pushed images |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | The generated system |

```bash
mvn modux:deploy -Dmodux.env=prod
```

See [Deploying](/manual/deploying/) for environments, URLs and DNS providers.

## Goal: `adr`

**Default phase:** none (run explicitly)

Writes the [architecture decisions](/reference/patterns/#decisions-adrs-and-traceability) of the model as ADR files: one each,
with its status, why, what it supersedes and what rests on it, and a `README.md` that lists them. The model is where they are
written: do not edit these files.

If a decision is deleted or renamed, its old file is removed. Files modux did not write stay as they are; if one has the name of
a file to write, such as your own `README.md`, the goal fails and writes nothing.

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `output` | `modux.adr.output` | `${project.basedir}/docs/adr` | The folder the files go to |

## Goal: `af`

**Default phase:** none (run explicitly)

Writes a document per functional analysis of the model, with what resolves each requirement and, from the
last run of the tests, whether it is proven. It does not run them: `test-report` does. See
[Functional analysis and requirements](/manual/functional-analysis/).

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `output` | `modux.af.output` | `${project.basedir}/docs/af` | The folder the documents go to |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | The generated system, if there is one |

## Goal: `hla`

<div style="max-width: 920px; margin: 1.5rem 0; aspect-ratio: 16 / 9; border-radius: 14px; overflow: hidden;">
  <iframe src="https://www.youtube-nocookie.com/embed/UtKlo1_AlF0?rel=0" title="Documentation from the model" loading="lazy" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" referrerpolicy="strict-origin-when-cross-origin" allowfullscreen style="width: 100%; height: 100%; border: 0; display: block;"></iframe>
</div>

*Documentation from the model* — `hla` on a real system, recorded. [The whole series: modux in N minutes](https://www.youtube.com/playlist?list=PLUJRhYAO8b3U)

**Default phase:** none (run explicitly)

Writes the project's high-level architecture document, derived from the model: context and
objective (`project.objective`), decisions, structural view, sequence and state diagrams,
transversal concerns, exposed contracts and open points. To see what a change does to it,
`git diff` the regenerated file. The document's own words follow the project's language (Spanish
when its `defaultLocale` — or its first locale — is Spanish, English otherwise); the prose comes from
the model as written.

If the model has [designs of its own](/manual/functional-analysis/#the-design-that-answers-it-hla) (`hlas`), it
also writes a document for each one. Whether their requirements are proven comes from the last `test-report`.

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `output` | `modux.hla.output` | `${project.basedir}/HLA.generated.md` | Where the document goes |
| `eachOutput` | `modux.hlas.output` | `${project.basedir}/docs/hla` | The folder for the documents of the designs |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | The generated system, if there is one |

## Goal: `arc42`

**Default phase:** none (run explicitly)

Writes the architecture document of the whole system in the twelve chapters of [arc42](https://arc42.org), in `docs/arc42/`:

- **`template.md` is yours.** It is written the first time, with a mark such as `{{modux:context}}` where the model
  speaks, and never again. Write around the marks what the model does not know, and move or remove the ones you like.
- **`architecture.md`** is the template with each mark told by the model. It is written every time: do not edit it.

```bash
mvn modux:arc42
```

What the model has nothing for says so, and where it comes from. Commit both files: `git diff` tells what a change does to
the architecture.

| Mark | What it writes |
|---|---|
| `goals` | The project's `objective` |
| `requirements` | Each functional analysis, how many requirements it has and how they stand |
| `quality-goals`, `quality` | The non-functional requirements, in a line each, or with their criterion, what resolves them and their state |
| `stakeholders` | The roles, and `stakeholders` of the designs (`hlas`) |
| `constraints` | `constraints` of the designs, and what each service is built with |
| `context` | A diagram with who uses the system and the external systems, and what those are |
| `strategy` | `summary` and `target` of the designs |
| `building-blocks`, `contracts` | The containers, the structural view and what each context has inside; the APIs, applications and use cases it offers |
| `runtime` | Each workflow and each process with its diagram, and `runtimeNotes` of the designs |
| `deployment` | A picture of each Kubernetes environment, and the environments and providers |
| `crosscutting`, `lifecycles` | Idempotency, events, outbox, personal data, access, audit; the states of each aggregate |
| `decisions` | The ADR table |
| `risks` | `risks` of the designs, and the decisions still to be taken |
| `deprecated`, `planned` | What is [on its way out and what is not there yet](/manual/element-state/) |
| `glossary` | The contexts, aggregates, entities, value objects, events and roles that have a `description` |

`{{view:views/payment.modux-view.yaml}}` puts the image of a view, and says when the model has changed since. The editor
writes that image when you save a view that some design (`hlas`) tells. A mark modux does not know is an error, and
the document stays as it was.

The first template and what modux writes follow the project's language, like `hla`. This is the document of the whole
system; to review one design, use its [arc42 print profile](/manual/functional-analysis/#print-a-review-from-a-design).

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |
| `output` | `modux.arc42.output` | `${project.basedir}/docs/arc42` | The folder of the template and the document |
| `outputPath` | `modux.outputPath` | the project's `outputPath` | The generated system, if there is one: its last `test-report` says which requirements are proven, and its `docs/architecture.md` has the pictures of containers and environments |

## Goal: `schema`

**Default phase:** `generate-resources`

Writes the model's JSON schema, `model-driven-store-schema.json`, into the model directory —
the metamodel, which gives any editor or agent completion and validation over the YAML.
`validate` and `generate` refresh it too; run `schema` after upgrading the plugin.

| Parameter | Property | Default | Description |
|---|---|---|---|
| `modelPath` | `modux.modelPath` | the repository's model directory | Where the model is |

## Goal: `import-api`

**Default phase:** none (run explicitly)

Imports an OpenAPI (YAML/JSON) or WSDL contract as a **first-class API** of the model — an
`apis/` element with its operations waiting to be wired to whoever implements them.
Re-importing an evolved contract updates the operations in place and keeps the wiring.

| Parameter | Property | Default | Required | Description |
|---|---|---|---|---|
| `filePath` | `modux.filePath` | — | **Yes** | The contract |
| `apiId` | `modux.apiId` | derived from the contract's title | No | An existing API to land the operations on |
| `modelPath` | `modux.modelPath` | the repository's model directory | No | Where the model is |

```bash
mvn modux:import-api -Dmodux.filePath=contracts/payments.yaml
```

## Goal: `import-openapi`

**Default phase:** none (run explicitly)

Reads an OpenAPI 3.x YAML or JSON file and upserts a gateway (something the system *calls*) with its operations into the model.

### Parameters

| Parameter | Property | Default | Required | Description |
|---|---|---|---|---|
| `filePath` | `modux.filePath` | — | **Yes** | Path to the OpenAPI YAML or JSON file |
| `modelPath` | `modux.modelPath` | the repository's model directory | No | Where the model is (`modux/`, or `.modux/` when there is no `modux/`) |
| `specFile` | `modux.specFile` | — | No | Deprecated: a store to write to instead of `modelPath` |
| `serviceId` | `modux.serviceId` | — | No | Service ID to link the imported gateway to |

### Usage

```bash
mvn modux:import-openapi \
  -Dmodux.filePath=apis/payments.yaml \
  -Dmodux.serviceId=my-service-id
```

See [Importing Existing Specs](/manual/importers/) for the full guide.

## Goal: `import-asyncapi`

**Default phase:** none (run explicitly)

Reads an AsyncAPI 2.x or 3.x YAML file and upserts, into a bounded context, a domain event for each message the application sends (2.x `subscribe`, 3.x `send`), a subscription for each one it receives (2.x `publish`, 3.x `receive`), and a model for each object payload. Ids are deterministic (`ev-`, `sub-`, `model-aapi-`), so a re-import updates.

### Parameters

| Parameter | Property | Default | Required | Description |
|---|---|---|---|---|
| `filePath` | `modux.filePath` | — | **Yes** | Path to the AsyncAPI YAML file |
| `modelPath` | `modux.modelPath` | the repository's model directory | No | Where the model is (`modux/`, or `.modux/` when there is no `modux/`) |
| `specFile` | `modux.specFile` | — | No | Deprecated: a store to write to instead of `modelPath` |
| `boundedContextId` | `modux.boundedContextId` | the only bounded context | When the model has several | The bounded context that owns the imported events and subscriptions (it lists them in `domainEventIds` / `subscriptionIds`). With several and none given, the goal fails listing them and writes nothing |

### Usage

```bash
mvn modux:import-asyncapi \
  -Dmodux.filePath=events/orders-events.yaml \
  -Dmodux.boundedContextId=bc-orders
```

See [Importing Existing Specs](/manual/importers/) for the full guide.

## Goal: `import-database`

**Default phase:** none (run explicitly)

Reads the tables of a database that already exists, only their structure, and upserts an external system with them and a model for the rows of each one.

### Parameters

| Parameter | Property | Default | Required | Description |
|---|---|---|---|---|
| `system` | `modux.system` | — | **Yes** | The name of the system the database belongs to |
| `dbUrl` | `modux.dbUrl` | — | **Yes** | JDBC URL. Not written to the model |
| `dbUser` | `modux.dbUser` | — | No | The user to read with. Not written to the model |
| `dbPasswordVariable` | `modux.dbPasswordVariable` | `MODUX_DB_PASSWORD` | No | The environment variable that holds the password |
| `dbSchema` | `modux.dbSchema` | the connection's | No | The schema (the database, in MySQL and MariaDB) |
| `dbTables` | `modux.dbTables` | all | No | A regular expression the whole name of a table has to match |
| `modelPath` | `modux.modelPath` | the repository's model directory | No | Where the model is |

See [Importing Existing Specs](/manual/importers/#import-database-a-system-that-already-exists-from-its-tables) for the full guide.

## Goal: `read-code`

**Default phase:** none (run explicitly). *Since 0.8.8.*

Reads the compiled code of a Java system that already exists and writes `docs/legacy/{system}.md`, and the same in `.json`: its modules and who uses whom, which module writes and reads each table, the cycles and what to cut. The code is read, never run, and it changes neither it nor the model.

### Parameters

| Parameter | Property | Default | Required | Description |
|---|---|---|---|---|
| `system` | `modux.system` | — | **Yes** | The name of the system: the one its tables were imported with |
| `code` | `modux.code` | — | **Yes** | A `.jar`, a `.war`, an `.ear`, or a folder with them or with classes |
| `basePackage` | `modux.package` | the one its classes share | No | The package of the system. Without it, the libraries in its `lib` are left out |
| `depth` | `modux.depth` | `1` | No | How many packages below that one make a module |
| `output` | `modux.legacy.output` | `docs/legacy` | No | The folder of the document |
| `modelPath` | `modux.modelPath` | the repository's model directory | No | Where the imported tables are. There may be no model |

See [Which part first](/manual/taking-over/#which-part-first) for what it tells and what it does not see.

## Goal: `merge`

**Default phase:** none (run explicitly). *Since 0.8.8.*

Finishes a `git merge`, `rebase` or `cherry-pick` that stopped: merges the files of the model and the views in conflict by what they say, and stages them. It does not commit. It fails if something needs a person, and if the merged model has references to nothing.

### Parameters

| Parameter | Property | Default | Required | Description |
|---|---|---|---|---|
| `keep` | `modux.keep` | — | No | `mine` or `theirs`: which stays where both sides changed the same thing. Without it those files are left in conflict |
| `modelPath` | `modux.modelPath` | the repository's model directory | No | The model. The views are looked for in the whole repository |

See [Working together](/manual/working-together/).

## Running from the command line

```bash
# Use defaults from pom.xml configuration
mvn modux:generate

# Override any parameter on the fly
mvn modux:generate \
  -Dmodux.projectId=acme-platform \
  -Dmodux.outputPath=/tmp/generated \
  -Dmodux.packageName=com.acme
```

## How it works

Each goal boots a plain Spring `AnnotationConfigApplicationContext` over the generator's
application and outbound-infrastructure packages, with every bean lazy: only the use case the
goal calls — and what it depends on — is instantiated. No Spring Boot auto-configuration, web
server or inbound adapter is started.

Because all generation logic lives in `model-driven-generator`, **adding new templates or domain concepts never requires changes to the plugin itself**.

The generated Java is formatted with google-java-format, which needs the `--add-exports
jdk.compiler/...` options on the JVM running Maven. Put them in `.mvn/jvm.config` (see the
[Quick Start](/getting-started/quick-start/#1-a-maven-project-with-the-plugin)); without them the
code still generates, unformatted.

## Building the plugin locally

The plugin is part of the Modux monorepo. After cloning:

```bash
# Install model-driven-generator thin JAR to local Maven repo
cd model-driven-generator
mvn install -DskipTests

# Build and install the plugin
cd ../plugin
mvn install
```
