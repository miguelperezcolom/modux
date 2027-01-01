"""Partial child edits over HTTP against a shared disposable PostgreSQL 17."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from urllib.error import HTTPError
from urllib.request import Request, urlopen

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "complex"))
from verify_complex import (PROFILES, RULES, aggregate, compile_orders, counts, database, events,
                            expect, one, order, receipt, resolve, seed_customers, servers, submit)


def generate(root, profile, history):
    work = root / profile
    work.mkdir()
    shutil.copy(HERE.parent / "pom.xml", work)
    source = (HERE.parent / "complex/model-driven-store.yaml").read_text()
    source = source.replace("name: PlaceOrder", "name: PlaceOrder\n  childEdits: true")
    if history:
        source = source.replace("name: Order\n", "name: Order\n  persistenceType: EVENT_SOURCED\n  snapshotFrequency: 2\n")
    (work / "model-driven-store.yaml").write_text(
        source.replace("targetProfile: java-quarkus", "targetProfile: " + profile))
    version = os.getenv("MODUX_TEST_VERSION")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}" if version else "modux"
    subprocess.run(["mvn", "-B", "-ntp", "-N", plugin + ":validate", plugin + ":generate"],
                   cwd=work, check=True, timeout=300)
    service = work / "generated/orders"
    hook, = (service / "orders-custom").glob("**/rules/PlaceOrder*")
    before, after = RULES[hook.suffix[1:]]
    hook.write_text(hook.read_text().replace(before, after))
    contract = tuple((json.loads((directory / "openapi.json").read_text()),
                      (directory / "durable.sql").read_text()) for directory in (work / "generated/customers", service))
    operation = contract[1][0]["paths"]["/v1/orders"]["post"]
    expect(operation["x-modux-durable"]["childEdits"], True)
    if history:
        expect(operation["x-modux-durable"]["persistence"], "EVENT_SOURCED")
    return (service, compile_orders(profile, service)), contract


def patch(url, payload, status=200):
    request = Request(url, json.dumps(payload).encode(), {"Content-Type": "application/json"}, method="PATCH")
    try:
        with urlopen(request, timeout=30) as response:
            expect(response.status, status)
            expect(response.headers.get("Cache-Control"), "no-store")
            return json.load(response)
    except HTTPError as error:
        expect(error.code, status)
        if status != 400:
            detail = {422: "Rule rejected", 500: "Rule evaluation failed", 501: "Rule not implemented"}
            expect(json.load(error), {"detail": detail[status]})


def exercise(root, profiles, history):
    apps, contract = [], None
    for profile in profiles:
        app, current = generate(root, profile, history)
        if contract is not None and current != contract:
            raise AssertionError(f"Different OpenAPI or PostgreSQL definitions for {profile}")
        contract = current
        apps.append(app)
        print(f"PASS {profile} built", flush=True)
    with database() as (_, db, _, pg):
        with db.transaction():
            for _, schema in contract:
                db.execute(schema)
        seed_customers(db, contract[0][0])
        attempts = []
        with servers(apps, pg) as urls:
            for profile, url in zip(profiles, urls, strict=True):
                attempts.append(scenario(profile, url, db, history))
                print(f"PASS {profile} edits, concurrent retries, custom rules and compensation", flush=True)
        before = counts(db)
        with servers(apps, dict(pg, TEST_DENY_ALL="1")) as urls:
            for url, attempt in zip(urls[1:] + urls[:1], attempts, strict=True):
                expect(patch(url, attempt), receipt(attempt["id"], 2))
                patch(url, dict(attempt, expectedVersion=3, commandId="fresh-" + attempt["id"]), 422)
        expect(counts(db), before)
        one(db, "SELECT mx_orders.rebuild()")
        for profile in profiles:
            expect(one(db, "SELECT payload FROM mx_orders.projection WHERE id=%s", profile), order(profile))
        print("PASS cross-runtime receipt replay after restart and projection rebuild")


def scenario(key, url, db, history):
    original = order(key)
    expect(submit(url, original), receipt(key))
    expect(resolve(db, original["commandId"], True), receipt(key, 1, "completed"))
    update = dict(op="update", path=["lines"], id="a", values={"sku": "New"})
    remove = dict(op="remove", path=["lines"], id="z")
    add = dict(op="add", path=["lines"], id="next", values={"sku": "Extra", "quantity": 3})
    attempt = dict(id=key, expectedVersion=1, commandId="patch-" + key, edits=[remove, update, add], changes={"quantity": 4})
    before = counts(db)
    for edits in ([], [update] * 2, [update] * 101, [dict(update, id="absent")], [dict(add, id="z")],
                  [dict(add, values={})], [dict(update, path=["unknown"])], [dict(update, path=["lines", "0"])],
                  [dict(update, values={"id": "changed"})], [dict(update, values={"sku": None})],
                  [dict(update, values={"quantity": "3"})], [dict(remove, values={})],
                  [dict(update, op="replace")], [dict(update, extra=True)], [remove, dict(remove, id="a")]):
        expect(patch(url, dict(attempt, edits=edits)), receipt(key, 0, "invalid"))
    for changes in ({"id": key}, {"commandId": "other"}, {"tenant": "x"}, {"expectedVersion": 0},
                    {"lines": []}, {"shipping": original["shipping"]}, {"quantity": 4, "customerId": "waiting"}):
        expect(patch(url, dict(attempt, changes=changes)), receipt(key, 0, "invalid"))
    patch(url, dict(attempt, changes={"quantity": 3}), 422)
    patch(url, dict(attempt, changes={"label": "throw"}), 500)
    patch(url, dict(attempt, changes={"label": "pending"}), 501)
    expect(counts(db), before)
    expect(aggregate(db, key), (1, original, None))
    if history:
        db.execute("DELETE FROM mx_orders.aggregates WHERE id=%s", (key,))
    with ThreadPoolExecutor(max_workers=4) as pool:
        for response in pool.map(lambda _: patch(url, attempt), range(4)):
            expect(response, receipt(key, 2))
    updated = dict(original, expectedVersion=1, commandId=attempt["commandId"], quantity=4,
                   lines=[dict(original["lines"][1], sku="New"), dict(id="next", **add["values"])])
    expect(aggregate(db, key), (2, updated, attempt["commandId"]))
    expect(patch(url, dict(attempt, edits=[update, add, remove])), receipt(key, 0, "conflict"))
    expect(submit(url, updated), receipt(key, 2, "conflict"))
    expect(patch(url, dict(attempt, commandId="another-" + key)), receipt(key, 2, "pending"))
    expect(resolve(db, attempt["commandId"], False), receipt(key, 3, "compensated"))
    expect(aggregate(db, key), (3, original, None))
    expect(patch(url, dict(attempt, commandId="another-" + key)), receipt(key, 3, "conflict"))
    expect(events(db, key)[3:], [
        ("OrderSaved", 1, 2, updated), ("ReservationRequested", 1, 2, updated),
        ("OrderCompensated", 1, 3, original)])
    expect(one(db, "SELECT count(*) FROM mx_orders.child_edits WHERE command_id=%s", attempt["commandId"]), 1)
    return attempt


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--history", action="store_true")
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="edit orders ") as work:
        exercise(Path(work).resolve(), args.profiles or list(PROFILES), args.history)
