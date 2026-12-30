"""One local Kafka destination per portable PostgreSQL schema. Synthetic data only."""
import argparse
from contextlib import closing
import json
import os
from pathlib import Path
import re
import time

from confluent_kafka import Consumer, KafkaException, Producer
import psycopg
from psycopg import sql


class Relay:
    def __init__(self, contract, port):
        self.namespace = contract["namespace"]
        self.fingerprint = contract["contract"]
        self.events = [contract[name] for name in ("saved", "requested", "completed", "compensated")]
        self.version = int(contract["version"])
        if (not re.fullmatch(r"mx_[a-z][a-z0-9_]{0,59}", self.namespace)
                or not re.fullmatch(r"[a-f0-9]{64}", self.fingerprint)
                or not 1 <= self.version <= 2147483647 or len(set(self.events)) != 4
                or not all(re.fullmatch(r"[A-Z][A-Za-z0-9]*", name) for name in self.events)
                or not 1 <= port <= 65535):
            raise ValueError("Invalid local relay settings")
        self.topic = self.namespace + ".events"
        self.broker = {"bootstrap.servers": f"127.0.0.1:{port}", "allow.auto.create.topics": False,
                       "socket.timeout.ms": 10000}

    @classmethod
    def from_api(cls, api, port):
        operation, = (path["post"] for path in api["paths"].values())
        return cls(operation["x-modux-durable"], port)

    def check(self, db):
        if not db.autocommit or db.info.transaction_status != psycopg.pq.TransactionStatus.INTRANS:
            raise RuntimeError("The relay requires its own transaction")
        db.execute(sql.SQL("SET LOCAL search_path = pg_catalog, {}, pg_temp")
                   .format(sql.Identifier(self.namespace)))
        row = db.execute("SELECT fingerprint, events, schema_version FROM contract WHERE singleton").fetchone()
        if row != (self.fingerprint, self.events, self.version):
            raise RuntimeError("Installed event contract differs from the generated service")

    def install(self, db):
        with db.transaction():
            self.check(db)
            db.execute(sql.SQL("""
                CREATE TABLE IF NOT EXISTS {}.kafka_delivery (
                    event_id bigint PRIMARY KEY REFERENCES outbox,
                    acknowledged_at timestamptz NOT NULL DEFAULT clock_timestamp()
                )
            """).format(sql.Identifier(self.namespace)))

    def producer(self):
        return Producer({**self.broker, "acks": "all", "enable.idempotence": True,
                         "message.timeout.ms": 10000})

    def consumer(self):
        client = Consumer({**self.broker, "group.id": self.namespace + ".projection",
                           "auto.offset.reset": "earliest", "enable.auto.commit": False,
                           "enable.auto.offset.store": False})
        client.subscribe([self.topic])
        return client

    def encode(self, row):
        event, aggregate, command, name, version, revision, payload = row
        if name not in self.events or version != self.version:
            raise ValueError("Incompatible event in the outbox")
        value = {"contract": self.fingerprint, "eventId": str(event), "aggregateId": aggregate,
                 "commandId": command, "eventName": name, "schemaVersion": version,
                 "version": revision, "payload": payload}
        return aggregate.encode(), json.dumps(value, separators=(",", ":"), sort_keys=True).encode()

    def send(self, producer, row):
        key, value = self.encode(row)
        reports = []
        producer.produce(self.topic, key=key, value=value,
                         headers={"eventId": str(row[0]).encode()},
                         on_delivery=lambda error, message: reports.append(error))
        if producer.flush(12) or reports != [None]:
            raise RuntimeError("Missing Kafka acknowledgement")

    def publish_one(self, db, producer):
        with db.transaction():
            self.check(db)
            # Serialize publishers for this stream. A skipped row could invert aggregate order.
            db.execute("SELECT pg_advisory_xact_lock(hashtext(%s), 0)", (self.topic,))
            row = db.execute("""
                SELECT event_id, aggregate_id, command_id, event_name, schema_version, version, payload
                  FROM outbox o
                 WHERE NOT EXISTS (SELECT FROM kafka_delivery d WHERE d.event_id = o.event_id)
                 ORDER BY event_id LIMIT 1
            """).fetchone()
            if row is None:
                return False
            self.send(producer, row)
            db.execute("INSERT INTO kafka_delivery(event_id) VALUES (%s)", (row[0],))
        return True

    def project(self, db, message):
        headers = [value for key, value in (message.headers() or []) if key == "eventId"]
        if (message.topic() != self.topic or len(headers) != 1
                or not re.fullmatch(rb"[1-9][0-9]{0,18}", headers[0] or b"")
                or int(headers[0]) > 9223372036854775807):
            raise ValueError("Invalid event identity")
        event = int(headers[0])
        with db.transaction():
            self.check(db)
            row = db.execute("""
                SELECT event_id, aggregate_id, command_id, event_name, schema_version, version, payload
                  FROM outbox WHERE event_id = %s
            """, (event,)).fetchone()
            if row is None or self.encode(row) != (message.key(), message.value()):
                raise ValueError("Event differs from local history")
            return db.execute("SELECT project(%s)", (event,)).fetchone()[0]

    def consume_one(self, db, consumer, timeout=1):
        message = consumer.poll(timeout)
        if message is None:
            return None
        if message.error():
            raise KafkaException(message.error())
        applied = self.project(db, message)
        # Committing earlier could permanently lose a projection update.
        partitions = consumer.commit(message=message, asynchronous=False)
        if len(partitions) != 1 or partitions[0].error:
            raise RuntimeError("Kafka offset not acknowledged")
        return message, applied


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["install", "publish", "project"])
    parser.add_argument("api", type=Path)
    parser.add_argument("--port", type=int, default=9092)
    args = parser.parse_args()
    relay = Relay.from_api(json.loads(args.api.read_text()), args.port)
    if os.environ.get("PGHOST") != "127.0.0.1":
        parser.error("Use a local synthetic database")
    with psycopg.connect(host="127.0.0.1", hostaddr="127.0.0.1", port=int(os.environ["PGPORT"]),
                         user=os.environ["PGUSER"], dbname=os.environ["PGDATABASE"],
                         password=os.environ["PGPASSWORD"], connect_timeout=5, autocommit=True) as db:
        if args.action == "install":
            relay.install(db)
        elif args.action == "publish":
            producer = relay.producer()
            while True:
                if not relay.publish_one(db, producer):
                    time.sleep(0.5)
        else:
            with closing(relay.consumer()) as consumer:
                while True:
                    relay.consume_one(db, consumer)


if __name__ == "__main__":
    main()
