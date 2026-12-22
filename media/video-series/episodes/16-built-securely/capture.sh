#!/usr/bin/env bash
# Episode 16, captured for real from this repository: the names of the security workflows.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; repo="$(cd "$here/../../../.." && pwd)"
(cd "$repo" && grep -H -m1 '^name:' .github/workflows/{codeql,dependency-review,static-analysis,trivy,scorecard,zap-baseline,release}.yml) > "$here/real/workflows.txt"
cat "$here/real/workflows.txt"
