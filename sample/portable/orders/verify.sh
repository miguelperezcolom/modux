#!/bin/sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
container=
cleanup() {
    if [ -n "$container" ]; then docker rm -f "$container" >/dev/null; fi
    rm -rf "$work"
}
trap cleanup EXIT
trap 'exit 1' INT TERM HUP

# Generate independent projects. The sample supplies only the developer-owned hooks.
export MODUX_HOME="$work/home"
for profile in python-fastapi typescript-fastify; do
    project="$work/$profile"
    mkdir "$project"
    cp "$here/../pom.xml" "$project"
    sed "s/targetProfile: python-fastapi/targetProfile: $profile/" "$here/model-driven-store.yaml" >"$project/model-driven-store.yaml"
    (cd "$project" && mvn -B modux:generate)
    service="$project/generated/orders"
    case "$profile" in
        python-fastapi) hook=PlaceOrder.py ;;
        typescript-fastify) hook=PlaceOrder.ts ;;
    esac
    target="$service/orders-custom/$profile/$hook"
    test -f "$target"
    cp "$here/$hook" "$target"
    (cd "$project" && mvn -B modux:generate)
    cmp "$here/$hook" "$target"
done
python_service="$work/python-fastapi/generated/orders"
node_service="$work/typescript-fastify/generated/orders"
python3 -m venv "$work/venv"
python="$work/venv/bin/python"
"$python" -m pip install --disable-pip-version-check -r "$python_service/requirements.txt" 'psycopg[binary]==3.2.9'
(
    cd "$node_service"
    npm install --ignore-scripts --no-save --package-lock=false --no-audit --no-fund pg@8.16.3 @types/pg@8.15.5
    npm run build
)

# Isolated credentials and a Docker-assigned loopback port, even on parallel runs.
POSTGRES_PASSWORD=$(openssl rand -hex 24)
export POSTGRES_PASSWORD
container=$(docker run --rm -d -e POSTGRES_PASSWORD -p 127.0.0.1::5432 \
    postgres:17-alpine@sha256:84962f84a57fd2e6333de040999ad81cb6497e10bbf428579955fec06c5db325)
address=$(docker port "$container" 5432/tcp)
tries=0
until docker exec "$container" pg_isready -h 127.0.0.1 -U postgres >/dev/null; do
    tries=$((tries + 1))
    if [ "$tries" -ge 60 ]; then docker logs "$container" >&2; exit 1; fi
    sleep 1
done
export ORDERS_DATABASE_URL="postgresql://postgres:$POSTGRES_PASSWORD@$address/postgres"
"$python" "$here/exercise.py" "$python_service" "$node_service"
