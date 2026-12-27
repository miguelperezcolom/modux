#!/usr/bin/env bash
# Install this checkout's generator and plugin and prepare the six toolchains per sample/portable/README.md.
set -euo pipefail
episode="$(cd "$(dirname "$0")" && pwd)"
cd "$episode/../../../.."
mkdir -p "$episode/real"
python3 sample/portable/verify.py | grep '^PASS ' > "$episode/real/results.txt"
test "$(wc -l < "$episode/real/results.txt")" -eq 6
python3 "$episode/probe.py"
