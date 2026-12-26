#!/bin/sh
# Breaking-change check between two versions of a model, with oasdiff: generates the ipaas example as it
# is (the base), then twice more from edited copies of its model, and compares the OpenAPI of each with
# the base. A compatible edit (an optional field added to an answer) must pass; a breaking one (a field
# of the request becomes required) must be reported as breaking. The generated CI runs the same
# `oasdiff breaking` against the contracts of the pull request's base branch.
#
# Usage: generated-quality/oasdiff-check.sh [WORK]   (default: target/oasdiff-check)
# Needs: the generator jar (as generate-samples.sh) and oasdiff on the PATH (or OASDIFF=<binary>).
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/.." && pwd)
WORK=${1:-$REPO/target/oasdiff-check}
OASDIFF=${OASDIFF:-oasdiff}
MODUX_JAR=${MODUX_JAR:-$(ls -t "$REPO"/model-driven-generator/target/model-driven-generator-*-exec.jar 2>/dev/null | head -1)}
STORE="$REPO/sample/patterns/ipaas/model-driven-store.yaml"
SPEC=docs/openapi/Reservas.openapi.yaml
rm -rf "$WORK"; mkdir -p "$WORK"

generate() { # name store
  mkdir -p "$WORK/$1"
  (cd "$WORK/$1" && MODUX_HOME="$WORK/$1/.modux-home" java -jar "$MODUX_JAR" --modux.model-file="$2" \
      --modux.generate=ipaas-reservas --modux.output="$WORK/$1/out" --server.port=0 > "$WORK/$1/generate.log" 2>&1) \
    || { echo "generation of $1 failed: $WORK/$1/generate.log" >&2; exit 1; }
}

# the same model with one edit
edit() { # name perl-expression
  copy="$WORK/$1.model-driven-store.yaml"
  perl -pe "$2" "$STORE" > "$copy"
  cmp -s "$STORE" "$copy" && { rm -f "$copy"; echo "the $1 edit changed nothing: update $0" >&2; exit 1; }
  generate "$1" "$copy"
}

# from copies: the generator writes the model's JSON schema next to it, and the checkout stays clean
cp "$STORE" "$WORK/base.model-driven-store.yaml"
generate base "$WORK/base.model-driven-store.yaml"
edit compatible 's/^(\s*)- \{id: "f-rc-bloqueo",.*$/$&\n$1- {id: "f-rc-notas", name: "notas", basicType: true, type: "string"}/'
edit breaking 's/(\{id: "f-conf-importe", name: "importe", basicType: true, type: "number")\}/$1, validations: [{type: "NotNull"}]}/'

echo "==> compatible change"
"$OASDIFF" breaking "$WORK/base/out/$SPEC" "$WORK/compatible/out/$SPEC" --fail-on ERR
echo "==> breaking change (must fail)"
if "$OASDIFF" breaking "$WORK/base/out/$SPEC" "$WORK/breaking/out/$SPEC" --fail-on ERR > "$WORK/breaking.txt" 2>&1; then
  cat "$WORK/breaking.txt"; echo "oasdiff did not report the breaking change" >&2; exit 1
fi
cat "$WORK/breaking.txt"
grep -q "importe" "$WORK/breaking.txt" || { echo "oasdiff failed for another reason" >&2; exit 1; }
echo "ok"
