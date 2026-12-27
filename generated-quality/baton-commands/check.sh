#!/bin/sh
# Generate a fresh service and exercise the real controller, role check, transaction and Flyway ledger.
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
fixture="$root/generated-quality/baton-commands"
jar=${MODUX_JAR:-$(ls -t "$root"/model-driven-generator/target/model-driven-generator-*-exec.jar | head -1)}
test -f "$jar" || { echo "Package the generator first" >&2; exit 1; }
mkdir -p "$root/target"
work=$(mktemp -d "$root/target/baton-guard.XXXXXX")
cp "$fixture/model.yaml" "$work/model.yaml"
MODUX_HOME="$work/home" java -jar "$jar" --modux.model-file="$work/model.yaml" --modux.generate=tickets \
  --modux.output="$work/out" --server.port=0
app="$work/out/sales/sales-app"
module="$work/out/sales/orders"
dest="$module/src/test/java/com/example/tickets"
mkdir -p "$dest" "$module/src/test/resources/db/migration"
cp "$fixture/ConfirmedCancellationTest.java" "$dest"
cp "$app/src/main/java/com/example/tickets/infra/in/rest/BusinessRuleExceptionHandler.java" "$dest"
cp "$app/src/main/resources/db/migration/V1__baseline.sql" "$module/src/test/resources/db/migration"
mvn -B -ntp -f "$work/out/sales/pom.xml" package
