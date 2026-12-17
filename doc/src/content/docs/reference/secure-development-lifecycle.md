---
title: Secure development lifecycle
description: "How Modux handles security: requirements, threat model, the checks CI runs, the release checklist and how vulnerabilities are handled."
---

This page describes how security is handled while Modux is developed. It is a working document:
a pull request that changes a threat or a mitigation updates it in the same pull request. How to
report a vulnerability is in [`SECURITY.md`](https://github.com/miguelperezcolom/modux/blob/main/SECURITY.md).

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
| Generator server (`model-driven-generator`, port 8192) | Someone else on the network uses it: reads or writes the user's model folders, clones repositories | Spoofing, information disclosure | **Closed.** The server binds `127.0.0.1` by default (`server.address=${MODUX_BIND_ADDRESS:127.0.0.1}`); the container image sets `0.0.0.0` and the `modux --docker` launcher publishes `127.0.0.1:8192`. The editor API also requires a session token (next row) |
| Generator server | Any website the user visits drives the local server from the browser (read or change models, register repositories) | Spoofing, tampering, elevation of privilege | **Closed.** `EditorApiGuard` refuses every `/modux/editor/**` request without `X-Modux-Token` (except `/version`, for health probes). The token is `modux.editor.token` / `MODUX_EDITOR_TOKEN`, or a random one per start written to `<modux.home>/editor.token` (owner-only). `GET /session` hands it out only to same-origin pages and `modux.editor.allowed-origins` (Vite dev server, IDE webview origins `http://modux-editor.localhost` and `http://modux-drawio.localhost`); a custom header forces a CORS preflight, so cross-site form and `text/plain` POSTs fail. A foreign `Origin` gets 403, and the `Host` header must be in `modux.editor.allowed-hosts` (loopback names by default), which defeats DNS rebinding. The bare `@CrossOrigin` is gone; CORS comes from `EditorApiCorsConfig`. The IntelliJ plugin does not use this API (its webviews talk to the IDE through a JCEF file bridge) |
| Generator server | A repository's git URL or branch injects git options (`--upload-pack=…`) and runs a command | URLs and branches starting with `-` are refused, only known transports are accepted, and `--` ends git's options (`RepositoryStoreOpener.cloneCommand`, unit-tested) | — |
| Generator server | A folder repository points anywhere on disk | By design: a local tool works on the folders its user picks | Same as the first row: only the user should be able to pick them |
| Templates | A model string becomes code in the generated application (Java, SQL, HTML injection) | — | Not reviewed yet: a test suite of adversarial models (names and texts that read as code) is open |
| Editor and IntelliJ plugin webviews | Stored XSS from model content rendered in the editor | — | Not reviewed yet: start with the two `innerHTML` uses in `editor/src` |
| Maven plugin | A malicious model makes the build write outside the project | — | Not reviewed yet: generated file names should be normalised and kept under the output directory |
| Supply chain | A compromised dependency or action | Dependabot updates and alerts, dependency review on pull requests, CodeQL, actions pinned by SHA, OpenSSF Scorecard | — |
| Supply chain | A tampered release artifact | Built only by the release workflow; Maven Central artifacts GPG-signed; SLSA build provenance and a CycloneDX SBOM per release | — |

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
| Every pull request | CI build and tests; CodeQL (Java/Kotlin, JavaScript/TypeScript; `.github/codeql/codeql-config.yml` skips the vendored draw.io copy and the built editor bundle, whose sources under `editor/src` are analysed); dependency review (vulnerabilities rated high or above, and licences outside the allow-list) |
| Weekly | OpenSSF Scorecard; OWASP ZAP baseline against the generator server (passive: headers, CORS, cookies, error disclosure; accepted findings with reasons in `.zap/rules.tsv`); CodeQL; Dependabot version updates |
| Continuously | Dependabot security alerts and updates; secret scanning |

## Release

Releases are cut by pushing a `vX.Y.Z` tag. Before tagging:

- [ ] CI is green on `main`, and no open CodeQL or Dependabot alert of high or critical severity is
      left without a written decision.
- [ ] This page matches the release.

The release workflow attaches a CycloneDX SBOM of the generator and the Maven plugin to the GitHub
Release, and records SLSA build provenance for the jars and the IntelliJ plugin zip. Maven Central
artifacts carry the project's GPG signature, and the JetBrains Marketplace signs the plugin it
distributes. An author signature on the plugin (`signPlugin`) needs a certificate the project does
not hold yet; the provenance attestation covers the zip attached to the GitHub Release. To verify one:

```bash
gh attestation verify modux-intellij-plugin-1.2.3.zip --repo miguelperezcolom/modux
```

## Response

Reports arrive through GitHub private vulnerability reporting. Response targets are in `SECURITY.md`.
Every fixed vulnerability gets a regression test and an update to this page.
