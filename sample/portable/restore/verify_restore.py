"""Rehearse a cold cutover between two runtimes using two disposable local PostgreSQL 17 instances."""
import argparse
import os
from pathlib import Path
import subprocess
import sys
import tempfile

import psycopg

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "durable"))
from verify_live import PROFILES, aggregate, command, database, events, expect, generate, one, receipt, resolve, serve, submit


def state(db):
    # Compare complete rows including timestamps, pending undo images, inbox and identity state.
    return [db.execute(statement).fetchall() for statement in (
        "SELECT * FROM mx_orders.contract",
        "SELECT * FROM mx_orders.aggregates ORDER BY id",
        "SELECT * FROM mx_orders.sagas ORDER BY command_id",
        "SELECT * FROM mx_orders.outbox ORDER BY event_id",
        "SELECT * FROM mx_orders.inbox ORDER BY event_id",
        "SELECT * FROM mx_orders.projection ORDER BY id",
        "SELECT last_value, is_called FROM mx_orders.outbox_event_id_seq",
    )]


def seed(db, url):
    original = command("a", "initial", 0, 3)
    change = command("a", "change", 1, 7)
    pending = command("b", "reserve", 0, 2)
    expect(submit(url, original), receipt("a"))
    expect(resolve(db, "initial", True), receipt("a", 1, "completed"))
    expect(submit(url, change), receipt("a", 2))
    expect(submit(url, pending), receipt("b"))
    # Project the two save events for a, with intervening events still unseen.
    ids = db.execute("""
        SELECT event_id FROM mx_orders.outbox
        WHERE aggregate_id='a' AND event_name='OrderSaved' ORDER BY event_id
    """).fetchall()
    expect(len(ids), 2)
    for (event_id,) in ids:
        expect(one(db, "SELECT mx_orders.project(%s)", event_id), True)
    expect(one(db, "SELECT payload FROM mx_orders.projection WHERE id='a'"), change)
    expect(one(db, "SELECT count(*) FROM mx_orders.outbox"), 7)
    expect(one(db, "SELECT count(*) FROM mx_orders.inbox"), 2)
    # A sequence can contain a gap after rollback. Preserve its actual next position.
    with db.transaction(force_rollback=True):
        high_water = one(db, "SELECT nextval('mx_orders.outbox_event_id_seq')")
    return original, change, pending, high_water


def resume(db, url, saved):
    original, change, pending, high_water = saved
    before = state(db)
    expect(submit(url, original), receipt("a"))
    expect(submit(url, change), receipt("a", 2))
    expect(submit(url, pending), receipt("b"))
    expect(submit(url, dict(change, quantity=99)), receipt("a", 2, "conflict"))
    expect(submit(url, command("b", "blocked", 1)), receipt("b", 1, "pending"))
    expect(state(db), before)

    expect(resolve(db, "change", False), receipt("a", 3, "compensated"))
    expect(resolve(db, "change", True), receipt("a", 3, "compensated"))
    expect(aggregate(db, "a"), (3, original, None))
    expect(one(db, "SELECT max(event_id) FROM mx_orders.outbox"), high_water + 1)
    expect(resolve(db, "reserve", True), receipt("b", 1, "completed"))
    expect(resolve(db, "reserve", False), receipt("b", 1, "completed"))
    expect(aggregate(db, "b"), (1, pending, None))
    expect(submit(url, change), receipt("a", 2))
    expect(submit(url, command("a", "stale", 2)), receipt("a", 3, "conflict"))
    expect(one(db, "SELECT mx_orders.project_batch(100)"), 7)
    expect(one(db, "SELECT payload FROM mx_orders.projection WHERE id='a'"), original)

    fresh = command("a", "after", 3, 5)
    expect(submit(url, fresh), receipt("a", 4))
    expect(resolve(db, "after", True), receipt("a", 4, "completed"))
    expect(aggregate(db, "a"), (4, fresh, None))
    expect(len(events(db, "a")), 9)
    expect(len(events(db, "b")), 3)
    expect(one(db, "SELECT mx_orders.project_batch(100)"), 3)
    expect(one(db, "SELECT mx_orders.project_batch(100)"), 0)
    expected = [("a", 4, fresh), ("b", 1, pending)]
    query = "SELECT * FROM mx_orders.projection_live ORDER BY id"
    expect(db.execute(query).fetchall(), expected)
    db.execute("DELETE FROM mx_orders.projection")
    expect(one(db, "SELECT mx_orders.rebuild()"), 12)
    expect(db.execute(query).fetchall(), expected)
    expect(one(db, "SELECT count(*) FROM mx_orders.inbox"), 12)
    expect(one(db, "SELECT count(*) FROM mx_orders.sagas WHERE status='pending'"), 0)
    try:
        db.execute("DELETE FROM mx_orders.outbox")
    except psycopg.errors.RaiseException as error:
        expect(error.diag.message_primary, "Portable events are append-only")
    else:
        raise AssertionError("Outbox preservation trigger missing after restore")


def cutover(source, destination, schema):
    with database() as (source_id, db, _, pg):
        with db.transaction():
            db.execute(schema)
        with serve(*source, pg) as url:
            saved = seed(db, url)
        # Writers and consumers are stopped. Keep this synthetic archive entirely in memory.
        expected = state(db)
        archive = subprocess.check_output([
            "docker", "exec", source_id, "pg_dump", "--username=postgres", "--format=custom",
            "--schema=mx_orders", "--strict-names", "--dbname=postgres"
        ], timeout=90)
    # The source has been removed. No preinstallation of generated SQL on the destination.
    with database() as (destination_id, db, _, pg):
        if source_id == destination_id:
            raise AssertionError("Expected distinct PostgreSQL instances")
        expect(one(db, "SELECT to_regnamespace('mx_orders')"), None)
        subprocess.run([
            "docker", "exec", "-i", destination_id, "pg_restore", "--username=postgres",
            "--single-transaction", "--exit-on-error", "--no-owner", "--no-acl", "--dbname=postgres"
        ], input=archive, check=True, timeout=90)
        expect(state(db), expected)
        with serve(*destination, pg) as url:
            resume(db, url, saved)


def exercise(root, profiles):
    apps = {}
    baseline = None
    for profile in profiles:
        apps[profile], contract = generate(root, profile)
        if baseline is not None:
            expect(contract, baseline)
        baseline = contract
        print(f"PASS generated {profile}", flush=True)
    for source, destination in zip(profiles, profiles[1:] + profiles[:1], strict=True):
        cutover(apps[source], apps[destination], baseline[1])
        print(f"PASS restored {source} -> {destination}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*")
    profiles = parser.parse_args().profiles or list(PROFILES)
    if len(profiles) < 2 or set(profiles) - PROFILES.keys() or len(set(profiles)) != len(profiles):
        parser.error("Choose at least two distinct supported portable profiles")
    for key in ("DOCKER_CONTEXT", "DOCKER_TLS", "DOCKER_TLS_VERIFY", "DOCKER_CERT_PATH"):
        os.environ.pop(key, None)
    os.environ["DOCKER_HOST"] = "unix:///var/run/docker.sock"
    with tempfile.TemporaryDirectory(prefix="portable-restore-") as work:
        exercise(Path(work).resolve(), profiles)
