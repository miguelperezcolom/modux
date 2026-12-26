#!/usr/bin/env bash
# The plugin in a real IntelliJ, with a real mouse and keyboard, in a container: nothing shows on your desktop.
# Needs Docker, curl and Node 22 and python3 with PyYAML. Usage: e2e/run.sh   (KEEP=1 leaves the IDE running)
# Screenshots stay in build/e2e. With KEEP=1 the editor's DevTools are at http://127.0.0.1:9333/json
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=modux-ide-e2e; W=$PWD/build/e2e; VIEW=$W/project/views/hello.modux-view.yaml
./gradlew -q --no-daemon buildPlugin
IDE=$(./gradlew -q --no-daemon idePath | sed -n 's/^ide=//p')
docker build -q -t $NAME e2e > /dev/null
docker rm -f $NAME > /dev/null 2>&1 || true
rm -rf "$W"; mkdir -p "$W"/{home,plugins,project}
cp -r e2e/project/. "$W/project/"; cp e2e/start.sh "$W/"
python3 -m zipfile -e "$(ls build/distributions/*.zip | head -1)" "$W/plugins"
[ -n "${KEEP:-}" ] || trap 'docker rm -f $NAME > /dev/null' EXIT
docker run -d --name $NAME --user "$(id -u):$(id -g)" --memory 5g --shm-size 1g --security-opt seccomp=unconfined \
  -p 127.0.0.1:9333:9333 -v "$IDE:/idea:ro" -v "$W:/work" $NAME bash /work/start.sh /work/project "/work/project/views/$(basename "$VIEW")" > /dev/null

x() { docker exec -e DISPLAY=:99 $NAME "$@"; }
shot() { x import -window root "/work/$1.png"; }
at() { python3 -c "import yaml; n=yaml.safe_load(open('$VIEW'))['geometry']['nodes']['uc-greet']; print(n['x'], n['y'])"; }
failed=0
check() { if [ "$2" = "$3" ]; then echo "ok    $1"; else echo "FAIL  $1: expected '$3', got '$2'"; failed=1; fi; }
moved() { [ "$(at)" != "$before" ] && echo yes || echo no; }
pages() { curl -s -m 3 http://127.0.0.1:9333/json | grep -c '"url"' || true; }

for _ in $(seq 1 40); do [ "$(pages)" -gt 0 ] && break; sleep 2; done
sleep 20   # until the indexing ends: a second editor used to appear then
shot 1-open; check "a view opens in one graphical editor" "$(pages)" 1

before=$(at)
# where the box is on the screen, asked of the page itself
read -r X Y < <(node e2e/where.mjs uc-greet $NAME)
x xdotool mousemove "$X" "$Y" mousedown 1
for d in 10 30 60 90; do x xdotool mousemove "$X" $((Y + d)); done
x xdotool mouseup 1; sleep 3; shot 2-moved; check "dragging a box is saved" "$(moved)" yes
x xdotool key ctrl+z; sleep 3; check "Ctrl+Z takes it back, on disk too" "$(at)" "$before"
x xdotool key ctrl+shift+z; sleep 3; check "Ctrl+Shift+Z does it again" "$(moved)" yes
x xdotool key ctrl+z; sleep 3

x xdotool key alt+F12; sleep 6
x xdotool type --delay 40 'echo typed > /work/typed'; x xdotool key Return; sleep 2; shot 3-terminal
check "the terminal gets the keyboard with a view open" "$(cat "$W/typed" 2> /dev/null)" typed
check "and the view did not" "$(at)" "$before"
check "the editor sees every view of the project" "$(node e2e/ask.mjs 'moduxBridge({ op: "listViews" }).then((v) => v.map((x) => x.path.split("/").pop()).sort().join(" "))')" "hello.modux-view.yaml other.modux-view.yaml"
node e2e/ask.mjs 'moduxBridge({ op: "listViews" }).then((v) => moduxBridge({ op: "openView", path: v.find((x) => x.path.endsWith("other.modux-view.yaml")).path })).then(() => "ok")' > /dev/null; sleep 6
shot 4-other; check "and can open another one" "$(pages)" 2
exit $failed
