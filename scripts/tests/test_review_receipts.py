"""Offline GitHub approval checks against synthetic release and REST exports."""
import io
import json
import runpy
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from unittest.mock import patch

SCRIPT = Path(__file__).parent.parent / "review-receipts.py"
URL = "https://api.github.com/repos/example/shop/pulls/42"
HEAD = "a" * 40


def review(rid, login="Alex", user_id=11, state="APPROVED", sha=HEAD):
    return {"id": rid, "pull_request_url": URL, "state": state, "commit_id": sha,
            "user": {"id": user_id, "type": "User", "login": login},
            "submitted_at": f"2025-01-02T03:04:{rid:02}Z", "body": "PRIVATE"}


class ReceiptsTest(unittest.TestCase):
    def setUp(self):
        self.pr = {"url": URL, "number": 42, "user": {"id": 1}, "head": {"sha": HEAD},
                   "base": {"repo": {"full_name": "Example/Shop"}}}
        self.change = {"record": "CHG-1.yaml", "key": "service Sales: removed",
                       "approvedBy": ["alex"], "rolloutComplete": True}
        self.release = {"schema": "modux.release/v1", "release": "r1", "revision": HEAD,
                        "targets": [{"serviceId": "sales", "environment": "PROD",
                                     "version": "1.3", "changes": [self.change]}]}

    def check_export(self, pages, *, count=None, valid=False, raw=None):
        output, errors = io.StringIO(), io.StringIO()
        with tempfile.TemporaryDirectory() as tmp:
            args = [str(SCRIPT), "--repository", "example/shop", "--number", "42",
                    "--review-count", str(count if count is not None else sum(map(len, pages)))]
            for name, data in [("pr", self.pr), ("release", self.release), ("reviews", pages)]:
                path = Path(tmp, name + ".json")
                path.write_text(raw if raw and name == "reviews" else json.dumps(data), encoding="utf-8")
                args.extend(["--" + name, str(path)])
            with patch.object(sys, "argv", args), redirect_stdout(output), redirect_stderr(errors):
                if valid:
                    runpy.run_path(str(SCRIPT), run_name="__main__")
                    return json.loads(output.getvalue())
                with self.assertRaises(SystemExit) as result:
                    runpy.run_path(str(SCRIPT), run_name="__main__")
                self.assertEqual(result.exception.code, 2)
                self.assertEqual(output.getvalue(), "")
                self.assertNotIn("PRIVATE", errors.getvalue())

    def test_receipt_only_includes_named_approvers_from_all_targets(self):
        self.release["targets"].append({"serviceId": "jobs", "environment": "PROD", "version": "1.3",
                                         "changes": [dict(self.change, key="jobs", approvedBy=["BO", "Alex"])]})
        pages = [[review(1, state="CHANGES_REQUESTED"), review(2, "Bo", 12)],
                 [review(3), review(4, state="COMMENTED"), review(5, "guest", 13)]]
        self.assertEqual(self.check_export(pages, valid=True), {
            "schema": "modux.review/v1", "release": "r1", "revision": HEAD,
            "repository": "example/shop", "pullRequest": 42,
            "reviews": [{"login": "alex", "reviewId": 3, "submittedAt": "2025-01-02T03:04:03Z"},
                        {"login": "bo", "reviewId": 2, "submittedAt": "2025-01-02T03:04:02Z"}]})

    def test_no_fallback_to_earlier_approvals_or_other_commits(self):
        for state in ("DISMISSED", "CHANGES_REQUESTED", "UNKNOWN"):
            self.check_export([[review(1)], [review(2, state=state)]])
        self.check_export([[review(1), review(2, sha="b" * 40)]])
        self.check_export([[review(1, sha="b" * 40)]])
        self.change["approvedBy"].append("bo")
        self.check_export([[review(1)]])

    def test_pr_scope_and_head_instead_of_merge_commit(self):
        self.check_export([[dict(review(1), pull_request_url=URL + "1")]])
        self.pr["base"]["repo"]["full_name"] = "elsewhere/shop"
        self.check_export([[review(1)]])
        self.pr["base"]["repo"]["full_name"] = "example/shop"
        self.pr.update(head={"sha": "c" * 40}, merge_commit_sha=HEAD)
        self.check_export([[review(1)]])

    def test_reject_incomplete_ambiguous_or_malformed_exports(self):
        self.check_export([[review(1)]], count=2)
        self.check_export([[review(1)], [review(1)]])
        self.check_export([[review(2)], [review(1)]])
        self.check_export([[review(1), dict(review(2), submitted_at=review(1)["submitted_at"])]])
        self.check_export([[dict(review(1), submitted_at="9999-12-01T04:05:06Z")]])
        self.check_export([[review(1)], []])
        self.check_export([review(1)], count=1)
        self.check_export([], count=1, raw='[[{"state":"APPROVED","state":"DISMISSED"}]]')
        self.change["approvedBy"] = []
        self.check_export([[review(1)]])

    def test_author_bots_and_ambiguous_identities_are_not_independent_approvers(self):
        self.check_export([[review(1, user_id=1)]])
        self.check_export([[dict(review(1), user={"login": "alex", "id": 11, "type": "Bot"})]])
        self.check_export([[review(1), review(2, user_id=22)]])
        self.check_export([[review(1), review(2, login="other", state="CHANGES_REQUESTED")]])
