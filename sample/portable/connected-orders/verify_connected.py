"""Cross-runtime PATCH, six-level ownership and independently committed Customers."""
import argparse
from copy import deepcopy
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from jsonschema import Draft202012Validator
from psycopg.conninfo import make_conninfo

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent / folder) for folder in ("patch", "remote", "complex")]
from verify_patch import patch
from verify_tenants import issuer, post, serve
from verify_remote import install, ORIGIN
from verify_complex import (PROFILES, RULES, aggregate, compile_orders, counts, database, expect, one, order,
                            receipt, resolve, seed_customers, servers, submit)


# Implement the same invariant in each native hook. All mutations below affect temporary projects only.
CHECKS = {
    "java": """if (!"line-total".equals(ruleId)) return null;
        long total = 0;
        for (var line : candidate.path("lines")) {
            int quantity = line.path("quantity").asInt();
            if (quantity <= 0) return false;
            total += quantity;
            for (var allocation : line.path("allocations"))
                for (var lot : allocation.path("parcel").path("lots"))
                    if (lot.path("units").asInt() <= 0) return false;
        }
        return total == candidate.path("quantity").asInt();""",
    "cs": """if (ruleId != "line-total") return null;
        long total = 0;
        foreach (var line in candidate.GetProperty("lines").EnumerateArray()) {
            int quantity = line.GetProperty("quantity").GetInt32();
            if (quantity <= 0) return false;
            total += quantity;
            foreach (var allocation in line.GetProperty("allocations").EnumerateArray())
                foreach (var lot in allocation.GetProperty("parcel").GetProperty("lots").EnumerateArray())
                    if (lot.GetProperty("units").GetInt32() <= 0) return false;
        }
        return total == candidate.GetProperty("quantity").GetInt32();""",
    "rs": """if rule_id != "line-total" { return None; }
    let mut total: i64 = 0;
    for line in candidate["lines"].as_array()? {
        let quantity = line["quantity"].as_i64()?;
        if quantity <= 0 { return Some(false); }
        total += quantity;
        for allocation in line["allocations"].as_array()? {
            for lot in allocation["parcel"]["lots"].as_array()? {
                if lot["units"].as_i64()? <= 0 { return Some(false); }
            }
        }
    }
    Some(total == candidate["quantity"].as_i64()?)""",
    "py": """if rule_id != "line-total":
        return None
    lines = candidate["lines"]
    return (all(line["quantity"] > 0 for line in lines)
            and sum(line["quantity"] for line in lines) == candidate["quantity"]
            and all(lot["units"] > 0 for line in lines for a in line["allocations"] for lot in a["parcel"]["lots"]))""",
    "ts": """if (ruleId !== "line-total") return null;
  return candidate.lines.every(line => line.quantity > 0
    && line.allocations.every(a => a.parcel.lots.every(lot => lot.units > 0)))
    && candidate.lines.reduce((sum, line) => sum + line.quantity, 0) === candidate.quantity;""",
}


def generate(root, profile, isolated=False):
    work = root / profile
    work.mkdir()
    shutil.copy(HERE.parent / "pom.xml", work)
    model = (HERE / "model-driven-store.yaml").read_text()
    if isolated:
        model = model.replace("tenancyStrategy: NONE", "tenancyStrategy: DATABASE_PER_TENANT")
        model = model.replace("publicAccess: true", "publicAccess: false\n  allowedScopes: ['modux-access:sales:orders.place:tenant']")
        for key in ("order-id", "cust-order-id"):
            field = "  - {id: " + key + ", name: id,"
            tenant = ("  - {id: " + key + "-tenant, name: tenant, basicType: true, type: string, "
                      "validations: [{id: required-" + key + "-tenant, type: NotBlank}]}\n")
            model = model.replace(field, tenant + field)
    (work / "model-driven-store.yaml").write_text(
        model.replace("targetProfile: java-quarkus", "targetProfile: " + profile))
    version = os.getenv("MODUX_TEST_VERSION")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}" if version else "modux"
    subprocess.run(["mvn", "-B", "-ntp", "-N", plugin + ":validate", plugin + ":generate"],
                   cwd=work, check=True, timeout=300)
    output = work / "generated"
    service = output / "orders"
    hook, = (service / "orders-custom").glob("**/rules/PlaceOrder*")
    before, after = RULES[hook.suffix[1:]][0], CHECKS[hook.suffix[1:]]
    expect(hook.read_text().count(before), 1)
    hook.write_text(hook.read_text().replace(before, after))
    contract = [(output / slug / name).read_text() for slug in ("orders", "customers")
                for name in ("openapi.json", "durable.sql")]
    return output, (service, compile_orders(profile, service)), contract


def candidate(key):
    body = order(key)
    for line in body["lines"]:
        # IDs deliberately repeat under separate parents.
        lot = {"id": "l1", "units": 1, "origin": {"region": {"code": "PMI", "insular": True}}}
        line["allocations"] = [{"id": "s1", "parcel": {"lots": [lot]}}]
    return body


def exercise(root, profiles):
    apps, contract = [], None
    for profile in profiles:
        output, app, artifacts = generate(root, profile)
        if contract is not None:
            if artifacts != contract:
                raise AssertionError(f"Different OpenAPI or PostgreSQL definitions for {profile}")
        contract = artifacts
        apps.append(app)
    operations = json.loads(contract[0])["paths"]["/v1/orders"]
    validators = {}
    for method in ("post", "patch"):
        schema = operations[method]["requestBody"]["content"]["application/json"]["schema"]
        Draft202012Validator.check_schema(schema)
        validators[method] = Draft202012Validator(schema)
    age = "x-modux-reference-max-age-seconds"
    expect(validators["post"].schema["properties"]["customerId"][age], 60)
    expect(validators["patch"].schema["properties"]["changes"]["properties"]["customerId"][age], 60)
    with database() as (_, source, a, _), database() as (_, receiver, b, pg):
        worker = install(output, source, receiver)
        seed_customers(source, json.loads(contract[2]))

        def sync():
            worker.refresh(ORIGIN, make_conninfo(**a), make_conninfo(**b))

        sync()
        with servers(apps, pg) as urls:
            for profile, url, retry in zip(profiles, urls, urls[1:] + urls[:1], strict=True):
                body = candidate(profile)
                validators["post"].validate(body)
                expect(submit(url, body), receipt(profile))
                expect(resolve(receiver, body["commandId"], True), receipt(profile, 1, "completed"))
                path = ["lines", "z", "allocations", "s1", "parcel", "lots"]
                change = dict(op="update", path=path, id="l1", values={"units": 2})
                edit = dict(id=profile, commandId="edit-" + profile, expectedVersion=1, edits=[change])
                validators["patch"].validate(edit)
                before = counts(receiver)
                malformed = dict(edit, edits=[dict(change, path=["lines", "z", "lots"])])
                expect(validators["patch"].is_valid(malformed), False)
                expect(patch(url, malformed), receipt(profile, 0, "invalid"))
                for bad in (2147483648, 9007199254740993, 1.5):
                    oversized = dict(edit, edits=[dict(change, values={"units": bad})])
                    expect(validators["patch"].is_valid(oversized), False)
                    expect(patch(url, oversized), receipt(profile, 0, "invalid"))
                    root_change = dict(edit, changes={"quantity": bad})
                    expect(validators["patch"].is_valid(root_change), False)
                    expect(patch(url, root_change), receipt(profile, 0, "invalid"))
                patch(url, dict(edit, changes={"quantity": 9}), 422)
                patch(url, dict(edit, edits=[dict(change, values={"units": 0})]), 422)
                overlap = dict(op="remove", path=["lines"], id="z")
                expect(patch(url, dict(edit, edits=[change, overlap])), receipt(profile, 0, "invalid"))
                receiver.execute("UPDATE mx_orders.reference_refresh SET observed_at=clock_timestamp()-interval '61 seconds'")
                expect(patch(url, edit), receipt(profile, 0, "invalid"))
                expect(counts(receiver), before)
                sync()
                expect(patch(url, edit), receipt(profile, 2))
                updated = deepcopy(body)
                updated.update(commandId=edit["commandId"], expectedVersion=1)
                updated["lines"][0]["allocations"][0]["parcel"]["lots"][0]["units"] = 2
                expect(aggregate(receiver, profile), (2, updated, edit["commandId"]))
                before = counts(receiver)
                receiver.execute("UPDATE mx_orders.reference_refresh SET observed_at=clock_timestamp()-interval '61 seconds'")
                expect(patch(retry, edit), receipt(profile, 2))
                expect(counts(receiver), before)
                expect(resolve(receiver, edit["commandId"], False), receipt(profile, 3, "compensated"))
                expect(aggregate(receiver, profile), (3, body, None))
                sync()
                # Exercise add/remove at the same deep path in one atomic version.
                values = {"units": 2147483647, "origin": {"region": {"code": "MAD", "insular": False}}}
                batch = dict(edit, commandId="swap-" + profile, expectedVersion=3, edits=[
                    dict(op="add", path=path, id="l2", values=values),
                    dict(op="remove", path=path, id="l1"),
                ])
                validators["patch"].validate(batch)
                expect(patch(url, batch), receipt(profile, 4))
                swapped = deepcopy(body)
                swapped.update(commandId=batch["commandId"], expectedVersion=3)
                swapped["lines"][0]["allocations"][0]["parcel"]["lots"] = [dict(values, id="l2")]
                expect(aggregate(receiver, profile), (4, swapped, batch["commandId"]))
                expect(resolve(receiver, batch["commandId"], False), receipt(profile, 5, "compensated"))
                expect(aggregate(receiver, profile), (5, body, None))
                print(f"PASS {profile} nested add/update/remove, stale reference, retry and compensation", flush=True)
        one(receiver, "SELECT mx_orders.rebuild()")
        for profile in profiles:
            expect(one(receiver, "SELECT payload FROM mx_orders.projection WHERE id=%s", profile), candidate(profile))


def secured(root, profiles):
    """The same write and the same replay must enforce the configured tenant."""
    issue, auth = issuer(root)
    scope = "tenant:postgres"
    with database() as (_, source, a, _), database() as (_, receiver, b, pg):
        for index, profile in enumerate(profiles):
            output, app, artifacts = generate(root, profile, isolated=True)
            if index == 0:
                worker = install(output, source, receiver)
                customer = dict(id="ready", commandId="register", expectedVersion=0, creditLimit=5,
                                label="Demo", tenant=scope)
                expect(one(source, "SELECT mx_customers.submit(%s::jsonb,%s)", json.dumps(customer),
                           worker.SOURCES[ORIGIN]), receipt("ready"))
                one(source, "SELECT mx_customers.resolve('register',true)")
            worker.refresh(ORIGIN, make_conninfo(**a), make_conninfo(**b))
            operations = json.loads(artifacts[0])["paths"]["/v1/orders"]
            expect(operations["patch"]["security"], [{"gateway": []}])
            with serve(*app, dict(pg, **auth)) as url:
                body = dict(candidate(profile), tenant=scope)
                token = issue("postgres", scope)
                post(url, body, token, 200)
                expect(resolve(receiver, body["commandId"], True), receipt(profile, 1, "completed"))
                edit = dict(id=profile, commandId="fix-" + profile, expectedVersion=1, tenant=scope,
                            edits=[dict(op="update", path=["lines"], id="a", values={"sku": "New"})])
                for _ in range(2):
                    before = counts(receiver)
                    for bearer, status in [(None, 401), (issue("other", "*"), 403),
                                           (issue("postgres", "tenant:other"), 403), (token, 200)]:
                        request = Request(url, json.dumps(edit).encode(), {"Content-Type": "application/json"},
                                          method="PATCH")
                        if bearer:
                            request.add_header("Authorization", "Bearer " + bearer)
                        try:
                            with urlopen(request, timeout=20) as response:
                                expect(response.status, status)
                                expect(json.load(response), receipt(profile, 2))
                        except HTTPError as error:
                            error.close()
                            expect(error.code, status)
                            expect(counts(receiver), before)
                expect(one(receiver, "SELECT count(*) FROM mx_orders.child_edits WHERE command_id=%s",
                           edit["commandId"]), 1)
                print(f"PASS {profile} scoped PATCH and receipt replay", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tenants", action="store_true")
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    if set(args.profiles) - PROFILES.keys() or len(set(args.profiles)) != len(args.profiles):
        parser.error("Choose distinct supported portable profiles")
    with tempfile.TemporaryDirectory(prefix="connected orders ") as work:
        (secured if args.tenants else exercise)(Path(work).resolve(), args.profiles or list(PROFILES))
