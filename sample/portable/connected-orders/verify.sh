#!/bin/sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
trap 'exit 1' INT TERM HUP

"${PORTABLE_PYTHON:-python3}" -m venv "$work/driver"
"$work/driver/bin/python" -m pip install --disable-pip-version-check 'jsonschema==4.25.1' 'psycopg[binary]==3.2.9' 'PyJWT[crypto]==2.15.1'
unset PORTABLE_PYTHON DOCKER_CONTEXT
export DOCKER_HOST=unix:///var/run/docker.sock
export MODUX_HOME="$work/home"
"$work/driver/bin/python" -B "$here/verify_connected.py" "$@"
