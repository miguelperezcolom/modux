"""One fixed database per deployment. No request chooses a database connection."""
import argparse
import json
from pathlib import Path
import tempfile
import time
from urllib.error import HTTPError
from urllib.request import build_opener, ProxyHandler, Request

import jwt
import psycopg
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from verify_live import HERE, PROFILES, command, database, expect, generate, one, resolve, serve


def issuer(root):
    key = rsa.generate_private_key(public_exponent=65537, key_size=3072)
    public = root / "public.pem"
    public.write_bytes(key.public_key().public_bytes(serialization.Encoding.PEM,
                                                     serialization.PublicFormat.SubjectPublicKeyInfo))
    catalog = root / "catalog.json"
    catalog.write_text(json.dumps({"sales": {"v": 1, "bits": ["orders.place"]}}))

    def issue(tenant, scope):
        now = int(time.time())
        claims = dict(iss="https://issuer.example.test", aud="orders", sub="tester", iat=now, exp=now+120,
                      perm={"sales": {"v": 1, scope: "AQ"}})
        if tenant:
            claims["tenantId"] = tenant
        return jwt.encode(claims, key, algorithm="RS256")

    return issue, dict(MODUX_PUBLIC_KEY=str(public), MODUX_PERMISSIONS=str(catalog),
                       MODUX_ISSUER="https://issuer.example.test", MODUX_AUDIENCE="orders")


def post(url, body, token, status):
    request = Request(url, json.dumps(body).encode(), {"Content-Type": "application/json"})
    if token:
        request.add_header("Authorization", "Bearer " + token)
    try:
        with build_opener(ProxyHandler({})).open(request, timeout=15) as response:
            expect(response.status, status)
            expect(json.load(response), {"id": body["id"], "version": 1, "status": "accepted"})
    except HTTPError as error:
        expect(error.code, status)
        error.close()


def run(root, profiles):
    issue, auth = issuer(root)
    with database() as (_, admin, connection, pg):
        admin.execute("CREATE DATABASE palma")
        admin.execute("CREATE DATABASE madrid")
        for i, profile in enumerate(profiles):
            app, (api, sql) = generate(root, profile, (HERE / "tenant-store.yaml").read_text())
            op = api["paths"]["/v1/orders"]["post"]
            expect(op["x-modux-durable"]["tenancy"], "DATABASE_PER_TENANT")
            expect(op["x-modux-access"]["scopeField"], "tenant")
            for name, other in [("palma", "madrid"), ("madrid", "palma")]:
                with psycopg.connect(**dict(connection, dbname=name), autocommit=True) as db:
                    with db.transaction():
                        db.execute(sql)
                    scope = "tenant:" + name
                    body = dict(command("order" + str(i), "attempt" + str(i)), tenant=scope, label=name)
                    wrong = dict(body, tenant="tenant:" + other)
                    rejected = one(db, "SELECT mx_orders.submit(%s::jsonb, %s)", json.dumps(wrong),
                                   op["x-modux-durable"]["contract"])
                    expect(rejected["status"], "invalid")
                    with serve(*app, dict(pg, **auth, PGDATABASE=name)) as url:
                        post(url, body, None, 401)
                        post(url, body, issue(None, "*"), 403)
                        post(url, body, issue(other, "*"), 403)
                        post(url, body, issue(name, "tenant:" + other), 403)
                        post(url, wrong, issue(name, "*"), 403)
                        expect(one(db, "SELECT count(*) FROM mx_orders.outbox WHERE command_id=%s", body["commandId"]), 0)
                        post(url, body, issue(name, scope), 200)
                        post(url, body, issue(name, "*"), 200)
                    expect(one(db, "SELECT count(*) FROM mx_orders.outbox WHERE command_id=%s", body["commandId"]), 2)
                    resolve(db, body["commandId"], name == "palma")
                    expect(one(db, "SELECT mx_orders.project_batch(100)"), 3)
                    expect(one(db, "SELECT payload FROM mx_orders.projection WHERE id=%s", body["id"]),
                           body if name == "palma" else None)
            print("PASS isolated receipts, events and projections", profile, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory() as work:
        run(Path(work).resolve(), args.profiles or list(PROFILES))
