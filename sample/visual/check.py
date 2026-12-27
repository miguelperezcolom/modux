"""Regenerate the four IntelliJ projects with one locally installed Modux build."""
import json
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory

from defusedxml import ElementTree as ET

HERE = Path(__file__).resolve().parent


def expect(actual, expected, label):
    if actual != expected:
        raise AssertionError(f"{label}: expected {expected!r}, got {actual!r}")


def generate(name, work, plugin):
    project = work / name
    # Model validation can write a schema alongside the input. Leave the originals alone.
    shutil.copytree(HERE / name / ".modux", project / ".modux",
                    ignore=shutil.ignore_patterns("model-driven-store-schema.json"))
    shutil.copy(HERE / name / "pom.xml", project)
    subprocess.run(["mvn", "-B", "-ntp", plugin + ":validate", plugin + ":generate"],
                   cwd=project, check=True)
    return project / "generated"


def exercise(service, required):
    subprocess.run(["mvn", "-B", "-ntp", "test"], cwd=service, check=True)
    passed = set()
    for report in service.glob("*/target/surefire-reports/TEST-*.xml"):
        for case in ET.parse(report, forbid_dtd=True).iter("testcase"):
            if not any(case.find(tag) is not None for tag in ("skipped", "failure", "error")):
                passed.add((case.attrib["classname"].split(".")[-1], case.attrib["name"]))
    missing = required - passed
    if missing:
        raise AssertionError(f"{service.name}: missing passing tests {sorted(missing)}")
    print(f"PASS {service.name}: {len(passed)} generated tests", flush=True)


def permissions(service):
    spec = json.loads((service / "openapi.json").read_text())
    operation = spec["paths"]["/v1/checkloanapproval"]["post"]
    expect(operation["security"], [{"gateway": []}], "operation security")
    expect(operation["x-modux-access"], dict(context="lending", permission="loans.approve",
                                              scopeField="branch"), "branch rule")
    for code in ("200", "401", "403"):
        if code not in operation["responses"]:
            raise AssertionError(f"missing response {code}")
    print("PASS permissions: protected operation and branch scope", flush=True)


def workflow(root):
    definition = json.loads((root / "workflows/LoanReview.workflow.json").read_text())
    form = json.loads((root / "forms/ReviewForm.form.json").read_text())
    steps = {step["name"]: step for step in definition["steps"]}
    review, approved, expired = (steps[name] for name in ("Review", "Approved", "Expired"))
    expect(review["type"], "USER_TASK", "human review")
    expect(review["assignment"]["candidateGroups"], ["Custodian"], "review group")
    expect(review["timeout"], "PT4H", "review deadline")
    expect(review["formId"], form["id"], "review form")
    expect([(f["id"], f["dataType"]) for f in form["fields"]], [("comment", "string")], "fields")
    expect(approved["preconditionStepIds"], [review["id"]], "ordinary successor")
    expect(review["onTimeoutStepId"], expired["id"], "timeout successor")
    expect(expired.get("preconditionStepIds", []), [], "no normal edge to expiry")
    expect(expired["preconditions"], [{"stepId": review["id"], "expression": "false"}],
           "timeout-only guard")
    for step, path in [(approved, "/v1/approveloan"), (expired, "/v1/expireloan")]:
        call = step["http"]
        expect((call["method"], call["connection"], call["path"]), ("POST", "lending", path), path)
    print("PASS tools: human task, deadline, form and distinct approval and expiry routes", flush=True)


def main():
    pom = ET.parse(HERE.parents[1] / "plugin/pom.xml", forbid_dtd=True)
    version = pom.findtext("{*}version")
    if not version:
        raise ValueError("Missing candidate Maven plugin version")
    plugin = f"io.mateu.modux:modux-maven-plugin:{version}"
    with TemporaryDirectory() as temp:
        work = Path(temp)
        exercise(generate("greetings", work, plugin) / "greetings", {
            ("GreetUseCaseTest", "the_form_reports_missing_inputs_before_calling_the_use_case"),
            ("GreetUseCaseTest", "rejects_a_command_without_name"),
        })
        exercise(generate("contacts", work, plugin) / "directory", {
            ("ContactTest", "refuses_email_is_not_an_e_mail_address"),
            ("ContactTest", "refuses_enter_a_phone_number_or_an_email_address"),
            ("ContactTest", "refuses_name_is_required"),
        })
        permissions(generate("branches", work, plugin) / "permissions")
        workflow(generate("tools", work, plugin) / "procesos")


if __name__ == "__main__":
    main()
