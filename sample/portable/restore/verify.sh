#!/bin/sh
# After installing the generator and plugin (see portable-restore.yml), run from the repo root:
#   sample/portable/restore/verify.sh
# For a focused cross-runtime check, append profiles, e.g. python-fastapi typescript-fastify.
# Use PORTABLE_PYTHON for the Python 3.12 executable and MODUX_TEST_VERSION for a local snapshot.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
trap 'exit 1' INT TERM HUP

"${PORTABLE_PYTHON:-python3}" -m venv "$work/driver"
"$work/driver/bin/python" -m pip install --disable-pip-version-check 'psycopg[binary]==3.2.9'
# The service must install its own generated dependencies independently of the test driver.
unset PORTABLE_PYTHON
export MODUX_HOME="$work/home"
"$work/driver/bin/python" -B "$here/verify_restore.py" "$@"
