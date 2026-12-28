"""Offline operational policy checks with a fixed clock and synthetic change evidence."""
from contextlib import redirect_stderr, redirect_stdout
import io
import json
from pathlib import Path
import runpy
import sys
import tempfile
import unittest
from unittest.mock import patch

SCRIPT = Path(__file__).resolve().parents[1] / "itil-check.py"
API = runpy.run_path(str(SCRIPT))
NOW = API["instant"]("2026-12-01T10:01:00Z")
REVISION = "0123456789abcdef0123456789abcdef01234567"


class PolicyTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.change = dict(record="CHG-1.yaml", key="api Sales: moved", approvedBy=["alex"], rolloutComplete=True)
        self.target = dict(serviceId="sales", environment="PROD", version="1.3", changes=[self.change])
        self.release = dict(schema="modux.release/v1", release="r1", revision=REVISION, targets=[self.target])
        self.row = dict(changeId="CHG-24", record="CHG-1.yaml", release="r1", revision=REVISION,
                        serviceId="sales", environment="PROD", version="1.3", type="NORMAL", risk="HIGH",
                        authorization=dict(decision="APPROVED", by="operator", at="2026-12-01T10:00:00Z",
                                           reference="CAB-13"), activation="ACTIVE", incidents=["INC-3"], review="PIR-1")
        self.policy = dict(schema="modux.itil/v1", changes=[self.row])
        self.obs = dict(serviceId="sales", environment="PROD", versions=["1.3"],
                        observedAt="2026-12-01T11:00:00+01:00", source="pods")
        self.snapshot = dict(environments=["PROD"], deployments=[self.obs])
        self.entry = dict(self.target, release="r1", revision=REVISION, status="OBSERVED", **self.obs)
        self.report = dict(schema="modux.delivery/v1", generatedAt="2026-12-01T10:00:30Z",
                           maxAgeSeconds=60, entries=[self.entry])

    def write(self, name, obj):
        path = self.root / name
        path.parent.mkdir(exist_ok=True, parents=True)
        path.write_text(json.dumps(obj), encoding="utf-8")

    def check(self, phase="verify", error=None, flags=()):
        self.write("released/r1/release.json", self.release)
        self.write("itil.json", self.policy)
        if phase == "verify":
            self.write("delivery-trace.json", self.report)
            self.write("deployments.json", self.snapshot)
        args = [str(SCRIPT), "--changes", str(self.root), "--phase", phase, "--release", "r1",
                "--environment", "PROD", *flags]
        output, errors = io.StringIO(), io.StringIO()
        with patch.object(sys, "argv", args), patch("time.time_ns", return_value=NOW), \
                redirect_stdout(output), redirect_stderr(errors):
            code = API["main"]()
        if error is not None:
            self.assertNotEqual(code, 0)
            self.assertIn(error, errors.getvalue())
            self.assertEqual("", output.getvalue())
        else:
            self.assertEqual(code, 0, errors.getvalue())
            self.assertIn("passed", output.getvalue())

    def test_preflight_accepts_one_binding_for_multiple_keys_and_checks_every_target(self):
        self.target["changes"].append(dict(self.change, key="api Sales: renamed"))
        self.release["targets"].append(dict(self.target, environment="DEV"))
        self.row.update(activation="PLANNED")
        self.check("preflight")
        self.assertFalse((self.root / "delivery-trace.json").exists())
        self.release["targets"].append(dict(self.target, serviceId="billing"))
        self.check("preflight", "Missing ITIL")
        self.policy["changes"].append(dict(self.row, serviceId="billing"))
        self.check("preflight")
        self.check("verify", "Missing trace")
        self.policy["changes"].append(self.row)
        self.check("preflight", "Duplicate ITIL")

    def test_code_approval_and_snapshot_do_not_authorize_operations(self):
        self.row["authorization"]["decision"] = "DENIED"
        self.check(error="authorization")
        del self.row["authorization"]
        self.check("preflight", "authorization")

    def test_approval_chronology(self):
        self.check()
        self.row["authorization"]["at"] = "2026-12-01T10:00:00.000000001Z"
        self.check(error="predates")
        self.row["authorization"]["at"] = "2026-12-01T10:01:01Z"
        self.check("preflight", "Future")
        self.row["authorization"]["at"] = "2026-12-01T10:00:00"
        self.check("preflight", "UTC")

    def test_risk_incident_and_post_implementation_review(self):
        self.row["type"] = "STANDARD"
        self.check("preflight", "low risk")
        self.row["risk"] = "LOW"
        self.check()
        self.row.update(type="EMERGENCY", incidents=[])
        del self.row["review"]
        self.check("preflight", "incident")
        self.row["incidents"] = ["INC-3"]
        self.check("preflight")
        self.check(error="review")
        self.row["review"] = "PIR-1"
        self.check()
        self.row["incidents"].append("INC-3")
        self.check(error="Repeated")

    def test_inactive_and_rollback_are_distinct(self):
        self.row["activation"] = "INACTIVE"
        self.check(error="Activation")
        self.check(flags=["--allow-inactive"])
        self.row["activation"] = "PLANNED"
        self.check(error="Activation", flags=["--allow-inactive"])
        self.row.update(activation="ROLLED_BACK", rollbackTo="r0")
        self.check("preflight", "rolled back")
        self.check(error="rolled back", flags=["--allow-inactive"])
        self.row["rollbackTo"] = "r1"
        self.check("preflight", "different rollback")

    def test_require_exact_target_and_complete_rollout(self):
        for field, value in (("revision", "b" * 40), ("serviceId", "other"), ("record", "CHG-2.yaml"),
                             ("version", "1.4"), ("release", "r2"), ("environment", "QA")):
            with patch.dict(self.row, {field: value}):
                self.check("preflight", "ITIL binding")
        self.change["rolloutComplete"] = False
        self.check("preflight", "Incomplete rollout")

    def test_recheck_ambiguity_even_when_newer_release_is_absent_from_trace(self):
        self.report["entries"].append(dict(self.entry, release="r0"))
        self.check(error="Ambiguous trace")
        self.report["entries"].pop()
        self.write("released/r0/release.json", dict(self.release, release="r0"))
        self.check("preflight", "Ambiguous archived")
        self.check(error="Ambiguous archived")

    @unittest.skipUnless((SCRIPT.parent / "delivery-trace.py").is_file(), "needs the delivery collector")
    def test_delivery_collector_contract(self):
        from datetime import datetime, timezone
        collector = runpy.run_path(str(SCRIPT.parent / "delivery-trace.py"))
        generated = datetime(2026, 12, 1, 10, 0, 30, tzinfo=timezone.utc)
        self.report = collector["trace"](self.snapshot, [self.release], generated, 60)
        self.check()
        self.obs["versions"] = ["2.0"]
        self.report = collector["trace"](self.snapshot, [self.release], generated, 60)
        self.assertEqual(self.report["entries"][0]["status"], "DRIFT")
        self.check(error="ITIL check failed")

    def test_report_and_snapshot_disagreements(self):
        for field, value in (("versions", []), ("versions", ["1.4", "1.3"]), ("source", "elsewhere"),
                             ("observedAt", "2026-12-01T10:00:01Z")):
            with patch.dict(self.obs, {field: value}):
                self.check(error="snapshot")
        for field, value in (("status", "DRIFT"), ("revision", "c" * 40), ("changes", []), ("version", "2")):
            with patch.dict(self.entry, {field: value}):
                self.check(error="ITIL check failed")
        self.snapshot["deployments"].append(self.obs)
        self.check(error="Invalid snapshot target")

    def test_local_and_report_freshness_limits(self):
        self.check(flags=["--max-age-seconds", "60"])
        self.check(error="Stale", flags=["--max-age-seconds", "59"])
        self.report["maxAgeSeconds"] = 59
        self.check(error="Stale")
        self.report["generatedAt"] = "2026-12-01T10:01:01Z"
        self.check(error="future trace")

    def test_duplicate_json_keys_and_interrupted_release(self):
        duplicate = self.root / "duplicate.json"
        duplicate.write_text('{"schema":"one","schema":"two"}', encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            API["read"](duplicate)
        self.write("released/r1/release.json.tmp", {})
        self.check("preflight", "Interrupted")
