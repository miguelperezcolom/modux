#!/bin/sh
# Security scans of the projects generated from the examples, with the scanners in containers pinned by
# digest:
#   - secrets: gitleaks (security/gitleaks.toml) on each example's generated tree;
#   - configuration: Trivy config on the Dockerfiles, docker-compose, Kubernetes manifests and Terraform
#     (misconfigurations HIGH and CRITICAL fail);
#   - dependencies: Trivy fs on the Maven projects (fixable vulnerabilities HIGH and CRITICAL fail).
# Reports (SARIF and JSON) in OUT/reports/security/.
#
# Usage: generated-quality/security/scan.sh [OUT]   (OUT as in generate-samples.sh)
#   ONLY  space-separated scans to run: secrets config dependencies (default: all)
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${1:-$HERE/../../target/generated-samples}
OUT=$(cd "$OUT" && pwd)
REPORTS="$OUT/reports/security"
GITLEAKS=zricethezav/gitleaks@sha256:cdbb7c955abce02001a9f6c9f602fb195b7fadc1e812065883f695d1eeaba854 # v8.28.0
TRIVY=aquasec/trivy@sha256:be1190afcb28352bfddc4ddeb71470835d16462af68d310f9f4bca710961a41e # 0.70.0
mkdir -p "$REPORTS" "$OUT/.trivy-cache"
wants() { [ -z "${ONLY:-}" ] || echo " $ONLY " | grep -q " $1 "; }
trivy() { docker run --rm -v "$OUT:/scan:ro" -v "$OUT/.trivy-cache:/root/.cache/trivy" -v "$REPORTS:/reports" "$TRIVY" "$@"; }

failed=0
for example in $(find "$OUT" -mindepth 2 -maxdepth 2 -type d -name out | sort); do
  name=$(basename "$(dirname "$example")")
  rel=${example#"$OUT"/}
  echo "==> $name"
  if wants secrets && ! docker run --rm -v "$example:/src:ro" -v "$HERE:/cfg:ro" -v "$REPORTS:/reports" "$GITLEAKS" \
      dir /src --config /cfg/gitleaks-ci.toml --no-banner --redact --exit-code 1 \
      -f sarif -r "/reports/$name.gitleaks.sarif" > "$REPORTS/$name.gitleaks.log" 2>&1; then
    echo "   gitleaks: secrets found ($REPORTS/$name.gitleaks.sarif)" >&2; failed=1
  fi
  if wants config && ! trivy config --quiet --exit-code 1 --severity HIGH,CRITICAL \
      --format sarif --output "/reports/$name.trivy-config.sarif" "/scan/$rel" > "$REPORTS/$name.trivy-config.log" 2>&1; then
    echo "   Trivy config: misconfigurations ($REPORTS/$name.trivy-config.sarif)" >&2; failed=1
  fi
  if wants dependencies && ! trivy fs --quiet --scanners vuln --exit-code 1 --severity HIGH,CRITICAL --ignore-unfixed \
      --skip-dirs '**/target' --skip-dirs '**/node_modules' \
      --format sarif --output "/reports/$name.trivy-deps.sarif" "/scan/$rel" > "$REPORTS/$name.trivy-deps.log" 2>&1; then
    echo "   Trivy fs: vulnerable dependencies ($REPORTS/$name.trivy-deps.sarif)" >&2; failed=1
  fi
done

if wants secrets; then
  echo "==> gitleaks still catches a secret (a token planted on purpose)"
  probe="$OUT/.gitleaks-probe"; rm -rf "$probe"; mkdir -p "$probe"
  # assembled at run time, so this script itself holds no token-shaped string
  printf 'GITHUB_TOKEN=ghp_%s\n' "$(printf 'k3Jt9QvX2mLp8RzW5nYc7HbF4dGs6AeU1oTi' | cut -c1-36)" > "$probe/application.properties"
  if docker run --rm -v "$probe:/src:ro" -v "$HERE:/cfg:ro" "$GITLEAKS" dir /src --config /cfg/gitleaks.toml \
      --no-banner --redact --exit-code 1 > "$REPORTS/gitleaks-probe.log" 2>&1; then
    echo "   gitleaks did not catch the planted token" >&2; failed=1
  else
    echo "   caught"
  fi
  rm -rf "$probe"
fi
exit "$failed"
