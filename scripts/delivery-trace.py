#!/usr/bin/env python3
"""Join archived release decisions with an observed runtime snapshot. No network or deployment."""
import argparse
from collections import Counter
from datetime import datetime, timezone, timedelta
import json
from pathlib import Path
import re
import sys
import tempfile


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique(pairs):
    result = dict(pairs)
    require(len(pairs) == len(result), "Duplicate JSON property")
    return result


def read(path):
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)


def fields(obj, required, optional=""):
    keys = set(required.split())
    require(isinstance(obj, dict) and keys <= obj.keys() <= keys.union(optional.split()),
            f"Expected fields {required} (optional: {optional})")


def text(value):
    require(isinstance(value, str) and value and value.strip() == value, "Invalid text")
    return value


def array(values, empty=False):
    require(isinstance(values, list) and (empty or values), "Expected an array")
    return values


def strings(values, empty=False):
    result = [text(s) for s in array(values, empty)]
    require(len(set(result)) == len(result), "Repeated value")
    return result


def instant(value):
    require(re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d{1,9})?)?(Z|[+-]\d\d:[0-5]\d)", text(value)),
            "Expected timestamp with UTC offset")
    # Python 3.10 accepts three or six fractional digits.
    value = re.sub(r"\.(\d+)", lambda m: "." + m[1][:6].ljust(6, "0"), value)
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def pair(row):
    return text(row["serviceId"]), text(row["environment"])


def observations(snapshot, now):
    fields(snapshot, "environments deployments")
    environments = set(strings(snapshot["environments"], empty=True))
    index = {}
    for row in array(snapshot["deployments"], empty=True):
        fields(row, "serviceId environment", "desired source versions observedAt")
        key = pair(row)
        require(key not in index and key[1] in environments, "Repeated target or unknown environment")
        for field in ("desired", "source"):
            if field in row:
                text(row[field])
        require(("versions" in row) == ("observedAt" in row), "Incomplete observation")
        if "versions" in row:
            strings(row["versions"], empty=True)
            require(instant(row["observedAt"]) <= now, "Future observation")
        index[key] = {k: row[k] for k in ("versions", "observedAt", "source") if k in row}
    return index


def release_entries(doc):
    fields(doc, "schema release revision targets")
    require(doc["schema"] == "modux.release/v1" and re.fullmatch("[0-9a-f]{40}", text(doc["revision"])),
            "Expected modux.release/v1 with a full revision")
    seen, keys = set(), {}
    for target in array(doc["targets"]):
        fields(target, "serviceId environment version changes")
        require(pair(target) not in seen, "Repeated release target")
        seen.add(pair(target))
        text(target["version"])
        local = set()
        for change in array(target["changes"]):
            fields(change, "record key approvedBy rolloutComplete")
            name = text(change["record"])
            require(name.endswith(".yaml") and "/" not in name and "\\" not in name, "Invalid record")
            key = text(change["key"])
            require(key not in local and keys.setdefault(key, change) == change, "Inconsistent change")
            local.add(key)
            strings(change["approvedBy"])
            require(type(change["rolloutComplete"]) is bool, "Invalid rollout flag")
        yield dict(target, release=text(doc["release"]), revision=doc["revision"])


def review_for(receipt, doc, repository, now):
    fields(receipt, "schema release revision repository pullRequest reviews")
    require(receipt["schema"] == "modux.review/v1" and receipt["revision"] == doc["revision"]
            and text(receipt["repository"]) == repository, "Wrong repository or revision")
    number = receipt["pullRequest"]
    require(type(number) is int and number > 0, "Invalid PR")
    expected = {login.lower() for t in doc["targets"] for c in t["changes"] for login in c["approvedBy"]}
    ids = set()
    for review in array(receipt["reviews"]):
        fields(review, "login reviewId submittedAt")
        login, rid = text(review["login"]).lower(), review["reviewId"]
        require(type(rid) is int and rid > 0 and rid not in ids and login in expected
                and instant(review["submittedAt"]) <= now, "Invalid review evidence")
        expected.remove(login)
        ids.add(rid)
    require(not expected, "Missing reviewer")
    return {k: receipt[k] for k in ("repository", "pullRequest", "reviews")}


def state(entry, cutoff, collisions):
    if "versions" not in entry:
        return "UNKNOWN"
    if instant(entry["observedAt"]) < cutoff:
        return "STALE"
    versions = entry["versions"]
    if not versions:
        return "STOPPED"
    if len(versions) > 1:
        return "MIXED"
    if versions[0] != entry["version"]:
        return "DRIFT"
    if collisions[pair(entry), entry["version"]] > 1:
        return "AMBIGUOUS"
    return "OBSERVED"


def trace(snapshot, releases, now, max_age, reviews=(), repository=None):
    observed = observations(snapshot, now)
    receipts, seen, entries = {}, set(), []
    for review in reviews:
        name = text(review["release"])
        require(name not in receipts, "Repeated review receipt")
        receipts[name] = review
    for doc in releases:
        rows = list(release_entries(doc))
        name = doc["release"]
        require(name not in seen, "Repeated release")
        seen.add(name)
        review = review_for(receipts.pop(name), doc, repository, now) if name in receipts else None
        for row in rows:
            row.update(observed.get(pair(row), {}))
            if review:
                row["review"] = review
            entries.append(row)
    require(entries and not receipts, "No releases or unmatched review")
    require(0 < max_age <= 31536000, "Age limit must be 1..31536000 seconds")
    collisions = Counter((pair(row), row["version"]) for row in entries)
    cutoff = now - timedelta(seconds=max_age)
    for row in entries:
        row["status"] = state(row, cutoff, collisions)
    return {"schema": "modux.delivery/v1", "generatedAt": now.isoformat().replace("+00:00", "Z"),
            "maxAgeSeconds": max_age, "entries": sorted(entries, key=lambda e: (pair(e), e["release"]))}


def check(report, release, require_review, environment=None):
    targets = [row for row in report["entries"] if row["release"] == release
               and (environment is None or row["environment"] == environment)]
    require(targets, "Unknown release or unbound environment")
    for row in targets:
        require(row["status"] == "OBSERVED", "Release not uniquely observed: " + row["status"])
        require(all(c["rolloutComplete"] for c in row["changes"]), "Incomplete rollout record")
        if require_review:
            require("review" in row, "No review receipt")
            require(all(instant(r["submittedAt"]) <= instant(row["observedAt"]) for r in row["review"]["reviews"]),
                    "Observation predates review")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--changes", type=Path, required=True, help="Model changes directory")
    parser.add_argument("--max-age-seconds", type=int, default=86400)
    parser.add_argument("--review", type=Path, action="append", default=[])
    parser.add_argument("--repository", help="Expected owner/repo for review receipts")
    parser.add_argument("--check", metavar="RELEASE", help="Fail unless all bound targets match and rollout plans are complete")
    parser.add_argument("--environment", help="Limit the check, not the report, to one bound environment")
    parser.add_argument("--require-review", action="store_true")
    args = parser.parse_args()
    if (args.require_review or args.environment is not None) and args.check is None:
        parser.error("--require-review and --environment need --check")
    if args.review and not args.repository:
        parser.error("--review needs --repository")
    root = args.changes
    try:
        # Do not silently skip an unreadable release directory.
        releases = []
        for directory in sorted((root / "released").iterdir()):
            if not directory.is_dir():
                continue
            require(not (directory / "release.json.tmp").exists(), "Interrupted release archive")
            try:
                doc = read(directory / "release.json")
            except FileNotFoundError:
                continue  # historical release without bindings
            require(doc["release"] == directory.name, "Release directory mismatch")
            releases.append(doc)
        report = trace(read(root / "deployments.json"), releases, datetime.now(timezone.utc),
                       args.max_age_seconds, [read(p) for p in args.review], args.repository)
        target = root / "delivery-trace.json"
        with tempfile.TemporaryDirectory(dir=root) as tmp:
            staged = Path(tmp) / target.name
            staged.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
            staged.replace(target)
        print(target)
        if args.check is not None:
            check(report, args.check, args.require_review, args.environment)
    except (ValueError, KeyError, TypeError, OSError, OverflowError) as exc:
        print("Delivery trace:", exc, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
