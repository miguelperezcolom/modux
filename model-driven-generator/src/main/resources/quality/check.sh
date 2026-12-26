#!/bin/sh
# The quality checks of this project's CI (.github/workflows/ci.yml), runnable locally too. Modux
# writes this folder on every generation (generated zone): to leave a check out, list it in the
# model's deployment (ciChecksOff), don't edit the files here.
#
#   sh .modux/quality/check.sh contracts
#       Spectral on docs/openapi and docs/asyncapi with .spectral.yaml (spectral:oas,
#       spectral:asyncapi, the OWASP API Security Top 10 ruleset and Modux's own rules). Errors fail.
#   sh .modux/quality/check.sh breaking-changes <git ref>
#       oasdiff (on the PATH) between each OpenAPI contract at <git ref> and now: a breaking change
#       fails. A contract that is new since <git ref> is skipped.
#   sh .modux/quality/check.sh java <checks> <project dir>...
#       Builds each Maven project and runs <checks>, comma-separated:
#         architecture     ArchUnit (ArchitectureCheck.java): the hexagonal layering; a violation fails
#         static-analysis  SpotBugs and Checkstyle (spotbugs-exclude.xml, checkstyle.xml): reported
#         sbom             a CycloneDX SBOM (JSON) per project
#
# Reports go to target/quality/.
set -eu

Q=$(cd "$(dirname "$0")" && pwd)
ROOT=$(cd "$Q/../.." && pwd)
REPORTS="$ROOT/target/quality"
mkdir -p "$REPORTS"

SPOTBUGS=com.github.spotbugs:spotbugs-maven-plugin:4.9.8.2
CHECKSTYLE=org.apache.maven.plugins:maven-checkstyle-plugin:3.6.0
CYCLONEDX=org.cyclonedx:cyclonedx-maven-plugin:2.9.1
ARCHUNIT=com.tngtech.archunit:archunit:1.4.1
SLF4J=org.slf4j:slf4j-api:2.0.17

contracts() {
  specs=$(find "$ROOT/docs/openapi" "$ROOT/docs/asyncapi" -name '*.yaml' 2>/dev/null | sort)
  [ -n "$specs" ] || { echo "no contracts under docs/"; return 0; }
  npm ci --prefix "$Q" --no-audit --no-fund --silent
  # the ruleset extends the OWASP ruleset installed next to this script
  # shellcheck disable=SC2086
  NODE_PATH="$Q/node_modules" "$Q/node_modules/.bin/spectral" lint --ruleset "$ROOT/.spectral.yaml" \
      --fail-severity error --format stylish --format json --output.json "$REPORTS/spectral.json" $specs
}

breaking_changes() {
  base=$1
  failed=0
  for spec in $(cd "$ROOT" && find docs/openapi -name '*.yaml' 2>/dev/null | sort); do
    if ! git -C "$ROOT" cat-file -e "$base:$spec" 2>/dev/null; then
      echo "--- $spec is new"; continue
    fi
    git -C "$ROOT" show "$base:$spec" > "$REPORTS/base.openapi.yaml"
    echo "==> $spec"
    oasdiff breaking "$REPORTS/base.openapi.yaml" "$ROOT/$spec" --fail-on ERR || failed=1
  done
  return "$failed"
}

java_checks() {
  checks=",$1,"; shift
  has() { case "$checks" in *",$1,"*) return 0 ;; *) return 1 ;; esac; }
  goals="-DskipTests package"
  if has static-analysis; then
    goals="$goals $SPOTBUGS:spotbugs -Dspotbugs.effort=Max -Dspotbugs.excludeFilterFile=$Q/spotbugs-exclude.xml"
    goals="$goals -Dspotbugs.failOnError=false $CHECKSTYLE:checkstyle -Dcheckstyle.config.location=$Q/checkstyle.xml"
    goals="$goals -Dcheckstyle.includeTestSourceDirectory=false -Dcheckstyle.excludeGeneratedSources=true"
  fi
  if has sbom; then
    goals="$goals $CYCLONEDX:makeAggregateBom -DoutputFormat=json -DoutputName=bom -DincludeTestScope=false"
  fi
  if has architecture; then
    for a in $ARCHUNIT $SLF4J; do
      mvn -B -ntp -q dependency:copy -Dartifact="$a" -DoutputDirectory="$REPORTS/tools"
    done
    cp="$REPORTS/tools/archunit-1.4.1.jar:$REPORTS/tools/slf4j-api-2.0.17.jar"
  fi
  failed=0
  for dir in "$@"; do
    project="$ROOT/$dir"
    name=$(basename "$project")
    echo "==> $dir"
    # shellcheck disable=SC2086
    mvn -B -ntp -f "$project/pom.xml" $goals > "$REPORTS/$name.log" 2>&1 \
      || { echo "   the build failed: target/quality/$name.log" >&2; tail -30 "$REPORTS/$name.log" >&2; failed=1; continue; }
    if has static-analysis; then
      bugs=$(find "$project" -path '*/target/spotbugsXml.xml' -exec grep -o '<BugInstance ' {} \; | wc -l | tr -d ' ')
      style=$(find "$project" -path '*/target/checkstyle-result.xml' -exec grep -o '<error ' {} \; | wc -l | tr -d ' ')
      echo "   SpotBugs: $bugs, Checkstyle: $style (reported, not gating)"
    fi
    if has sbom; then
      cp "$project/target/bom.json" "$REPORTS/$name.cdx.json"
      echo "   SBOM: target/quality/$name.cdx.json"
    fi
    if has architecture; then
      app=$(find "$project" -path '*-app/src/main/java/*' -name '*Application.java' | head -1)
      [ -n "$app" ] || { echo "   ArchUnit: not a service, skipped"; continue; }
      base=$(sed -n 's/^package \(.*\);/\1/p' "$app" | head -1)
      # shellcheck disable=SC2046
      if java -cp "$cp" "$Q/ArchitectureCheck.java" "$base" $(find "$project" -path '*/target/classes' -type d) \
          > "$REPORTS/$name.archunit.txt" 2>&1; then
        echo "   ArchUnit: the layering holds"
      else
        echo "   ArchUnit: the layering is broken (target/quality/$name.archunit.txt)" >&2
        grep -E '^FAIL|^     ' "$REPORTS/$name.archunit.txt" | head -20 >&2
        failed=1
      fi
    fi
  done
  return "$failed"
}

case "${1:-}" in
  contracts) contracts ;;
  breaking-changes) [ $# -eq 2 ] || { echo "usage: $0 breaking-changes <git ref>" >&2; exit 2; }; breaking_changes "$2" ;;
  java) [ $# -ge 3 ] || { echo "usage: $0 java <checks> <project dir>..." >&2; exit 2; }; shift; java_checks "$@" ;;
  *) sed -n '2,19p' "$0" >&2; exit 2 ;;
esac
