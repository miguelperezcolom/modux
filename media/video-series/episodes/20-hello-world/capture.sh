#!/usr/bin/env bash
# Episode 20, captured for real: the model its editor shots left in build/20-hello-world/project
# (lib/rehearse.mjs leaves it in seconds), checked, generated and deployed to this machine's Docker.
#   MODUX=0.7.0 MVN_ARGS="…" ./capture.sh        # then http://localhost:8080
#   docker compose -p hello-world down           # to stop it
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; project="$here/../../build/20-hello-world/project"; out="$here/real"
plugin="io.mateu.modux:modux-maven-plugin:${MODUX:?the version of modux to film}"
cat > "$project/pom.xml" <<XML
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.example</groupId><artifactId>hello</artifactId><version>1</version><packaging>pom</packaging>
</project>
XML
cd "$project"
modux_lines() { grep -E '^\[(INFO|WARNING|ERROR)\] (Modux|BUILD|Total time)' | sed -E "s#($project|$(pwd -P))/?##g"; }
mvn ${MVN_ARGS:-} "$plugin:validate" 2>&1 | modux_lines > "$out/validate.txt"
mvn ${MVN_ARGS:-} "$plugin:generate" 2>&1 | modux_lines > "$out/generate.txt"
# what it wrote, and its own tests
(cd system && find greetings -name '*.java' -not -path '*/target/*' | wc -l | tr -d ' ') > "$out/java-files.txt"
src=system/greetings/greetings/src pkg=java/com/example/hello/greetings/application
cp "$src/main/$pkg/usecases/greet/GreetUseCase.java" "$src/main/$pkg/mappers/GreetInputToGreetResultMapper.java" "$src/test/$pkg/usecases/greet/GreetUseCaseTest.java" "$out/"
(cd system/greetings && mvn ${MVN_ARGS:-} test 2>&1) | grep -E 'Running|Tests run:.*Skipped: [0-9]+$|BUILD|Total time' > "$out/tests.txt"
mvn ${MVN_ARGS:-} "$plugin:deploy" 2>&1 | modux_lines > "$out/deploy.txt"
for f in validate generate tests deploy java-files; do echo "== $f"; cat "$out/$f.txt"; done
