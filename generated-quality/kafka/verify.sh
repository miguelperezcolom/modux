#!/bin/sh
# Run after packaging model-driven-generator. Uses a disposable loopback-only broker.
set -eu
cd "$(dirname "$0")/../.."
jar=$(ls -t model-driven-generator/target/*-exec.jar | head -1)
test -f "$jar"
work=$(mktemp -d)
broker="modux-wire-test-$$"
port=${WIRE_TEST_PORT:-39761}
cleanup() {
  if [ -n "${container:-}" ]; then docker stop "$container" >/dev/null || true; fi
  rm -rf "$work"
}
trap cleanup EXIT
mkdir -p "$work/model"
sed 's/outboxEnabled: true}/outboxEnabled: true, kafkaEncryptionEnabled: true}/' \
  sample/patterns/traduccion/model-driven-store.yaml > "$work/model/model-driven-store.yaml"
MODUX_HOME="$work/home" java -jar "$jar" --modux.model-file="$work/model/model-driven-store.yaml" \
  --modux.generate=traduccion --modux.output="$work/out" --server.port=0
tests="$work/out/tienda/tienda-app/src/test/java/wirecheck"
mkdir -p "$tests"
cp generated-quality/kafka/WireLiveTest.java "$tests/"
container=$(docker run --name "$broker" --rm -d -p "127.0.0.1:$port:9092" \
  -e "KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://localhost:$port" \
  -e KAFKA_LISTENERS=PLAINTEXT://:9092,CONTROLLER://:9093 -e KAFKA_PROCESS_ROLES=broker,controller \
  -e KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER \
  -e KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT \
  -e KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093 -e KAFKA_NODE_ID=1 \
  -e KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1 apache/kafka:4.1.1)
mvn -B -ntp -f "$work/out/tienda/pom.xml" -Dwire.broker="localhost:$port" \
  -Dtest=ProtectedKafkaTest,OutboxRecoveryTest,WireLiveTest -Dsurefire.failIfNoSpecifiedTests=false test
