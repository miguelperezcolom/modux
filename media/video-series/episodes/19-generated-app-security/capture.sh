#!/usr/bin/env bash
# Episode 19 shows real template sources by path (@file:), so there is nothing to capture. This only prints the lines the
# episode shows, to check they are still the ones its narration describes (line numbers in episode.json).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; t="$here/../../../../model-driven-generator/src/main/resources/templates"
sed -n 139p "$t/usecase.ftl"; echo ---; sed -n 342,357p "$t/dbqueryservice.ftl"; echo ---; sed -n 56,58p "$t/keycloak-realm.ftl"; echo ---; sed -n 1,21p "$t/ci-workflow.ftl"
