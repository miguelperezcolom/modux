"""Live HTTP and SQL checks for the isolated database and services created by verify.sh."""
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
import json
import os
from pathlib import Path
import socket
import subprocess
import sys
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

import psycopg

HERE = Path(__file__).resolve().parent
DATABASE = os.environ["ORDERS_DATABASE_URL"]


def expect(actual, expected):
    if actual != expected:
        raise AssertionError(f"Expected {expected!r}, got {actual!r}")


def place(url, order_id, quantity, outcome="accepted", status=200):
    body = json.dumps({"orderId": order_id, "quantity": quantity}).encode()
    request = Request(url, body, {"Content-Type": "application/json"})
    try:
        with urlopen(request, timeout=20) as response:
            expect(response.status, status)
            expect(json.load(response), {"orderId": order_id, "outcome": outcome})
    except HTTPError as error:
        expect(error.code, status)


@contextmanager
def serve(directory, command):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    url = f"http://127.0.0.1:{port}/v1/orders"
    # The injected constraint violation intentionally produces a server traceback.
    # Only print server diagnostics when the verification itself fails.
    log = tempfile.TemporaryFile()
    server = subprocess.Popen(command, cwd=directory, env=dict(os.environ, PORT=str(port)),
                              stdout=log, stderr=subprocess.STDOUT)
    try:
        for _ in range(200):
            if server.poll() is not None:
                raise RuntimeError(f"{command} exited before readiness")
            try:
                place(url, "probe", "wrong type", status=400)
                break
            except URLError:
                time.sleep(0.1)
        else:
            raise TimeoutError(f"{command} did not start")
        yield url
    except Exception:
        log.seek(0)
        sys.stderr.buffer.write(log.read())
        raise
    finally:
        server.terminate()
        try:
            server.wait(timeout=10)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()
        log.close()


def stored(db, expected):
    orders = db.execute("SELECT order_id, quantity FROM orders ORDER BY order_id").fetchall()
    expect(orders, sorted(expected.items()))
    events = db.execute("""
        SELECT event_id, aggregate_id, event_type, payload
        FROM orders_outbox ORDER BY aggregate_id
    """).fetchall()
    expect(events, [
        ("order-placed:" + key, key, "OrderPlaced", {"orderId": key, "quantity": units})
        for key, units in sorted(expected.items())
    ])


def compete(db, python, node):
    # Hold the table until both independent HTTP servers reach PostgreSQL.
    with ThreadPoolExecutor(max_workers=8) as clients:
        with psycopg.connect(DATABASE) as blocker:
            blocker.execute("LOCK TABLE orders IN SHARE MODE")
            first = [clients.submit(place, url, "race", 3) for url in (python, node)]
            for _ in range(200):
                waiting, = db.execute("""
                    SELECT count(DISTINCT pid) FROM pg_locks
                    WHERE relation = 'orders'::regclass AND NOT granted
                      AND mode = 'RowExclusiveLock'
                """).fetchone()
                if waiting == 2:
                    break
                time.sleep(0.05)
            else:
                raise TimeoutError("Both endpoints must reach the locked orders table")
            retries = [clients.submit(place, url, "race", 3) for url in (python, node) * 3]
        for request in first + retries:
            request.result(timeout=25)


def consume(db, expected):
    def totals(connection):
        return connection.execute("""
            SELECT (SELECT count(*) FROM order_inbox), order_count, units FROM order_totals
        """).fetchone()

    keys = sorted(expected)
    ids = ["order-placed:" + key for key in keys]
    # Disconnect after changing the inbox and projection, before committing either.
    with psycopg.connect(DATABASE) as interrupted:
        interrupted.execute("SELECT consume_order(%s)", (ids[0],))
        expect(totals(interrupted), (1, 1, expected[keys[0]]))
        interrupted.close()
    expect(totals(db), (0, 0, 0))
    with psycopg.connect(DATABASE, autocommit=True) as restarted:
        for event_id in ids:
            expect(restarted.execute("SELECT consume_order(%s)", (event_id,)).fetchone(), (True,))
        for event_id in reversed(ids):
            expect(restarted.execute("SELECT consume_order(%s)", (event_id,)).fetchone(), (False,))
    expect(totals(db), (len(ids), len(ids), sum(expected.values())))
    print("PASS consumer disconnect, restart and duplicate replay", flush=True)


def exercise(py_dir, ts_dir):
    expect(json.loads((py_dir / "openapi.json").read_text()), json.loads((ts_dir / "openapi.json").read_text()))
    py = [sys.executable, "main.py"]
    ts = ["node", "dist/main.js"]
    with psycopg.connect(DATABASE, autocommit=True) as db:
        for file in ("schema.sql", "consumer.sql"):
            db.execute((HERE / file).read_text())
        with serve(py_dir, py) as python, serve(ts_dir, ts) as node:
            for url in (python, node):
                place(url, "bad", 0, outcome="invalid")
                place(url, " ", 1, status=400)
            stored(db, {})

            # A database-only fault after the order insert. Neither hook has a test switch.
            db.execute("ALTER TABLE orders_outbox ADD CONSTRAINT inject_failure CHECK (false)")
            place(python, "one", 1, status=500)
            place(node, "two", 2, status=500)
            stored(db, {})
            db.execute("ALTER TABLE orders_outbox DROP CONSTRAINT inject_failure")
            place(node, "one", 1)
            place(python, "two", 2)
            stored(db, {"one": 1, "two": 2})
            print("PASS both endpoints roll back on outbox failure and retry across runtimes", flush=True)

            compete(db, python, node)
            expected = {"one": 1, "two": 2, "race": 3}
            for url in (python, node):
                place(url, "race", 7, outcome="conflict")
            stored(db, expected)
            print("PASS overlapping writers, identical retries and conflicting quantities", flush=True)

        # Both server processes have exited. Keep the same database.
        with serve(py_dir, py) as python, serve(ts_dir, ts) as node:
            for url in (python, node):
                for key, quantity in expected.items():
                    place(url, key, quantity)
            stored(db, expected)
            print("PASS both servers restarted, one order and one durable event per key", flush=True)
        consume(db, expected)
        stored(db, expected)


if __name__ == "__main__":
    exercise(Path(sys.argv[1]), Path(sys.argv[2]))
