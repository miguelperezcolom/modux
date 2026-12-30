#!/bin/sh
# Use a private driver environment and an isolated Modux home.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
trap 'exit 1' INT TERM HUP
"${PORTABLE_PYTHON:-python3}" -m venv "$work/driver"
"$work/driver/bin/python" -m pip install --disable-pip-version-check 'psycopg[binary]==3.2.9'
unset PORTABLE_PYTHON DOCKER_CONTEXT
export MODUX_HOME="$work/home" DOCKER_HOST=unix:///var/run/docker.sock
"$work/driver/bin/python" -B "$here/verify.py" "$@"
