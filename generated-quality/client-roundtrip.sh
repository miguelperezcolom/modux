#!/bin/sh
# Round trip of the generated OpenAPI: OpenAPI Generator writes a Java client (library «native»:
# java.net.http + Jackson) from each contract generated from the examples, and Maven compiles it. A
# contract a standard generator cannot turn into compiling code fails here.
#
# Usage: generated-quality/client-roundtrip.sh [OUT]   (OUT as in generate-samples.sh)
# Needs: java, mvn. OPENAPI_GENERATOR_JAR=<jar> to use a given generator; otherwise Maven fetches the
# pinned version (OPENAPI_GENERATOR_VERSION) into OUT/tools.
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${1:-$HERE/../target/generated-samples}
VERSION=${OPENAPI_GENERATOR_VERSION:-7.28.0}
JAR=${OPENAPI_GENERATOR_JAR:-$OUT/tools/openapi-generator-cli-$VERSION.jar}
if [ ! -f "$JAR" ]; then
  mvn -B -q org.apache.maven.plugins:maven-dependency-plugin:3.9.0:copy -Dartifact="org.openapitools:openapi-generator-cli:$VERSION" -DoutputDirectory="$OUT/tools"
fi

specs=$(find "$OUT" -path '*/out/docs/openapi/*.openapi.yaml' | sort)
[ -n "$specs" ] || { echo "no generated OpenAPI under $OUT" >&2; exit 1; }
failed=0
for spec in $specs; do
  example=$(echo "$spec" | sed "s|^$OUT/||; s|/out/docs/openapi/.*||")
  service=$(basename "$spec" .openapi.yaml)
  dir="$OUT/clients/$example-$service"
  rm -rf "$dir"; mkdir -p "$OUT/clients"
  echo "==> $example / $service"
  if ! java -jar "$JAR" generate -g java --library native -i "$spec" -o "$dir" \
      --additional-properties=hideGenerationTimestamp=true,invokerPackage=modux.client,apiPackage=modux.client.api,modelPackage=modux.client.model,artifactId=client \
      > "$dir.generate.log" 2>&1; then
    echo "   OpenAPI Generator failed: $dir.generate.log" >&2; failed=1; continue
  fi
  if ! (cd "$dir" && mvn -B -q -DskipTests -Dmaven.javadoc.skip=true compile) > "$dir.compile.log" 2>&1; then
    echo "   the client does not compile: $dir.compile.log" >&2; tail -20 "$dir.compile.log" >&2; failed=1
  fi
done
[ "$failed" = 0 ] && echo "ok"
exit "$failed"
