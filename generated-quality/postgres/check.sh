#!/bin/sh
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
generator="$root/model-driven-generator"
jar=${MODUX_JAR:-$(ls -t "$generator"/target/model-driven-generator-*-exec.jar 2>/dev/null | head -1)}
[ -f "$jar" ] || { echo "Build the generator first: mvn -f model-driven-generator package -DskipTests" >&2; exit 1; }
mkdir -p "$root/target"
work=$(mktemp -d "$root/target/postgres.XXXXXXXX")
container=
cleanup() {
    if [ -n "$container" ]; then docker rm -f "$container" >/dev/null; fi
    rm -rf "$work"
}
trap cleanup EXIT
trap 'exit 1' INT TERM HUP

cp "$generator/src/test/resources/stores/optimistic-locking.yaml" "$work/model.yaml"
MODUX_HOME="$work/home" java -jar "$jar" --modux.model-file="$work/model.yaml" \
    --modux.generate=lending --modux.output="$work/out" --server.address=127.0.0.1 --server.port=0
cd "$work"
mvn -B -f out/lending package -DskipTests
# Run the probe outside generated sources, with the exact dependencies packaged by Spring Boot.
jar xf out/lending/lending-app/target/lending-app-*.jar BOOT-INF
classpath='BOOT-INF/classes:BOOT-INF/lib/*'
javac -proc:none -cp "$classpath" -d . "$root/generated-quality/postgres/MemberRace.java"

POSTGRES_PASSWORD=$(openssl rand -hex 18)
export POSTGRES_PASSWORD
container=$(docker run --rm -d -e POSTGRES_PASSWORD -p 127.0.0.1::5432 \
    postgres:17-alpine@sha256:84962f84a57fd2e6333de040999ad81cb6497e10bbf428579955fec06c5db325)
address=$(docker port "$container" 5432/tcp)
tries=0
until docker exec "$container" pg_isready -h 127.0.0.1 -U postgres >/dev/null; do
    tries=$((tries+1))
    if [ "$tries" -ge 60 ]; then docker logs "$container" >&2; exit 1; fi
    sleep 1
done
export SPRING_DATASOURCE_URL="jdbc:postgresql://$address/postgres?socketTimeout=30"
export SPRING_DATASOURCE_USERNAME=postgres SPRING_DATASOURCE_PASSWORD="$POSTGRES_PASSWORD"
java -cp ".:$classpath" MemberRace
