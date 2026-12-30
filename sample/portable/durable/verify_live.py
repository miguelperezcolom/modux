"""Generate and run the same durable order service on every portable runtime."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager, ExitStack
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

import psycopg

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from verify import PROFILES, build

POSTGRES = "postgres:17-alpine@sha256:84962f84a57fd2e6333de040999ad81cb6497e10bbf428579955fec06c5db325"


def expect(actual, expected):
    if actual != expected:
        raise AssertionError(f"Expected {expected!r}, got {actual!r}")


def generate(root, profile, source=None):
    project = root / profile
    project.mkdir()
    shutil.copy(HERE.parent / "pom.xml", project)
    if source is None:
        source = (HERE / "model-driven-store.yaml").read_text()
    expect(source.count("targetProfile: java-quarkus"), 1)
    model = source.replace("targetProfile: java-quarkus", "targetProfile: " + profile)
    (project / "model-driven-store.yaml").write_text(model)
    version = os.getenv("MODUX_TEST_VERSION")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}" if version else "modux"
    subprocess.run(["mvn", "-B", "-ntp", "-N", plugin + ":validate", plugin + ":generate"],
                   cwd=project, check=True, timeout=300)
    service = project / "generated/orders"
    api = json.loads((service / "openapi.json").read_text())
    responses = api["paths"]["/v1/orders"]["post"]["responses"]
    if not {"200", "400", "500"} <= responses.keys():
        raise AssertionError("Missing durable operation responses")
    command = build(profile, service)
    if profile == "rust-axum":
        # The shared builder returns the executable name of the HTTP-only demo.
        command = [str(Path(command[0]).with_name("modux-orders"))]
    return (service, command), (api, (service / "durable.sql").read_text())


@contextmanager
def database():
    # No caller-supplied database. The whole instance, including any injected faults, is disposable.
    password = secrets.token_hex(24)
    container = subprocess.check_output(
        ["docker", "run", "--rm", "-d", "-e", "POSTGRES_PASSWORD", "-p", "127.0.0.1::5432", POSTGRES],
        env=dict(os.environ, POSTGRES_PASSWORD=password), text=True).strip()
    try:
        address = subprocess.check_output(["docker", "port", container, "5432/tcp"], text=True).strip()
        host, port = address.split(":")
        expect(host, "127.0.0.1")
        connection = dict(host=host, hostaddr=host, port=port, dbname="postgres", user="postgres",
                          password=password, connect_timeout=3, sslmode="disable")
        for _ in range(60):
            try:
                db = psycopg.connect(**connection, autocommit=True)
                break
            except psycopg.OperationalError:
                time.sleep(1)
        else:
            raise TimeoutError("Disposable PostgreSQL did not start")
        with db:
            if not 170000 <= db.info.server_version < 180000:
                raise AssertionError("Expected PostgreSQL 17")
            yield container, db, connection, dict(PGHOST=host, PGPORT=port, PGDATABASE="postgres",
                                                  PGUSER="postgres", PGPASSWORD=password)
    finally:
        subprocess.run(["docker", "rm", "-f", container], check=True, stdout=subprocess.DEVNULL)


def command(key, token, version=0, quantity=1):
    return dict(id=key, commandId=token, expectedVersion=version, quantity=quantity, label="Café d'été")


def submit(url, payload, status=200):
    request = Request(url, json.dumps(payload).encode(), {"Content-Type": "application/json"})
    try:
        with urlopen(request, timeout=30) as response:
            expect(response.status, status)
            expect(response.headers.get("Cache-Control"), "no-store")
            body = json.load(response)
            if type(body.get("version")) is not int:
                raise AssertionError("Expected an integer version")
            return body
    except HTTPError as error:
        expect(error.code, status)
        expect(error.headers.get("Cache-Control"), "no-store")
        if status == 500:
            expect(json.load(error), {"detail": "Persistence unavailable"})


def receipt(key, version=1, status="accepted"):
    return dict(id=key, version=version, status=status)


@contextmanager
def serve(service, executable, pg):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    url = f"http://127.0.0.1:{port}/v1/orders"
    env = {k: os.environ[k] for k in ("PATH", "HOME", "JAVA_HOME", "DOTNET_ROOT", "LANG", "TMPDIR")
           if k in os.environ}
    server = subprocess.Popen(executable, cwd=service, env=dict(env, PORT=str(port), **pg),
                              stdout=subprocess.DEVNULL, stderr=subprocess.STDOUT)
    try:
        for _ in range(300):
            if server.poll() is not None:
                raise RuntimeError(f"{service} exited before readiness")
            try:
                submit(url, {}, 400)
                break
            except URLError:
                time.sleep(0.1)
        else:
            raise TimeoutError(f"{service} did not start")
        yield url
        if server.poll() is not None:
            raise RuntimeError(f"{service} stopped")
    finally:
        server.terminate()
        try:
            server.wait(timeout=10)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()


@contextmanager
def servers(apps, pg):
    with ExitStack() as stack:
        yield [stack.enter_context(serve(*app, pg)) for app in apps]


def one(db, sql, *params):
    return db.execute(sql, params).fetchone()[0]


def resolve(db, token, success):
    return one(db, "SELECT mx_orders.resolve(%s, %s)", token, success)


def aggregate(db, key):
    return db.execute("SELECT version, payload, pending_command FROM mx_orders.aggregates WHERE id=%s",
                      (key,)).fetchone()


def events(db, key):
    return db.execute("""
        SELECT event_name, schema_version, version, payload
        FROM mx_orders.outbox WHERE aggregate_id=%s ORDER BY event_id
    """, (key,)).fetchall()


def fail_receipts(db, urls, commands):
    # Commit the real command but hand each adapter a malformed receipt. The HTTP client
    # sees the same generic 500 as for rollback and must retry with the original key.
    with db.transaction():
        db.execute("""
            ALTER FUNCTION mx_orders.submit(jsonb, text) RENAME TO original_submit;
            CREATE FUNCTION mx_orders.submit(jsonb, text) RETURNS jsonb
            LANGUAGE plpgsql AS $$
            BEGIN
                PERFORM mx_orders.original_submit($1, $2);
                RETURN '{}'::jsonb;
            END
            $$;
        """)
    try:
        for url, body in zip(urls, commands, strict=True):
            submit(url, body, 500)
            expect(aggregate(db, body["id"]), (1, body, body["commandId"]))
            expect(len(events(db, body["id"])), 2)
    finally:
        with db.transaction():
            db.execute("""
                DROP FUNCTION mx_orders.submit(jsonb, text);
                ALTER FUNCTION mx_orders.original_submit(jsonb, text) RENAME TO submit;
            """)


def overlap(db, connection, urls, requests):
    # Hold the writer lock until every server has reached PostgreSQL.
    with ThreadPoolExecutor(max_workers=len(urls)) as pool:
        with psycopg.connect(**connection) as blocker:
            blocker.execute("LOCK TABLE mx_orders.aggregates IN SHARE MODE")
            futures = [pool.submit(submit, url, data) for url, data in zip(urls, requests, strict=True)]
            for _ in range(200):
                waiting = one(db, """
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname=current_database() AND wait_event_type='Lock'
                """)
                if waiting >= len(urls):
                    break
                time.sleep(0.05)
            else:
                raise TimeoutError("Requests did not overlap at the database")
        return [f.result(timeout=30) for f in futures]


def compete(db, connection, urls):
    if len(urls) < 2:
        return
    same = command("same", "shared")
    expect(overlap(db, connection, urls, [same] * len(urls)), [receipt("same")] * len(urls))
    expect(len(events(db, "same")), 2)
    expect(resolve(db, "shared", True), receipt("same", 1, "completed"))

    reused = [command(f"other{i}", "reused-key") for i in range(len(urls))]
    replies = overlap(db, connection, urls, reused)
    winner, = [body for body, result in zip(reused, replies, strict=True) if result == receipt(body["id"])]
    for body, result in zip(reused, replies, strict=True):
        if body != winner:
            expect(result, receipt(body["id"], 0, "conflict"))
            expect(aggregate(db, body["id"]), None)
            expect(events(db, body["id"]), [])
    expect(resolve(db, "reused-key", True), receipt(winner["id"], 1, "completed"))

    distinct = [command("race", f"choice{i}", quantity=i) for i in range(len(urls))]
    replies = overlap(db, connection, urls, distinct)
    winner = replies.index(receipt("race"))
    expect(replies.count(receipt("race", 1, "pending")), len(urls) - 1)
    expect(aggregate(db, "race"), (1, distinct[winner], f"choice{winner}"))
    expect(len(events(db, "race")), 2)
    expect(resolve(db, f"choice{winner}", False), receipt("race", 2, "compensated"))
    expect(aggregate(db, "race"), (2, None, None))
    print("PASS concurrent retries, competing commands and compensated create", flush=True)


def project(db, connection):
    ids = [row[0] for row in db.execute("SELECT event_id FROM mx_orders.outbox ORDER BY event_id DESC")]
    sql = "SELECT mx_orders.project(%s)"
    expect(one(db, sql, -1), False)
    first = one(db, "SELECT min(event_id) FROM mx_orders.outbox WHERE event_name='OrderSaved'")
    with psycopg.connect(**connection) as interrupted:
        expect(one(interrupted, sql, first), True)
        expect(one(interrupted, "SELECT count(*) FROM mx_orders.projection"), 1)
        interrupted.close()
    expect(one(db, "SELECT count(*) FROM mx_orders.projection"), 0)
    expect(one(db, "SELECT count(*) FROM mx_orders.inbox"), 0)
    for event_id in ids:
        expect(one(db, sql, event_id), True)
    for event_id in reversed(ids):
        expect(one(db, sql, event_id), False)
    snapshot = db.execute("SELECT id, version, payload FROM mx_orders.aggregates ORDER BY id").fetchall()

    def compare():
        expect(one(db, "SELECT count(*) FROM mx_orders.inbox"), len(ids))
        expect(db.execute("SELECT id, version, payload FROM mx_orders.projection ORDER BY id").fetchall(), snapshot)
        expect(db.execute("SELECT * FROM mx_orders.projection_live ORDER BY id").fetchall(),
               [row for row in snapshot if row[2] is not None])

    compare()
    db.execute("DELETE FROM mx_orders.projection")
    expect(one(db, "SELECT mx_orders.rebuild()"), len(ids))
    compare()
    print("PASS interrupted consumer, reverse delivery, duplicates, tombstones and projection rebuild", flush=True)



def late_commit(db, connection, fingerprint):
    sql = "SELECT mx_orders.submit(%s::jsonb, %s)"
    with psycopg.connect(**connection) as slow:
        expect(one(slow, sql, json.dumps(command("slow", "slow")), fingerprint), receipt("slow"))
        expect(one(db, sql, json.dumps(command("fast", "fast")), fingerprint), receipt("fast"))
        expect(one(db, "SELECT mx_orders.project_batch(50)"), 2)
        expect(one(db, "SELECT count(*) FROM mx_orders.projection_live WHERE id = 'slow'"), 0)
    expect(one(db, "SELECT mx_orders.project_batch(50)"), 2)
    expect(one(db, "SELECT mx_orders.project_batch(50)"), 0)
    expect(one(db, "SELECT count(*) FROM mx_orders.projection_live WHERE id IN ('slow', 'fast')"), 2)
    print("PASS projection finds late commits below previously seen event IDs", flush=True)


def exercise(root, profiles):
    apps = []
    schema = None
    for profile in profiles:
        app, contract = generate(root, profile)
        if schema is not None and contract != (api, schema):
            raise AssertionError(f"{profile} emitted different OpenAPI or PostgreSQL definitions")
        api, schema = contract
        apps.append(app)
        print(f"PASS generated and built {profile}", flush=True)

    with database() as (container, db, connection, pg):
        with db.transaction():
            db.execute(schema)
        metadata = api["paths"]["/v1/orders"]["post"]["x-modux-durable"]
        expect(metadata["namespace"], "mx_orders")
        expect(db.execute("SELECT fingerprint, events, schema_version FROM mx_orders.contract").fetchall(),
               [(metadata["contract"], [metadata[k] for k in ("saved", "requested", "completed", "compensated")],
                 int(metadata["version"]))])
        subprocess.run(["docker", "exec", "-i", container, "psql", "-X", "-U", "postgres",
                        "-v", "ON_ERROR_STOP=1", "-v", "namespace=mx_orders", "-f", "-"],
                       input=(HERE / "sql-test.sql").read_bytes(), check=True, timeout=60)
        commands = [command(f"order{i}", f"place{i}", quantity=i) for i in range(len(apps))]
        with servers(apps, pg) as urls:
            db.execute("""
                ALTER TABLE mx_orders.outbox ADD CONSTRAINT injected_failure
                CHECK (event_name <> 'ReservationRequested')
            """)
            for url, body in zip(urls, commands, strict=True):
                expect(submit(url, dict(body, expectedVersion=-1)), receipt(body["id"], 0, "invalid"))
                submit(url, dict(body, label="invalid" + chr(0)), 400)
                submit(url, body, 500)
            expect(db.execute("""
                SELECT (SELECT count(*) FROM mx_orders.aggregates),
                       (SELECT count(*) FROM mx_orders.sagas),
                       (SELECT count(*) FROM mx_orders.outbox)
            """).fetchone(), (0, 0, 0))
            db.execute("ALTER TABLE mx_orders.outbox DROP CONSTRAINT injected_failure")
            fail_receipts(db, urls, commands)
            for url, body in zip(urls, commands, strict=True):
                key = body["id"]
                expect(submit(url, body), receipt(key))
                expect(aggregate(db, key), (1, body, body["commandId"]))
                expect(events(db, key), [("OrderSaved", 1, 1, body), ("ReservationRequested", 1, 1, body)])
            print("PASS retries after rollback and after committed commands with invalid receipts", flush=True)

        # Server restart, schema reapplication and lost acknowledgement. Rotate the clients.
        with db.transaction():
            db.execute(schema)
        with servers(apps, pg) as urls:
            for url, body in zip(urls[1:] + urls[:1], commands, strict=True):
                key, token = body["id"], body["commandId"]
                expect(submit(url, body), receipt(key))
                expect(submit(url, dict(body, quantity=99)), receipt(key, 1, "conflict"))
                expect(submit(url, command(key, "blocked", 1)), receipt(key, 1, "pending"))
                expect(resolve(db, token, True), receipt(key, 1, "completed"))
                expect(resolve(db, token, False), receipt(key, 1, "completed"))
                expect(aggregate(db, key), (1, body, None))
                expect(submit(url, command(key, "stale")), receipt(key, 1, "conflict"))

                change = command(key, "update-" + token, 1, 10)
                expect(submit(url, change), receipt(key, 2))
                expect(resolve(db, change["commandId"], False), receipt(key, 3, "compensated"))
                expect(resolve(db, change["commandId"], True), receipt(key, 3, "compensated"))
                expect(submit(url, change), receipt(key, 2))
                expect(aggregate(db, key), (3, body, None))
                expect(events(db, key), [
                    ("OrderSaved", 1, 1, body), ("ReservationRequested", 1, 1, body),
                    ("OrderCompleted", 1, 1, body), ("OrderSaved", 1, 2, change),
                    ("ReservationRequested", 1, 2, change), ("OrderCompensated", 1, 3, body)
                ])
            expect(resolve(db, "missing", True), None)
            print("PASS cross-runtime retry after restart, stale writes and durable saga resolution", flush=True)
            compete(db, connection, urls)
        project(db, connection)
        late_commit(db, connection, metadata["contract"])
        before = one(db, "SELECT count(*) FROM mx_orders.outbox")
        try:
            with db.transaction():
                db.execute(schema.replace("OrderSaved", "OrderReplaced"))
        except psycopg.errors.RaiseException as error:
            if "Portable event contract changed" not in str(error):
                raise
        else:
            raise AssertionError("Incompatible event vocabulary accepted")
        expect(one(db, "SELECT count(*) FROM mx_orders.outbox"), before)
        expect(one(db, "SELECT events[1] FROM mx_orders.contract"), "OrderSaved")
        print("PASS incompatible migration leaves history intact", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="durable orders ") as work:
        exercise(Path(work).resolve(), args.profiles or list(PROFILES))
