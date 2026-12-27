#!/usr/bin/env bash
# Run after installing the generator and plugin. Exercise the consumer's Maven build.
set -euo pipefail
cd "$(dirname "$0")/.."
version=$(awk -F'[<>]' '/<version>/{print $3; exit}' plugin/pom.xml)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp model-driven-generator/src/test/resources/examples/hello-mapping-store.yaml "$tmp/model.yaml"
cp model-driven-generator/src/test/resources/examples/domain-event-example.yaml "$tmp/event.yaml"
cp model-driven-generator/src/test/resources/stores/field-validations.yaml "$tmp/shop.yaml"
cat > "$tmp/pom.xml" <<'XML'
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>scenario-check</artifactId>
    <version>1</version>
    <packaging>pom</packaging>
</project>
XML
cd "$tmp"
cat >> model.yaml <<'YAML'
  scenarios:
  - id: greeting
    name: Greeting
    when: {nombre: "Ana"}
    result: {mensaje: "¡Hola, Ana!"}
YAML
for part in api code file main parser tree util; do
    export MAVEN_OPTS="${MAVEN_OPTS:-} --add-exports=jdk.compiler/com.sun.tools.javac.$part=ALL-UNNAMED"
done
modux() {
    mvn -B "io.mateu.modux:modux-maven-plugin:$version:$1" -Dmodux.modelPath="$PWD/model.yaml" \
        -Dmodux.outputPath="$PWD/out" -Dmodux.test.strict=true
}
# Capture a real event at the stream boundary. A wrong payload must turn this scenario red.
(
    mkdir events
    cp pom.xml events/
    mv event.yaml events/model.yaml
    cd events
    modux generate
    modux test-report
    grep -F 'Publish one notice]' out/docs/tests.md | grep -F 'passes'
    sed 's/when: {recipient: "Ana"/when: {recipient: "Sam"/' model.yaml > changed.yaml
    mv changed.yaml model.yaml
    modux generate
    if modux test-report > failure.log 2>&1; then
        echo "The wrong event payload passed the release gate" >&2
        exit 1
    fi
    grep -qF 'Strict test report failed' failure.log || { cat failure.log; exit 1; }
    grep -F 'Publish one notice]' out/docs/tests.md | grep -F 'fails'
    grep -F 'expected: <Ana> but was: <Sam>' out/notices/*/target/surefire-reports/*.txt
)

modux generate
modux test-report
grep -F 'Greeting]' out/docs/tests.md | grep -F 'passes'
# Change only the implementation in the model. The expected answer stays the same.
sed 's/¡Hola, {nombre}!/Goodbye, {nombre}!/' model.yaml > changed.yaml
mv changed.yaml model.yaml
modux generate
if modux test-report > failure.log 2>&1; then
    echo "The wrong answer passed the release gate" >&2
    exit 1
fi
grep -qF 'Strict test report failed' failure.log || { cat failure.log; exit 1; }
grep -F 'Greeting]' out/docs/tests.md | grep -F 'fails'
grep -F 'Goodbye, Ana!' out/hola/*/target/surefire-reports/*.txt

# Verify the generated aggregate and CRUD tests against a separate clean project.
mkdir shop
cp pom.xml shop/
mv shop.yaml shop/model.yaml
cd shop
modux generate
modux test-report
grep -F 'refuses_code_must_not_be_empty' out/shop/*/target/surefire-reports/TEST-*.OfferTest.xml
