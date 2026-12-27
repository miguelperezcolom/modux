"""Integration tests against local, synthetic runtime exports."""
import copy
import io
import json
import runpy
import sys
import tempfile
import unittest
from contextlib import redirect_stdout, redirect_stderr
from pathlib import Path
from unittest.mock import patch

HERE = Path(__file__).parent
FIXTURES = HERE / "runtime"
SCRIPT = HERE.parent / "deployment-report.py"
AT = "2026-12-01T10:00:00Z"


def report(env, export, at=AT, merge=None):
    args = [str(SCRIPT), "--mapping", str(FIXTURES / "mapping.json"),
            "--environment", env, "--observed-at", at]
    if merge:
        args += ["--merge", str(merge)]
    output = io.StringIO()
    with patch.object(sys, "argv", args), patch.object(sys, "stdin", io.StringIO(export)), \
            redirect_stdout(output), redirect_stderr(io.StringIO()):
        runpy.run_path(str(SCRIPT), run_name="__main__")
    return json.loads(output.getvalue())


class DeploymentReportTest(unittest.TestCase):
    def setUp(self):
        self.pods = json.loads((FIXTURES / "pods.json").read_text())
        self.compose = (FIXTURES / "compose.jsonl").read_text()

    def test_rollout(self):
        self.pods["items"].append(self.pods["items"][0])
        self.assertEqual(report("PROD", json.dumps(self.pods), "2026-12-01T11:00:00+01:00"), {
            "environments": ["PROD"], "deployments": [
                {"serviceId": "sales", "environment": "PROD", "desired": "1.3",
                 "versions": ["1.2", "1.3"], "observedAt": AT, "source": "delivery"}]})

    def test_incomplete_replica_snapshot_is_unknown(self):
        for change in ({"conditions": []}, {"phase": "Pending"}, {"containerStatuses": []}):
            pods = copy.deepcopy(self.pods)
            pods["items"][0]["status"].update(change)
            row = report("PROD", json.dumps(pods))["deployments"][0]
            self.assertNotIn("versions", row)
            self.assertNotIn("observedAt", row)

    def test_empty_list_is_unknown_and_paginated_export_fails(self):
        self.assertNotIn("versions", report("PROD", '{"kind":"List","items":[]}')["deployments"][0])
        self.pods["metadata"] = {"continue": "page-2"}
        with self.assertRaises(SystemExit):
            report("PROD", json.dumps(self.pods))

    def test_compose_arrays_and_lines(self):
        result = report("DEV", self.compose)
        self.assertEqual(result, report("DEV", json.dumps([json.loads(r) for r in self.compose.splitlines()])))
        billing, jobs, sales = result["deployments"]
        self.assertNotIn("versions", billing)
        self.assertEqual(jobs["versions"], [])
        self.assertEqual(jobs["observedAt"], AT)
        self.assertEqual(sales["versions"], ["1.3"])

    def test_unhealthy_or_unknown_tag(self):
        for replacement in ("unhealthy", "starting"):
            self.assertNotIn("versions", report("DEV", self.compose.replace("healthy", replacement))["deployments"][-1])
        for image in ("localhost:5000/sales", "sales:latest"):
            self.assertNotIn("versions", report("DEV", self.compose.replace("localhost:5000/sales:1.3", image))["deployments"][-1])

    def test_combine_distinct_environments(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "dev.json"
            path.write_text(json.dumps(report("DEV", self.compose)))
            result = report("PROD", json.dumps(self.pods), merge=path)
            self.assertEqual(result["environments"], ["DEV", "PROD"])
            self.assertEqual(len(result["deployments"]), 4)
            with self.assertRaises(SystemExit):
                report("DEV", self.compose, merge=path)

    def test_invalid_export_and_naive_time(self):
        for text, at in [("", AT), ("garbage", AT), (self.compose, "2026-12-01T10:00:00")]:
            with self.assertRaises(SystemExit):
                report("DEV", text, at)
