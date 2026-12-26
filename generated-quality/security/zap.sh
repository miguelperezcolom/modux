#!/bin/sh
# DAST on a generated application: boots the reservas service of the ipaas example (local profile: H2,
# no broker) and runs the OWASP ZAP baseline (passive: headers, cookies, errors) against it, then the ZAP
# API scan driven by its generated OpenAPI. Accepted findings, each with its reason, are in
# security/zap-rules.tsv; a FAIL there fails the scan. Reports in OUT/reports/security/.
#
# Usage: generated-quality/security/zap.sh [OUT]   (OUT as in generate-samples.sh; the example must be built)
#   PORT       the port the service listens on (default 18081)
#   ZAP_HOST   how the ZAP container reaches the host (default: localhost with host networking, as on
#              Linux; host.docker.internal on Docker Desktop)
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${1:-$HERE/../../target/generated-samples}
OUT=$(cd "$OUT" && pwd)
REPORTS="$OUT/reports/security"
PORT=${PORT:-18081}
ZAP=ghcr.io/zaproxy/zaproxy@sha256:d0fa70b1d435b883ed66ab97f8b50a5406dc75e9fbaeef80a8884293c8f9437c # stable
SERVICE="$OUT/ipaas/out/reservas"
JAR=$(ls "$SERVICE"/reservas-app/target/reservas-app-*.jar 2>/dev/null | head -1)
[ -f "$JAR" ] || { echo "build the ipaas example first (static-analysis.sh builds it)" >&2; exit 1; }
mkdir -p "$REPORTS"
chmod a+w "$REPORTS"

java -jar "$JAR" --spring.profiles.active=local --server.port="$PORT" > "$REPORTS/zap-app.log" 2>&1 &
APP=$!
trap 'kill $APP 2>/dev/null || true' EXIT
for _ in $(seq 1 90); do
  grep -q "Started " "$REPORTS/zap-app.log" && break
  kill -0 "$APP" 2>/dev/null || { echo "the service did not start" >&2; tail -30 "$REPORTS/zap-app.log" >&2; exit 1; }
  sleep 2
done

if [ -n "${ZAP_HOST:-}" ]; then NET=""; HOST=$ZAP_HOST; else NET="--network host"; HOST=localhost; fi
cp "$HERE/zap-rules.tsv" "$REPORTS/zap-rules.tsv"
cp "$OUT/ipaas/out/docs/openapi/Reservas.openapi.yaml" "$REPORTS/zap-openapi.yaml"
failed=0
# shellcheck disable=SC2086
docker run --rm $NET -v "$REPORTS:/zap/wrk:rw" "$ZAP" zap-baseline.py -t "http://$HOST:$PORT/" \
    -c zap-rules.tsv -J zap-baseline.json -r zap-baseline.html -I > "$REPORTS/zap-baseline.log" 2>&1 \
  || { echo "ZAP baseline: findings ($REPORTS/zap-baseline.html)" >&2; failed=1; }
# shellcheck disable=SC2086
docker run --rm $NET -v "$REPORTS:/zap/wrk:rw" "$ZAP" zap-api-scan.py -t zap-openapi.yaml -f openapi \
    -O "http://$HOST:$PORT" -c zap-rules.tsv -J zap-api.json -r zap-api.html -I > "$REPORTS/zap-api.log" 2>&1 \
  || { echo "ZAP API scan: findings ($REPORTS/zap-api.html)" >&2; failed=1; }
grep -hE "^(FAIL|WARN)" "$REPORTS/zap-baseline.log" "$REPORTS/zap-api.log" || true
exit "$failed"
