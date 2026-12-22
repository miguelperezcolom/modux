# Secure development lifecycle — Modux companion

Status: plan, 2026-12-22. The framework (NIST SSDF ↔ OWASP SAMM ↔ Microsoft SDL), the maturity scale, the
cross-product top 10, the shared coding standard and the written processes (embargo, incident response,
variant analysis, adversarial campaigns) live in the canonical document in the Mateu repository:
[`mateu/design/secure-development-lifecycle.md`](https://github.com/miguelperezcolom/mateu/blob/master/design/secure-development-lifecycle.md).
This file holds the evidence and the items for Modux, the tool. The **generated code** has its own plan
section in [`plan.md`](../../plan.md), *Secure and standard-compliant generated code*. This file links to it
and does not repeat it.

What users read: [Security](https://modux.mateu.io/reference/security/),
[Secure development lifecycle](https://modux.mateu.io/reference/secure-development-lifecycle/) and
[Security of generated applications](https://modux.mateu.io/reference/generated-app-security/).

> Public repository: no unfixed vulnerability, exploit step, customer or vendor appears here. The results
> of the December 2026 security review are private until they are fixed and their advisories published
> (canonical §6.3).

## 1. Evidence (2026-12-22, `main`)

| Area | Evidence |
|---|---|
| Disclosure | `SECURITY.md` (GitHub private vulnerability reporting, enabled; ack 72 h; critical 7 d / high 30 d / medium 90 d; latest release only); no advisories yet |
| Threat model | `doc/src/content/docs/reference/secure-development-lifecycle.md`: covers the tool (generator server, git URLs, folders, templates, webviews, Maven plugin, supply chain); three rows "not reviewed yet"; **no threat model of the generated applications** |
| Security review | One read-only review of the tool and of the generated code (Dec 2026, private); its fixes are pending |
| SAST | `codeql.yml` (Java/Kotlin, JavaScript/TypeScript; `.github/codeql/codeql-config.yml` skips the vendored draw.io copy and the built bundle) |
| SCA | `dependabot.yml` (maven, npm, gradle, actions); `dependency-review.yml` (high+, licence allow-list) |
| Secrets | Secret scanning + push protection on |
| Containers / IaC | `Dockerfile`, `deploy/chart/modux` (Helm) — **not scanned** |
| Release integrity | `release.yml` is wired for GPG signing on Maven Central, a CycloneDX SBOM of the generator and the Maven plugin, and `actions/attest-build-provenance` for the jars and the IntelliJ plugin zip — **but no published release carries them** (v0.6.8 has only the plugin zip) and Modux is not on Central yet; no `SHA256SUMS`; IntelliJ plugin not author-signed |
| Workflow hygiene | All actions pinned by SHA; all workflows declare a top-level `permissions:`; `release.yml` grants `contents: write` at workflow level; repository default token read-only |
| Repository | **`main` is not protected** (no required checks, force push possible); no CODEOWNERS |
| Runners | One self-hosted Hetzner runner for same-repository events only (`ci.yml` routes forks to `ubuntu-latest`); fork PRs need approval |
| DAST | `zap-baseline.yml` weekly (passive) against the generator server, accepted findings in `.zap/rules.tsv` |
| Scorecard | `scorecard.yml` weekly |
| Generated apps | Role checks on the server (`role-security.ftl`), row-level scopes, parameterised SQL, generated CI workflow (`templates/ci-workflow.ftl`) that builds and tests only (no scanners; actions by tag) |
| Agent instructions | `AGENTS.md` has a "Security considerations" section that predates the editor API token → updated in this pass |

## 2. Maturity (0–3)

| PO.1 | PO.2 | PO.3 | PO.4 | PO.5 | PS.1 | PS.2 | PS.3 | PW.1 | PW.2 | PW.4 | PW.5 | PW.6 | PW.7 | PW.8 | PW.9 | RV.1 | RV.2 | RV.3 | Mean |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 1 | 2 | 1 | 2 | 1 | 1 | 1 | 1 | 1 | 2 | 1 | 1 | 2 | 1 | 1 | 2 | 1 | 1 | **1.3** |

Modux scores lowest of the three for two reasons. Its repository is unprotected, and it has no security
requirements or threat model for what it generates. A template defect is copied into every generated
application, so the generated code deserves the highest bar.

## 3. Items for Modux (the tool)

Numbers in brackets refer to the canonical top 10.

| # | P | Item | Owner | Acceptance |
|---|---|---|---|---|
| M1 | P0 | Close the December 2026 review privately: fixes, patch release, advisories without recipes, CVE requests [1] | us + owner (publish) | Release out, advisories published, the SDL page's threat model updated |
| M2 | P0 | Protect `main` with a ruleset: required `CI`, CodeQL and dependency review; no force push; linear history [2] | owner | `gh api repos/miguelperezcolom/modux/branches/main/protection` returns the rules |
| M3 ✅ | P0 | `release.yml`: move `contents: write` to the job that uploads assets [3] | us | Workflow-level `contents: read` |
| M4 | P0 | Resolve the three "not reviewed yet" rows of the threat model (template output, webview rendering, file names written by the Maven plugin) with tests that fail without the mitigation | us | Rows show a mitigation and a test |
| M5 ◐ | P1 | Trivy `config` and `fs` scans on PRs (Dockerfile, Helm chart, Compose and Terraform templates); image scan gate and cosign signature for the published image [7] | us | Required check; `cosign verify` documented |
| M6 | P1 | Adversarial-model test suite: models whose names, texts and expressions read as Java, SQL, YAML, HTML or paths; generated output must compile and stay inert | us | Suite in CI; part of the generated-code plan |
| M7 | P1 | Fuzzing: the model loader (YAML), the importers (OpenAPI, AsyncAPI and the others in `manual/importers`), and the expression compilers, with Jazzer [10] | us | Nightly targets, corpus in repo |
| M8 ◐ | P1 | Semgrep + SpotBugs/FindSecBugs, report-only then gate [6] | us | SARIF in code scanning |
| M9 | P1 | Cut a release with the current `release.yml` and publish to Maven Central, so signatures, SBOM and provenance exist on a published version; then `SHA256SUMS` and SBOMs for the IntelliJ plugin and the editor bundle | us + owner (Central secrets) | `gh attestation verify` passes on the release assets |
| M10 | P1 | Threat model per feature (template: [`threat-model-template.md`](threat-model-template.md)); a threat model of the generated applications in the SDL page [5] | us | Section in the SDL page |
| M11 | P1 | Stored-XSS browser test for the editor (model content rendered in the graphical editor and webviews) | us | Playwright journey with a control |
| M12 | P2 | IntelliJ plugin author signature | owner (certificate) | `verifyPluginSignature` in release |
| M13 | P1 | First adversarial campaign on the tool and a generated sample, with a public report page | us | Report page |

## 4. Generated code

The plan for **secure and standard-compliant generated code** is the section of that name in
[`plan.md`](../../plan.md). It covers ASVS L1 by default and L2 opt-in, the OWASP API Security Top 10, secure
defaults in the templates, scanners and pinned actions in the generated CI, signed images and an SBOM for what
users ship, and the generated-app threat model. The public mapping, with the honest status of each chapter,
is [Security of generated applications](https://modux.mateu.io/reference/generated-app-security/).

## 5. Progress

Status of the items above as they land (newest last).

- **2026-12-22 — repository settings (owner).** A `main protection` ruleset requires a pull request (no approvals
  yet), blocks force pushes and deletion, and requires `Dependency review`. Actions must be pinned by SHA; tag
  rulesets block deleting or moving `v*` and `plugins-v*` tags. Secret scanning for non-provider patterns and
  validity checks **cannot be enabled on this repository's plan** (the API accepts the request and ignores it):
  blocked by the plan, not done.
- **2026-12-22 — M3 done.** `release.yml` is read-only at workflow level; its single job keeps
  `contents: write`, `id-token: write` and `attestations: write`. `dependency-review.yml` grants
  `pull-requests: write` on its job only.
- **2026-12-22 — gates that can be required (M2).** `ci.yml` and `codeql.yml` no longer use `paths-ignore`
  (a skipped workflow reports no check, so it could never be required). Each has a `changes` job and an
  always-running gate: **`ci-ok`** (the build) and **`codeql-ok`** (both CodeQL languages). A gate passes when
  its jobs passed, or when the pull request is docs-only; anything else fails it. These are the names to add to
  the ruleset.
- **2026-12-22 — workflow lint.** `workflow-lint.yml`: actionlint (shellcheck not enabled yet) and
  `.github/scripts/check-workflow-permissions.sh`, which fails when a workflow has no top-level `permissions:`.
- **2026-12-22 — M8 and M5, report-only half.** `static-analysis.yml`: Semgrep (`p/java`, `p/owasp-top-ten`,
  `p/secrets`) on pull requests and `main`; SpotBugs 4.10.5.0 + FindSecBugs 1.14.0 over the generator and the
  Maven plugin on `main`, weekly and on demand (filters in `.github/spotbugs/`). `trivy.yml`: `trivy config`
  (Dockerfile, Helm chart, Compose) and `trivy fs` (lock files, secrets; `pom.xml` skipped). SARIF to code
  scanning; nothing gates yet. **Baseline** (local run, same versions and filters; Trivy at MEDIUM and above):
  Semgrep **5** (Dependabot cool-down, one SHA-1 use), SpotBugs + FindSecBugs **41** (37 generator, 4 Maven plugin:
  path and command construction, JDBC strings built from table names, regex DoS), Trivy config **0** (one LOW: no
  `HEALTHCHECK`), Trivy fs **0**. To triage before the gate. The `Dockerfile` base image is pinned by digest and
  Dependabot (`docker`) keeps it current; `release.yml` validates the Gradle wrapper jar before running it.
- **2026-12-22 — code scanning (Scorecard).** Dismissed with reasons: the release job's `contents: write`, the
  generated-project Dockerfile templates (digest pinning belongs to the generated-code plan), a sample script read as
  download-and-run. Open and accepted for now: project-level checks (Fuzzing, CII Best Practices, Code-Review,
  Vulnerabilities, SAST until this lands).

