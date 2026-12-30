"""Generate event-sourced adapters and compare snapshots with full replay on real PostgreSQL."""
import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

import psycopg

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "durable"))
import verify_live as live
from verify_live import aggregate, command, expect, one, receipt, resolve, submit


def compare(db, key, expected):
    for snapshots in (True, False):
        state = db.execute("SELECT * FROM mx_orders.rehydrate(%s, %s)", (key, snapshots)).fetchone()
        expect(state, expected)
    expect(aggregate(db, key), expected[:3] if expected else None)


def interrupted_undo(db, connection, key):
    # Both the terminal event and any checkpoint must roll back with the participant transaction.
    with psycopg.connect(**connection) as failed:
        expect(resolve(failed, "undo", False), receipt(key, 3, "compensated"))
        expect(one(failed, "SELECT count(*) FROM mx_orders.checkpoints"), 1)
        failed.close()
    expect(one(db, "SELECT count(*) FROM mx_orders.checkpoints"), 0)
    expect(len(live.events(db, key)), 5)


def verify_sequence_guard(db):
    for name, schema, error in [
            ("Unknown", 2, "Unsupported aggregate event schema"),
            ("OrderCompleted", 1, "Invalid aggregate event sequence")]:
        try:
            with db.transaction():
                db.execute("""
                    INSERT INTO mx_orders.outbox(command_id, aggregate_id, version, event_name, schema_version)
                    VALUES ('undo','one',3,%s,%s)
                """, (name, schema))
                one(db, "SELECT version FROM mx_orders.rehydrate('one', false)")
        except psycopg.errors.RaiseException as failed:
            expect(failed.diag.message_primary, error)
        else:
            raise AssertionError("Corrupt history accepted")


def exercise(root, profiles):
    # Reuse the durable compiler and native builders against the event-sourced variant of the model.
    live.HERE = HERE
    apps = []
    baseline = None
    for profile in profiles:
        app, contract = live.generate(root, profile)
        if baseline is not None:
            expect(contract, baseline)
        baseline = contract
        apps.append(app)
        print(f"PASS generated event-sourced service {profile}", flush=True)

    api, schema = baseline
    metadata = api["paths"]["/v1/orders"]["post"]["x-modux-durable"]
    expect(metadata["persistence"], "EVENT_SOURCED")
    expect(metadata["snapshotFrequency"], "2")
    with live.database() as (container, db, connection, pg):
        with db.transaction():
            db.execute(schema)
        subprocess.run(["docker", "exec", "-i", container, "psql", "-X", "-U", "postgres",
                        "-v", "ON_ERROR_STOP=1", "-v", "namespace=mx_orders", "-f", "-"],
                       input=(HERE.parent / "durable/sql-test.sql").read_bytes(), check=True, timeout=60)
        key = "one"
        original = command(key, "create")
        change = command(key, "undo", 1, 5)
        with live.servers(apps, pg) as urls:
            compare(db, key, None)
            expect(submit(urls[0], original), receipt(key))
            expect(resolve(db, "create", True), receipt(key, 1, "completed"))
            compare(db, key, (1, original, None, None))
            expect(one(db, "SELECT count(*) FROM mx_orders.checkpoints"), 0)
            db.execute("DELETE FROM mx_orders.aggregates")
            expect(submit(urls[-1], change), receipt(key, 2))
            compare(db, key, (2, change, "undo", original))
            interrupted_undo(db, connection, key)
            compare(db, key, (2, change, "undo", original))

        # Restart adapters with an empty write cache and a lost cached undo image.
        db.execute("DELETE FROM mx_orders.aggregates")
        db.execute("UPDATE mx_orders.sagas SET previous_payload = NULL WHERE command_id = 'undo'")
        with db.transaction():
            db.execute(schema)
        with live.servers(apps, pg) as urls:
            expect(submit(urls[0], change), receipt(key, 2))
            expect(resolve(db, "undo", False), receipt(key, 3, "compensated"))
            expect(resolve(db, "undo", True), receipt(key, 3, "compensated"))
            compare(db, key, (3, original, None, None))
            expect(one(db, "SELECT count(*) FROM mx_orders.checkpoints"), 1)
            verify_sequence_guard(db)
            version = 3
            previous = original
            for index, url in enumerate(urls):
                body = command(key, f"next{index}", version, index)
                db.execute("UPDATE mx_orders.aggregates SET version=999, payload=NULL, pending_command='wrong'")
                expect(submit(url, body), receipt(key, version + 1))
                version += 1
                compare(db, key, (version, body, body["commandId"], previous))
                expect(resolve(db, body["commandId"], True), receipt(key, version, "completed"))
                compare(db, key, (version, body, None, None))
                previous = body
            live.compete(db, connection, urls)
        expected = db.execute("SELECT * FROM mx_orders.aggregates ORDER BY id").fetchall()
        db.execute("DELETE FROM mx_orders.aggregates")
        db.execute("DELETE FROM mx_orders.checkpoints")
        for (stream,) in db.execute("SELECT DISTINCT aggregate_id FROM mx_orders.outbox").fetchall():
            one(db, "SELECT mx_orders.restore_aggregate(%s)", stream)
        expect(db.execute("SELECT * FROM mx_orders.aggregates ORDER BY id").fetchall(), expected)
        live.project(db, connection)
        print("PASS rollback, recovery, compensation and snapshot vs full replay", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*")
    args = parser.parse_args()
    if set(args.profiles) - live.PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="portable-history-") as work:
        exercise(Path(work).resolve(), args.profiles or list(live.PROFILES))
