#!/bin/sh
# Run only in a trusted environment. The local Docker engine must already have postgres:17.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
trap 'exit 1' INT TERM HUP
export MODUX_HOME="$work/home"
plugin=modux
if [ -n "${MODUX_TEST_VERSION:-}" ]; then
  plugin="io.mateu.modux:modux-maven-plugin:$MODUX_TEST_VERSION"
fi
source_model="$here/model-driven-store.yaml"
if [ "${1:-}" = --tenants ]; then
  source_model="$here/tenant-store.yaml"
  shift
fi
if [ "$#" -eq 0 ]; then
  set -- java-quarkus java-micronaut csharp-aspnetcore python-fastapi typescript-fastify rust-axum
fi
for profile do
  case "$profile" in
    java-quarkus|java-micronaut|csharp-aspnetcore|python-fastapi|typescript-fastify|rust-axum) ;;
    *) echo "Unsupported runtime" >&2; exit 1 ;;
  esac
  mkdir -p "$work/$profile/example"
  cd "$work/$profile"
  cp "$here/../pom.xml" .
  model=$(pwd -P)/example/model-driven-store.yaml
  sed "s/targetProfile: java-quarkus/targetProfile: $profile/" "$source_model" > "$model"
  grep -Fxq "  targetProfile: $profile" "$model"
  mvn -B -ntp -N "$plugin:evolve" "-Dmodux.modelPath=$model" -Dmodux.evolve.level=LOCAL
  mvn -B -ntp -N "$plugin:changes" "-Dmodux.modelPath=$model" -Dmodux.changes.release=synthetic-v1
  mvn -B -ntp -N "$plugin:evolve" "-Dmodux.modelPath=$model" -Dmodux.evolve.level=CRITICAL
  python3 - <<'PY'
import json
from pathlib import Path
report = json.loads(Path("target/modux-evolve.json").read_text())
steps = {step["name"]: step["status"] for step in report["steps"]}
if report["status"] != "PASSED" or report["level"] != "CRITICAL" or steps.get("tests") != "PASSED":
    raise SystemExit("Missing durable verification evidence")
PY
  echo "PASS CRITICAL $profile"
done
