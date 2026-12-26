#!/bin/bash
# Starts the orders of the shop and their gateway (http://localhost:18698) against a running Access service.
# MODUX_ACCESS is a checkout of modux-access, started with:
#   MODUX_PERMISSIONS_ALSO_TRUST=https://shop.example/gateway=http://localhost:18698/.well-known/permissions/jwks.json ./run.sh
set -eu
cd "$(dirname "$0")"
umask 077
access=${MODUX_ACCESS:?a checkout of modux-access}
mkdir -p .local
[ -f .local/settings.env ] || echo "SHOP_DB_PASSWORD=$(openssl rand -hex 32)" >.local/settings.env
set -a; source .local/settings.env; source "$access/local.sh"; source generated/.env
# this gateway reads permissions with the identity the Access realm already has for it
source "$access/system/.env"; set +a
gateway=http://localhost:${SHOP_GATEWAY_PORT:-18698} orders=http://localhost:${SHOP_ORDERS_PORT:-18652}

docker compose up -d
until docker compose exec -T db pg_isready -q -U user_app -d orders; do sleep 1; done

# once: where people of this realm sign in to the shop, and what it lets them do
admin=$(curl -sf -d client_id=admin-cli -d grant_type=password -d username=admin --data-urlencode "password=$PROVISION_PASSWORD" \
  "http://localhost:$KC_PORT/realms/master/protocol/openid-connect/token" | sed 's/.*"access_token":"\([^"]*\)".*/\1/')
sed "s#\${MODUX_PUBLIC_URL:http://localhost:8088}#$gateway#g" generated/keycloak/shop-gateway-client.json \
  | curl -s -o /dev/null -w 'client shop-gateway: %{http_code} (201 created, 409 already there)\n' -H "Authorization: Bearer $admin" -H 'Content-Type: application/json' \
      --data @- "http://localhost:$KC_PORT/admin/realms/access/clients"
MODUX_ACCESS_URL=http://localhost:$ACCESS_PORT ./generated/publish-permissions.sh

start() { # name jar VAR=value…
  local name=$1 jar=$2; shift 2
  [ -f ".local/$name.pid" ] && kill "$(cat ".local/$name.pid")" 2>/dev/null && sleep 1
  env -i PATH="$PATH" HOME="$HOME" ${JAVA_HOME:+JAVA_HOME="$JAVA_HOME"} SERVER_ADDRESS=127.0.0.1 "$@" \
    nohup java -XX:TieredStopAtLevel=1 -jar "$jar" >".local/$name.log" 2>&1 &
  echo $! >".local/$name.pid"
}
start orders generated/orders/orders-app/target/orders-app-0.0.1-SNAPSHOT.jar SERVER_PORT="${orders##*:}" \
  SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:${SHOP_DB_PORT:-18654}/orders" SPRING_DATASOURCE_PASSWORD="$SHOP_DB_PASSWORD" \
  MODUX_AUTH_SECRET="$MODUX_AUTH_SECRET" MODUX_PERMISSIONS_JWKS="$gateway/.well-known/permissions/jwks.json"
start gateway generated/gateway/target/shop-api-gateway-1.0.0.jar SERVER_PORT="${gateway##*:}" SPRING_PROFILES_ACTIVE=local \
  MODUX_PUBLIC_URL="$gateway" MODUX_IDP_ISSUER="$MODUX_IDP_ISSUER" ORDERS_URL="$orders" \
  MODUX_ACCESS_URL="http://localhost:$ACCESS_PORT" MODUX_PERMISSION_READER_SECRET="$MODUX_PERMISSION_READER_SECRET"
for name in orders gateway; do
  for i in $(seq 90); do
    grep -q "Started .*Application" ".local/$name.log" && break
    kill -0 "$(cat ".local/$name.pid")" 2>/dev/null || { echo "$name stopped: see .local/$name.log"; exit 1; }
    sleep 1
  done
done
echo "Shop: $gateway"
