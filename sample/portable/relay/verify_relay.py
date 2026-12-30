"""Cross-runtime recovery on disposable PostgreSQL and Apache Kafka."""
from collections import defaultdict
from contextlib import closing, contextmanager
import json
from pathlib import Path
import socket
import subprocess
import sys
import tempfile

from confluent_kafka.admin import AdminClient, NewTopic
import psycopg

from relay import Relay

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "durable"))
from verify_live import (PROFILES, command, database, expect, generate, one, receipt,
                         resolve, servers, submit)

KAFKA = "apache/kafka:4.1.1@sha256:0bc1bb2478f45b6cea78864df86acdc11e8df2c5172477819a4d12942cbe5d40"


@contextmanager
def kafka(topic):
    # Kafka needs the actual host port in its advertised listener.
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    address = f"127.0.0.1:{port}"
    settings = {
        "NODE_ID": "1",
        "PROCESS_ROLES": "broker,controller",
        "LISTENERS": "EXTERNAL://:9092,CONTROLLER://:9093,INTERNAL://:9094",
        "ADVERTISED_LISTENERS": f"EXTERNAL://{address},INTERNAL://localhost:9094",
        "LISTENER_SECURITY_PROTOCOL_MAP": "CONTROLLER:PLAINTEXT,EXTERNAL:PLAINTEXT,INTERNAL:PLAINTEXT",
        "INTER_BROKER_LISTENER_NAME": "INTERNAL",
        "CONTROLLER_LISTENER_NAMES": "CONTROLLER",
        "CONTROLLER_QUORUM_VOTERS": "1@localhost:9093",
        "OFFSETS_TOPIC_REPLICATION_FACTOR": "1",
        "GROUP_INITIAL_REBALANCE_DELAY_MS": "0",
        "AUTO_CREATE_TOPICS_ENABLE": "false",
    }
    args = [arg for key, value in settings.items() for arg in ("-e", f"KAFKA_{key}={value}")]
    container = subprocess.check_output(
        ["docker", "run", "--rm", "-d", *args, "-p", f"{address}:9092", KAFKA], text=True).strip()
    try:
        admin = AdminClient({"bootstrap.servers": address, "log_level": 0, "reconnect.backoff.max.ms": 500, "socket.connection.setup.timeout.ms": 3000})
        admin.list_topics(timeout=60)
        result = admin.create_topics([NewTopic(topic, num_partitions=3, replication_factor=1)],
                                     request_timeout=30)
        result[topic].result(timeout=35)
        yield port
    finally:
        subprocess.run(["docker", "rm", "-f", container], check=True, stdout=subprocess.DEVNULL)


class Interrupted(Exception):
    pass


class InterruptedRelay(Relay):
    """Stop between the two systems' acknowledgements, then recreate the client."""

    def send(self, producer, row):
        super().send(producer, row)
        raise Interrupted(row[0])

    def project(self, db, message):
        if not super().project(db, message):
            raise AssertionError("Expected first delivery")
        raise Interrupted(message)


def exercise(root, profiles):
    apps = []
    reference = None
    for profile in profiles:
        app, contract = generate(root, profile)
        if reference:
            expect(contract, reference)
        reference = contract
        apps.append(app)
        print(f"PASS generated and built {profile}", flush=True)

    api, schema = reference
    with database() as (_, db, connection, pg), kafka("mx_orders.events") as port:
        with db.transaction():
            db.execute(schema)
        relay = Relay.from_api(api, port)
        interrupted = InterruptedRelay.from_api(api, port)
        expect(relay.topic, "mx_orders.events")
        mismatch = Relay.from_api(api, port)
        mismatch.fingerprint = "0" * 64
        try:
            mismatch.install(db)
        except RuntimeError as err:
            if "Installed event contract" not in str(err):
                raise
        else:
            raise AssertionError("Mismatched API installed")
        relay.install(db)
        relay.install(db)
        with servers(apps, pg) as urls, psycopg.connect(**connection) as slow:
            # Reserve low event IDs but delay their commit until higher IDs have been sent.
            body = command("slow", "late")
            expect(one(slow, "SELECT mx_orders.submit(%s::jsonb, %s)", json.dumps(body),
                       relay.fingerprint), receipt("slow"))
            for i, url in enumerate(urls):
                key = profiles[i]
                expect(submit(url, command(key, key)), receipt(key))
                expect(resolve(db, key, True), receipt(key, 1, "completed"))
                update = command(key, "update-" + key, version=1, quantity=3)
                expect(submit(urls[(i + 1) % len(urls)], update), receipt(key, 2))
                expect(resolve(db, update["commandId"], False), receipt(key, 3, "compensated"))
            try:
                interrupted.publish_one(db, interrupted.producer())
            except Interrupted as stop:
                duplicate = stop.args[0]
            else:
                raise AssertionError("Expected interrupted publisher")
            expect(one(db, "SELECT count(*) FROM mx_orders.kafka_delivery"), 0)
            producer = relay.producer()
            for _ in range(len(profiles) * 6):
                expect(relay.publish_one(db, producer), True)
            expect(relay.publish_one(db, producer), False)
            print("PASS broker acknowledged before publisher rollback, sent again", flush=True)

        expect(resolve(db, "late", False), receipt("slow", 2, "compensated"))
        for _ in range(3):
            expect(relay.publish_one(db, producer), True)
        expect(relay.publish_one(db, producer), False)
        count = len(profiles) * 6 + 3
        expect(one(db, "SELECT count(*) FROM mx_orders.kafka_delivery"), count)
        expect(one(db, "SELECT count(*) FROM mx_orders.outbox"), count)

        with closing(interrupted.consumer()) as consumer:
            try:
                interrupted.consume_one(db, consumer, 30)
            except Interrupted as stop:
                first = stop.args[0]
            else:
                raise AssertionError("Expected interrupted projection")
        expect(one(db, "SELECT count(*) FROM mx_orders.inbox"), 1)
        seen = defaultdict(list)
        partitions = defaultdict(set)
        offsets = set()
        applied_count = 0
        with closing(relay.consumer()) as consumer:
            for _ in range(count + 1):
                result = relay.consume_one(db, consumer, 30)
                if result is None:
                    raise TimeoutError("Missing Kafka delivery after restart")
                message, applied = result
                offsets.add((message.partition(), message.offset()))
                key = message.key().decode()
                seen[key].append(int(json.loads(message.value())["eventId"]))
                partitions[key].add(message.partition())
                applied_count += int(applied)
            expect(relay.consume_one(db, consumer, 1), None)

        expect((first.partition(), first.offset()) in offsets, True)
        expect(len(offsets), count + 1)
        expect(applied_count, count - 1)
        expected = defaultdict(list)
        for key, event in db.execute("SELECT aggregate_id, event_id FROM mx_orders.outbox ORDER BY event_id"):
            expected[key].append(event)
            if event == duplicate:
                expected[key].append(event)
        expect(seen, expected)
        expect(all(len(ids) == 1 for ids in partitions.values()), True)
        print("PASS recovered committed projection before offset, duplicate delivery, per-order ordering", flush=True)
        expect(one(db, "SELECT count(*) FROM mx_orders.inbox"), count)
        expect(one(db, "SELECT count(*) FROM mx_orders.projection_live"), len(profiles))
        expect(db.execute("SELECT id, version, payload FROM mx_orders.projection ORDER BY id").fetchall(),
               db.execute("SELECT id, version, payload FROM mx_orders.aggregates ORDER BY id").fetchall())
        print(f"PASS {count} committed events, late commits, compensated updates and tombstone", flush=True)

        # A conflicting copy cannot advance the group, even after the consumer restarts.
        producer.produce(relay.topic, key=first.key(), value=b"{}", headers=first.headers())
        expect(producer.flush(12), 0)
        for _ in range(2):
            with closing(relay.consumer()) as consumer:
                try:
                    relay.consume_one(db, consumer, 30)
                except ValueError as err:
                    expect(str(err), "Event differs from local history")
                else:
                    raise AssertionError("Conflicting event skipped or accepted")
        del producer
        expect(one(db, "SELECT count(*) FROM mx_orders.inbox"), count)
        print("PASS conflicting copy remains unacknowledged on restart", flush=True)


if __name__ == "__main__":
    profiles = sys.argv[1:] or list(PROFILES)
    if set(profiles) - PROFILES.keys() or len(set(profiles)) != len(profiles):
        raise SystemExit("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="portable relay ") as work:
        exercise(Path(work).resolve(), profiles)
