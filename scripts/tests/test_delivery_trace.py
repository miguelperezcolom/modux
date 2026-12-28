from copy import deepcopy
from datetime import datetime, timezone
from pathlib import Path
import json
import runpy
import subprocess
import sys
import tempfile
import unittest

SCRIPTS = Path(__file__).resolve().parents[1]
SCRIPT = SCRIPTS / "delivery-trace.py"
API = runpy.run_path(str(SCRIPT))
NOW = datetime(2026, 12, 1, 10, tzinfo=timezone.utc)
CHANGE = {"record": "CHG-1.yaml", "key": "api Sales Sell: moved from POST /v1/sell to POST /v2/sell",
          "approvedBy": ["alex"], "rolloutComplete": True}
RELEASE = {"schema": "modux.release/v1", "release": "2026.12", "revision": "0123456789abcdef" * 2 + "01234567",
           "targets": [{"serviceId": "sales", "environment": "PROD", "version": "1.3", "changes": [CHANGE]}]}
REVIEW = {"schema": "modux.review/v1", "release": RELEASE["release"], "revision": RELEASE["revision"],
          "repository": "example/demo", "pullRequest": 14,
          "reviews": [{"login": "alex", "reviewId": 15, "submittedAt": "2026-12-01T09:00:00Z"}]}


class DeliveryTest(unittest.TestCase):
    def setUp(self):
        self.row = dict(serviceId="sales", environment="PROD", versions=["1.3"], desired="1.4",
                        observedAt="2026-12-01T10:59:00+01:00", source="pods")
        self.snapshot = dict(environments=["PROD", "TEST"], deployments=[self.row])

    def report(self, releases=None, reviews=()):
        return API["trace"](self.snapshot, releases or [RELEASE], NOW, 60, reviews, "example/demo")

    def status(self):
        return self.report()["entries"][0]["status"]

    def test_only_exact_fresh_target_counts(self):
        self.assertEqual(self.status(), "OBSERVED")
        for versions, status in [([], "STOPPED"), (["1.2", "1.3"], "MIXED"), (["1.4"], "DRIFT")]:
            self.row["versions"] = versions
            self.assertEqual(self.status(), status)
        self.row.update(versions=["1.3"], observedAt="2026-12-01T09:58:59.999999Z")
        self.assertEqual(self.status(), "STALE")
        self.row.update(observedAt="2026-12-01T10:00Z", environment="TEST")
        self.assertEqual(self.status(), "UNKNOWN")
        self.row.update(environment="PROD", serviceId="jobs")
        self.assertEqual(self.status(), "UNKNOWN")
        self.snapshot["deployments"] = [dict(serviceId="sales", environment="PROD", desired="1.3")]
        self.assertEqual(self.status(), "UNKNOWN")

    def test_reused_version_and_rollback(self):
        other = deepcopy(RELEASE)
        other.update(release="2027.01", revision="a" * 40)
        report = self.report([other, RELEASE])
        self.assertEqual([x["status"] for x in report["entries"]], ["AMBIGUOUS"] * 2)
        with self.assertRaises(ValueError):
            API["check"](report, "2026.12", False)
        other["targets"][0]["version"] = "2"
        report = self.report([other, RELEASE])
        self.assertEqual([x["status"] for x in report["entries"]], ["OBSERVED", "DRIFT"])
        API["check"](report, "2026.12", False)
        with self.assertRaises(ValueError):
            API["check"](report, "2027.01", False)

    def test_all_environments_and_rollout_required(self):
        doc = deepcopy(RELEASE)
        doc["targets"].append(dict(doc["targets"][0], environment="TEST"))
        with self.assertRaisesRegex(ValueError, "UNKNOWN"):
            API["check"](self.report([doc]), "2026.12", False)
        API["check"](self.report([doc]), "2026.12", False, "PROD")
        for environment in ("", "QA", "TEST"):
            with self.assertRaises(ValueError):
                API["check"](self.report([doc]), "2026.12", False, environment)
        doc["targets"][0]["changes"][0]["rolloutComplete"] = False
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            API["check"](self.report([doc]), "2026.12", False)

    def test_review_evidence(self):
        API["check"](self.report(reviews=[REVIEW]), "2026.12", True)
        with self.assertRaisesRegex(ValueError, "No review"):
            API["check"](self.report(), "2026.12", True)
        late = deepcopy(REVIEW)
        late["reviews"][0]["submittedAt"] = "2026-12-01T09:59:01Z"
        with self.assertRaisesRegex(ValueError, "predates"):
            API["check"](self.report(reviews=[late]), "2026.12", True)
        for override in [dict(repository="other/demo"), dict(revision="f" * 40), dict(release="other"),
                         dict(reviews=[]), dict(reviews=[dict(REVIEW["reviews"][0], login="other")])]:
            with self.assertRaises(ValueError):
                self.report(reviews=[dict(REVIEW, **override)])

    def test_bad_evidence(self):
        for override in [dict(observedAt="2026-12-01T10:00:01Z"), dict(versions=["v", "v"]),
                         dict(observedAt="2026-12-01"), dict(source=" "), dict(extra=True)]:
            self.snapshot["deployments"] = [dict(self.row, **override)]
            with self.assertRaises(ValueError):
                self.report()
        self.snapshot["deployments"] = [self.row, self.row]
        with self.assertRaises(ValueError):
            self.report()

    def test_runtime_export_and_atomic_refresh(self):
        fixtures = SCRIPTS / "tests/runtime"
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            archive = root / "released/2026.12"
            archive.mkdir(parents=True)
            (archive / "release.json").write_text(json.dumps(RELEASE))
            cmd = [sys.executable, SCRIPT, "--changes", root, "--check", "2026.12"]
            pods = (fixtures / "pods.json").read_bytes()
            snapshot = subprocess.check_output([sys.executable, SCRIPTS / "deployment-report.py",
                "--mapping", fixtures / "mapping.json", "--environment", "PROD",
                "--observed-at", datetime.now(timezone.utc).isoformat()], input=pods)
            (root / "deployments.json").write_bytes(snapshot)
            self.assertNotEqual(subprocess.run(cmd, capture_output=True).returncode, 0)
            empty = subprocess.run(cmd[:-1] + [""], capture_output=True)
            self.assertNotEqual(empty.returncode, 0)
            self.assertIn(b"Unknown release", empty.stderr)
            report = root / "delivery-trace.json"
            original = report.read_bytes()
            self.assertEqual(json.loads(original)["entries"][0]["status"], "MIXED")
            staged = archive / "release.json.tmp"
            (archive / "release.json").rename(staged)
            interrupted = subprocess.run(cmd[:-2], capture_output=True)
            self.assertNotEqual(interrupted.returncode, 0)
            self.assertIn(b"Interrupted release archive", interrupted.stderr)
            self.assertEqual(report.read_bytes(), original)
            staged.unlink()
            (archive / "release.json").write_text('{"release":"bad","release":"bad"}')
            self.assertNotEqual(subprocess.run(cmd, capture_output=True).returncode, 0)
            self.assertEqual(report.read_bytes(), original)
