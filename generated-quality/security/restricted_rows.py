#!/usr/bin/env python3
"""Restricted rows, judged on behaviour (driven by restricted-rows.sh).

  prepare MODEL OUT_YAML        restricts one aggregate of an example to a new role LECTOR: its rows
                                carry a unique value in every text field; a role OTRO gets no grant.
                                Writes the model (one YAML file) and OUT_YAML.json with what was done.
  seed SERVICE_DIR INFO SQL      one row in every table of a generated service: the restricted
                                aggregate's text columns (and those of its copies) carry the value.
  rest BASE OPENAPI USER PW     GET every read of the service's OpenAPI (and lists MCP tools); prints
                                one JSON line per answer.
  replay BASE LECTOR.jsonl U PW  the requests LECTOR's screens sent, sent again as another user
  judge LECTOR.jsonl OTRO.jsonl the same reads, answered to both: OTRO's answers must never carry the
                                value; LECTOR's must, somewhere, or the check proves nothing.

Needs PyYAML.
"""
import base64
import glob
import json
import os
import re
import sys
import urllib.error
import urllib.request

import yaml

MARK = "ZQXRESTRICTED7731"


def load(model):
    if os.path.isdir(model):
        data = {}
        for kind in sorted(os.listdir(model)):
            folder = os.path.join(model, kind)
            if not os.path.isdir(folder):
                continue
            for f in sorted(glob.glob(os.path.join(folder, "*.yaml"))):
                for doc in yaml.safe_load_all(open(f, encoding="utf-8")):
                    if doc:
                        data.setdefault(kind, []).append(doc)
        return data
    return yaml.safe_load(open(model, encoding="utf-8"))


def snake(name):
    return re.sub(r"(?<!^)(?=[A-Z])", "_", name).lower()


def candidates_of(d):
    aggs = d.get("aggregates") or []
    models = {m["id"]: m for m in d.get("models") or []}

    def fields(a):
        return (models.get(a.get("modelId")) or {}).get("fields") or []

    def text(a):
        return [f for f in fields(a) if f.get("basicType") and str(f.get("type", "")).lower() == "string"
                and f["name"] != "id"]

    def refers(b, a):
        return any(f.get("referenceAggregateId") == a["id"] or f["name"].lower() == a["name"].lower() + "id"
                   for f in fields(b))

    found = [a for a in aggs if text(a)]
    return sorted(found, key=lambda a: not any(refers(b, a) for b in aggs if b is not a))


def targets(model):
    for a in candidates_of(load(model)):
        print(a["id"])


def prepare(model, out, target_id=None):
    d = load(model)
    aggs = d.get("aggregates") or []
    models = {m["id"]: m for m in d.get("models") or []}
    project = (d.get("projects") or [{}])[0].get("id")

    def fields(a):
        return (models.get(a.get("modelId")) or {}).get("fields") or []

    def text_fields(a):
        return [f["name"] for f in fields(a)
                if f.get("basicType") and str(f.get("type", "")).lower() == "string" and f["name"] != "id"]

    def refers(b, a):
        return any(f.get("referenceAggregateId") == a["id"] or f["name"].lower() == a["name"].lower() + "id"
                   for f in fields(b))

    candidates = [a for a in candidates_of(d) if target_id in (None, "", a["id"])]
    if not candidates:
        sys.exit("no aggregate with a text field to restrict")
    target = candidates[0]

    # LECTOR reads the target's rows through every query that answers with them; OTRO through none
    rm_ids = {rm["id"] for rm in d.get("readModels") or [] if rm.get("aggregateId") == target["id"]}
    grants = {"qs-crud-" + target["id"]}
    for qs in d.get("queryServices") or []:
        for op in qs.get("operations") or []:
            if op.get("outputModelId") == target.get("modelId") or op.get("outputReadModelId") in rm_ids \
                    or op.get("readModelId") in rm_ids:
                grants.add(qs["id"])
    # both may run every use case and read every other query: they differ only in the target's rows,
    # so OTRO reaches every screen LECTOR does (a query that declares no output stays open: it could
    # not be enforced)
    others = sorted(qs["id"] for qs in d.get("queryServices") or [] if qs["id"] not in grants
                    and all(op.get("outputModelId") or op.get("outputReadModelId") for op in qs.get("operations") or []))
    use_cases = sorted(uc["id"] for uc in d.get("useCases") or [])
    d.setdefault("roles", []).extend([
        {"id": "role-rr-lector", "name": "LECTOR", "allowedQueryServiceIds": sorted(grants) + others,
         "allowedUseCaseIds": use_cases, "projectId": project},
        {"id": "role-rr-otro", "name": "OTRO", "allowedQueryServiceIds": others, "allowedUseCaseIds": use_cases,
         "projectId": project},
    ])

    # a service without an app gets one listing its aggregates, so its screens are there to read
    modules = {m["id"]: m for m in d.get("modules") or []}
    bcs = {b["id"]: b for b in d.get("boundedContexts") or []}
    with_app = {u.get("serviceId") for u in d.get("uiAdapters") or []}
    for svc in d.get("services") or []:
        if svc["id"] in with_app:
            continue
        agg_ids = []
        for mid in svc.get("moduleIds") or []:
            bc = bcs.get((modules.get(mid) or {}).get("boundedContextId")) or {}
            agg_ids += bc.get("aggregateIds") or []
        if not agg_ids:
            continue
        slug = re.sub(r"[^a-z0-9]", "", svc["name"].lower())
        d.setdefault("uiAdapters", []).append({
            "id": "ui-rr-" + slug, "name": svc["name"], "title": svc["name"], "appType": "APP",
            "serviceId": svc["id"], "path": "/" + slug, "projectId": project,
            "menuItems": [{"id": "ui-rr-%s-%d" % (slug, i), "label": a, "aggregateId": a} for i, a in enumerate(agg_ids)],
        })

    # every app also lists its service's screens of use cases and queries, so they are walked too
    for ui in d.get("uiAdapters") or []:
        svc = next((v for v in d.get("services") or [] if v["id"] == ui.get("serviceId")), None)
        if not svc:
            continue
        bc_ids = {(modules.get(mid) or {}).get("boundedContextId") for mid in svc.get("moduleIds") or []}
        items = ui.setdefault("menuItems", [])
        have = {(i.get("useCaseId"), i.get("queryServiceId"), i.get("queryOperationId")) for i in items}
        listed = {i.get("aggregateId") for i in items}
        for bc_id in bc_ids:
            for agg_id in (bcs.get(bc_id) or {}).get("aggregateIds") or []:
                if agg_id not in listed:
                    items.append({"id": "rr-a-" + agg_id, "label": "rr " + agg_id, "aggregateId": agg_id})
        for bc_id in bc_ids:
            for uc_id in (bcs.get(bc_id) or {}).get("useCaseIds") or []:
                if (uc_id, None, None) not in have:
                    items.append({"id": "rr-uc-" + uc_id, "label": "rr " + uc_id, "useCaseId": uc_id})
        for qs in d.get("queryServices") or []:
            if qs.get("boundedContextId") in bc_ids:
                for op in qs.get("operations") or []:
                    if (None, qs["id"], op["id"]) not in have:
                        items.append({"id": "rr-q-" + op["id"], "label": "rr " + op["id"],
                                      "queryServiceId": qs["id"], "queryOperationId": op["id"]})
    class NoAliases(yaml.SafeDumper):
        def ignore_aliases(self, data):
            return True
    yaml.dump(d, open(out, "w", encoding="utf-8"), Dumper=NoAliases, allow_unicode=True, sort_keys=False)
    info = {"project": project, "aggregate": target["name"], "aggregateId": target["id"], "grants": sorted(grants),
            "tables": [snake(target["name"])] + [snake(rm["name"]) for rm in d.get("readModels") or []
                                                  if rm["id"] in rm_ids],
            "services": [{"name": v["name"], "paths": [u.get("path") or "/" for u in d.get("uiAdapters") or []
                                                         if u.get("serviceId") == v["id"]]}
                         for v in d.get("services") or []
                         if any(u.get("serviceId") == v["id"] for u in d.get("uiAdapters") or [])]}
    # column values per table (keyed by the table's name without underscores): enums get a real
    # constant, the one a query filters on when it does
    enums = {e["id"]: [v.get("name") or v.get("id") for v in e.get("values") or []] for e in d.get("enums") or []}
    tables_of_model = {}
    for owner in (d.get("aggregates") or []) + (d.get("readModels") or []):
        tables_of_model.setdefault(owner.get("modelId"), []).append(snake(owner["name"]).replace("_", ""))
    columns = {}
    for m in d.get("models") or []:
        for f in m.get("fields") or []:
            if f.get("enumId") in enums and enums[f["enumId"]]:
                for t in tables_of_model.get(m["id"], []):
                    columns.setdefault(t, {})["col_" + snake(f["name"])] = enums[f["enumId"]][0]
    for qs in d.get("queryServices") or []:
        for op in qs.get("operations") or []:
            for cond in re.split(r"[,;&]| and ", op.get("filter") or ""):
                if "=" in cond:
                    k, v = [x.strip() for x in cond.split("=", 1)]
                    for t in tables_of_model.get(op.get("outputModelId"), []):
                        columns.setdefault(t, {})["col_" + snake(k)] = v.strip("'\"")
    info["columns"] = columns
    json.dump(info, open(out + ".json", "w"), indent=1)
    print("restricted %s (%s) to LECTOR through %s" % (target["name"], target["id"], ", ".join(sorted(grants))))


def seed(migrations, info_file, sql_out):
    info = json.load(open(info_file))
    restricted = [t.replace("_", "") for t in info["tables"]]
    files = [f for f in glob.glob(os.path.join(migrations, "**", "db", "migration", "*.sql"), recursive=True)
             if "/target/" not in f]
    files.sort(key=lambda f: [int(x) for x in re.findall(r"V(\d+)", os.path.basename(f))[:1]] or [0])
    ddl = "\n".join(open(f, encoding="utf-8").read() for f in files)
    rows = []
    for m in re.finditer(r"CREATE TABLE(?: IF NOT EXISTS)?\s+(\w+)\s*\((.*?)\);", ddl, re.S | re.I):
        table, body = m.group(1), m.group(2)
        if table.startswith("flyway") or table in ("outbox", "inbox", "shedlock") or "outbox" in table or "inbox" in table:
            continue
        cols, vals = [], []
        ours = any(t in table.replace("_", "") for t in restricted)
        flat = table.replace("_", "")
        fixed = {}
        for token in sorted(info.get("columns", {}), key=len):
            if flat.startswith(token):
                fixed.update(info["columns"][token])
        for line in body.split(",\n"):
            line = line.strip()
            parts = line.split()
            if not parts or parts[0].upper() in ("PRIMARY", "CONSTRAINT", "UNIQUE", "FOREIGN", "CHECK", "INDEX"):
                continue
            col, typ = parts[0], " ".join(parts[1:]).lower()
            cols.append(col)
            if col in fixed:
                vals.append("'%s'" % fixed[col])
            elif col == "id" or col.endswith("_id") or col.endswith("id") and "char" not in typ:
                vals.append("'1'" if "char" in typ or "text" in typ else "1")
            elif "payload" in col:
                vals.append("'{\"name\":\"%s\"}'" % (MARK if ours else "plain"))
            elif "char" in typ or "text" in typ or "clob" in typ:
                vals.append("'%s'" % (MARK if ours else "plain-" + col))
            elif "bool" in typ:
                vals.append("false")
            elif "timestamp" in typ:
                vals.append("CURRENT_TIMESTAMP")
            elif "date" in typ:
                vals.append("CURRENT_DATE")
            elif "time" in typ:
                vals.append("CURRENT_TIME")
            elif "uuid" in typ:
                vals.append("'00000000-0000-0000-0000-000000000001'")
            else:
                vals.append("1")
        rows.append("INSERT INTO %s (%s) VALUES (%s);" % (table, ", ".join(cols), ", ".join(vals)))
    open(sql_out, "w").write("\n".join(rows) + "\n")
    print("seeded %d tables" % len(rows))


def call(url, user, pw, data=None, headers=None):
    req = urllib.request.Request(url, data=data, headers=dict(headers or {}))
    req.add_header("Authorization", "Basic " + base64.b64encode(("%s:%s" % (user, pw)).encode()).decode())
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")
    except Exception as e:  # noqa: BLE001 - a read that fails is reported, not fatal
        return 0, str(e)


def rest(base, openapi, user, pw):
    """Every GET of the service's generated OpenAPI ({...} parameters: the seeded id, 1)."""
    paths = (yaml.safe_load(open(openapi, encoding="utf-8")) or {}).get("paths") or {} if os.path.isfile(openapi) else {}
    for path, ops in sorted(paths.items()):
        if "get" not in (ops or {}):
            continue
        s, body = call(base + re.sub(r"\{[^}]+\}", "1", path), user, pw)
        print(json.dumps({"kind": "rest", "key": "GET " + path, "status": s, "body": body}))
    # MCP: the tools it offers (their descriptions and schemas are answers too)
    s, body = call(base + "/mcp", user, pw, json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/list"}).encode(),
                   {"Content-Type": "application/json", "Accept": "application/json, text/event-stream"})
    if s != 404:
        print(json.dumps({"kind": "mcp", "key": "tools/list", "status": s, "body": body}))


def replay(base, lector_file, user, pw):
    """The requests LECTOR's screens sent, sent again as another user, with that user's answers."""
    done = set()
    for line in open(lector_file, encoding="utf-8"):
        if not line.startswith("{"):
            continue
        r = json.loads(line)
        if r.get("kind") != "ui" or (r["key"], r["request"]) in done:
            continue
        done.add((r["key"], r["request"]))
        s, body = call(base + r["url"], user, pw, (r["request"] or "").encode(), {"Content-Type": "application/json"})
        print(json.dumps({"kind": "ui", "key": r["key"], "status": s, "body": body}))


def judge(lector_file, otro_file):
    def read(f):
        out = {}
        for line in open(f, encoding="utf-8"):
            line = line.strip()
            if line.startswith("{"):
                r = json.loads(line)
                out.setdefault(r["key"], []).append(r)
        return out
    lector, otro = read(lector_file), read(otro_file)
    seen = sorted(k for k, rs in lector.items() if any(MARK in r["body"] for r in rs))
    leaks = sorted(k for k, rs in otro.items() if any(MARK in r["body"] for r in rs))
    print("reads: %d; LECTOR saw the restricted value in %d of them" % (len(lector), len(seen)))
    for k in seen:
        print("   seen by LECTOR: " + k[:160])
    for k in leaks:
        print("LEAK to OTRO: " + k[:200])
    if leaks:
        return 1
    return 0 if seen else 2


if __name__ == "__main__":
    cmd, args = sys.argv[1], sys.argv[2:]
    if cmd == "targets":
        targets(*args)
    elif cmd == "prepare":
        prepare(*args)
    elif cmd == "seed":
        seed(*args)
    elif cmd == "rest":
        rest(*args)
    elif cmd == "replay":
        replay(*args)
    elif cmd == "judge":
        sys.exit(judge(*args))
    else:
        sys.exit(__doc__)
