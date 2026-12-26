#!/usr/bin/env bash
set -eu
curl -sS --json '{"name":"Ana"}' -w '\nHTTP %{http_code}\n' "http://127.0.0.1:${PORT:?}/v1/greet"
