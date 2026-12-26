"""Reconcile the roadmap with the editor schema. Emit the full inventory for release-to-release diffs."""
from collections import Counter
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
schema = json.loads((HERE.parents[1] / "editor/src/store/model-schema.json").read_text())
table = (HERE / "ROADMAP.md").read_text().split("## Coverage inventory", 1)[1].split("## Contracts", 1)[0]
rows = [line.split("|")[1:4] for line in table.splitlines() if line.startswith("| ")][2:]
owners = {group.strip(): names.split() for group, names, _ in rows}
counts = Counter(name for names in owners.values() for name in names)
missing = set(schema["properties"]) - counts.keys()
extra = counts.keys() - set(schema["properties"])
duplicates = sorted(name for name, count in counts.items() if count > 1)
if missing or extra or duplicates:
    sys.exit(f"Review roadmap. Missing {sorted(missing)}, unknown {sorted(extra)}, repeated {duplicates}")
definitions = schema["$defs"]
print(json.dumps({
    "workstreams": owners,
    "fields": {k: sorted(v["properties"]) for k, v in definitions.items() if "properties" in v},
    "enums": {k: v["enum"] for k, v in definitions.items() if "enum" in v},
    "steps": definitions["UseCaseStepType"]["enum"],
    "definitionNames": sorted(definitions),
}, indent=2, sort_keys=True))
