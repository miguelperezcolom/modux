#!/bin/sh
# Builds every Maven project generated from the examples (tests skipped; a project that does not compile
# fails) and analyses the Java the templates wrote (src/main/java; not what protoc or annotation
# processors add under target/generated-sources):
#   - SpotBugs (effort max, java/spotbugs-exclude.xml) and Checkstyle (java/checkstyle.xml), run as
#     Maven goals from the command line, so the generated poms stay as they are;
#   - PMD 7 (java/pmd-ruleset.xml), from its command line (PMD=<pmd launcher>);
#   - ArchUnit (java/ArchitectureCheck.java): the hexagonal layering and the isolation of bounded
#     contexts the generator promises, then a forbidden dependency added on purpose must be caught.
# The counts per rule are compared with java/baseline.json: a count above its baseline fails (a template
# made the generated code worse); one below it is reported, so the baseline can be lowered. ArchUnit has
# no baseline: any violation fails.
#
# Usage: generated-quality/static-analysis.sh [OUT]   (OUT as in generate-samples.sh)
#   SKIP  space-separated <example>/<project> to leave out (see the workflow for the current list)
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${1:-$HERE/../target/generated-samples}
OUT=$(cd "$OUT" && pwd)
REPORTS="$OUT/reports/static"
TOOLS="$OUT/tools"
SPOTBUGS=com.github.spotbugs:spotbugs-maven-plugin:4.9.8.2
CHECKSTYLE=org.apache.maven.plugins:maven-checkstyle-plugin:3.6.0
PMD=${PMD:-pmd}
ARCHUNIT=com.tngtech.archunit:archunit:1.4.1
SLF4J=org.slf4j:slf4j-api:2.0.17
# in full: for the short name, Maven asks Central about every plugin group of the project, and Central answers 429
DEPENDENCY=org.apache.maven.plugins:maven-dependency-plugin:3.9.0
mkdir -p "$REPORTS" "$TOOLS"
for a in $ARCHUNIT $SLF4J; do
  jar="$TOOLS/$(echo "$a" | cut -d: -f2)-$(echo "$a" | cut -d: -f3).jar"
  [ -f "$jar" ] || mvn -B -q "$DEPENDENCY:copy" -Dartifact="$a" -DoutputDirectory="$TOOLS"
done
CP="$TOOLS/archunit-1.4.1.jar:$TOOLS/slf4j-api-2.0.17.jar"

failed=0
projects=""
for pom in $(find "$OUT" -path '*/out/*/pom.xml' -mindepth 4 -maxdepth 4 | sort); do
  project=$(dirname "$pom")
  name=$(echo "$project" | sed "s|^$OUT/||; s|/out/|/|")
  if [ -n "${SKIP:-}" ] && echo " $SKIP " | grep -q " $name "; then echo "--- $name (skipped)"; continue; fi
  projects="$projects $name"
  log="$REPORTS/$(echo "$name" | tr '/' '-').log"
  echo "==> $name"
  if ! mvn -B -ntp -f "$pom" -DskipTests clean package \
      "$SPOTBUGS:spotbugs" -Dspotbugs.effort=Max -Dspotbugs.threshold=Low \
        -Dspotbugs.excludeFilterFile="$HERE/java/spotbugs-exclude.xml" -Dspotbugs.failOnError=false \
      "$CHECKSTYLE:checkstyle" -Dcheckstyle.config.location="$HERE/java/checkstyle.xml" \
        -Dcheckstyle.includeTestSourceDirectory=false -Dcheckstyle.excludeGeneratedSources=true \
      "$DEPENDENCY:build-classpath" -Dmdep.outputFile=target/modux-classpath.txt \
      > "$log" 2>&1; then
    echo "   the build or the analysis failed: $log" >&2; grep -E "ERROR" "$log" | head -15 >&2; failed=1; continue
  fi
  # build output of the project's modules is not source (OUT itself may sit under a target/ folder)
  sources=$(find "$project" -path '*/src/main/java' -type d -not -path "$project/*/target/*" | paste -sd, -)
  # a project of tests only (the generated e2e suite) has nothing here to analyse: the rules skip tests
  if [ -z "$sources" ] && [ -n "$(find "$project" -path '*/src/test/java' -type d -not -path "$project/*/target/*" | head -1)" ]; then
    echo "   tests only, nothing to analyse"; continue
  fi
  [ -n "$sources" ] || { echo "   no Java sources found under $project" >&2; failed=1; continue; }
  # PMD resolves types against the compiled classes and their dependencies
  classes=$( (find "$project" -path '*/target/classes' -type d; \
      find "$project" -path '*/target/modux-classpath.txt' -exec cat {} \; -exec echo \;) | tr ':' '\n' | grep -v '^$' | sort -u | paste -sd: -)
  "$PMD" check --no-progress --no-fail-on-violation --no-fail-on-error -R "$HERE/java/pmd-ruleset.xml" \
      -d "$sources" --aux-classpath "$classes" -f xml -r "$REPORTS/$(echo "$name" | tr '/' '-').pmd.xml" \
      >> "$log" 2>&1 || { echo "   PMD failed: $log" >&2; failed=1; }
  # ArchUnit, on the service's compiled classes (the catalogue app has no bounded contexts)
  app=$(find "$project" -path '*-app/src/main/java/*' -name '*Application.java' | head -1)
  if [ -n "$app" ]; then
    base=$(sed -n 's/^package \(.*\);/\1/p' "$app" | head -1)
    # shellcheck disable=SC2046
    if ! java -cp "$CP" "$HERE/java/ArchitectureCheck.java" "$base" \
        $(find "$project" -path '*/target/classes' -type d) > "$REPORTS/$(echo "$name" | tr '/' '-').archunit.txt" 2>/dev/null; then
      echo "   ArchUnit:" >&2; grep -E "^FAIL|^     " "$REPORTS/$(echo "$name" | tr '/' '-').archunit.txt" | head -20 >&2; failed=1
    fi
  fi
done

echo "==> ArchUnit still catches a forbidden dependency (a domain class that uses an adapter, added on purpose)"
# the first service that has an ArchUnit report: its base package and its first bounded context
report=$(ls "$REPORTS"/*.archunit.txt 2>/dev/null | head -1)
if [ -n "$report" ]; then
  base=$(sed -n 's/^base \(.*\)$/\1/p' "$report")
  context=$(sed -n 's/^.* contexts \[\([^],]*\).*$/\1/p' "$report")
  work="$REPORTS/probe"; rm -rf "$work"; mkdir -p "$work/src" "$work/classes"
  printf 'package %s.%s.infra;\npublic class ProbeAdapter {}\n' "$base" "$context" > "$work/src/ProbeAdapter.java"
  printf 'package %s.%s.domain;\npublic class Probe { %s.%s.infra.ProbeAdapter adapter; }\n' "$base" "$context" "$base" "$context" > "$work/src/Probe.java"
  javac -d "$work/classes" "$work/src/ProbeAdapter.java" "$work/src/Probe.java"
  if java -cp "$CP" "$HERE/java/ArchitectureCheck.java" "$base" "$work/classes" > "$work/out.txt" 2>/dev/null \
      || ! grep -q "^FAIL domain-is-pure \[$context\]" "$work/out.txt"; then
    echo "   ArchUnit did not catch the forbidden dependency:" >&2; cat "$work/out.txt" >&2; failed=1
  else
    echo "   caught: $(grep '^FAIL' "$work/out.txt" | head -1)"
  fi
fi

echo "==> counts against the baseline"
python3 -I "$HERE/java/baseline.py" "$OUT" "$HERE/java/baseline.json" || failed=1
exit "$failed"
