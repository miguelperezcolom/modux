#!/bin/sh
# Lints the API contracts generated from the examples (docs/openapi, docs/asyncapi) with Spectral and
# modux's ruleset (spectral/modux.spectral.yaml): errors fail, warnings are listed. Then checks that the
# ruleset still gates, on a contract that breaks it on purpose (spectral/fixtures).
#
# Usage: generated-quality/lint-contracts.sh [OUT]   (OUT as in generate-samples.sh)
# Needs: node; the pinned Spectral of generated-quality/package.json (npm ci --ignore-scripts there).
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${1:-$HERE/../target/generated-samples}
SPECTRAL="$HERE/node_modules/.bin/spectral"
RULESET="$HERE/spectral/modux.spectral.yaml"
REPORTS="$OUT/reports"
[ -x "$SPECTRAL" ] || (cd "$HERE" && npm ci --ignore-scripts --no-audit --no-fund >/dev/null)
mkdir -p "$REPORTS"

specs=$(find "$OUT" -path '*/out/docs/openapi/*.yaml' -o -path '*/out/docs/asyncapi/*.yaml' | sort)
[ -n "$specs" ] || { echo "no generated contracts under $OUT" >&2; exit 1; }
echo "==> Spectral on $(echo "$specs" | wc -l | tr -d ' ') generated contracts"
# shellcheck disable=SC2086
"$SPECTRAL" lint --ruleset "$RULESET" --fail-severity error --display-only-failures=false \
    --format stylish --format json --output.json "$REPORTS/spectral.json" $specs

echo "==> the ruleset still gates (a contract that breaks it on purpose must fail)"
if "$SPECTRAL" lint --ruleset "$RULESET" --fail-severity error --quiet \
    "$HERE/spectral/fixtures/violates-owasp.openapi.yaml" > "$REPORTS/spectral-fixture.txt" 2>&1; then
  echo "the deliberately insecure contract passed: the ruleset no longer gates" >&2; exit 1
fi
for rule in owasp:api8:2023-no-server-http modux-operation-security owasp:api4:2023-string-limit; do
  grep -q "$rule" "$REPORTS/spectral-fixture.txt" || { echo "the fixture did not trip $rule" >&2; cat "$REPORTS/spectral-fixture.txt" >&2; exit 1; }
done
echo "ok"
