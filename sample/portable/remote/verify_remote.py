"""Run generated Orders HTTP services with independently committed Customers on another PostgreSQL server."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from unittest.mock import patch

import psycopg
from psycopg.conninfo import make_conninfo
from psycopg.types.json import Jsonb

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "complex"))
from verify_complex import (PROFILES, RULES, compile_orders, counts, database, expect, one, order, receipt,
                            resolve, seed_customers, servers, submit)

ORIGIN = "mx_customers"


def generate(root, profile, isolated=False):
    project = root / ("isolated" if isolated else profile)
    project.mkdir()
    shutil.copy(HERE.parent / "pom.xml", project)
    source = (HERE.parent / "complex/model-driven-store.yaml").read_text()
    source = source.replace("referenceAggregateId: customer,", "referenceAggregateId: customer, referenceMaxAgeSeconds: 60,")
    if isolated:
        source = source.replace("tenancyStrategy: NONE", "tenancyStrategy: DATABASE_PER_TENANT")
        source = source.replace("publicAccess: true", 'publicAccess: false\n  allowedScopes: ["modux-access:sales:orders.place:tenant"]')
        source = source.replace("id: customer, name: Customer,", "id: customer, name: Customer, persistenceType: EVENT_SOURCED,")
        for key in ("order-id", "cust-order-id"):
            field = "  - {id: " + key + ", name: id,"
            tenant = ("  - {id: " + key + "-tenant, name: tenant, basicType: true, type: string, "
                      "validations: [{id: required-" + key + "-tenant, type: NotBlank}]}\n")
            source = source.replace(field, tenant + field)
    (project / "model-driven-store.yaml").write_text(source.replace("targetProfile: java-quarkus", "targetProfile: " + profile))
    version = os.getenv("MODUX_TEST_VERSION")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}" if version else "modux"
    subprocess.run(["mvn", "-B", "-ntp", "-N", plugin + ":validate", plugin + ":generate"],
                   cwd=project, check=True, timeout=300)
    return project / "generated"


def build(root, profiles):
    apps, contract = [], None
    for profile in profiles:
        output = generate(root, profile)
        orders = output / "orders"
        artifacts = [(output / service / "durable.sql").read_text() for service in ("orders", "customers")]
        artifacts.append((orders / "sync_references.py").read_text())
        if contract is not None:
            expect(artifacts, contract)
        contract = artifacts
        hook, = (orders / "orders-custom").glob("**/rules/PlaceOrder*")
        stub, implementation = RULES[hook.suffix[1:]]
        expect(hook.read_text().count(stub), 1)
        hook.write_text(hook.read_text().replace(stub, implementation))
        apps.append((orders, compile_orders(profile, orders)))
    return apps, output


def install(output, source, receiver):
    for service, db in (("customers", source), ("orders", receiver)):
        with db.transaction():
            db.execute((output / service / "durable.sql").read_text())
    expect(one(source, "SELECT to_regnamespace('mx_orders')"), None)
    expect(one(receiver, "SELECT to_regnamespace('mx_customers')"), None)
    spec = importlib.util.spec_from_file_location("worker", output / "orders/sync_references.py")
    worker = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(worker)
    return worker


def refusal(call, error=ValueError):
    try:
        call()
    except error:
        return
    raise AssertionError("Unexpected successful refresh")


def public(output, profiles, apps):
    with database() as (_, source, a, _), database() as (_, receiver, b, pg):
        worker = install(output, source, receiver)
        customer_api = json.loads((output / "customers/openapi.json").read_text())
        seed_customers(source, customer_api)
        source_dsn, receiver_dsn = make_conninfo(**a), make_conninfo(**b)

        def refresh():
            return worker.refresh(ORIGIN, source_dsn, receiver_dsn)

        def register(db, key, version=0):
            body = dict(id=key, commandId="edit-" + key, expectedVersion=version, creditLimit=25, label="Demo")
            expect(one(db, "SELECT mx_customers.submit(%s,%s)", Jsonb(body), worker.SOURCES[ORIGIN]),
                   receipt(key, version + 1))

        def heartbeat():
            return one(receiver, "SELECT observed_at FROM mx_orders.reference_refresh")

        with servers(apps, pg) as urls:
            cases = list(zip(urls, map(order, profiles), strict=True))

            def reject(customer="ready"):
                before = counts(receiver)
                for url, body in cases:
                    candidate = dict(body, customerId=customer, commandId="test-" + body["id"])
                    expect(submit(url, candidate), receipt(body["id"], 0, "invalid"))
                expect(counts(receiver), before)

            reject()
            expect(refresh(), 3)
            expect(refresh(), 0)
            for customer in ("missing", "waiting", "cancelled"):
                reject(customer)
            for url, body in cases:
                expect(submit(url, body), receipt(body["id"]))
                expect(resolve(receiver, body["commandId"], True), receipt(body["id"], 1, "completed"))
            print("PASS all selected runtimes accept committed references only", flush=True)

            # A lower event ID commits after an already published higher one.
            with psycopg.connect(**a) as late:
                register(late, "late")
                one(late, "SELECT mx_customers.resolve('edit-late',true)")
                register(source, "early")
                one(source, "SELECT mx_customers.resolve('edit-early',true)")
                expect(refresh(), 1)
                reject("late")
            expect(refresh(), 1)
            expect(one(receiver, "SELECT live FROM mx_orders.reference_state WHERE aggregate_id='late'"), True)
            old_feed = source.execute("SELECT * FROM mx_customers.reference_feed").fetchall()
            register(source, "ready", 1)
            expect(refresh(), 1)
            reject()
            for url, body in cases:
                expect(submit(url, body), receipt(body["id"]))
            previous = heartbeat()
            with patch.object(worker, "snapshot", return_value=(row[:4] for row in old_feed)):
                refusal(refresh)
            expect(heartbeat(), previous)
            reject()
            print("PASS late commit, pending edit, replay and out-of-order observation", flush=True)

            one(source, "SELECT mx_customers.resolve('edit-ready',false)")

            def interrupted(*args):
                yield "ready", 3, True, True
                raise InterruptedError("Stopped after the first row")

            with patch.object(worker, "snapshot", interrupted):
                refusal(refresh, InterruptedError)
            expect(heartbeat(), previous)
            reject()
            expect(refresh(), 1)
            expect(one(receiver, "SELECT live FROM mx_orders.reference_state WHERE aggregate_id='ready'"), True)

            receiver.execute("UPDATE mx_orders.reference_refresh SET observed_at=clock_timestamp()-interval '61 seconds'")
            previous = heartbeat()
            script = [sys.executable, "-B", str(output / "orders/sync_references.py"), ORIGIN]
            env = dict(os.environ, RECEIVER_DSN=receiver_dsn, SOURCE_DSN=make_conninfo(**dict(a, port=1)))
            failed = subprocess.run(script, env=env, capture_output=True, timeout=30)
            expect(failed.returncode, 1)
            expect(heartbeat(), previous)
            reject()
            for url, body in cases:
                expect(submit(url, body), receipt(body["id"]))
            subprocess.run(script, env=dict(env, SOURCE_DSN=source_dsn), check=True, timeout=30)
            for url, body in cases:
                update = dict(body, commandId="test-" + body["id"], expectedVersion=1)
                expect(submit(url, update), receipt(body["id"], 2))
            print("PASS interrupted COPY, stale feed, offline source, restart and compensation", flush=True)


def isolated(output):
    with database() as (_, source, a, _), database() as (_, receiver, b, _):
        worker = install(output, source, receiver)
        source_dsn, receiver_dsn = make_conninfo(**a), make_conninfo(**b)
        source.execute("CREATE DATABASE other")
        other = dict(a, dbname="other")
        with psycopg.connect(**other) as alternate:
            alternate.execute((output / "customers/durable.sql").read_text())
        refusal(lambda: worker.refresh(ORIGIN, make_conninfo(**other), receiver_dsn))
        expect(one(receiver, "SELECT count(*) FROM mx_orders.reference_refresh"), 0)
        data = dict(id="ready", commandId="register", creditLimit=5, label="Demo", expectedVersion=0, tenant="tenant:postgres")
        expect(one(source, "SELECT mx_customers.submit(%s,%s)", Jsonb(data), worker.SOURCES[ORIGIN]), receipt("ready"))
        one(source, "SELECT mx_customers.resolve('register',true)")
        source.execute("DELETE FROM mx_customers.aggregates")
        expect(worker.refresh(ORIGIN, source_dsn, receiver_dsn), 1)
        for tenant in ("other", "postgres"):
            body = dict(order("isolated"), tenant="tenant:" + tenant)
            expected = receipt("isolated", 0, "invalid") if tenant == "other" else receipt("isolated")
            expect(one(receiver, "SELECT mx_orders.submit_checked(%s,%s,200)", Jsonb(body), worker.CONTRACT), expected)
        print("PASS tenant mismatch refused, event history authoritative without a write cache", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    profiles = args.profiles or list(PROFILES)
    with tempfile.TemporaryDirectory(prefix="remote reference ") as path:
        root = Path(path).resolve()
        apps, output = build(root, profiles)
        public(output, profiles, apps)
        isolated(generate(root, "python-fastapi", isolated=True))
