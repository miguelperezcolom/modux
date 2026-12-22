---
title: Security
description: "Security at a glance: how to report a vulnerability, which versions get fixes, how advisories are published, what CI scans, how to verify a Modux release and what security generated applications get."
---

This page brings together everything about Modux's security in one place. It says how to report a problem,
which releases receive fixes, how a reported vulnerability becomes a fixed release and an advisory, what is
checked on every change, and how to verify what you download. Modux has two sides, and both are covered:

- **The tool**: the generator server, the Maven plugin, the IntelliJ plugin and the editor, which run on your
  machine. How we develop it securely is in [Secure development lifecycle](/reference/secure-development-lifecycle/).
- **The code it generates**, which you deploy. What it gives you out of the box, mapped to OWASP ASVS and the OWASP
  API Security Top 10, and what remains your job, is in [Security of generated applications](/reference/generated-app-security/).

## Report a vulnerability

Do **not** open a public issue. Use GitHub's private vulnerability reporting:
[**Report a vulnerability**](https://github.com/miguelperezcolom/modux/security/advisories/new). Tell us the
component (generator server, Maven plugin, IntelliJ plugin, editor or generated code), the version or commit, how
to reproduce it, and the impact you see. A vulnerability in **generated code** is in scope. Report it with the
smallest model that produces it.
[`SECURITY.md`](https://github.com/miguelperezcolom/modux/blob/main/SECURITY.md) has the details and the scope.

| Step | Target |
|---|---|
| Acknowledgement | within 72 hours |
| Severity | assessed with CVSS |
| Fixed release | critical: 7 days · high: 30 days · medium: 90 days · low: the next convenient release |

## Supported versions and patches

Only the **latest release** of the generator, the Maven plugin and the IntelliJ plugin receives security fixes.
For generated code, a fix lands in the templates. You get it by upgrading Modux and **regenerating**: the generated
zone is replaced, and your code in the custom zone is left alone. The release notes say when a release changes the
security of generated code, and what to check after regenerating.

## How a vulnerability is handled

1. **Private until fixed.** The fix and its regression test are developed privately. Nothing about the
   vulnerability appears in a public branch, issue or chat before the fixed release is out.
2. **Neutral changes.** The fix reaches the public repository in a release pull request. Its commit
   messages describe the new behaviour, not the attack.
3. **Release, then advisory.** The fixed version is published (the GitHub release and the JetBrains
   Marketplace, and Maven Central once Modux is published there). Then a GitHub security advisory is published. It names the affected and fixed versions, the
   impact, the CVSS score, what to do (for generated code: upgrade and regenerate, or a manual change for code
   you cannot regenerate yet) and the reporter's credit. A CVE is requested for it. Advisories never contain an exploit recipe.
4. **Learn from it.** Each fixed vulnerability gets a regression test. For a template, that is a test over a model that
   produced the problem. We search for the same kind of bug elsewhere, and the threat model is updated.

Published advisories are listed at
[github.com/miguelperezcolom/modux/security/advisories](https://github.com/miguelperezcolom/modux/security/advisories).

## What is checked

| When | Check | Status |
|---|---|---|
| Every pull request | Build and tests | ✅ runs; not yet a required check |
| Every pull request | CodeQL (Java/Kotlin, JavaScript/TypeScript) | ✅ runs; not yet a required check |
| Every pull request | Dependency review: new dependencies with a known high or critical vulnerability, or a licence outside the allow-list, are refused | ✅ |
| Every push | Secret scanning with push protection | ✅ |
| Weekly | OpenSSF Scorecard; OWASP ZAP **baseline** (passive) against the generator server; CodeQL on unchanged code; Dependabot updates | ✅ |
| Periodically | A security review of the tool and of the generated code | ✅ first review December 2026; its follow-up is in progress |
| Planned | Required checks on `main`; Trivy for the Dockerfile and the Helm chart; a second static-analysis engine; an adversarial test suite of hostile models; fuzzing of the model loader and the importers | 🔜 |

## Verify what you download

Releases are built only by the release workflow, from a `vX.Y.Z` tag. That workflow is set up to sign and
attest what it publishes, but **no published release carries these yet**. The latest release (0.6.8)
predates them, and Modux is not yet published on Maven Central. From the next release:

- **Maven Central** artifacts will carry the project's GPG signature.
- **Build provenance**: the jars and the IntelliJ plugin zip attached to the GitHub release will have SLSA
  build-provenance attestations. Check one with `gh attestation verify <file> --repo miguelperezcolom/modux`.
- **SBOM**: a CycloneDX SBOM of the generator and the Maven plugin will be attached to each GitHub release.

The **JetBrains Marketplace** signs the plugin it distributes today. An author signature from the project is planned.

More detail: [Secure development lifecycle › Release](/reference/secure-development-lifecycle/#release).
