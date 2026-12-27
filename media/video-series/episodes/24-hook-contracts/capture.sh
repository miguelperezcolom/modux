#!/usr/bin/env bash
# Run after installing this checkout's generator and plugin. See sample/portable/README.md.
set -euo pipefail
episode=$(cd "$(dirname "$0")" && pwd)
sample="$episode/../../../../sample/portable"
real="$episode/real"
work=$(mktemp -d)
pid=
cleanup() {
  if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" || true; fi
  rm -rf "$work"
}
trap cleanup EXIT
mkdir -p "$real"
cd "$work"
cp "$sample/pom.xml" .
sed 's/java-quarkus/python-fastapi/' "$sample/model-driven-store.yaml" > model-driven-store.yaml
cp model-driven-store.yaml "$real/"
for pkg in api code file main parser tree util; do
  export MAVEN_OPTS="${MAVEN_OPTS:-} --add-exports=jdk.compiler/com.sun.tools.javac.$pkg=ALL-UNNAMED"
done
mvn -B modux:generate
cd generated/demo
if [[ -z "${PORTABLE_PYTHON:-}" ]]; then
  python3 -m venv "$work/venv"
  export PORTABLE_PYTHON="$work/venv/bin/python"
  "$PORTABLE_PYTHON" -m pip install -r requirements.txt
fi
cp main.py "$real/"
cp "$episode/greet.sh" .
hook=demo-custom/python-fastapi/Greet.py
run() {
  mkdir -p "$real/$1"
  cp "$hook" "$real/$1/"
  PORT=$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1",0)); print(s.getsockname()[1])')
  export PORT
  "$PORTABLE_PYTHON" -B main.py &
  pid=$!
  for i in {1..100}; do
    kill -0 "$pid"
    if curl -sf "http://127.0.0.1:$PORT/openapi.json" >/dev/null; then break; fi
    sleep .1
  done
  ./greet.sh > "$real/$2.txt"
  grep -Fx "HTTP $3" "$real/$2.txt"
  grep -Fx "$4" "$real/$2.txt"
  kill "$pid"
  wait "$pid" || true
  pid=
}
run pending waiting 501 '{"detail":"Implementation pending"}'
sed -n '/^def handle/,$!p; /^def handle/p' "$real/pending/Greet.py" > "$hook"
cat >> "$hook" <<'PY'
    return {
        "message": "Hello " + request["name"],
        "debug": "internal trace",
    }
PY
run broken rejected 500 '{"detail":"Invalid custom response"}'
sed '/"debug":/d' "$real/broken/Greet.py" > "$hook"
run fixed accepted 200 '{"message":"Hello Ana"}'
cd "$sample"
python3 verify_outputs.py | grep '^PASS' > "$real/checks.txt"
test "$(wc -l < "$real/checks.txt")" -eq 6
