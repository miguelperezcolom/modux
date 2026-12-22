"""Counts the static-analysis findings on the generated examples, per tool and rule, and compares them
with the baseline (java/baseline.json): more than the baseline fails, fewer is reported so the baseline
can be lowered. Reads the reports the Maven plugins write in each module's target/ directory.

Usage: python3 -I baseline.py OUT BASELINE [--write]   (--write records the current counts)
"""
import json
import pathlib
import sys
import xml.etree.ElementTree as ET
from collections import Counter


GENERATED_BY_OTHERS = "/target/generated-sources/"  # protoc, annotation processors: not templates


def counts(out):
    found = Counter()
    where = {}
    for report in sorted(pathlib.Path(out).glob("*/out/*/**/target/spotbugsXml.xml")):
        for bug in ET.parse(report).getroot().iter("BugInstance"):
            key = "spotbugs:" + bug.get("type")
            found[key] += 1
            cls = bug.find("Class")
            where.setdefault(key, cls.get("classname") if cls is not None else str(report))
    for report in sorted(pathlib.Path(out).glob("*/out/*/**/target/checkstyle-result.xml")):
        for f in ET.parse(report).getroot().iter("file"):
            if GENERATED_BY_OTHERS in f.get("name"):
                continue
            for error in f.iter("error"):
                key = "checkstyle:" + error.get("source").rsplit(".", 1)[-1].removesuffix("Check")
                found[key] += 1
                where.setdefault(key, f.get("name").split("/src/main/java/")[-1] + ":" + error.get("line", "?"))
    for report in sorted(pathlib.Path(out).glob("reports/static/*.pmd.xml")):
        root = ET.parse(report).getroot()
        ns = root.tag[: root.tag.index("}") + 1] if root.tag.startswith("{") else ""
        for f in root.iter(ns + "file"):
            if GENERATED_BY_OTHERS in f.get("name"):
                continue
            for v in f.iter(ns + "violation"):
                key = "pmd:" + v.get("rule")
                found[key] += 1
                where.setdefault(key, f.get("name").split("/src/main/java/")[-1] + ":" + v.get("beginline", "?"))
    return found, where


def main():
    out, baseline_file = sys.argv[1], pathlib.Path(sys.argv[2])
    found, where = counts(out)
    if "--write" in sys.argv:
        baseline_file.write_text(json.dumps(dict(sorted(found.items())), indent=2) + "\n")
        print(f"baseline written: {sum(found.values())} findings, {len(found)} rules")
        return 0
    baseline = json.loads(baseline_file.read_text()) if baseline_file.exists() else {}
    worse, better = [], []
    for key in sorted(set(found) | set(baseline)):
        now, before = found.get(key, 0), baseline.get(key, 0)
        if now > before:
            worse.append(f"  {key}: {before} -> {now} (e.g. {where.get(key)})")
        elif now < before:
            better.append(f"  {key}: {before} -> {now}")
    print(f"{sum(found.values())} findings in {len(found)} rules (baseline {sum(baseline.values())})")
    if better:
        print("Fewer than the baseline: lower java/baseline.json (baseline.py OUT BASELINE --write)")
        print("\n".join(better))
    if worse:
        print("More than the baseline: a template made the generated code worse. Fix the template.")
        print("\n".join(worse))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
