# One HTTP contract on six runtimes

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

## Portable OpenAPI contract

Each service directory includes a generated `openapi.json` (OpenAPI 3.1). This static file describes
the public POST operations, closed JSON bodies, required properties, input string constraints, signed
32-bit integers and response status codes. Only custom operations advertise a possible 501. Treat
`unreleased` as a development label. The file is independent of the framework's own documentation
endpoints. All six profiles share the [Unicode rules for required strings](UNICODE.md).
Error representations can vary by framework.

The generator test compares the file byte for byte across profile switches. The live runner checks
the sample's request acceptance, actual status and successful response bodies against this subset
alongside the expected business values. It includes both signed integer boundaries and their immediate
neighbors outside the range. Custom implementations must honor the output schema.
