"""Offline cost estimates for trusted, explicitly attributed model calls. Python 3.10+."""
import argparse
import json
import re
import sys
from decimal import Decimal
from pathlib import Path

IDENTITY = ("agentId", "apiId", "operationId", "apiVersion")
TRACE = ("invocationId", "workflowInstanceId", "traceId")
COUNTS = ("inputTokens", "outputTokens")
FIELDS = {*IDENTITY, *TRACE, *COUNTS, "contractVersion", "modelVersion"}


def unique(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate key")
        result[key] = value
    return result


def decode(raw):
    return json.loads(raw, object_pairs_hook=unique)


def price(rate):
    if not isinstance(rate, str) or not re.fullmatch(r"[0-9]{1,6}(?:\.[0-9]{1,9})?", rate):
        raise ValueError("invalid USD rate")
    return Decimal(rate)


def report(contract, rates, lines):
    if type(contract["contractVersion"]) is not int or contract["contractVersion"] != 1:
        raise ValueError("unknown contract")
    allowed = set()
    for row in contract["operations"]:
        if row["decision"] == "ALLOW":
            key = tuple(row[k] for k in IDENTITY)
            if key in allowed:
                raise ValueError("ambiguous attribution")
            allowed.add(key)
    prices = {model: (price(pair["input"]), price(pair["output"])) for model, pair in rates.items()}
    seen = {}
    for line in lines:
        call = decode(line)
        if set(call) != FIELDS or type(call["contractVersion"]) is not int or call["contractVersion"] != 1:
            raise ValueError("unexpected envelope")
        if tuple(call[key] for key in IDENTITY) not in allowed:
            raise ValueError("unapproved attribution")
        if any(not isinstance(call[k], str) or not re.fullmatch(r"[0-9a-f]{32}", call[k])
               or call[k] == "0" * 32 for k in TRACE):
            raise ValueError("opaque ids required")
        if any(type(call[k]) is not int or not 0 <= call[k] <= 10**10 for k in COUNTS):
            raise ValueError("invalid token count")
        model = call["modelVersion"]
        if not isinstance(model, str) or not re.fullmatch(r"[A-Za-z0-9._:/-]{1,128}", model):
            raise ValueError("invalid model")
        previous = seen.setdefault(call["invocationId"], call)
        if previous != call:
            raise ValueError("conflicting receipt")
    rows = []
    total = Decimal(0)
    missing = 0
    for call in seen.values():
        rate = prices.get(call["modelVersion"])
        estimate = None
        if rate is None:
            missing += 1
        else:
            amount = (call["inputTokens"] * rate[0] + call["outputTokens"] * rate[1]) / 10**6
            total += amount
            estimate = format(amount, "f")
        rows.append({**call, "estimatedCostUSD": estimate})
    return {"calls": rows, "unpricedCalls": missing, "pricedSubtotalUSD": format(total, "f"),
            "estimatedTotalUSD": None if missing else format(total, "f")}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("contract", type=Path)
    parser.add_argument("rates", type=Path)
    args = parser.parse_args()
    try:
        result = report(decode(args.contract.read_bytes()), decode(args.rates.read_bytes()), sys.stdin)
    except (OSError, ValueError, TypeError, KeyError, AttributeError, RecursionError):
        sys.exit("Invalid contract, rate card or attribution. No report emitted.")
    print(json.dumps(result, sort_keys=True))


if __name__ == "__main__":
    main()
