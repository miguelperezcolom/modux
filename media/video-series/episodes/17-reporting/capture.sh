#!/usr/bin/env bash
# Episode 17, captured for real: the two SECURITY.md excerpts, anchored on its sentences (not on line numbers).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; repo="$(cd "$here/../../../.." && pwd)"
sed -n '/^## Reporting a vulnerability/,/^We acknowledge/p' "$repo/SECURITY.md" | grep -v '^We acknowledge' > "$here/real/where.txt"
sed -n '/^We acknowledge/,/^$/p' "$repo/SECURITY.md" > "$here/real/targets.txt"
cat "$here/real/where.txt" "$here/real/targets.txt"
