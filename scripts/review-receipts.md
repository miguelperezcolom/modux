# Check the reviewers named in a release

Use this optional, offline Python 3.10+ check to corroborate the `approvedBy` GitHub logins in a `modux.release/v1` file. It requires the exact reviewed pull request head SHA. A squash, merge or rebased commit has a different identity and needs separate provenance.

## Collect in trusted CI

Use the trusted project configuration for the repository, PR number and release file. Keep exports in a private temporary directory and discard them after the job. Give the job read access to pull requests only. Use a protected copy of the checker and avoid executing code from the PR under review.

The example uses [GitHub CLI pagination](https://cli.github.com/manual/gh_api), the [REST review list](https://docs.github.com/en/rest/pulls/reviews#list-reviews-for-a-pull-request) and an independent count from the [GraphQL pull request](https://docs.github.com/en/graphql/reference/pulls#pullrequest). It requires GitHub.com and a CLI with `--slurp`.

```bash
set -eu
umask 077
owner=example
repo=shop
number=42
release=modux/changes/released/r1/release.json
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
endpoint="repos/$owner/$repo/pulls/$number"
gh api --hostname github.com --paginate --slurp "$endpoint/reviews?per_page=100" > "$tmp/pages.json"
gh api --hostname github.com "$endpoint" > "$tmp/pr.json"
count=$(gh api --hostname github.com graphql -f owner="$owner" -f repo="$repo" -F number="$number" \
  -f query='query($owner:String!,$repo:String!,$number:Int!) {
    repository(owner:$owner, name:$repo) {
      pullRequest(number:$number) { reviews(first:1) { totalCount } }
    }
  }' --jq '.data.repository.pullRequest.reviews.totalCount')

python3 scripts/review-receipts.py --release "$release" --repository "$owner/$repo" \
  --number "$number" --pr "$tmp/pr.json" --reviews "$tmp/pages.json" \
  --review-count "$count" > "$tmp/receipt.json"
cat "$tmp/receipt.json"
```

Consume the new receipt only if this job succeeds. For example, archive it alongside the corresponding release in a restricted CI artifact. Never reuse an earlier run's output on failure. The check exits with status 2 and no JSON on failure.

## Interpret the evidence

A successful `modux.review/v1` receipt for a release with a single approver looks like this.

```json
{
  "schema": "modux.review/v1",
  "release": "r1",
  "revision": "0123456789abcdef0123456789abcdef01234567",
  "repository": "example/shop",
  "pullRequest": 42,
  "reviews": [
    {"login": "alex", "reviewId": 3, "submittedAt": "2025-01-02T03:04:03Z"}
  ]
}
```

- The checker matches the base repository, PR number, REST URLs and release revision. It uses all pages in chronological order and checks the independent review count. Missing decisions, ambiguous identities, duplicate IDs and conflicting order fail closed.
- For each named login across all targets, the last submitted decision must be an approval on the exact current head. Dismissals, change requests and approvals on another commit supersede earlier approvals. Comments and pending drafts have no decision weight. Two decisions from the same account within one second are ambiguous.
- Use bare logins, matched case insensitively. Only GitHub accounts of type `User` other than the PR author count. An account type cannot prove who operated it. The receipt excludes review bodies, other reviewers and unrelated PR metadata.
- This is evidence of code review at export time. Branch protection, unlisted reviewers, deployment authorization, artifact provenance, rollout completeness and runtime observations remain separate checks. In particular, a release with `rolloutComplete: false` can have a valid **code review** receipt.
- The files are unsigned. The reviewer check relies on trusted CI to bind the release to the checked-out revision and to provide complete, fresh exports from the same PR. The count catches dropped pages but cannot detect substitutions or a concurrent dismissal that leaves the count unchanged. Refresh the entire export after changes and enforce approval policies at the provider.

Run the synthetic tests with `python3 -B -m unittest discover -s scripts/tests`.
