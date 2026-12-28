#!/usr/bin/env python3
"""Check an optional operational change policy against archived bindings and offline evidence."""
import argparse
from datetime import datetime
import json
from pathlib import Path
import re
import sys
import time

NAME = r"[A-Za-z0-9][A-Za-z0-9._-]*"
BILLION = 1_000_000_000


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique(pairs):
    result = dict(pairs)
    require(len(result) == len(pairs), "Duplicate JSON property")
    return result


def read(path):
    require(not path.is_symlink() and path.is_file(), f"Missing or invalid {path.name}")
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)


def fields(obj, names, optional=""):
    keys = set(names.split())
    require(isinstance(obj, dict) and keys <= obj.keys() <= keys.union(optional.split()),
            f"Expected fields {names} (optional: {optional})")


def text(value):
    require(isinstance(value, str) and value and value.strip() == value, "Invalid text")
    return value


def array(values, empty=False):
    require(isinstance(values, list) and (empty or values), "Expected an array")
    return values


def strings(values, empty=False):
    items = [text(x) for x in array(values, empty)]
    require(len(set(items)) == len(items), "Repeated value")
    return items


def instant(value, utc=False):
    # Compare full export precision, even at the boundary of an authorization.
    match = re.fullmatch(r"([0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}(?::[0-9]{2})?)"
                         r"(?:\.([0-9]{1,9}))?(Z|[+-][0-9]{2}:[0-5][0-9])", text(value))
    require(match and (not utc or match[3] == "Z") and (not match[2] or len(match[1]) == 19),
            "Expected an ISO timestamp with UTC offset (Z for authorization)")
    stamp = datetime.fromisoformat(match[1] + match[3].replace("Z", "+00:00"))
    return int(stamp.timestamp()) * BILLION + int((match[2] or "").ljust(9, "0"))


def record(value):
    require(re.fullmatch(r"[^/\\]+\.yaml", text(value)), "Invalid record")
    return value


def pair(row):
    return text(row["serviceId"]), text(row["environment"])


def bindings(doc, release):
    fields(doc, "schema release revision targets")
    require(doc["schema"] == "modux.release/v1" and doc["release"] == release
            and re.fullmatch("[a-f0-9]{40}", text(doc["revision"])), "Wrong release or revision")
    targets, seen = {}, {}
    for target in array(doc["targets"]):
        fields(target, "serviceId environment version changes")
        key = pair(target)
        require(key not in targets, "Duplicate release target")
        text(target["version"])
        local = set()
        for change in array(target["changes"]):
            fields(change, "record key approvedBy rolloutComplete")
            record(change["record"])
            strings(change["approvedBy"])
            require(type(change["rolloutComplete"]) is bool, "Invalid rollout flag")
            name = text(change["key"])
            require(name not in local and seen.setdefault(name, change) == change, "Inconsistent change")
            local.add(name)
        targets[key] = target
    return targets


def policy_row(row):
    fields(row, "changeId record release revision serviceId environment version type risk activation incidents",
           "authorization rollbackTo review")
    for field in ("changeId", "version", "serviceId", "environment"):
        text(row[field])
    require(re.fullmatch(NAME, text(row["release"])) and re.fullmatch("[a-f0-9]{40}", text(row["revision"])),
            "Invalid ITIL release or revision")
    record(row["record"])
    strings(row["incidents"], empty=True)
    require(row["type"] in ("STANDARD", "NORMAL", "EMERGENCY"), "Invalid change type")
    require(row["risk"] in ("LOW", "MEDIUM", "HIGH"), "Invalid risk")
    require(row["type"] != "STANDARD" or row["risk"] == "LOW", "Standard changes require low risk")
    require(row["activation"] in ("PLANNED", "INACTIVE", "ACTIVE", "ROLLED_BACK"), "Invalid activation")
    require(("rollbackTo" in row) == (row["activation"] == "ROLLED_BACK"), "Inconsistent rollback")
    if "rollbackTo" in row:
        require(re.fullmatch(NAME, text(row["rollbackTo"])) and row["rollbackTo"] != row["release"],
                "Expected a different rollback release")
    if "review" in row:
        text(row["review"])
    if "authorization" in row:
        auth = row["authorization"]
        fields(auth, "decision by at reference")
        require(auth["decision"] in ("APPROVED", "DENIED"), "Invalid authorization")
        text(auth["by"])
        text(auth["reference"])
        instant(auth["at"], utc=True)


def preflight(policy, release, revision, targets, environment, now):
    fields(policy, "schema changes")
    require(policy["schema"] == "modux.itil/v1", "Expected modux.itil/v1")
    expected = set()
    for key, target in targets.items():
        for change in target["changes"]:
            require(change["rolloutComplete"], "Incomplete rollout record")
            expected.add((key, change["record"]))
    selected, seen = [], set()
    for row in array(policy["changes"]):
        policy_row(row)
        key = pair(row)
        binding = key, row["record"]
        identity = row["release"], row["revision"], binding
        require(identity not in seen, "Duplicate ITIL binding")
        seen.add(identity)
        if row["release"] != release or row["environment"] != environment:
            continue
        require(binding in expected and row["revision"] == revision and row["version"] == targets[key]["version"],
                "Unmatched ITIL binding")
        expected.remove(binding)
        auth = row.get("authorization")
        require(auth and auth["decision"] == "APPROVED", "Operational authorization missing or denied")
        require(instant(auth["at"], utc=True) <= now, "Future authorization")
        require(row["activation"] != "ROLLED_BACK", "Change rolled back")
        require(row["type"] != "EMERGENCY" or row["incidents"], "Emergency requires an incident")
        selected.append(row)
    require(not expected, "Missing ITIL binding")
    return selected


def archive(root, release):
    path = root / "released" / release
    require(not path.parent.is_symlink() and not path.is_symlink(), "Invalid release directory")
    require(not (path / "release.json.tmp").exists(), "Interrupted release archive")
    doc = read(path / "release.json")
    return doc["revision"], bindings(doc, release)


def check_unique(root, release, targets):
    # A later archive can make an otherwise fresh report ambiguous.
    for directory in (root / "released").iterdir():
        require(not directory.is_symlink(), "Invalid archive directory")
        if directory.name == release or not directory.is_dir():
            continue
        require(not (directory / "release.json.tmp").exists(), "Interrupted release archive")
        if not (directory / "release.json").exists():
            continue  # Historical releases without bindings.
        _, others = archive(root, directory.name)
        for key in targets.keys() & others.keys():
            require(targets[key]["version"] != others[key]["version"], "Ambiguous archived version")


def age(seconds):
    require(type(seconds) is int and 0 < seconds <= 31536000, "Invalid age limit")
    return seconds * BILLION


def verify(root, release, revision, environment, targets, rows, now, max_age, allow_inactive):
    report = read(root / "delivery-trace.json")
    snapshot = read(root / "deployments.json")
    fields(report, "schema generatedAt maxAgeSeconds entries")
    require(report["schema"] == "modux.delivery/v1", "Expected modux.delivery/v1")
    generated = instant(report["generatedAt"])
    cutoff = now - min(age(report["maxAgeSeconds"]), age(max_age))
    require(cutoff <= generated <= now, "Stale or future trace")
    fields(snapshot, "environments deployments")
    require(environment in strings(snapshot["environments"]), "Unknown snapshot environment")
    observations, matched = {}, set()
    for obs in array(snapshot["deployments"]):
        fields(obs, "serviceId environment", "desired source versions observedAt")
        key = pair(obs)
        require(key not in observations and key[1] in snapshot["environments"], "Invalid snapshot target")
        observations[key] = obs
    for entry in array(report["entries"]):
        fields(entry, "serviceId environment release revision version changes status",
               "versions observedAt source review")
        key = pair(entry)
        if entry["environment"] != environment:
            continue
        if entry["release"] != release:
            require(key not in targets or entry["version"] != targets[key]["version"], "Ambiguous trace")
            continue
        require(key in targets and key not in matched and entry["revision"] == revision
                and entry["version"] == targets[key]["version"] and entry["changes"] == targets[key]["changes"]
                and all(c["rolloutComplete"] is True for c in entry["changes"]), "Trace does not match archive")
        matched.add(key)
        obs = observations.get(key)
        require(obs and entry["status"] == "OBSERVED" and entry.get("versions") == [entry["version"]]
                and all(obs.get(k) == entry.get(k) for k in ("versions", "observedAt", "source")),
                "Expected a single observed version matching the snapshot")
        if "source" in obs or "source" in entry:
            text(entry["source"])
        require(cutoff <= instant(obs["observedAt"]) <= generated, "Stale or future observation")
    require(matched == targets.keys(), "Missing trace target")
    for row in rows:
        require(row["activation"] == "ACTIVE" or (allow_inactive and row["activation"] == "INACTIVE"),
                "Activation not confirmed")
        require(row["type"] != "EMERGENCY" or "review" in row, "Emergency requires a review")
        require(instant(row["authorization"]["at"], utc=True) <= instant(observations[pair(row)]["observedAt"]),
                "Observation predates authorization")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--changes", type=Path, required=True)
    parser.add_argument("--release", required=True)
    parser.add_argument("--environment", required=True)
    parser.add_argument("--phase", choices=("preflight", "verify"), required=True)
    parser.add_argument("--allow-inactive", action="store_true", help="Allow deployed but inactive changes at verify")
    parser.add_argument("--max-age-seconds", type=int, help="Local freshness cap for verify (default 86400)")
    args = parser.parse_args()
    if args.phase == "preflight" and (args.allow_inactive or args.max_age_seconds is not None):
        parser.error("--allow-inactive and --max-age-seconds apply to verify only")
    try:
        require(re.fullmatch(NAME, args.release), "Invalid release label")
        now = time.time_ns()
        revision, released = archive(args.changes, args.release)
        targets = {k: v for k, v in released.items() if k[1] == args.environment}
        require(targets, "No targets for this environment")
        rows = preflight(read(args.changes / "itil.json"), args.release, revision, targets, args.environment, now)
        check_unique(args.changes, args.release, targets)
        if args.phase == "verify":
            verify(args.changes, args.release, revision, args.environment, targets, rows, now,
                   86400 if args.max_age_seconds is None else args.max_age_seconds, args.allow_inactive)
    except (ValueError, KeyError, TypeError, OSError, OverflowError, RecursionError) as exc:
        print("ITIL check failed:", exc, file=sys.stderr)
        return 1
    print(f"ITIL {args.phase} passed (bindings: {len(rows)}, targets: {len(targets)})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
