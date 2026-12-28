#!/usr/bin/env python3
"""Check all recorded release approvers against an offline GitHub.com pull request export."""

import argparse
import datetime
import json
import re
from pathlib import Path


def unique(pairs):
    obj = dict(pairs)
    if len(obj) != len(pairs):
        raise ValueError("Duplicate JSON key")
    return obj


def read(path):
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)


def text(value):
    if not isinstance(value, str) or not value or value != value.strip():
        raise ValueError("Expected nonempty text without surrounding whitespace")
    return value


def positive(value):
    if type(value) is not int or value < 1:
        raise ValueError("Expected a positive integer")
    return value


def nonempty(value):
    if not isinstance(value, list) or not value:
        raise ValueError("Expected a nonempty array")
    return value


def approvers(release):
    if release["schema"] != "modux.release/v1" or not re.fullmatch(r"[a-f0-9]{40}", release["revision"]):
        raise ValueError("Invalid release schema or revision")
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._-]*", release["release"]):
        raise ValueError("Invalid release label")
    names = set()
    seen, changes = set(), {}
    for target in nonempty(release["targets"]):
        pair = text(target["serviceId"]), text(target["environment"])
        if pair in seen:
            raise ValueError("Repeated release target")
        seen.add(pair)
        text(target["version"])
        keys = set()
        for change in nonempty(target["changes"]):
            record, key = text(change["record"]), text(change["key"])
            if not record.endswith(".yaml") or "/" in record or "\\" in record:
                raise ValueError("Invalid change record")
            if key in keys or changes.setdefault(key, change) != change:
                raise ValueError("Repeated or inconsistent change")
            keys.add(key)
            if type(change["rolloutComplete"]) is not bool:
                raise ValueError("Missing rollout status")
            for login in nonempty(change["approvedBy"]):
                if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_-]*", login):
                    raise ValueError("Use GitHub logins in approvedBy")
                names.add(login.lower())
    return names


def decisions(pages, count, url):
    """Retain the last submitted decision per login across the whole PR, before filtering by commit."""
    latest = {}
    seen = set()
    identities = {}
    now = datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None)
    previous = ""
    for page in nonempty(pages):
        for review in nonempty(page):
            rid = positive(review["id"])
            if rid in seen or text(review["pull_request_url"]).lower() != url:
                raise ValueError("Repeated review or unrelated pull request")
            seen.add(rid)
            state = review["state"]
            if state == "PENDING" and review.get("submitted_at") is None:
                continue
            if state not in ("APPROVED", "CHANGES_REQUESTED", "DISMISSED", "COMMENTED"):
                raise ValueError("Invalid review state")
            when = text(review["submitted_at"])
            if not re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z", when):
                raise ValueError("Expected GitHub UTC timestamp")
            if datetime.datetime.fromisoformat(when[:-1]) > now:
                raise ValueError("Future review timestamp")
            if when < previous:
                raise ValueError("Reviews must be in chronological order")
            previous = when
            if state == "COMMENTED":
                continue
            user = review["user"]
            login = text(user["login"]).lower()
            if not login.isascii() or identities.setdefault(positive(user["id"]), login) != login:
                raise ValueError("Ambiguous reviewer login")
            if not re.fullmatch(r"[a-f0-9]{40}", review["commit_id"]):
                raise ValueError("Invalid review revision")
            prior = latest.get(login)
            if prior and (prior["user"]["id"] != user["id"] or prior["submitted_at"] == when):
                raise ValueError("Ambiguous reviewer identity or decision order")
            latest[login] = review
    if len(seen) != positive(count):
        raise ValueError("Review count mismatch. Refresh all pages and the count together")
    return latest


def receipt(release, repository, number, pr, pages, count):
    names = approvers(release)
    if not re.fullmatch(r"[a-zA-Z0-9_-]+/[a-zA-Z0-9_][a-zA-Z0-9_.-]*", repository):
        raise ValueError("Expected owner/repository")
    url = f"https://api.github.com/repos/{repository.lower()}/pulls/{positive(number)}"
    if (text(pr["url"]).lower() != url or positive(pr["number"]) != number
            or text(pr["base"]["repo"]["full_name"]).lower() != repository.lower()
            or pr["head"]["sha"] != release["revision"]):
        raise ValueError("Expected pull request, base repository and release revision must match")
    author = positive(pr["user"]["id"])
    latest = decisions(pages, count, url)
    reviews = []
    for login in sorted(names):
        review = latest.get(login)
        if (not review or review["state"] != "APPROVED" or review["commit_id"] != release["revision"]
                or review["user"]["type"] != "User" or review["user"]["id"] == author):
            raise ValueError(f"No independent approval on this revision for {login}")
        reviews.append({"login": login, "reviewId": review["id"], "submittedAt": review["submitted_at"]})
    return {"schema": "modux.review/v1", "release": release["release"], "revision": release["revision"],
            "repository": repository, "pullRequest": number, "reviews": reviews}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release", required=True, type=Path)
    parser.add_argument("--repository", required=True, help="Expected owner/repository")
    parser.add_argument("--number", required=True, type=int, help="Expected pull request number")
    parser.add_argument("--pr", required=True, type=Path, help="REST pull request export")
    parser.add_argument("--reviews", required=True, type=Path, help="REST review pages from gh api --paginate --slurp")
    parser.add_argument("--review-count", required=True, type=int, help="Independent reviews.totalCount")
    args = parser.parse_args()
    try:
        result = receipt(read(args.release), args.repository, args.number, read(args.pr),
                         read(args.reviews), args.review_count)
    except ValueError as exc:
        parser.error(str(exc))
    except (OSError, KeyError, TypeError, RecursionError):
        parser.error("Incomplete or malformed input")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
