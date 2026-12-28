#!/usr/bin/env bash
# Starts IntelliJ with the modux plugin on a virtual 1920×1080 screen, in a container of its own.
#   ide/run.sh <work dir> <project dir name>      the project is <work dir>/<name>
#   IDE=<unpacked Linux IDE>  M2=<Maven repository with modux in it>  MAVEN=<Maven 3.9 home>
# The editor's DevTools are at http://127.0.0.1:${PORT:-9333}/json. Stop it with: docker rm -f modux-ide-film
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; W="$(cd "$1" && pwd)"; NAME=modux-ide-film
# M2_TAILS="dir dir": more repositories to look in, before yours
MORE=(); TAILS=""; for d in ${M2_TAILS:-}; do n=${#MORE[@]}; MORE+=(-v "$d:/m2-tail$n:ro"); TAILS+="/m2-tail$n,"; done; TAILS+=/m2-tail
IDE="${IDE:-$here/../../../intellij-plugin/build/ide-linux/idea}"
docker image inspect $NAME > /dev/null 2>&1 || docker build -q -t $NAME "$here"
docker rm -f $NAME > /dev/null 2>&1 || true
rm -rf "$W/home" "$W/plugins"; mkdir -p "$W"/{home,plugins,clips}; cp "$here/start.sh" "$W/"
python3 -m zipfile -e "$(ls "$here"/../../../intellij-plugin/build/distributions/*.zip | head -1)" "$W/plugins"
docker run -d --name $NAME --user "$(id -u):$(id -g)" --memory 7g --shm-size 1g --security-opt seccomp=unconfined \
  -p 127.0.0.1:${PORT:-9333}:9333 -v "$(cd "$IDE" && pwd):/idea:ro" -v "$W:/work" \
  -v "${MAVEN:?a Maven 3.9 home}:/maven:ro" -v "${M2:?a Maven repository with modux in it}:/m2" -v "$HOME/.m2/repository:/m2-tail:ro" ${MORE[@]+"${MORE[@]}"} -e TAILS="$TAILS" \
  -e SCALE="${SCALE:-1.25}" $NAME bash /work/start.sh "/work/$2" > /dev/null
