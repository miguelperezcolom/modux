#!/usr/bin/env bash
# Run with this checkout's generator and plugin installed in the active Maven repository.
set -euo pipefail
repo=$(cd "$(dirname "$0")/.." && pwd)
source_dir=${1:?Pass a clean checkout of modux-access}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# Copy only versioned inputs needed to build, never a running application's local state.
mkdir -p "$work/system/control/control-custom"
cp -R "$source_dir/.modux" "$source_dir/integrations" "$source_dir/decoder.html" "$source_dir/pom.xml" "$work/"
cp -R "$source_dir/system/control/control-custom/src" "$work/system/control/control-custom/"
cd "$work"
# The app pins its normal plugin version. Exercise the candidate by full coordinates instead.
version=$(awk -F'[<>]' '/<version>/{print $3; exit}' "$repo/plugin/pom.xml")
for part in api code file main parser tree util; do
    export MAVEN_OPTS="${MAVEN_OPTS:-} --add-exports=jdk.compiler/com.sun.tools.javac.$part=ALL-UNNAMED"
done
modux() {
    mvn -B "io.mateu.modux:modux-maven-plugin:$version:$1" "${@:2}"
}
snapshot() {
    python3 - <<'PY'
from hashlib import sha256
from pathlib import Path
for file in sorted(Path('system/control/control-custom/src').rglob('*')):
    if file.is_file():
        print(sha256(file.read_bytes()).hexdigest(), file)
PY
}
snapshot > before
test -s before
modux validate
for pass in 1 2; do
    modux generate
    snapshot > after
    diff -u before after
    echo "Generation $pass preserved every custom source"
done
mvn -B -f system/control clean package
mvn -B -f integrations clean package
modux test-report -Dmodux.skipTests=true -Dmodux.test.strict=true
# Also enforce the reference contract on versions predating strict reporting.
python3 - <<'PY'
from pathlib import Path
from xml.etree import ElementTree as ET

for root in ('system/control', 'integrations'):
    tests = []
    for report in Path(root).rglob('target/surefire-reports/TEST-*.xml'):
        tests.extend(ET.parse(report).iter('testcase'))
    passed = {t.attrib['classname'].split('.')[-1] for t in tests
              if not any(t.find(tag) is not None for tag in ('error', 'failure', 'skipped'))}
    required = {'PermissionFilterTest'} if root == 'integrations' else {
        'CatalogActiveOnlyTest', 'CatalogBitContractTest', 'CatalogParityTest',
        'CatalogSingleRecipientTest', 'ExplainPalmaOnlyTest', 'ExplainTwoPathsTest',
        'HistoryAttributionTest', 'IdentityStatusPendingTest'}
    if required - passed:
        raise SystemExit(f'{root} missing passing suites: {sorted(required - passed)}')
    for test in tests:
        if test.find('skipped') is not None and (root != 'integrations' or test.attrib['name'] != 'liveGateway'):
            raise SystemExit(f'Unexpected skipped test: {test.attrib}')
    print(f'{root}: {len(tests)} cases reported')
PY
