"""A local interop test. Only use fresh databases created by the durable fixture."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

import psycopg

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "durable"))
from verify_live import PROFILES, command, database, expect, generate, one, receipt, resolve, serve, submit


def compile_engine(root):
    for name in ("pom.xml", "Flow.java", "CompileDefinition.java", "reservation.yaml"):
        shutil.copy(HERE / name, root)
    (root / "workflows").mkdir()
    for profile, source in [("model", "CompileDefinition.java"), ("engine", "Flow.java")]:
        args = ["mvn", "-B", "-ntp", "-P" + profile, "dependency:build-classpath",
                "-Dmdep.outputFile=" + profile + ".cp"]
        if os.getenv("MODUX_TEST_VERSION"):
            args.append("-Dmodux.version=" + os.environ["MODUX_TEST_VERSION"])
        subprocess.run(args, cwd=root, check=True, timeout=600)
        cp = (root / (profile + ".cp")).read_text().strip()
        subprocess.run(["javac", "-proc:none", "-cp", cp, "-d", ".", source], cwd=root, check=True, timeout=60)
        if profile == "model":
            subprocess.run(["java", "-cp", "." + os.pathsep + cp, "CompileDefinition"],
                           cwd=root, check=True, timeout=45)
    return ["java", "-cp", "." + os.pathsep + cp, "example.Flow"]


def effects(db, key):
    return db.execute("""
        SELECT action, items, cents FROM participant_effects WHERE command_id = %s ORDER BY sequence_id
    """, (key,)).fetchall()


def exercise(root, profiles):
    run = compile_engine(root)
    with database() as (_, orders, connection, pg):
        orders.execute("CREATE DATABASE flows")
        env = {k: os.environ[k] for k in ("PATH", "HOME", "JAVA_HOME", "LANG", "TMPDIR") if k in os.environ}
        env.update(SPRING_DATASOURCE_URL=f"jdbc:postgresql://127.0.0.1:{pg['PGPORT']}/flows",
                   SPRING_DATASOURCE_USERNAME=pg["PGUSER"], SPRING_DATASOURCE_PASSWORD=pg["PGPASSWORD"])
        decisions = {}
        for profile in profiles:
            app, (_, schema) = generate(root, profile)
            with orders.transaction():
                orders.execute(schema)
            with serve(*app, pg) as url:
                for approved in (True, False):
                    key = f"order-{len(decisions)}"
                    body = command(key, key)
                    decisions[key] = approved
                    expect(submit(url, body), receipt(key))
                    expect(submit(url, body), receipt(key))
            print("PASS submitted two idempotent commands on", profile, flush=True)

        # An at-least-once delivery of the portable service's actual request events.
        keys = [r[0] for r in orders.execute("""
            SELECT command_id FROM mx_orders.outbox
            WHERE event_name = 'ReservationRequested' AND schema_version = 1 ORDER BY event_id
        """)]
        expect(keys, list(decisions))
        with psycopg.connect(**dict(connection, dbname="flows"), autocommit=True) as db:
            db.execute("""
                CREATE TABLE participant_effects (
                    sequence_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    command_id text NOT NULL, action text NOT NULL, items int NOT NULL, cents int NOT NULL,
                    UNIQUE (command_id, action)
                );
                CREATE TABLE payment_requests (
                    command_id text PRIMARY KEY, task_id text NOT NULL, attempt integer, invocation text, approved boolean
                );
            """)
            subprocess.run([*run, "start", *keys], cwd=root, env=env, check=True, timeout=300)
            forward = [("hold", 1, 0), ("invoice", 0, 240)]
            for key in keys:
                expect(effects(db, key), forward)
                expect(one(orders, "SELECT status FROM mx_orders.sagas WHERE command_id = %s", key), "pending")
            print("PASS first engine stopped with pending payment decisions", flush=True)

            # A synthetic payment participant responds while EventConductor is offline.
            for key, approved in decisions.items():
                expect(db.execute("UPDATE payment_requests SET approved = %s WHERE command_id = %s AND approved IS NULL",
                                  (approved, key)).rowcount, 1)
            subprocess.run([*run, "resume", *keys], cwd=root, env=env, check=True, timeout=300)
            outcomes = dict(row.split() for row in (root / "outcomes.txt").read_text().splitlines())
            expect(list(outcomes), keys)
            for key in keys:
                approved = decisions[key]
                expect(outcomes[key], "COMPLETED" if approved else "COMPENSATED")
                undo = [("invoice-compensation", 0, -240), ("hold-compensation", -1, 0)]
                expect(effects(db, key), forward if approved else forward + undo)
                # Resolve only a verified terminal outcome, never an interruption or a timeout.
                result = resolve(orders, key, outcomes[key] == "COMPLETED")
                expect(result, receipt(key, 1, "completed") if approved else receipt(key, 2, "compensated"))
                expect(resolve(orders, key, approved), result)
                expect(one(orders, "SELECT count(*) FROM mx_orders.outbox WHERE command_id = %s", key), 3)
            expect(one(orders, "SELECT mx_orders.project_batch(100)"), 3 * len(keys))
            approved_ids = sorted(k for k in keys if decisions[k])
            expect([r[0] for r in orders.execute("SELECT id FROM mx_orders.projection_live ORDER BY id")], approved_ids)
            print(f"PASS {len(keys)} EventConductor processes after restart, reverse undo and projection", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*")
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="portable flows ") as work:
        exercise(Path(work).resolve(), args.profiles or list(PROFILES))
