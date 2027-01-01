---
title: Secure development lifecycle
description: "How Modux handles security: requirements, threat model, the checks CI runs, the release checklist and how vulnerabilities are handled."
---

This page describes how security is handled while Modux is developed. It is a working document:
a pull request that changes a threat or a mitigation updates it in the same pull request. How to
report a vulnerability is in [`SECURITY.md`](https://github.com/miguelperezcolom/modux/blob/main/SECURITY.md).
Everything security-related in one page is [Security](/reference/security/). What generated applications get,
mapped to OWASP ASVS and the API Security Top 10, is [Security of generated applications](/reference/generated-app-security/).

## Requirements

- **Everything in a model is untrusted input.** A model arrives from a git repository, a folder or
  an editor. Names, descriptions and expressions in it end up in generated Java, SQL, YAML and HTML,
  so each template must emit them as identifiers or escaped literals, never as raw code.
- **The tools run on the developer's machine.** The generator server, the Maven plugin and the
  IntelliJ plugin act with the user's permissions on their files and their git credentials. A
  feature that reaches the file system, a process or the network says whose input decides where.
- **Generated applications are secure by default.** The templates that produce security
  configuration (`role-security.ftl`, `uishell-security.ftl`) must not produce an application
  that is open by default.

## Threat model

| Area | Threat | Mitigation | Open |
|---|---|---|---|
| Generator server (`model-driven-generator`, port 8192) | Someone else on the network uses it: reads or writes the user's model folders, clones repositories | Spoofing, information disclosure | **Closed.** The server binds `127.0.0.1` by default (`server.address=${MODUX_BIND_ADDRESS:127.0.0.1}`); the container image sets `0.0.0.0` and the `modux --docker` launcher publishes `127.0.0.1:8192`. The editor API also requires a session token (next row). A server reachable beyond loopback — a non-loopback bind address, or `modux.editor.allowed-hosts` naming other hosts or `*` (the container image, the Helm chart) — runs in exposed mode: it refuses to start without an operator-configured `MODUX_EDITOR_TOKEN` (24+ characters), always requires it, and `GET /session` does not hand it out. The Helm chart has no `allowedHosts` default (it must be set), generates the token and the database password into Secrets, and runs the pod non-root with a read-only root filesystem; in the image, `/app` belongs to root |
| Generator server | Any website the user visits drives the local server from the browser (read or change models, register repositories) | Spoofing, tampering, elevation of privilege | **Closed.** `EditorApiGuard` refuses every `/modux/editor/**` request without `X-Modux-Token` (except `/version`, for health probes). The token is `modux.editor.token` / `MODUX_EDITOR_TOKEN`, or a random one per start written to `<modux.home>/editor.token` (owner-only). `GET /session` hands it out only to same-origin pages and `modux.editor.allowed-origins` (Vite dev server, IDE webview origins `http://modux-editor.localhost` and `http://modux-drawio.localhost`); a custom header forces a CORS preflight, so cross-site form and `text/plain` POSTs fail. A foreign `Origin` gets 403, and the `Host` header must be in `modux.editor.allowed-hosts` (loopback names by default), which defeats DNS rebinding. The bare `@CrossOrigin` is gone; CORS comes from `EditorApiCorsConfig`. The IntelliJ plugin does not use this API (its webviews talk to the IDE through a JCEF file bridge) |
| Generator server | A repository's git URL or branch injects git options (`--upload-pack=…`) and runs a command | URLs and branches starting with `-` are refused, only known transports are accepted, and `--` ends git's options (`RepositoryStoreOpener.cloneCommand`, unit-tested) | — |
| Generator server | A folder repository points anywhere on disk | By design: a local tool works on the folders its user picks | Same as the first row: only the user should be able to pick them |
| Templates | A model string becomes code in the generated application (Java, SQL, HTML injection) | Tampering, elevation of privilege | **Closed.** Free text is escaped for its target: Java literals (`jstr`, `?j_string`), Java comments (`javaComment`), XML (`xmlText`), JSON (`?json_string`), Markdown (`markdownText`), shell (quoted). Names, nested names, field references and configuration values are validated at generate time (lint ERROR `unsafe-name`). Adversarial-model generation tests parse every generated Java, YAML and JSON file |
| Portable stateless service | Spoofed callers or a grant for another scope | Local RS256 validation and exact permission checks before the mapping or custom hook. A shared HTTP suite exercises all six profiles with ephemeral keys. | Operators must [coordinate catalog and key changes](/reference/generated-app-security/#experimental-portable-services) and constrain the actual resource lookup by scope. |
| Generated REST gateway telemetry | Local queue exposure, misrouted reports or lost acknowledgements | Information disclosure, tampering, denial of service | Optional bounded [metadata queue](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/gateway.md#keep-reports-across-restarts) with a private directory, deployment binding and stable event IDs. Operators supply a dedicated persistent volume, correct tenant credentials and capacity monitoring. |
| Editor and IntelliJ plugin webviews | Stored XSS from model content rendered in the editor | — | Not reviewed yet: start with the two `innerHTML` uses in `editor/src` |
| Maven plugin | A malicious model makes the build write outside the project | Tampering | **Closed.** Every generated path is normalised and must stay under the output folder; names and ids with path separators, `..` or control characters are a lint ERROR (`unsafe-name`) and the model is not generated |
| Supply chain | A compromised dependency or action | Dependabot updates and alerts, dependency review on pull requests, CodeQL, actions pinned by SHA, OpenSSF Scorecard | — |
| Supply chain | A tampered release artifact | Built only by the release workflow, which GPG-signs the Maven artifacts, records SLSA build provenance and attaches a CycloneDX SBOM | Since 0.7.0, the first release built this way; 0.6.8 and earlier predate it |
| Portable remote references | Stale or cross-tenant observations and unintended data sharing | Explicit maximum age, scope validation, a narrow feed and atomic local refresh. See the [STRIDE review](https://github.com/miguelperezcolom/modux/blob/main/sample/portable/remote/README.md#stride-review). | Verify endpoints, isolate worker grants and audit refresh health. Check authorization independently. |
| Portable aggregate commands | Incorrect cross-schema reads and untrusted rule decisions | Checked names, fixed target, typed candidates and trusted service decisions. See the [STRIDE review](https://github.com/miguelperezcolom/modux/blob/main/sample/portable/complex/README.md#stride-review). | Restrict SQL grants, deploy related schemas only within a common trust boundary, review callbacks and authorize resource access. |
| Portable tenant writes | Cross-tenant writes, receipt disclosure and unintended grants | Signed tenant, scoped permission, fixed deployment database and SQL scope check. See the [STRIDE review](https://github.com/miguelperezcolom/modux/blob/main/sample/portable/durable/TENANTS.md#stride-review). | Operators isolate database roles, backups, audit and event destinations per tenant. |
| Integration Hub console identity | Unverified identity, workspace changes or self-approval | OIDC is off by default. When enabled it requires a signed ID token, a unique configured subject, an encrypted bound session and a distinct reviewer. See the [SSO configuration and STRIDE review](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/identity.md#threat-model). | Operators control MFA, callback TLS, access provisioning, key rotation and session expiry. |
| Integration Hub | Cross-tenant observations, unintended replay, metadata exposure and unbounded growth | Scoped principals, strict event fields, two-person approval, expiring leases, audited decisions, bounded HTTP bodies and generated sender queues. See the [Hub threat model](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/README.md#threat-model). | Operators must provide identity provisioning, TLS, encrypted storage, rate limits, retention and target idempotency. |
| Hub replicas | Divergent writers, stale leases and cross-tenant access | Shared PostgreSQL transactions, tenant locks, stable action IDs, database lease clock and [replica threat model](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/postgres/README.md#stride-review) | Operators provision writer fencing, verified TLS, database roles and recovery drills. |

## Implementation

- No secrets in the repository: secret scanning with push protection is on.
- Processes are started with argument lists, never through a shell. User-provided values that become
  arguments are validated and placed after `--`.
- GitHub Actions are pinned by commit SHA, and workflows get the smallest token permissions they need.

A pull request that touches the generator server's endpoints, process or file access, a template
that emits security configuration, a webview, or `.github/` answers these questions in its description:

1. Whose input reaches the new code, and what stops a value that should not?
2. Can a model string end up as code, a path, a command or HTML without being validated or escaped?
3. Is there a test that fails without the mitigation?
4. Did the threat model above change? If so, it is updated in the same pull request.

## Verification

| When | Check |
|---|---|
| Every pull request | CI build and tests; CodeQL (Java/Kotlin, JavaScript/TypeScript; `.github/codeql/codeql-config.yml` skips the built editor bundle, whose sources under `editor/src` are analysed); dependency review (vulnerabilities rated high or above, and licences outside the allow-list) |
| Weekly | OpenSSF Scorecard; OWASP ZAP baseline against the generator server (passive: headers, CORS, cookies, error disclosure; accepted findings with reasons in `.zap/rules.tsv`); CodeQL; Dependabot version updates |
| Continuously | Dependabot security alerts and updates; secret scanning |

## Release

Releases are cut by pushing a `vX.Y.Z` tag. Before tagging:

- [ ] CI is green on `main`, and no open CodeQL or Dependabot alert of high or critical severity is
      left without a written decision.
- [ ] This page matches the release.

The release workflow attaches a CycloneDX SBOM of the generator and the Maven plugin to the
GitHub Release, records SLSA build provenance for the jars and the IntelliJ plugin zip, and GPG-signs
the artifacts it publishes to Maven Central. 0.7.0 is the first release that carries them; 0.6.8 and
earlier predate it. The JetBrains Marketplace signs the plugin it distributes. An author signature on the plugin
(`signPlugin`) needs a certificate the project does not hold yet. To verify one:

```bash
gh attestation verify modux-intellij-plugin-1.2.3.zip --repo miguelperezcolom/modux
```

## Response

Reports arrive through GitHub private vulnerability reporting. Response targets are in `SECURITY.md`.
Every fixed vulnerability gets a regression test and an update to this page.

## Practice map (NIST SSDF)

How the practices above line up with the [NIST Secure Software Development Framework (SP 800-218)](https://csrc.nist.gov/pubs/sp/800/218/final),
with an honest status for each. **Done** is in place and enforced or routinely followed. **Partial** exists but
has a known gap. **Planned** is not there yet. The maintainers' working plan behind this table is
[`docs/design/secure-development-lifecycle.md`](https://github.com/miguelperezcolom/modux/blob/main/docs/design/secure-development-lifecycle.md).
It is a companion to the plan shared with Mateu and EventConductor. What the **generated** applications get is
mapped separately to OWASP ASVS and the API Security Top 10 in
[Security of generated applications](/reference/generated-app-security/).

| SSDF practice | What Modux does | Status |
|---|---|---|
| **PO.1** Security requirements | The requirements above, for the tool | Partial: security requirements for generated applications (ASVS level 1 by default, level 2 opt-in) are being defined |
| **PO.2** Roles and training | One maintainer reviews and releases; AI agents work under written security rules in `AGENTS.md` | Partial: roles are not yet written down |
| **PO.3** Toolchains | CodeQL, dependency review, Dependabot, secret scanning, Scorecard, ZAP baseline | Partial: Trivy for the Dockerfile and the Helm chart, and a second analyser, are planned |
| **PO.4** Criteria for checks | Release checklist above | Planned: required checks on `main` |
| **PO.5** Secure environments | Actions pinned by SHA; least-privilege workflow permissions; self-hosted runner only for the repository's own events, never for releases; fork pull requests need approval | Done |
| **PS.1** Protect the code | Secret scanning with push protection | Planned: branch protection on `main` |
| **PS.2** Release integrity | GPG signing and SLSA build provenance for the jars and the IntelliJ plugin zip, wired in the release workflow | Partial: not yet on a published release; `SHA256SUMS` and an author signature on the plugin are planned |
| **PS.3** Archive and SBOM | CycloneDX SBOM of the generator and the Maven plugin, wired in the release workflow | Partial: not yet on a published release; SBOMs for the IntelliJ plugin and the editor are planned |
| **PW.1** Threat modelling | The threat model above, for the tool | Partial: three rows are not reviewed yet, and a threat model of the generated applications is planned |
| **PW.2** Design review | The review questions above, answered in pull request descriptions | Partial |
| **PW.4** Dependencies | Dependabot; dependency review with a licence allow-list | Done |
| **PW.5** Secure coding | Processes started with argument lists; values validated and placed after `--` | Partial: a context-escaping rule for every template is planned |
| **PW.6** Build configuration | Builds only by the release workflow | Planned: compiler and bug-pattern gates |
| **PW.7** Code review and analysis | CodeQL on every pull request | Partial |
| **PW.8** Testing | Unit and end-to-end tests; ZAP baseline against the generator server; a first security review (December 2026) | Partial: an adversarial suite of hostile models and fuzzing of the model loader and importers are planned |
| **PW.9** Secure defaults | The generator server binds to loopback and requires a session token. [Hub SSO](https://github.com/miguelperezcolom/modux/blob/main/integration-hub/identity.md) requires explicit configuration. | Partial: the defaults of generated applications are under review ([status](/reference/generated-app-security/)) |
| **RV.1** Find vulnerabilities | Private vulnerability reporting; Dependabot; CodeQL; the security review | Done |
| **RV.2** Fix and disclose | Targets in `SECURITY.md`; private fixes, then advisories ([Security](/reference/security/#how-a-vulnerability-is-handled)) | Partial: written down, and not yet exercised |
| **RV.3** Root causes | A regression test per fix | Partial: the variant search is not yet recorded per fix |
