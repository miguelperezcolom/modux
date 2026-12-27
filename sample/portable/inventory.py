"""Check the model inventory and emit a machine-readable report on stdout."""
import argparse
from collections import Counter, defaultdict
from difflib import unified_diff
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
SCHEMA = HERE.parents[1] / "editor/src/store/model-schema.json"
ROADMAP = HERE / "ROADMAP.md"
BASELINE = HERE / "inventory-baseline.json"


def coverage(roadmap, collections):
    section = roadmap.partition("## Coverage inventory")[2].partition("## Contracts")[0]
    rows = [line.strip("| ").split("|") for line in section.splitlines() if line.startswith("|")]
    owners, tests = {}, {}
    for row in rows[2:]:
        group, names, test = (cell.strip() for cell in row)
        if not group or not names or not test or group in owners:
            raise ValueError(f"Every workstream needs a unique name, collections and a test. Review {row}")
        owners[group] = sorted(names.split())
        tests[group] = test
    counts = Counter(name for names in owners.values() for name in names)
    missing = sorted(set(collections) - counts.keys())
    extra = sorted(counts.keys() - set(collections))
    duplicates = sorted(name for name, count in counts.items() if count > 1)
    if missing or extra or duplicates:
        raise ValueError(f"Review roadmap. Missing {missing}, unknown {extra}, repeated {duplicates}")
    return owners, tests


def compact(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def shape(node):
    """Normalize generated JSON Schema without dropping properties named 'description' or 'enum'."""
    if isinstance(node, bool):
        return node
    result = {}
    for key, value in node.items():
        if key in ("description", "title", "examples", "$comment"):
            continue
        if key in ("properties", "$defs", "patternProperties", "dependentSchemas"):
            value = {name: shape(child) for name, child in value.items()}
        elif key in ("enum", "required", "type") and isinstance(value, list):
            value = sorted(value, key=compact)
        elif key in ("items", "additionalProperties", "contains", "not", "if", "then", "else"):
            value = shape(value)
        elif key in ("allOf", "anyOf", "oneOf", "prefixItems"):
            value = [shape(child) for child in value]
        result[key] = value
    return result


def references(node):
    """Follow local definition edges, ignoring literal values in field constraints."""
    if isinstance(node, dict):
        for key, value in node.items():
            if key == "$ref":
                prefix = "#/$defs/"
                if not isinstance(value, str) or not value.startswith(prefix) or "/" in value[len(prefix):]:
                    raise ValueError(f"Unsupported reference {value!r}. Expected a local definition")
                yield value[len(prefix):].replace("~1", "/").replace("~0", "~")
            elif key in ("properties", "patternProperties", "dependentSchemas"):
                for child in value.values():
                    yield from references(child)
            elif key not in ("enum", "const", "default"):
                yield from references(value)
    elif isinstance(node, list):
        for child in node:
            yield from references(child)


def inventory(schema, roadmap):
    normalized = shape(schema)
    definitions = normalized["$defs"]
    owners, tests = coverage(roadmap, normalized["properties"])
    # A shared definition belongs to every referring workstream. Traverse cycles once per owner.
    groups = defaultdict(list)
    for group in sorted(owners):
        todo = {ref for name in owners[group] for ref in references(normalized["properties"][name])}
        seen = set()
        while todo:
            name = todo.pop()
            if name not in definitions:
                raise ValueError(f"Unknown definition {name} referenced by {group}")
            seen.add(name)
            groups[name].append(group)
            todo.update(set(references(definitions[name])) - seen)
    orphaned = sorted(definitions.keys() - groups.keys())
    if orphaned:
        raise ValueError(f"Definitions unreachable from any owned collection: {orphaned}")
    report = {
        "workstreams": owners,
        "acceptanceTests": tests,
        "definitionOwners": groups,
        "fields": {k: sorted(v["properties"]) for k, v in definitions.items()
                   if isinstance(v, dict) and "properties" in v},
        "enums": {k: v["enum"] for k, v in definitions.items() if isinstance(v, dict) and "enum" in v},
        "steps": schema["$defs"].get("UseCaseStepType", {}).get("enum", []),
        "definitionNames": sorted(definitions),
    }
    # Keep one field per line so a reviewer can see the exact changes in a pull request.
    rows = {"schema": {k: v for k, v in normalized.items() if k not in ("$defs", "properties")}}
    for group, names in owners.items():
        rows[f"workstream/{group}"] = {"collections": names, "test": tests[group]}
    for name, value in normalized["properties"].items():
        rows[f"collection/{name}"] = value
    for name, value in definitions.items():
        key = "definition/" + name.replace("~", "~0").replace("/", "~1")
        definition = dict(value) if isinstance(value, dict) else {"booleanSchema": value}
        fields = definition.pop("properties", {})
        rows[key] = {"owners": groups[name], "schema": definition}
        for field, spec in fields.items():
            rows[f"{key}/{field}"] = spec
    lines = [f"  {compact(key)}: {compact(value)}" for key, value in sorted(rows.items())]
    return report, "{\n" + ",\n".join(lines) + "\n}\n"


def main(args=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="Refresh the reviewed inventory baseline")
    options = parser.parse_args(args)
    try:
        report, snapshot = inventory(json.loads(SCHEMA.read_text(encoding="utf-8")), ROADMAP.read_text(encoding="utf-8"))
        if options.write:
            BASELINE.write_text(snapshot, encoding="utf-8")
        else:
            expected = BASELINE.read_text(encoding="utf-8")
            if expected != snapshot:
                sys.stderr.writelines(unified_diff(expected.splitlines(True), snapshot.splitlines(True),
                                                   fromfile=BASELINE.name, tofile="current model", n=1))
                raise ValueError("Review changed fields, enum values, owners and acceptance tests. "
                                 "Then run python3 sample/portable/inventory.py --write and commit the diff.")
        print(json.dumps(report, indent=2, sort_keys=True))
    except (OSError, ValueError, KeyError) as error:
        print(f"Inventory check failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
