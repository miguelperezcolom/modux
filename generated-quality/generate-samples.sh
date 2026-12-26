#!/bin/sh
# Generates every versioned example model (sample/hla-booking, sample/patterns/*) into OUT, one folder
# per example, with the generator jar of this checkout. The generated-quality checks run on the result.
#
# Usage: generated-quality/generate-samples.sh [OUT]   (default: target/generated-samples)
#   MODUX_JAR  the executable generator jar (default: the newest in model-driven-generator/target)
#   ONLY       space-separated example names to generate (default: all)
set -eu

REPO=$(cd "$(dirname "$0")/.." && pwd)
OUT=${1:-$REPO/target/generated-samples}
MODUX_JAR=${MODUX_JAR:-$(ls -t "$REPO"/model-driven-generator/target/model-driven-generator-*-exec.jar 2>/dev/null | head -1)}
[ -f "$MODUX_JAR" ] || { echo "No generator jar: mvn -f model-driven-generator/pom.xml package -DskipTests" >&2; exit 1; }
mkdir -p "$OUT"
OUT=$(cd "$OUT" && pwd)

examples() {
  echo "hla-booking $REPO/sample/hla-booking/model-driven-store.yaml"
  for d in "$REPO"/sample/patterns/*/; do
    [ -f "$d/model-driven-store.yaml" ] && echo "$(basename "$d") $d/model-driven-store.yaml"
  done
}

examples | while read -r name store; do
  if [ -n "${ONLY:-}" ] && ! echo " $ONLY " | grep -q " $name "; then continue; fi
  project=$(awk '/^projects:/{p=1;next} p && /^- id:/{gsub(/"/,"",$3); print $3; exit}' "$store")
  dir="$OUT/$name"
  rm -rf "$dir"; mkdir -p "$dir"
  echo "==> $name (project $project)"
  # from a copy: the generator writes the model's JSON schema next to it, and the checkout stays clean
  mkdir -p "$dir/model" && cp "$store" "$dir/model/model-driven-store.yaml"
  (cd "$dir" && MODUX_HOME="$dir/.modux-home" java -jar "$MODUX_JAR" \
      --modux.model-file="$dir/model/model-driven-store.yaml" --modux.generate="$project" --modux.output="$dir/out" \
      --server.port=0 > "$dir/generate.log" 2>&1) \
    || { echo "generation failed: $dir/generate.log" >&2; tail -30 "$dir/generate.log" >&2; exit 1; }
done
