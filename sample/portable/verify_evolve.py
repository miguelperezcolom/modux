"""Run Evolve against a disposable service with known answers on each portable runtime."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

from verify import HERE, PROFILES


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise AssertionError(f"Expected one occurrence of {old!r} in the fixture")
    return text.replace(old, new)


def example(profile):
    # These answers are independent of the mapping template and of the custom code.
    model = replace_once((HERE / "model-driven-store.yaml").read_text(), "java-quarkus", profile)
    model = replace_once(model, "  name: FormatItem\n", """  name: FormatItem
  scenarios:
  - id: empty-stock
    name: Keep zero and false
    when: {label: "Café", count: "0", active: "false"}
    result: {title: "Item: Café!", total: "0", enabled: "false"}
""")
    return replace_once(model, "  name: Greet\n", """  name: Greet
  scenarios:
  - id: named
    name: Greet by name
    when: {name: Ada}
    result: {message: Hello Ada}
""")


def prepare(profile, root, original, hooks, scenarios):
    shutil.copy(HERE / "pom.xml", root)
    model = root / "example/model-driven-store.yaml"
    model.parent.mkdir()
    model.write_text(original)
    version = os.getenv("MODUX_TEST_VERSION")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}" if version else "modux"
    seen = set()

    def maven(goal, option):
        return subprocess.run(
            ["mvn", "-B", "-ntp", "-N", f"{plugin}:{goal}", f"-Dmodux.modelPath={model}", option],
            cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=900)

    def evolve(level, expected, reason=None, *, expected_edit=None):
        owned = {path: path.read_bytes() for path in (model, *hooks) if path.exists()}
        if expected_edit:
            path, text = expected_edit
            owned[path] = text.encode()
        build = maven("evolve", f"-Dmodux.evolve.level={level}")
        try:
            for path, content in owned.items():
                if path.read_bytes() != content:
                    raise AssertionError(f"{profile}: Evolve modified {path.name}")
            report = json.loads((root / "target/modux-evolve.json").read_bytes())
            run_id = report["runId"]
            if not run_id or run_id in seen or report["level"] != level:
                raise AssertionError(("Stale or incorrect report", report))
            seen.add(run_id)
            steps = {step["name"]: step for step in report["steps"]}
            tests = steps["tests"]
            test_status = "FAILED" if expected == "FAILED" else "PASSED"
            changes = "BLOCKED" if expected == "BLOCKED" else "PASSED"
            if level == "LOCAL":
                test_status = changes = "SKIPPED"
            if test_status == "PASSED":
                rejected = scenarios if level == "CRITICAL" else 0
                reason = f"Passing HTTP scenarios: {scenarios}, invalid requests rejected: {rejected},"
            if (report["status"] != expected or build.returncode != (0 if expected == "PASSED" else 1)
                    or tests["status"] != test_status
                    or steps["changes"]["status"] != changes
                    or (reason and reason not in tests["detail"])):
                raise AssertionError(report)
        except Exception:
            print(build.stdout, flush=True)
            raise
        print(f'{profile} {level} {expected} {tests["detail"]}', flush=True)

    evolve("LOCAL", "PASSED")
    # Only the temporary fixture closes its own synthetic baseline.
    release = maven("changes", "-Dmodux.changes.release=synthetic-v1")
    if release.returncode:
        raise AssertionError(release.stdout)
    return model, evolve


def verify(profile, root):
    original = example(profile)
    filename, pending, code = PROFILES[profile]
    hook = root / "generated/demo/demo-custom" / ("rust" if profile == "rust-axum" else profile) / filename
    model, evolve = prepare(profile, root, original, [hook], 2)
    implementation = replace_once(hook.read_text(), pending, code)
    evolve("CRITICAL", "FAILED", "greet/named: Expected HTTP 200, received HTTP 501")
    hook.write_text(implementation)
    evolve("COORDINATED", "PASSED")

    # The next run must replace the passing report even though the hook still builds and returns HTTP 200.
    hook.write_text(replace_once(implementation, "Hello ", "Wrong "))
    evolve("COORDINATED", "FAILED", "greet/named: Unexpected HTTP response fields or values")
    hook.write_text(implementation)
    model.write_text(replace_once(original, "Item: {label}!", "Wrong: {label}!"))
    evolve("CRITICAL", "FAILED", "format/empty-stock: Unexpected HTTP response fields or values")
    # The tests use the updated path. They must pass, but cannot approve the contract change.
    model.write_text(replace_once(original, "restPath: /format", "restPath: /format-v2"))
    evolve("CRITICAL", "BLOCKED")
    if "/format-v2" not in (root / "generated/docs/changes.md").read_text():
        raise AssertionError(f"{profile}: the breaking route is missing from the change report")
    model.write_text(original)
    evolve("CRITICAL", "PASSED")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profiles", nargs="*", help=", ".join(PROFILES))
    args = parser.parse_args()
    for target in args.profiles or PROFILES:
        if target not in PROFILES:
            parser.error(f"unknown profile: {target}")
        with tempfile.TemporaryDirectory(prefix="portable evolve ") as work:
            verify(target, Path(work).resolve())
