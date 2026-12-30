"""Generate and run aggregate rules with both public and tenant-bound commands."""
import json
from pathlib import Path
import sys
import tempfile
from urllib.request import build_opener, ProxyHandler, Request

import psycopg

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "durable"))
from verify_live import PROFILES, aggregate, command, database, expect, generate, one, receipt, resolve, serve
from verify_tenants import issuer


def model(tenant):
    source = (HERE.parent / "durable" / ("tenant-store.yaml" if tenant else "model-driven-store.yaml")).read_text()
    state = ", persistenceType: EVENT_SOURCED, snapshotFrequency: 2" if tenant else ""
    target = "optimisticLockingEnabled: true}"
    expect(source.count(target), 1)
    source = source.replace(target, "optimisticLockingEnabled: true" + state + """, invariants: [
    {id: capacity-check, name: WithinCapacity, conditions: [
      {id: bounds, expression: "quantity > 0 and quantity <= capacity"},
      {id: excluded, expression: "quantity != 13"}]}]}""")
    source = source.replace("  - {id: quantity,", """  - {id: capacity, name: capacity, basicType: true, type: integer, validations: [{id: required-capacity, type: NotNull}]}
  - {id: quantity,""")
    return source.replace('quantity: "2"', 'capacity: "10", quantity: "2"')


def check_service(db, url, key, fingerprint, token):
    def post(body):
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = "Bearer " + token
        request = Request(url, json.dumps(body).encode(), headers)
        with build_opener(ProxyHandler({})).open(request, timeout=15) as response:
            expect(response.status, 200)
            return json.load(response)

    def counts():
        return db.execute("""SELECT (SELECT count(*) FROM mx_orders.aggregates),
                                    (SELECT count(*) FROM mx_orders.sagas),
                                    (SELECT count(*) FROM mx_orders.outbox)""").fetchone()

    create = dict(command(key, key, quantity=10), capacity=10)
    if token:
        create["tenant"] = "tenant:palma"
    before = counts()
    for quantity in (-2147483648, 0, 11, 13):
        refused = dict(create, quantity=quantity, capacity=20 if quantity == 13 else 10)
        expect(post(refused), receipt(key, 0, "invalid"))
        expect(one(db, "SELECT mx_orders.submit(%s::jsonb, %s)", json.dumps(refused), fingerprint),
               receipt(key, 0, "invalid"))
    expect(counts(), before)
    # A refused command consumes neither the aggregate ID nor the command key.
    expect(post(create), receipt(key))
    expect(resolve(db, key, True), receipt(key, 1, "completed"))
    expect(post(create), receipt(key))
    expect(post(dict(create, quantity=0)), receipt(key, 1, "conflict"))
    update = dict(create, commandId="update-" + key, expectedVersion=1, quantity=11)
    before = counts()
    expect(post(update), receipt(key, 0, "invalid"))
    expect(counts(), before)
    expect(aggregate(db, key), (1, create, None))
    expect(post(dict(update, quantity=1)), receipt(key, 2))
    expect(resolve(db, update["commandId"], False), receipt(key, 3, "compensated"))
    expect(aggregate(db, key), (3, create, None))
    expect(one(db, "SELECT mx_orders.project_batch(50)"), 6)
    expect(one(db, "SELECT payload FROM mx_orders.projection_live WHERE id=%s", key), create)


def run(root, profiles, tenant):
    reference = None
    issue, auth = issuer(root)
    with database() as (_, admin, connection, pg):
        admin.execute("CREATE DATABASE palma")
        with psycopg.connect(**dict(connection, dbname="palma"), autocommit=True) as db:
            for profile in profiles:
                app, contract = generate(root, profile, model(tenant))
                if reference is not None:
                    expect(contract, reference)
                reference = contract
                api, sql = contract
                protocol = api["paths"]["/v1/orders"]["post"]["x-modux-durable"]
                expect(len(protocol["invariants"]), 3)
                with db.transaction():
                    db.execute(sql)
                with serve(*app, dict(pg, **(auth if tenant else {}), PGDATABASE="palma")) as url:
                    token = issue("palma", "tenant:palma") if tenant else None
                    check_service(db, url, profile, protocol["contract"], token)
                print(f"PASS {profile} aggregate rules, tenant={tenant}", flush=True)


if __name__ == "__main__":
    profiles = sys.argv[1:] or list(PROFILES)
    if set(profiles) - PROFILES.keys() or len(set(profiles)) != len(profiles):
        raise SystemExit("Choose distinct supported portable profiles")
    for mode in (False, True):
        with tempfile.TemporaryDirectory(prefix="invariant orders ") as work:
            run(Path(work).resolve(), profiles, mode)
