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
mvn ${MVN_ARGS:-} "$plugin:generate" "$plugin:deploy" 2>&1 | modux_lines > "$out/deploy.txt"
cat "$out/validate.txt" "$out/deploy.txt"
