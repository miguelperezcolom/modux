#!/usr/bin/env bash
# Install the generator and plugin from this checkout first, as in sample/portable/orders/README.md.
set -euo pipefail
episode=$(cd "$(dirname "$0")" && pwd)
cd "$episode/../../../.."
mkdir -p "$episode/real"
sample/portable/orders/verify.sh | grep '^PASS ' > "$episode/real/orders.txt"
test "$(wc -l < "$episode/real/orders.txt")" -eq 4
