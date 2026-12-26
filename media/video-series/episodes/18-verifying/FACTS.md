# Episode 18 — Verifying a release (PENDING, to record)

Checked 2026-12-22: the latest release v0.6.8 (2026-11-16) has only `modux-intellij-plugin-0.6.8.zip`; `gh attestation
verify` → HTTP 404 (no attestation), no SBOM asset; `io.mateu.modux:modux-maven-plugin` is not on Maven Central (404). The
current `release.yml` (SBOM + `actions/attest-build-provenance`) has not produced a release yet. So nothing in this episode
can be filmed today; `capture.sh` records it on the next release. The GPG claim is left out until the plugin is on Central.

| Claim | Source |
|---|---|
| SBOM of generator + Maven plugin; provenance for jars and plugin zip | `.github/workflows/release.yml`; `doc/…/reference/secure-development-lifecycle.md` Release |
| Covers modux, not the generated app | `doc/…/reference/generated-app-security.md` "The generated CI and supply chain" |
