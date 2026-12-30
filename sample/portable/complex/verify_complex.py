"""Generate and run nested Orders commands against committed Customers on PostgreSQL 17."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from psycopg.types.json import Jsonb

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "durable"))
from verify_live import (PROFILES, aggregate, build, command, database, events, expect, one,
                         project, receipt, resolve, serve, servers, submit)

# These replacements only touch disposable copies. The switch simulates a new policy
# on restart without modifying the command, idempotency key or generated contract.
RULES = {
    "java": ("return null;", """var label = candidate.path("label").asText();
        if (!"line-total".equals(ruleId) || "pending".equals(label)) return null;
        if ("throw".equals(label)) throw new IllegalStateException("fixture failure");
        if ("1".equals(System.getenv("TEST_DENY_ALL"))) return false;
        if ("assertion".equals(label)) throw new AssertionError("fixture failure");
        if ("stack".equals(label)) throw new StackOverflowError("fixture failure");
        long total = 0;
        for (var line : candidate.path("lines")) {
            int quantity = line.path("quantity").asInt();
            if (quantity <= 0) return false;
            total += quantity;
        }
        return total == candidate.path("quantity").asInt();"""),
    "cs": ("return null;", """var label = candidate.GetProperty("label").GetString();
        if (ruleId != "line-total" || label == "pending") return null;
        if (label == "throw") throw new InvalidOperationException("fixture failure");
        if (Environment.GetEnvironmentVariable("TEST_DENY_ALL") == "1") return false;
        long total = 0;
        foreach (var line in candidate.GetProperty("lines").EnumerateArray()) {
            int quantity = line.GetProperty("quantity").GetInt32();
            if (quantity <= 0) return false;
            total += quantity;
        }
        return total == candidate.GetProperty("quantity").GetInt32();"""),
    "rs": ("let _ = (rule_id, candidate);\n    None", """if rule_id != "line-total" || candidate["label"] == "pending" { return None; }
    if candidate["label"] == "throw" { panic!("fixture failure"); }
    if std::env::var("TEST_DENY_ALL").as_deref() == Ok("1") { return Some(false); }
    let mut total: i64 = 0;
    for line in candidate["lines"].as_array()? {
        let quantity = line["quantity"].as_i64()?;
        if quantity <= 0 { return Some(false); }
        total += quantity;
    }
    Some(total == candidate["quantity"].as_i64()?)"""),
    "py": ("return None", """import os
    if rule_id != "line-total" or candidate["label"] == "pending":
        return None
    if candidate["label"] == "throw":
        raise RuntimeError("fixture failure")
    if os.getenv("TEST_DENY_ALL") == "1":
        return False
    units = [line["quantity"] for line in candidate["lines"]]
    return all(q > 0 for q in units) and sum(units) == candidate["quantity"]"""),
    "ts": ("return null;", """if (ruleId !== "line-total" || candidate.label === "pending") return null;
  if (candidate.label === "throw") throw new Error("fixture failure");
  if (process.env.TEST_DENY_ALL === "1") return false;
  return candidate.lines.every(line => line.quantity > 0)
    && candidate.lines.reduce((total, line) => total + line.quantity, 0) === candidate.quantity;"""),
}


def compile_orders(profile, orders):
    executable = build(profile, orders)
    if profile == "rust-axum":
        executable = [str(Path(executable[0]).with_name("modux-orders"))]
    return executable


def generate(root, profile, db, pg):
    work = root / profile
    work.mkdir()
    shutil.copy(HERE.parent / "pom.xml", work)
    source = (HERE / "model-driven-store.yaml").read_text()
    expect(source.count("targetProfile: java-quarkus"), 2)
    (work / "model-driven-store.yaml").write_text(
        source.replace("targetProfile: java-quarkus", "targetProfile: " + profile))
    version = os.getenv("MODUX_TEST_VERSION")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}" if version else "modux"

    def regenerate():
        subprocess.run(["mvn", "-B", "-ntp", "-N", plugin + ":validate", plugin + ":generate"],
                       cwd=work, check=True, timeout=300)

    regenerate()
    orders = work / "generated/orders"
    customers = work / "generated/customers"
    hook, = (orders / "orders-custom").glob("**/rules/PlaceOrder*")
    stub = hook.read_text()
    before, after = RULES[hook.suffix[1:]]
    expect(stub.count(before), 1)
    # Exercise the untouched native scaffold before any test implementation exists.
    with db.transaction():
        for directory in (customers, orders):
            db.execute((directory / "durable.sql").read_text())
    with serve(orders, compile_orders(profile, orders), pg) as url:
        rule_error(url, order(profile), 501)
        expect(counts(db), (0, 0, 0, 0, 0))
    print(f"PASS {profile} pristine scaffold returns 501 without effects", flush=True)
    implementation = stub.replace(before, after)
    hook.write_text(implementation)
    regenerate()
    expect(hook.read_text(), implementation)
    expect((orders / ".modux/scaffolds/PlaceOrder.rules.txt").read_text(), stub)
    contract = tuple((json.loads((service / "openapi.json").read_text()),
                      (service / "durable.sql").read_text()) for service in (customers, orders))
    post = contract[1][0]["paths"]["/v1/orders"]["post"]
    expect(post["x-modux-durable"]["ruleNames"], ["line-total"])
    expect({"200", "400", "422", "500", "501"}.issubset(post["responses"]), True)
    executable = compile_orders(profile, orders)
    return (orders, executable), contract


def seed_customers(db, api):
    fingerprint = api["paths"]["/v1/customers"]["post"]["x-modux-durable"]["contract"]
    for key, decision in (("ready", True), ("waiting", None), ("cancelled", False)):
        token = "register-" + key
        body = dict(id=key, commandId=token, expectedVersion=0, creditLimit=100, label="Synthetic")
        expect(one(db, "SELECT mx_customers.submit(%s, %s)", Jsonb(body), fingerprint), receipt(key))
        if decision is not None:
            expect(one(db, "SELECT mx_customers.resolve(%s, %s)", token, decision),
                   receipt(key, 1, "completed") if decision else receipt(key, 2, "compensated"))


def rule_error(url, body, status):
    request = Request(url, json.dumps(body).encode(), {"Content-Type": "application/json"})
    try:
        with urlopen(request, timeout=30) as response:
            raise AssertionError(f"Rule unexpectedly returned HTTP {response.status}")
    except HTTPError as error:
        expect(error.code, status)
        expect(error.headers.get("Cache-Control"), "no-store")
        detail = {422: "Rule rejected", 500: "Rule evaluation failed", 501: "Rule not implemented"}
        expect(json.load(error), {"detail": detail[status]})


def counts(db):
    return db.execute("""
        SELECT (SELECT count(*) FROM mx_orders.aggregates), (SELECT count(*) FROM mx_orders.sagas),
               (SELECT count(*) FROM mx_orders.outbox), (SELECT count(*) FROM mx_orders.inbox),
               (SELECT count(*) FROM mx_orders.projection)
    """).fetchone()


def order(profile):
    return dict(command(profile, "new-" + profile, quantity=3), customerId="ready",
                shipping=dict(city="Palma", postalCode="07001"),
                lines=[dict(id="z", sku="SKU-1", quantity=2), dict(id="a", sku="SKU-2", quantity=1)])


def reject(url, body):
    line, other = body["lines"]
    address = body["shipping"]
    for lines in (None, {}, [], [None], [list(line.values())], [dict(line, extra=True)],
                  [dict(line, sku=" ")], [dict(line, sku="a\0b")], [dict(line, quantity="3")],
                  [dict(line, quantity=True)], [dict(line, quantity=2147483648)],
                  [line, dict(other, id=line["id"])],
                  [dict(other, id=str(i)) for i in range(101)]):
        submit(url, dict(body, lines=lines), 400)
    for shipping in (None, [], list(address.values()), {"city": "Palma"}, dict(address, city=None),
                     dict(address, extra=True), dict(address, postalCode="07\0")):
        submit(url, dict(body, shipping=shipping), 400)
    for customer in ("missing", "waiting", "cancelled"):
        expect(submit(url, dict(body, customerId=customer)), receipt(body["id"], 0, "invalid"))
    rule_error(url, dict(body, label="pending"), 501)
    rule_error(url, dict(body, label="throw"), 500)
    if body["id"].startswith("java-"):
        for label in ("assertion", "stack"):
            rule_error(url, dict(body, label=label), 500)
    rule_error(url, dict(body, quantity=4), 422)
    # Totals match. Only a separate per-line positivity check can reject these.
    for units in (0, -1):
        rule_error(url, dict(body, lines=[dict(line, quantity=units), dict(other, quantity=3 - units)]), 422)
    # A signed 32-bit accumulator would wrap this sum to 3.
    rule_error(url, dict(body, lines=[dict(line, quantity=2147483647), dict(other, quantity=2147483647),
                                      dict(other, id="c", quantity=5)]), 422)


def exercise(root, profiles):
    apps, contract = [], None
    with database() as (_, db, _, pg):
        for profile in profiles:
            app, current = generate(root, profile, db, pg)
            if contract is not None and current != contract:
                raise AssertionError(f"Different OpenAPI or PostgreSQL definitions for {profile}")
            contract = current
            apps.append(app)
            print(f"PASS {profile} regenerated, preserved native rule and built Orders", flush=True)

    bodies = list(map(order, profiles))
    with database() as (_, db, connection, pg):
        with db.transaction():
            for _, schema in contract:
                db.execute(schema)
        seed_customers(db, contract[0][0])
        with servers(apps, pg) as urls:
            for url, body in zip(urls, bodies, strict=True):
                reject(url, body)
                expect(counts(db), (0, 0, 0, 0, 0))
                print(f"PASS {body['id']} invalid inputs, relationships and hook failures without writes", flush=True)

            for url, body in zip(urls, bodies, strict=True):
                key = body["id"]
                expect(submit(url, body), receipt(key))
                expect(aggregate(db, key), (1, body, body["commandId"]))
                expect(resolve(db, body["commandId"], True), receipt(key, 1, "completed"))
                updated = dict(body, commandId="update-" + key, expectedVersion=1, quantity=100,
                               shipping=dict(city="Madrid", postalCode="28001"),
                               lines=[dict(id=str(i), sku="SKU", quantity=1) for i in range(100)])
                expect(submit(url, updated), receipt(key, 2))
                expect(aggregate(db, key), (2, updated, updated["commandId"]))
                expect(resolve(db, updated["commandId"], False), receipt(key, 3, "compensated"))
                expect(aggregate(db, key), (3, body, None))
                expect(events(db, key), [
                    ("OrderSaved", 1, 1, body), ("ReservationRequested", 1, 1, body),
                    ("OrderCompleted", 1, 1, body), ("OrderSaved", 1, 2, updated),
                    ("ReservationRequested", 1, 2, updated), ("OrderCompensated", 1, 3, body)])
                print(f"PASS {key} committed nested state, full replacement and compensation", flush=True)

            # A pending edit to a previously committed target must not invalidate prior receipts.
            customer = dict(id="ready", commandId="edit-ready", expectedVersion=1,
                            creditLimit=50, label="Edited")
            fingerprint = contract[0][0]["paths"]["/v1/customers"]["post"]["x-modux-durable"]["contract"]
            expect(one(db, "SELECT mx_customers.submit(%s, %s)", Jsonb(customer), fingerprint),
                   receipt("ready", 2))
            before = counts(db)
            for url, body in zip(urls, bodies, strict=True):
                key = body["id"]
                expect(submit(url, body), receipt(key))
                expect(submit(url, dict(body, commandId="during-edit-" + key, expectedVersion=3)),
                       receipt(key, 0, "invalid"))
            expect(counts(db), before)
            expect(one(db, "SELECT mx_customers.resolve('edit-ready', false)"),
                   receipt("ready", 3, "compensated"))
            print("PASS pending customer edit blocks new orders and preserves prior receipts", flush=True)

        # Rotate clients after a simulated policy upgrade. Only identical replays may succeed.
        before = counts(db)
        with servers(apps, dict(pg, TEST_DENY_ALL="1")) as urls:
            for url, body in zip(urls[1:] + urls[:1], bodies, strict=True):
                key = body["id"]
                rule_error(url, dict(body, commandId="new-policy-" + key, expectedVersion=3), 422)
                expect(submit(url, body), receipt(key))
                expect(submit(url, dict(body, lines=body["lines"][::-1])), receipt(key, 3, "conflict"))
                expect(aggregate(db, key), (3, body, None))
        expect(counts(db), before)
        print("PASS cross-runtime receipt replay under changed policy with no additional effects", flush=True)
        project(db, connection)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="complex orders ") as work:
        exercise(Path(work).resolve(), args.profiles or list(PROFILES))
