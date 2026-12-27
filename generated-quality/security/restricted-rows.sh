#!/bin/bash
# Restricted rows, judged on behaviour. For each example: one aggregate is restricted to a role
# LECTOR, its rows carry a unique value in every text field (and so do its copies in other services),
# and a role OTRO gets no grant. Every service with an app is generated, built, seeded and booted
# (local profile: H2, no broker); LECTOR walks every screen in a browser (lists, grouped panels,
# dashboards, histories, drawn pages, records, forms and their pickers) and reads every GET of the
# OpenAPI and the MCP tool list. The same requests are sent as OTRO. OTRO's raw answers must never
# carry the value; LECTOR's must, somewhere, or the check proves nothing.
#
# Usage: generated-quality/security/restricted-rows.sh WORK [EXAMPLE...]
#   EXAMPLE    a model (folder or YAML file); default: restricted-rows-example (an event-sourced
#              aggregate with its history, a JDBC one naming two others, a drawn page), the entradas
#              example (four services, read models, grouped panels) and the samples with two aggregates
#   restricted-rows-expected.txt: per example and aggregate, the fewest reads in which LECTOR must
#   see the value (fewer: the walk checks less than it did, and fails)
#   RR_ALL=1   restrict each aggregate in turn (default: the first one another aggregate refers to)
#   RR_TARGET  the id of the aggregate to restrict
#   RR_PART=2/4  only the second part of four: every aggregate falls in exactly one
#   RR_SERVICES  only these services (names, space-separated)
#   MODUX_JAR  the generator's executable jar (default: the newest one built)
#   PYTHON     a Python with PyYAML (default python3)
#   PLAYWRIGHT where node requires Playwright from (default: playwright)
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
WORK=${1:?usage: restricted-rows.sh WORK [EXAMPLE...]}; shift
mkdir -p "$WORK"; WORK=$(cd "$WORK" && pwd)
PY=${PYTHON:-python3}
MODUX_JAR=${MODUX_JAR:-$(ls -t "$REPO"/model-driven-generator/target/model-driven-generator-*-exec.jar 2>/dev/null | head -1)}
[ -f "$MODUX_JAR" ] || { echo "No generator jar: mvn -f model-driven-generator/pom.xml package -DskipTests" >&2; exit 1; }
if [ $# -eq 0 ]; then
  set -- "$HERE/restricted-rows-example" "$REPO/model-driven-generator/src/test/resources/examples/entradas" \
    "$REPO/sample/patterns/saga/model-driven-store.yaml" "$REPO/sample/patterns/traduccion/model-driven-store.yaml"
fi
# secrets and passwords of this run only
MODUX_AUTH_SECRET=$(openssl rand -hex 32); MODUX_BUS_SECRET=$(openssl rand -hex 32)
MODUX_USER_LECTOR_PASSWORD=$(openssl rand -hex 12); MODUX_USER_OTRO_PASSWORD=$(openssl rand -hex 12)
export MODUX_AUTH_SECRET MODUX_BUS_SECRET MODUX_USER_LECTOR_PASSWORD MODUX_USER_OTRO_PASSWORD
failed=0
n=0; part=${RR_PART:-1/1}
[[ $part =~ ^([1-9][0-9]*)/([1-9][0-9]*)$ ]] && [ "${BASH_REMATCH[1]}" -le "${BASH_REMATCH[2]}" ] || { echo "RR_PART is k/n, such as 2/4: $part" >&2; exit 1; }
mine=$((BASH_REMATCH[1] - 1)); parts=${BASH_REMATCH[2]}

for example in "$@"; do
 name=$(basename "$(dirname "$example")"); [ -d "$example" ] && name=$(basename "$example")
 targets=$("$PY" "$HERE/restricted_rows.py" targets "$example") && [ -n "$targets" ] \
   || { echo "==> $name: no aggregate to restrict, or the model could not be read"; failed=1; continue; }
 [ "${RR_ALL:-0}" = 1 ] || targets=$(echo "$targets" | head -1)
 [ -n "${RR_TARGET:-}" ] && targets=$RR_TARGET
 for target in $targets; do
  n=$((n + 1)); [ $(((n - 1) % parts)) = $mine ] || continue
  W="$WORK/$name-$target"; rm -rf "$W"; mkdir -p "$W"
  echo "==> $name, $target restricted"
  "$PY" "$HERE/restricted_rows.py" prepare "$example" "$W/model.yaml" "$target" || { failed=1; continue; }
  project=$("$PY" -c 'import json,sys; print(json.load(open(sys.argv[1]))["project"])' "$W/model.yaml.json")
  MODUX_HOME="$W/.mh" java -jar "$MODUX_JAR" --modux.model-file="$W/model.yaml" --modux.generate="$project" \
      --modux.output="$W/out" --server.port=0 > "$W/generate.log" 2>&1 || { echo "   generation failed: $W/generate.log"; failed=1; continue; }
  "$PY" -c 'import json,sys
for v in json.load(open(sys.argv[1]))["services"]: print(v["name"], " ".join(v["paths"]))' "$W/model.yaml.json" | while read -r svc paths; do
    slug=$(echo "$svc" | tr '[:upper:]' '[:lower:]' | tr -cd 'a-z0-9')
    [ -n "${RR_SERVICES:-}" ] && ! echo " $RR_SERVICES " | grep -qi " $svc " && continue
    dir="$W/out/$slug"; [ -d "$dir" ] || { echo "   $svc: no service folder"; continue; }
    (cd "$dir" && mvn -B -q -ntp -DskipTests -Djacoco.skip=true package > "$W/$slug-build.log" 2>&1) \
        || { echo "   $svc: the build failed: $W/$slug-build.log"; echo fail >> "$W/failed"; continue; }
    jar=$(ls "$dir"/*-app/target/*-app-*.jar 2>/dev/null | head -1)
    mkdir -p "$W/$slug-seed"
    "$PY" "$HERE/restricted_rows.py" seed "$dir" "$W/model.yaml.json" "$W/$slug-seed/V99999__restricted_rows_seed.sql" >/dev/null
    port=$("$PY" -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')
    java -jar "$jar" --spring.profiles.active=local --server.port=$port \
        --spring.flyway.locations=classpath:db/migration,filesystem:"$W/$slug-seed" > "$W/$slug-app.log" 2>&1 &
    app=$!
    for _ in $(seq 1 150); do grep -q 'Started .* in ' "$W/$slug-app.log" && break; kill -0 $app 2>/dev/null || break; sleep 1; done
    if ! grep -q 'Started .* in ' "$W/$slug-app.log"; then
      echo "   $svc: did not start: $W/$slug-app.log"; kill $app 2>/dev/null; echo fail >> "$W/failed"; continue
    fi
    base="http://127.0.0.1:$port"
    : > "$W/$slug-lector.jsonl"; : > "$W/$slug-ui.log"
    for path in $paths; do
      node "$HERE/restricted-rows-ui.js" "$base" "$path" lector "$MODUX_USER_LECTOR_PASSWORD" >> "$W/$slug-lector.jsonl" 2>> "$W/$slug-ui.log"
    done
    "$PY" "$HERE/restricted_rows.py" rest "$base" "$W/out/docs/openapi/$svc.openapi.yaml" lector "$MODUX_USER_LECTOR_PASSWORD" >> "$W/$slug-lector.jsonl"
    "$PY" "$HERE/restricted_rows.py" replay "$base" "$W/$slug-lector.jsonl" otro "$MODUX_USER_OTRO_PASSWORD" > "$W/$slug-otro.jsonl"
    "$PY" "$HERE/restricted_rows.py" rest "$base" "$W/out/docs/openapi/$svc.openapi.yaml" otro "$MODUX_USER_OTRO_PASSWORD" >> "$W/$slug-otro.jsonl"
    kill $app 2>/dev/null; wait $app 2>/dev/null
    echo "   $svc ($(tr '\n' ';' < "$W/$slug-ui.log"))"
    "$PY" "$HERE/restricted_rows.py" judge "$W/$slug-lector.jsonl" "$W/$slug-otro.jsonl" | sed 's/^/   /' > "$W/$slug-judge.txt"
    status=${PIPESTATUS[0]}
    cat "$W/$slug-judge.txt"
    grep -q 'seen by LECTOR' "$W/$slug-judge.txt" && echo seen >> "$W/seen"
    case $status in 0) ;; 2) echo "   (the restricted rows do not show here)" ;; *) echo fail >> "$W/failed" ;; esac
  done
  [ -f "$W/failed" ] && failed=1
  [ -f "$W/seen" ] || { echo "   FAIL: LECTOR never saw the restricted value: the check proves nothing"; failed=1; }
  # a walk that reaches fewer of the restricted rows' reads than it used to checks less: it fails
  seen=$(cat "$W"/*-judge.txt 2>/dev/null | grep -c 'seen by LECTOR')
  floor=$(awk -v k="$name-$target" '$1 == k { print $2 }' "$HERE/restricted-rows-expected.txt")
  if [ -n "$floor" ]; then
    [ "$seen" -ge "$floor" ] || { echo "   FAIL: LECTOR saw the value in $seen reads, fewer than the $floor expected"; failed=1; }
  elif grep -q "^$name-" "$HERE/restricted-rows-expected.txt"; then
    echo "   FAIL: no expected count for $name-$target in restricted-rows-expected.txt"; failed=1
  fi
  echo "   $name-$target: LECTOR saw the value in $seen reads${floor:+ (at least $floor expected)}"
 done
done
exit $failed
