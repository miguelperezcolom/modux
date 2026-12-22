"""Counts the static-analysis findings on the generated examples, per tool and rule, and compares them
with the baseline (java/baseline.json): more than the baseline fails, fewer is reported so the baseline
can be lowered. Reads the reports the Maven plugins write in each module's target/ directory.

Usage: python3 -I baseline.py OUT BASELINE [--write]   (--write records the current counts)
"""
import html
import json
import pathlib
import re
import sys
from collections import Counter


GENERATED_BY_OTHERS = "/target/generated-sources/"  # protoc, annotation processors: not templates

# The reports are flat machine output (no DTD, no entities but the five predefined ones), so they are read
# tag by tag instead of with an XML library: nothing in them is ever resolved or expanded.
TAG = re.compile(r"""<(/?)([A-Za-z_][\w:.-]*)((?:\s+[\w:.-]+\s*=\s*(?:"[^"]*"|'[^']*'))*)\s*(/?)>""")
ATTR = re.compile(r"""([\w:.-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")


def tags(report):
    """(closing, local name, attributes) for every tag of an XML report; a DTD is refused."""
    text = pathlib.Path(report).read_text(encoding="utf-8")
    if "<!DOCTYPE" in text or "<!ENTITY" in text:
        raise ValueError(f"{report}: unexpected DTD in a static-analysis report")
    for m in TAG.finditer(text):
        yield m.group(1) == "/", m.group(2).split(":")[-1], {k: html.unescape(d or q) for k, d, q in ATTR.findall(m.group(3))}


def counts(out):
    found = Counter()
    where = {}
    for report in sorted(pathlib.Path(out).glob("*/out/*/**/target/spotbugsXml.xml")):
        key = None
        for closing, name, attrs in tags(report):
            if name == "BugInstance" and not closing:
                key = "spotbugs:" + attrs["type"]
                found[key] += 1
            elif name == "BugInstance":
                key = None
            elif name == "Class" and not closing and key is not None:
                where.setdefault(key, attrs.get("classname", str(report)))
    for report in sorted(pathlib.Path(out).glob("*/out/*/**/target/checkstyle-result.xml")):
        for key, location in file_violations(report, "error", lambda a: "checkstyle:" + a["source"].rsplit(".", 1)[-1].removesuffix("Check"), "line"):
            found[key] += 1
            where.setdefault(key, location)
    for report in sorted(pathlib.Path(out).glob("reports/static/*.pmd.xml")):
        for key, location in file_violations(report, "violation", lambda a: "pmd:" + a["rule"], "beginline"):
            found[key] += 1
            where.setdefault(key, location)
    return found, where


def file_violations(report, element, key_of, line_attr):
    """(rule key, file:line) for each <element> inside a <file name=...> of a Checkstyle or PMD report."""
    current = None
    for closing, name, attrs in tags(report):
        if name == "file":
            current = None if closing else attrs.get("name", "")
        elif name == element and not closing and current is not None and GENERATED_BY_OTHERS not in current:
            yield key_of(attrs), current.split("/src/main/java/")[-1] + ":" + attrs.get(line_attr, "?")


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
