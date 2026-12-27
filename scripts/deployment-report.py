#!/usr/bin/env python3
"""Normalize one offline runtime snapshot for the Modux deployment matrix."""
import argparse
import datetime
import json
import re
import sys
from pathlib import Path


def required(obj, key):
    value = obj.get(key)
    if not isinstance(value, str) or not value.strip() or value != value.strip():
        raise ValueError(f"Expected a non-empty string for {key}")
    return value


def timestamp(text):
    instant = datetime.datetime.fromisoformat(text.removesuffix("Z") + ("+00:00" if text.endswith("Z") else ""))
    if instant.tzinfo is None or "T" not in text:
        raise ValueError("Observation time must include a time and UTC offset")
    return instant.astimezone(datetime.timezone.utc).isoformat().replace("+00:00", "Z")


def version(image):
    if not isinstance(image, str):
        return None
    if "@" in image:
        digest = image.rsplit("@", 1)[1]
        return digest if re.fullmatch(r"sha256:[0-9a-f]{64}", digest) else None
    _, separator, tag = image.rsplit("/", 1)[-1].partition(":")
    if separator and tag != "latest" and re.fullmatch(r"[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,127}", tag):
        return tag
    return None


def pod_versions(config, snapshot):
    data = json.loads(snapshot, object_pairs_hook=unique)
    if data.get("kind") not in ("PodList", "List") or not isinstance(data.get("items"), list):
        raise ValueError("Expected a Kubernetes PodList or List")
    if data.get("metadata", {}).get("continue"):
        raise ValueError("Paginated pod export is incomplete")
    namespace, label = required(config, "namespace"), required(config, "label")
    for pod in data["items"]:
        if pod.get("kind", "Pod") != "Pod":
            raise ValueError("Only pods are supported")
        meta, status = pod["metadata"], pod.get("status", {})
        if required(meta, "namespace") != namespace:
            continue
        workload = meta.get("labels", {}).get(label)
        if workload not in config["services"]:
            continue
        container = required(config["services"][workload], "container")
        # A pod is evidence of a serving replica only when both readiness checks pass.
        ready = any(c.get("type") == "Ready" and c.get("status") == "True"
                    for c in status.get("conditions", []))
        matches = [c for c in status.get("containerStatuses", []) if c.get("name") == container]
        if (not meta.get("deletionTimestamp") and ready and status.get("phase") == "Running"
                and len(matches) == 1 and matches[0].get("ready") is True
                and "running" in matches[0].get("state", {})):
            yield workload, version(matches[0].get("image"))
        else:
            yield workload, None


def compose_versions(config, snapshot):
    project = required(config, "project")
    try:
        rows = json.loads(snapshot, object_pairs_hook=unique)
    except json.JSONDecodeError:
        rows = [json.loads(line, object_pairs_hook=unique) for line in snapshot.splitlines() if line.strip()]
    if isinstance(rows, dict):
        rows = [rows]
    if not isinstance(rows, list) or not snapshot.strip():
        raise ValueError("Expected Compose ps JSON or JSON lines")
    for row in rows:
        if required(row, "Project") != project:
            continue
        workload = required(row, "Service")
        if row.get("State") == "exited":
            yield workload, ""
        elif row.get("State") == "running" and row.get("Health", "") in ("", "healthy"):
            yield workload, version(row.get("Image"))
        else:
            yield workload, None


def collect(config, environment, observed_at, snapshot):
    services = config["services"]
    if not isinstance(services, dict) or not services:
        raise ValueError("Expected a non-empty services mapping")
    reader = {"kubernetes": pod_versions, "compose": compose_versions}[config["format"]]
    observed = {name: set() for name in services}
    for workload, tag in reader(config, snapshot):
        if workload in observed:
            observed[workload].add(tag)
    deployments = []
    for name, mapping in services.items():
        if not name.strip():
            raise ValueError("Workload name is required")
        if reader is pod_versions:
            required(mapping, "container")
        row = {"serviceId": required(mapping, "serviceId"), "environment": environment}
        if "desired" in mapping:
            row["desired"] = required(mapping, "desired")
        tags = observed[name]
        # Never pass off a subset of a rollout as the complete version set.
        if tags and None not in tags:
            row.update(versions=sorted(tags - {""}), observedAt=observed_at)
        if "source" in config:
            row["source"] = required(config, "source")
        deployments.append(row)
    return deployments


def combine(previous, environment, rows):
    environments, deployments = previous["environments"], previous["deployments"]
    if not isinstance(environments, list) or not isinstance(deployments, list):
        raise ValueError("Expected environments and deployments arrays")
    if environment in environments:
        raise ValueError("Already collected this environment. Merge distinct environments only.")
    environments = sorted(environments + [environment])
    if len(set(environments)) != len(environments) or not all(e.strip() for e in environments):
        raise ValueError("Invalid environment list")
    seen = set()
    for index, row in enumerate(deployments + rows):
        key = required(row, "environment"), required(row, "serviceId")
        if key in seen or key[0] not in environments or (index < len(deployments) and key[0] == environment):
            raise ValueError("Duplicate or unknown service/environment pair")
        seen.add(key)
        if set(row) - {"serviceId", "environment", "desired", "versions", "observedAt", "source"}:
            raise ValueError("Unexpected deployment fields")
        for field in ("desired", "source"):
            if field in row:
                required(row, field)
        if "observedAt" in row and "versions" not in row:
            raise ValueError("Observation time without versions")
        if "versions" in row:
            tags = row["versions"]
            if not isinstance(tags, list) or not all(isinstance(t, str) and t.strip() for t in tags):
                raise ValueError("Invalid versions")
            timestamp(required(row, "observedAt"))
    return {"environments": environments, "deployments": sorted(deployments + rows,
            key=lambda row: (row["environment"], row["serviceId"]))}


def unique(pairs):
    obj = dict(pairs)
    if len(obj) != len(pairs):
        raise ValueError("Duplicate JSON key")
    return obj


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mapping", type=Path, required=True)
    parser.add_argument("--environment", required=True)
    parser.add_argument("--observed-at", required=True, help="ISO timestamp of the export, including UTC offset")
    parser.add_argument("--merge", type=Path, help="Previous report for other environments")
    args = parser.parse_args()
    try:
        config = json.loads(args.mapping.read_text(encoding="utf-8"), object_pairs_hook=unique)[args.environment]
        rows = collect(config, args.environment, timestamp(args.observed_at), sys.stdin.read())
        previous = (json.loads(args.merge.read_text(encoding="utf-8"), object_pairs_hook=unique)
                    if args.merge else {"environments": [], "deployments": []})
        print(json.dumps(combine(previous, args.environment, rows), indent=2))
    except (ValueError, KeyError, TypeError, AttributeError, OSError) as exc:
        parser.error(f"Invalid deployment input: {exc}")


if __name__ == "__main__":
    main()
