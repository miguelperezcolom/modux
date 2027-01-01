"""Generate and run six levels of owned data across the portable HTTP profiles."""
import argparse
from copy import deepcopy
from pathlib import Path
import sys
import tempfile

from psycopg.types.json import Jsonb

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "durable"))
from verify_live import (PROFILES, aggregate, command, database, events, expect, generate,
                         one, project, receipt, resolve, servers, submit)


def order(key):
    # Both parents legitimately use the same local allocation and lot IDs.
    lots = [dict(id="z", units=3, origin=dict(region=dict(code="ES-IB", insular=True))),
            dict(id="a", units=2, origin=dict(region=dict(code="ES-MD", insular=False)))]
    return dict(command(key, "create-" + key, quantity=10),
                lines=[dict(id=name, allocations=[dict(id="a", parcel=dict(lots=deepcopy(lots)))])
                       for name in ("line-b", "line-a")])


def malformed(body, *, http=True):
    first, second = body["lines"]
    allocation, = second["allocations"]
    parcel = allocation["parcel"]
    lot, other = parcel["lots"]
    region = lot["origin"]["region"]

    def changed(items):
        return dict(body, lines=[first, dict(second, allocations=items)])

    for items in (None, [], [allocation, allocation], [dict(allocation, id=" ")],
                  [dict(allocation, parcel=None)], [dict(allocation, parcel={})],
                  [dict(allocation, parcel=list(parcel.values()))]):
        yield changed(items)
    for items in (None, [], [None], [lot, lot], [list(lot.values())],
                  [dict(lot, units=True)], [dict(lot, units=2147483648)],
                  [dict(other, id=str(i)) for i in range(101)]):
        yield changed([dict(allocation, parcel=dict(lots=items))])
    regions = [None, list(region.values()), {}, dict(region, code=" "), dict(region, extra=True),
               dict(region, insular=1), dict(region, code=None)]
    if http:  # PostgreSQL JSONB rejects NUL even before the generated function runs.
        regions.append(dict(region, code="a\0b"))
    for bad in regions:
        items = [lot, dict(other, origin=dict(region=bad))]
        yield changed([dict(allocation, parcel=dict(lots=items))])


def exercise(root, profiles):
    source = (HERE / "model-driven-store.yaml").read_text()
    apps, contract = [], None
    for profile in profiles:
        app, current = generate(root, profile, source)
        if contract is not None:
            expect(current, contract)
        contract = current
        apps.append(app)
        print(f"PASS generated and built {profile}", flush=True)

    api, schema = contract
    post = api["paths"]["/v1/orders"]["post"]
    fingerprint = post["x-modux-durable"]["contract"]
    with database() as (_, db, connection, pg):
        with db.transaction():
            db.execute(schema)
        with servers(apps, pg) as urls:
            # Exercise PostgreSQL independently of all native validators.
            for bad in malformed(order("db"), http=False):
                expect(one(db, "SELECT mx_orders.submit(%s, %s)", Jsonb(bad), fingerprint),
                       receipt("db", 0, "invalid"))
            for url, profile in zip(urls, profiles, strict=True):
                for bad in malformed(order(profile)):
                    submit(url, bad, 400)
                print(f"PASS {profile} malformed nested state rejected", flush=True)
            for table in ("aggregates", "outbox", "sagas"):
                expect(one(db, f"SELECT count(*) FROM mx_orders.{table}"), 0)

            for url, retry, key in zip(urls, urls[1:] + urls[:1], profiles, strict=True):
                body = order(key)
                expect(submit(url, body), receipt(key))
                expect(submit(retry, body), receipt(key))
                expect(aggregate(db, key), (1, body, body["commandId"]))
                expect(len(events(db, key)), 2)
                expect(resolve(db, body["commandId"], True), receipt(key, 1, "completed"))

                update = deepcopy(body)
                lots = update["lines"][1]["allocations"][0]["parcel"]["lots"]
                lots.reverse()
                expect(submit(retry, update), receipt(key, 1, "conflict"))
                lots[0]["origin"]["region"]["code"] = "ES-CT"
                update.update(commandId="update-" + key, expectedVersion=1)
                expect(submit(retry, update), receipt(key, 2))
                expect(aggregate(db, key), (2, update, update["commandId"]))
                expect(resolve(db, update["commandId"], False), receipt(key, 3, "compensated"))
                expect(aggregate(db, key), (3, body, None))
                expect([row[3] for row in events(db, key)], [body, body, body, update, update, body])
                print(f"PASS {key} committed, replayed and restored six nested levels", flush=True)
        project(db, connection)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="deep orders ") as work:
        exercise(Path(work).resolve(), args.profiles or list(PROFILES))
