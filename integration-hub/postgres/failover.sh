#!/bin/sh
# Local integration drill. Only disposable containers on a private bridge are touched.
set -eu
cd "$(dirname "$0")"
name="hub-drill-$(node -p "require('node:crypto').randomUUID()")"
primary="$name-primary"
standby="$name-standby"
export PGUSER=postgres PGDATABASE=postgres PGHOST=127.0.0.1
PGPASSWORD="$(node -p "require('node:crypto').randomBytes(32).toString('hex')")"
export PGPASSWORD
cleanup() {
  docker rm -fv "$standby" "$primary" >/dev/null 2>&1 || true
  docker network rm "$name" >/dev/null 2>&1 || true
}
docker network create "$name" >/dev/null
trap cleanup EXIT
trap 'exit 1' INT TERM
run_db() {
  docker run -d --name "$1" --network "$name" -p 127.0.0.1::5432 \
    -e PGPASSWORD -e POSTGRES_PASSWORD="$PGPASSWORD" postgres:17-alpine >/dev/null
  i=0
  until docker exec "$1" pg_isready -h 127.0.0.1 -U postgres >/dev/null 2>&1; do
    i=$((i+1))
    [ "$i" -lt 60 ] || exit 1
    sleep 1
  done
}
port() { docker port "$1" 5432/tcp | cut -d: -f2; }
run_db "$primary"
export PGPORT
PGPORT=$(port "$primary")
node migrate.mjs
docker exec -u postgres "$primary" sh -ec '
  echo "host replication postgres all scram-sha-256" >> "$PGDATA/pg_hba.conf"
  pg_ctl reload
'
docker run -d --name "$standby" --network "$name" -p 127.0.0.1::5432 -e PGPASSWORD \
  --user postgres postgres:17-alpine sh -ec '
  chmod 700 "$PGDATA"
  pg_basebackup -c fast -h "$1" -U postgres -R -D "$PGDATA" -X stream
  exec postgres -D "$PGDATA"
' sh "$primary" >/dev/null
i=0
until docker exec "$standby" pg_isready -h 127.0.0.1 -U postgres >/dev/null 2>&1; do
  i=$((i+1))
  [ "$i" -lt 60 ] || { docker logs "$standby" --tail 4; exit 1; }
  sleep 1
done
docker exec -u postgres "$primary" psql -v ON_ERROR_STOP=1 -c "ALTER SYSTEM SET synchronous_standby_names='*'" -c 'SELECT pg_reload_conf()'
i=0
until [ "$(docker exec -u postgres "$primary" psql -Atc "SELECT count(*) FROM pg_stat_replication WHERE state='streaming' AND sync_state='sync'")" = 1 ]; do
  i=$((i+1))
  [ "$i" -lt 30 ] || exit 1
  sleep 1
done
standby_port=$(port "$standby")
if [ "${1:-}" = --workload ]; then
  syncdir=$(mktemp -d)
  # Only this shell controls the two database containers it created.
  STANDBY_PORT=$standby_port node ../preproduction/run.mjs "$syncdir" &
  client=$!
  trap 'kill "$client" 2>/dev/null || true; wait "$client" 2>/dev/null || true; rm -rf "$syncdir"; cleanup' EXIT
  while [ ! -f "$syncdir/promote" ]; do
    kill -0 "$client" 2>/dev/null || { wait "$client"; exit 1; }
    sleep 0.1
  done
  docker kill "$primary" >/dev/null
  docker exec -u postgres "$standby" pg_ctl promote -w -t 30
  touch "$syncdir/ready"
  wait "$client" || exit 1
  trap cleanup EXIT
  rm -rf "$syncdir"
  exit 0
fi
STANDBY_PORT=$standby_port node route.mjs
PGPORT=$standby_port node --input-type=module <<'JS'
import assert from 'node:assert/strict';
import {openPostgres} from './store.mjs';
await assert.rejects(openPostgres(), /Writer required/);
JS
node --input-type=module <<'JS'
import {openPostgres} from './store.mjs';
const store=await openPostgres();
await store.request({tenant:'drill',actor:'alice',role:'operator',managed:['erp']},{type:'pause',resourceId:'erp'},'0000000000000001');
await store.close();
JS
# Fence first. Never permit two live writers.
docker kill "$primary" >/dev/null
docker exec -u postgres "$standby" pg_ctl promote -w -t 30
PGPORT=$standby_port node --input-type=module <<'JS'
import assert from 'node:assert/strict';
import {openPostgres} from './store.mjs';
const store=await openPostgres();
const p={tenant:'drill',actor:'alice',role:'operator',integrations:[{id:'erp'}],managed:['erp']};
const before=await store.state(p);
assert.equal(before.audit.length,1);
const same=await store.request(p,{type:'pause',resourceId:'erp'},'0000000000000001');
assert.equal(same.id,before.actions[0].id);
await store.decide({...p,actor:'bob',role:'approver'},same.id,true);
assert.deepEqual((await store.state(p)).audit.map(x=>x.status),['approved','requested']);
await store.close();
console.log('Promoted replica retained the request, deduplicated replay and accepted a second-person decision.');
JS
