# generated-quality

Checks that run on what Modux **generates**, not on Modux. Modux's CI generates every versioned example
(`sample/hla-booking`, `sample/patterns/*`) with the generator of the pull request and runs standard tools
on the result (`.github/workflows/generated-quality.yml`). The plan behind it is §3.7 of
`docs/design/ipaas-idp-plan.md`; what users get is described in the documentation page
*Security of generated applications*.

A finding is fixed in the generator (a template, or the code that builds the contracts), never in the
output and never with a suppression in generated code. A rule that does not apply is turned off in the
ruleset, with its reason next to it.

| Script | What it checks | Gate |
|---|---|---|
| `generate-samples.sh [OUT]` | Generates the examples into `OUT` (default `target/generated-samples`) | — |
| `lint-contracts.sh [OUT]` | Spectral on every generated OpenAPI and AsyncAPI with `spectral/modux.spectral.yaml` (`spectral:oas`, `spectral:asyncapi`, OWASP API Security Top 10 2023, modux's rules); then a contract that breaks the ruleset on purpose (`spectral/fixtures/`) must fail | errors fail; warnings are listed |
| `oasdiff-check.sh [WORK]` | Generates the ipaas example and two edited versions of its model: a compatible edit must pass `oasdiff breaking`, a breaking one must be reported | both outcomes |
| [`postgres/check.sh`](postgres/README.md) | Races two edits, retries the winner and rolls back a flushed update on PostgreSQL 17 | manual, requires Docker |
| `client-roundtrip.sh [OUT]` | OpenAPI Generator writes a Java client from each generated OpenAPI, and Maven compiles it | any failure |
| `sbom.sh [OUT]` | A CycloneDX SBOM (JSON) for every generated project, with the CycloneDX Maven plugin named on the command line | a missing or empty SBOM |
| `security/scan.sh [OUT]` | gitleaks (`security/gitleaks-ci.toml`: the projects' `gitleaks.toml` plus the generated `.env`) on every generated tree, then a planted token it must catch; Trivy config (Dockerfiles, Compose, Kubernetes, Terraform) and Trivy fs (dependencies); scanners in containers pinned by digest; `ONLY=secrets\|config\|dependencies` | secrets: any; config: HIGH/CRITICAL; dependencies: fixable HIGH/CRITICAL |
| `security/zap.sh [OUT]` | Boots the generated `ipaas/reservas` (local profile) and runs the ZAP baseline and the ZAP API scan from its generated OpenAPI; accepted findings in `security/zap-rules.tsv` | a FAIL |
| `security/restricted-rows.sh WORK [EXAMPLE...]` | Read restrictions on behaviour: one aggregate restricted to a role `LECTOR`, its rows seeded with a unique value; each service with an app booted (local profile), walked in a browser (Playwright: every menu entry, a record, the pickers) and read through its OpenAPI GETs as `LECTOR`, the same requests sent as `OTRO` (every grant but those rows); `RR_ALL=1` restricts each aggregate in turn, `RR_PART=2/4` only the second part of four; needs PyYAML | `OTRO` gets the value anywhere, or `LECTOR` never does |
| `static-analysis.sh [OUT]` | Builds every generated project and runs SpotBugs (`java/spotbugs-exclude.xml`), Checkstyle (`java/checkstyle.xml`) and PMD 7 (`java/pmd-ruleset.xml`) on the Java the templates wrote; ArchUnit (`java/ArchitectureCheck.java`) on the compiled classes, then on a forbidden dependency added on purpose | SpotBugs, Checkstyle, PMD: no count above `java/baseline.json`; ArchUnit: no violation |

## Run it locally

```sh
mvn -f model-driven-generator/pom.xml package -DskipTests -Djacoco.skip=true
generated-quality/generate-samples.sh
(cd generated-quality && npm ci --ignore-scripts)
generated-quality/lint-contracts.sh
OASDIFF=/path/to/oasdiff generated-quality/oasdiff-check.sh
generated-quality/client-roundtrip.sh
PMD=/path/to/pmd-bin-7.30.0/bin/pmd generated-quality/static-analysis.sh
```

The tool versions are pinned: Spectral and its rulesets in `package-lock.json`, oasdiff and PMD (version
and SHA-256) in the workflow, OpenAPI Generator, SpotBugs, Checkstyle and ArchUnit in the scripts.

## The Spectral ruleset

`spectral/modux.spectral.yaml` explains each rule it changes. In short:

- **Errors** mean the contract is wrong, or the generator left out something it knows: security per
  operation (`[{}]` when the model makes it public), the 401 and 403 of an operation with roles, error
  bodies, length limits on strings, integer formats and ranges, plain-HTTP servers.
- **Warnings** depend on the model: a service without an owner (no contact), without URLs (no servers),
  a model without an identity provider (the development login is HTTP Basic), a use case without roles
  (public).
- **Off**, with the reason: licences, string patterns for free text, and rate limits and CORS, which the
  generated services do not provide yet.

## The Java checks

The generated poms are not changed: SpotBugs and Checkstyle run as Maven goals named on the command line,
PMD from its own launcher, ArchUnit as a single-file Java program.

- **ArchUnit** has no baseline. Per bounded context: the domain depends on no application, adapter or
  framework class; the application uses no adapter; an inbound adapter reaches outbound ones only through
  the application (projections and the inbox are the two exceptions by design); no bounded context uses
  another one's classes. For the service: the custom zone implements hooks and never uses an adapter's
  classes. A violation names the rule and the bounded context.
- **SpotBugs, Checkstyle and PMD** start from a baseline (`java/baseline.json`, counts per rule over all
  the examples): a pull request that raises a count fails, one that lowers it is told to lower the
  baseline (`python3 -I java/baseline.py OUT java/baseline.json --write`). The baseline only goes down,
  one rule family per pull request, until it is empty.
- **Security patterns** (SpotBugs' security category with Find Security Bugs, PMD's security rules) are
  a separate pass, switched on after the pending security release, as plan §3.7 orders.
- **Left out**: code that protoc or annotation processors write.

## Supply chain and security

- **SBOM** and **secrets** run on every pull request (job *SBOM and secrets of the generated projects*).
  gitleaks allow-lists only the two-zone manifest (`.modux/generated-manifest.json`, file hashes that look
  like keys) and build output. On the examples, the CI scan (`security/gitleaks-ci.toml`) also skips the
  `.env` each generation writes: the machine's own random secrets, git-ignored in every generated project.
- **Trivy config, Trivy fs and ZAP** are wired in the job *Security scans of the generated projects*,
  which stays off until the repository variable `GENERATED_SECURITY_SCANS` is `true`: plan §3.7 switches
  them on after the pending security release. They run locally the same way (`security/scan.sh`,
  `security/zap.sh`; on Docker Desktop set `ZAP_HOST=host.docker.internal`).

## The same checks in generated projects

The generator copies the configuration files here into every project it generates
(`model-driven-generator/src/main/resources/quality/` → `.modux/quality/`, `.spectral.yaml`, `.gitleaks.toml`), and
the project's own CI workflow runs them through `.modux/quality/check.sh` (template `ci-workflow.ftl`). The two copies
must stay equal: `GeneratedCiTest` fails until both are changed. A model leaves a check out with `ciChecksOff` in its
deployment. User documentation: `doc/src/content/docs/reference/generated-app-security.md`.

## Access reference application

The [reference workflow](../.github/workflows/reference-access.yml) checks a pinned public revision
of [modux-access](https://github.com/miguelperezcolom/modux-access) on an isolated GitHub-hosted runner.
It installs this branch's Maven artifacts, validates the application, generates twice, compares
all custom source bytes after each pass and builds the service and Spring integration.
It requires the eight custom test classes and the offline gateway tests to run. The optional
live gateway test needs an identity provider and is the only allowed skip.

To repeat locally with JDK 21, use an isolated Maven repository for all three commands
and a clean application checkout at the workflow's pinned revision.

```sh
mvn -B -f model-driven-generator install -DskipTests -Dgpg.skip=true
mvn -B -f plugin install -DskipTests -Dgpg.skip=true
bash scripts/check-reference-access.sh /path/to/modux-access
```

The check uses a temporary copy. When updating the pin, review the application changes
and the expected test classes together. The check does not start a database or IdP.
