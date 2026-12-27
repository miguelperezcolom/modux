import json
import subprocess
import sys
import unittest
from pathlib import Path

from usage import decode, report


OFFER = dict(agentId="finder", apiId="api-booking-for-finder", operationId="findRoom", apiVersion="v2")
CONTRACT = dict(contractVersion=1, operations=[dict(**OFFER, decision="ALLOW")])
CALL = dict(**OFFER, contractVersion=1, inputTokens=500, outputTokens=100, modelVersion="example-1",
            invocationId="a"*32, workflowInstanceId="b"*32, traceId="c"*32)
RATES = {"example-1": {"input": "1.25", "output": "3.75"}}


def run_report(*calls):
    return report(CONTRACT, RATES, map(json.dumps, calls))


class UsageTest(unittest.TestCase):
    def test_delivery_retry_and_separate_billed_call(self):
        result = run_report(CALL, CALL, dict(CALL, invocationId="d"*32))
        self.assertEqual(len(result["calls"]), 2)
        self.assertEqual(result["estimatedTotalUSD"], "0.002")
        self.assertEqual(result["calls"][0]["traceId"], CALL["traceId"])

    def test_missing_pricing_is_visible(self):
        result = run_report(CALL, dict(CALL, modelVersion="other", invocationId="e"*32))
        self.assertIsNone(result["estimatedTotalUSD"])
        self.assertEqual(result["unpricedCalls"], 1)
        self.assertEqual(result["pricedSubtotalUSD"], "0.001")

    def test_untrusted_or_unmatched_metadata(self):
        for change in (dict(agentId="other"), dict(inputTokens=True), dict(outputTokens=-1),
                       dict(contractVersion=2), dict(apiVersion="v3"), dict(traceId="guest"),
                       dict(prompt="private"), dict(roles=[]), dict(modelVersion="")):
            with self.subTest(change=change), self.assertRaises(ValueError):
                run_report(dict(CALL, **change))
        with self.assertRaises(ValueError):
            run_report(CALL, dict(CALL, inputTokens=100))
        with self.assertRaises(ValueError):
            decode('{"inputTokens":0,"inputTokens":1}')

    def test_withheld_offer_cannot_receive_usage(self):
        denied = dict(contractVersion=1, operations=[dict(**OFFER, decision="RESTRICTED_SCHEMA")])
        with self.assertRaises(ValueError):
            report(denied, RATES, [json.dumps(CALL)])

    def test_cli_emits_no_partial_results_or_private_input(self):
        result = subprocess.run([sys.executable, "usage.py", "contract.example.json", "rates.example.json"],
                                cwd=Path(__file__).parent, capture_output=True, text=True,
                                input=json.dumps(CALL) + "\n" + json.dumps(dict(CALL, email="private")))
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(result.stdout, "")
        self.assertNotIn("private", result.stderr)
