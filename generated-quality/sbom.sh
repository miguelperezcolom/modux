#!/bin/sh
# A CycloneDX SBOM (JSON) for every Maven project generated from the examples, with the CycloneDX Maven
# plugin named on the command line (the generated poms stay as they are). Fails when a project has no
# SBOM or an SBOM lists no components. The SBOMs are kept in OUT/reports/sbom/.
#
# Usage: generated-quality/sbom.sh [OUT]   (OUT as in generate-samples.sh)
#   SKIP  space-separated <example>/<project> to leave out
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${1:-$HERE/../target/generated-samples}
OUT=$(cd "$OUT" && pwd)
CYCLONEDX=org.cyclonedx:cyclonedx-maven-plugin:2.9.1
mkdir -p "$OUT/reports/sbom"
failed=0
for pom in $(find "$OUT" -path '*/out/*/pom.xml' -mindepth 4 -maxdepth 4 | sort); do
  project=$(dirname "$pom")
  name=$(echo "$project" | sed "s|^$OUT/||; s|/out/|/|")
  if [ -n "${SKIP:-}" ] && echo " $SKIP " | grep -q " $name "; then echo "--- $name (skipped)"; continue; fi
  file="$OUT/reports/sbom/$(echo "$name" | tr '/' '-').cdx.json"
  echo "==> $name"
  if ! mvn -B -ntp -q -f "$pom" "$CYCLONEDX:makeAggregateBom" -DoutputFormat=json -DoutputName=bom \
      -DincludeTestScope=false > "$OUT/reports/sbom/$(echo "$name" | tr '/' '-').log" 2>&1; then
    echo "   the SBOM was not produced" >&2; failed=1; continue
  fi
  cp "$project/target/bom.json" "$file"
  python3 -I -c 'import json,sys; d=json.load(open(sys.argv[1])); n=len(d.get("components",[])); print("   %d components, CycloneDX %s" % (n, d.get("specVersion"))); sys.exit(0 if d.get("bomFormat")=="CycloneDX" and n>0 else 1)' "$file" \
    || { echo "   the SBOM is empty or not CycloneDX" >&2; failed=1; }
done
exit "$failed"
