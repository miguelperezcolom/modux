#!/usr/bin/env bash
# Episode 18 — PENDING. Run after the first release built by the current .github/workflows/release.yml (it attaches a
# CycloneDX SBOM and records build provenance). On 2026-12-22 the latest release, v0.6.8, predates both: gh attestation
# verify answers 404 for its zip. V=<that release> ./capture.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; : "${V:?V=<version>, a release built by the current release.yml}"
tmp="$(mktemp -d)"; cd "$tmp"
gh release download "v$V" --repo miguelperezcolom/modux --pattern "*.zip" --pattern "*.cdx.json"
gh attestation verify "modux-intellij-plugin-$V.zip" --repo miguelperezcolom/modux --format json \
  | jq -r '.[0].verificationResult | "verified:  \(.signature.certificate.sourceRepositoryURI)", "tag:       \(.signature.certificate.sourceRepositoryRef)", "workflow:  \(.signature.certificate.buildSignerURI)"' > "$here/real/provenance.txt"
for f in *.cdx.json; do echo "$f  $(jq '.components|length' "$f") components"; done > "$here/real/sbom.txt"
cat "$here/real/provenance.txt" "$here/real/sbom.txt"
