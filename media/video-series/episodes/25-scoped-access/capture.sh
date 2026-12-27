#!/bin/sh
set -eu
cd "$(dirname "$0")"
log=$(mktemp)
trap 'rm -f "$log"' EXIT
python3 -B capture.py >"$log" || { cat "$log"; exit 1; }
grep -E '^(python-fastapi|typescript-fastify|PASS )' "$log" >real/decisions.txt
cat real/decisions.txt
