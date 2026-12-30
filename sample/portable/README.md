# One HTTP contract on six runtimes

For a generated aggregate, transactional events, projection and compensating saga, see [the durable model](durable/model-driven-store.yaml) and [the PostgreSQL walkthrough](../../doc/src/content/docs/manual/portable-runtime-parity.md#generated-postgresql-commands). Run `sample/portable/durable/verify.sh` from the repository root after installing both Maven artifacts.


Install the generator and plugin from this checkout with JDK 21 and Maven. Use the same Maven repository for all commands. From the repository root run

```sh
mvn -B -f model-driven-generator install -DskipTests -Dgpg.skip=true
mvn -B -f plugin install -DskipTests -Dgpg.skip=true
cd sample/portable
mvn modux:targets
mvn modux:generate
```

Open `generated/README.md` for the startup command. The service listens on loopback at port 18101 by default. Change the **service** targetProfile in the YAML to try another implementation. Switch back to reuse that runtime's own hook.

```sh
curl -H 'Content-Type: application/json' -d '{"label":"Coffee","count":2,"active":true}' http://127.0.0.1:18101/v1/format
curl -H 'Content-Type: application/json' -d '{"name":"Ana"}' http://127.0.0.1:18101/v1/greet
```

The first call returns `{"title":"Item: Coffee!","total":2,"enabled":true}`. The second returns 501 until you implement Greet. Missing, null, blank or mistyped required values return 400. Integer inputs are signed 32-bit. Use canonical JSON integers for portability. JavaScript normalizes numeric spellings such as 1.0 to 1.

See the [enterprise roadmap](ROADMAP.md) for the full capability inventory and proposed release criteria.

For a protected example on FastAPI and Fastify, see [local gateway permission checks](ACCESS.md).
## Ownership

| Source | Owner | Regeneration |
| --- | --- | --- |
| Service entry point, build files, `.modux/portable.json` and `.modux/scaffolds` | Generator | Rewritten from the model |
| `demo-custom/{runtime}/` (Axum uses `rust/`) | Developer | Created once, including hooks later completed with AI assistance |
| `.modux/proposals/{profile}/Greet.txt` and `Greet.json` | Reviewer | Written only by explicit `mvn modux:ai-complete` for an untouched hook. Never compiled automatically |

Treat existing custom code as source of truth. If a contract changes, compare the new scaffold, reconcile owned code and rerun tests. After regeneration run `mvn modux:ai-complete -Dmodux.ai.checkProposals=true` to detect stale proposals for the active profile without invoking AI. Review and archive the text and provenance together before requesting replacements. Keep pending implementations out of production. This example does not provision infrastructure, a UI, a database or authentication.

## Repeat the live checks

```sh
python3 verify.py java-micronaut java-quarkus
python3 verify.py python-fastapi typescript-fastify
python3 verify.py rust-axum csharp-aspnetcore
```

With no arguments the script tests all six. Each uses a temporary copy, edits a disposable hook, changes a mapping in the model, then regenerates twice in separate JVMs. The runner compares every manifest-tracked file and the manifest byte for byte. It also checks that the hook, developer notes and sample review files remain unchanged and outside generator ownership. The review files are synthetic fixtures. The test never invokes an AI provider. It builds and starts each service twice on ephemeral ports and compares HTTP results with fixed expectations. Use JDK 21, Maven 3.9+, Python 3.12 with venv, Node 22+ with npm, Cargo with stable Rust, and the .NET 10 SDK on PATH. An optional PORTABLE_PYTHON points to an interpreter with the sample requirements already installed.

## Checking custom results

Run `python3 verify_outputs.py` from this directory after installing the generator and plugin.
Supply profile names to select a subset. The script generates a disposable version of Greet
that returns the three fields of Summary, installs intentionally faulty hooks and checks the
actual HTTP responses. The ordinary sample and its owned files are untouched.

| Hook result | HTTP response |
| --- | --- |
| No implementation (the entire result is null or None) | 501 |
| Exactly the declared fields, with the expected scalar types | 200 |
| Malformed value or a hook exception | 500 with `{"detail":"Invalid custom response"}` |

Every property is required. Strings can be empty in a response. An individual null field,
a numeric string in an integer field, an integer outside the signed 32-bit range or an
unexpected property violates the contract. TypeScript hooks are checked at runtime even
when a type assertion bypasses the compiler. Python validates without coercing values or
discarding extra keys. Java and C# records and Rust structs enforce most constraints at
build time. Java and C# also check for null string properties at runtime.

The fixed error body prevents clients from receiving the invalid result or exception text.
This covers ordinary hook exceptions and Rust panics that unwind. A process abort cannot
return an HTTP response. Server logs can still include diagnostics, including Rust panic
messages. Avoid putting sensitive values in exceptions.

## Portable OpenAPI contract

Each service directory includes a generated `openapi.json` (OpenAPI 3.1). This static file describes
the public POST operations, closed JSON bodies, required properties, input string constraints, signed
32-bit integers and response status codes. Only custom operations advertise 500 and 501. Treat
`unreleased` as a development label. The file is independent of the framework's own documentation
endpoints. All six profiles share the [Unicode rules for required strings](UNICODE.md).
Error representations can vary by framework.

The generator test compares the file byte for byte across profile switches. The live runner checks
the sample's request acceptance, actual status and successful response bodies against this subset
alongside the expected business values. It includes both signed integer boundaries and their immediate
neighbors outside the range. Custom implementations must honor the output schema.

## Verify Evolve on live services

After installing the current generator and Maven plugin from this checkout, run
the following from `sample/portable`. Each command accepts one or more profile names.
With no arguments the script checks all six, as in the portable service CI job.

```sh
python3 -B verify_evolve.py java-micronaut java-quarkus
python3 -B verify_evolve.py python-fastapi typescript-fastify
python3 -B verify_evolve.py rust-axum csharp-aspnetcore
```

Use JDK 21, Maven and the tools for each selected runtime on PATH. The CI job uses
Python 3.12, Node.js 24, .NET 10 and Cargo. If your local plugin has a separate
snapshot version, set `MODUX_TEST_VERSION` to that version.

The script adds two scenarios to a temporary copy of this model. One checks a
formatted response with a Unicode string, zero and false. The other requires a
personalized greeting from the custom hook. Expected answers stay fixed as the
implementation changes. Each copy creates its own synthetic release baseline.
The script checks the Maven exit status, a fresh run ID and the individual test
and compatibility outcomes in `target/modux-evolve.json` after every run.

| Level | Fixture | Expected outcome |
| --- | --- | --- |
| LOCAL | Generate the original model and scaffold | PASSED, service tests skipped |
| CRITICAL | Unimplemented greeting returns HTTP 501 | FAILED |
| COORDINATED | Implement the greeting | PASSED |
| COORDINATED | Return a wrong greeting with HTTP 200 | FAILED |
| CRITICAL | Restore the hook and break the mapping | FAILED |
| CRITICAL | Fix the mapping and move the route without approval | BLOCKED even with passing tests |
| CRITICAL | Restore the route and regenerate with the owned hook intact | PASSED |

These exercises use synthetic public operations. They do not publish artifacts
or use an external deployment.

### Two services in one project

Run `python3 -B verify_mixed_evolve.py` from the same directory to check a
project containing a FastAPI service and a Fastify service. Three scenarios
and three invalid requests must pass together. Breaking the Fastify mapping
must identify the failed service and scenario. In the last run, a disposable
Fastify hook appends a comment to the temporary FastAPI hook after its tests
have passed. Evolve must reject that stale result even though both services
return the right answers.

Run `python3 -B verify_access_evolve.py` for the protected FastAPI and Fastify
fixtures. Each service runs with an ephemeral public key and synthetic permission
catalog. For every example, Evolve checks HTTP 401 without a credential, 403 for
a different scope and 403 for a different permission in the right scope, then the expected JSON for the allowed call.
The run checks both global and store-specific rules, including a change from
Palma to Madrid. No deployed gateway or real identity is involved.
