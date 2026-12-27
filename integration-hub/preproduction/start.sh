#!/bin/sh
set -eu
cd "$(dirname "$0")"
umask 077
dir=$(mktemp -d)
kc="hub-keycloak-$(node -p "require('node:crypto').randomUUID()")"
cleanup(){
  docker rm -fv "$kc" >/dev/null 2>&1 || true
  rm -rf "$dir"
}
trap cleanup EXIT
trap 'exit 1' INT TERM
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -keyout "$dir/key.pem" -out "$dir/cert.pem" -subj /CN=localhost -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' 2>/dev/null
export NODE_EXTRA_CA_CERTS="$dir/cert.pem"
export HUB_LAB_DIR="$dir" HUB_LAB_KC="$kc"
sh ../postgres/failover.sh --workload
