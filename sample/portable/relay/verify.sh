#!/bin/sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
trap 'exit 1' INT TERM HUP

"${PORTABLE_PYTHON:-python3}" -m venv "$work/driver"
"$work/driver/bin/python" -m pip install --disable-pip-version-check -r "$here/requirements.txt"
unset PORTABLE_PYTHON
export MODUX_HOME="$work/home"
export DOCKER_HOST=unix:///var/run/docker.sock
unset DOCKER_CONTEXT
"$work/driver/bin/python" -B "$here/verify_relay.py" "$@"
