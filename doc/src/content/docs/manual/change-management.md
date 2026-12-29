---
title: Change Management
description: What a change breaks, who it affects, who accepted it, and what went in each release
---

A change in the model reaches further than the model: a renamed field breaks whoever reads it. `mvn
modux:changes` says what changed since the last release and stops the build until somebody answers for
what breaks.

## The cycle

1. **Release** what is running, once, so that there is something to compare with:

   ```bash
   mvn modux:generate modux:changes -Dmodux.changes.release=1.0
   ```

2. **Change** the model, generate, and look:

   ```bash
   mvn modux:generate modux:changes
   ```

   ```
   BREAKING event BookingCreated: payload: field guest changed type string → integer — affects Billing (Team B)
   ```

   It fails while a change that breaks something is not accepted. If it was a mistake, undo it.

3. **Accept** what you meant to do. This starts the record with what is pending:

   ```bash
   mvn modux:changes -Dmodux.changes.record=guest-by-number
   ```

   ```yaml
   # changes/guest-by-number.yaml, next to the model
   title: "guest by number"
   why: "Guests are identified by their customer number"
   approvedBy: ["Team B"]
   accepts:
   - "event BookingCreated: payload: field guest changed type string → integer"
   ```

   It counts once it has a `why` and an `approvedBy`. A record accepts exactly the changes it lists: a
   later one needs its own.

4. **Release** the next version. Its records and its list of changes move to `changes/released/2.0/`.

### Require rollout readiness in CI

Enable the optional strict check on both the review build and the command that closes a version.

```bash
mvn modux:generate modux:changes -Dmodux.changes.strict=true
mvn modux:generate modux:changes -Dmodux.changes.strict=true -Dmodux.changes.release=2.0
```

By default, the existing reason and approval are enough. Strict mode also requires four nonblank
text fields on the **same approved record** for each `BREAKING` or `NEEDS_DEFAULT` change. For
example, the guest change above might include these fields alongside `why` and `approvedBy`.

```yaml
migration: Backfill customer numbers and reconcile unmatched guest records.
deployment: Deploy the dual reader in Billing before the Booking producer.
rollback: Switch the producer back to guest names and keep the dual reader.
verificationEvidence: "Staging replay report in evidence/guest-replay.md"
```

Use a reasoned explanation when a step does not apply. Reference actual test results without
including secrets or private data. The check verifies that these fields are present. Reviewers
must judge feasibility, verify the evidence and confirm approval. A safe addition and the initial
baseline need no plan.

The Markdown report shows a rollout table. The JSON report lists `rolloutIssues` and identifies
`missingRollout` fields per accepted change. With `-Dmodux.changes.fail=false`, an ordinary check
reports incomplete plans without blocking. A strict release always blocks before moving records
or changing the baseline. Successful releases archive the original YAML, `changes.md` and
`changes.json` together in the version directory. Use strict mode on the actual release command
even if an earlier review build already passed.

### From the editor

In IntelliJ, **Changes** in the toolbar of a view does the same: it generates, compares and shows what
breaks and for whom. Tick what you accept, say why and who agreed, and expand **Rollout plan**
to enter the four optional fields before accepting. If an accepted record lacks a field, edit the
named YAML file before closing the version. The toolbar follows the project's Maven configuration.
For a strict release, configure `strict` on the plugin or use the strict Maven command above. The project needs a `pom.xml` with the
`modux-maven-plugin`, as for **Run**.

### See it drawn in the pull request

`docs/changes.md` starts with a diagram of the change: the services that change, in the color of the
worst thing that happens to them, red arrows from whoever it breaks, and the calls and subscriptions
between services that are new or gone. The rest of the system is left out. GitHub and GitLab draw it.

To have it as a comment that is updated with every push, add this job to the repository of the model
(change `generated` if your system is written somewhere else):

```yaml
# .github/workflows/changes.yml
name: Changes
on: pull_request
jobs:
  changes:
    # a pull request from a fork cannot write comments
    if: github.event.pull_request.head.repo.full_name == github.repository
    runs-on: ubuntu-latest
    permissions:
      contents: read
      pull-requests: write
    steps:
      - uses: actions/checkout@v5
      - uses: actions/setup-java@v5
        with: { distribution: temurin, java-version: "21", cache: maven }
      - run: mvn -B modux:generate modux:changes -Dmodux.changes.fail=false
      - run: gh pr comment "$PR" --edit-last --create-if-none --body-file generated/docs/changes.md
        env:
          GH_TOKEN: ${{ github.token }}
          PR: ${{ github.event.pull_request.number }}
      - run: mvn -B modux:changes
```

The last step fails while somebody has to accept something. With no release to compare with, the
comment says so.

Commit `changes/` with the model. The record is in the same pull request as the change, so whoever
reviews one reviews the other. `approvedBy` says who agreed; the approval that git can prove is the
pull request's.

## What it compares

| Level | For example | Needs a record |
|---|---|---|
| `BREAKING` | an API, event or field removed or retyped; a new required field in a request; a role that may no longer call | yes |
| `NEEDS_DEFAULT` | a required field added to an aggregate that already has data | yes |
| `SAFE` | something added, an optional field | no |

Something withdrawn on [the day it was announced for](/manual/element-state/#the-day-it-is-withdrawn) is
`SAFE`. Bringing that day forward is `BREAKING`.

*Affects* lists the services and workflows of the model that use what changes, with the owner of each
service: who calls an API, and who listens to an event with a subscription, a projection, an
aggregation or an email. Consumers the model does not know are not there: a `—` is not a promise that nobody uses it.

### Command behavior

A command can stop emitting an event while another command keeps the same topic alive. This
counts as a breaking change. The report names the command and uses the event to find affected
consumers. The check compares the list of possible emissions in each catalog. It cannot detect
changes to the conditions under which a particular event is emitted.

For a fixed lifecycle, the report also compares the state field, initial state and transitions.
Changing a destination, removing a transition or changing its guard requires review. The first
matching guard wins, so the order matters within one command and source state. Reordering
unrelated transitions or editing their descriptions has no effect.

The first transition on an existing command restricts its allowed source states. That requires
review. Adding another source state to a command already limited to specific states is reported
as safe. Guards are compared as text after trimming outer whitespace. Even an equivalent rewrite
can require review. The check covers transitions in the catalog and cannot compare live code table
rows. Review data migration and recovery plans before approving a lifecycle change.

### Baseline

The release is `docs/catalog.baseline.json` in the generated system. Without that file, the
`docs/catalog.json` of the latest git tag is used. If you don't commit the generated system, keep that
file yourself.

:::note[AVRO events are stricter]
A release also copies the schemas of the AVRO events to `schemas/avro/`, next to the model. After that, a
schema that cannot read what the released one wrote is an error of the model that a record does not
lift: the messages already in the topic would be unreadable. Publish a new event instead.
:::

## In CI

```yaml
- run: mvn modux:generate modux:changes
```

## Trace a release into a running environment

A release closes a comparison. It does not show that a particular artifact is running.
Keep the change archive, the build's service-to-artifact mapping and a timestamped observation
from the environment. The join uses exact service IDs, environment labels and artifact versions.
It never uses a display name, the desired version or the latest release as a substitute.

### Bind decisions to artifacts

In a trusted build, write a bindings file outside the model. Use the actual source revision
and the version emitted by the build for each target. For example, a sales API and its background
worker can implement the same change with different versions.

```json
{
  "revision": "0123456789abcdef0123456789abcdef01234567",
  "targets": [
    {"serviceId":"sales","environment":"PROD","version":"1.3","records":["CHG-1.yaml"]},
    {"serviceId":"jobs","environment":"PROD","version":"2.1","records":["CHG-1.yaml"]}
  ]
}
```

```sh
mvn modux:changes -Dmodux.changes.strict=true \
  -Dmodux.changes.release=2026.12 -Dmodux.changes.bindings=bindings.json
```

Retain `changes/released/2026.12/release.json` alongside the accepted records.
Keep previous archives available. A legacy release without this file has no automatic attribution.
Use immutable artifact digests when available. A mutable tag can be reassigned without a visible
version change. The mapping is a build assertion, not a proof of artifact provenance.

### Reconcile after rollout and periodically

Use the scripts from your pinned Modux checkout. Set `changes` to the directory beside your model.
Collect a complete export using the [snapshot instructions](https://github.com/miguelperezcolom/modux/blob/main/scripts/deployment-report.md).
For example, after exporting a Kubernetes PodList, use the actual collection time in `OBSERVED_AT`.
Merge all monitored environments before publishing the snapshot. Run the following in a single
writer job with a private working directory.

```sh
set -eu
changes=.modux/changes
python3 scripts/deployment-report.py --mapping mapping.json --environment PROD \
  --observed-at "$OBSERVED_AT" < pods.json > "$changes/deployments.json.tmp"
mv "$changes/deployments.json.tmp" "$changes/deployments.json"
python3 scripts/delivery-trace.py --changes "$changes" --max-age-seconds 900 --check 2026.12
```

The last command atomically replaces `changes/delivery-trace.json` with the current comparison.
It exits unsuccessfully if the selected release is unknown, any bound target lacks a unique fresh
match, or any linked rollout plan is incomplete. For a staged rollout, add `--environment TEST` to check only that environment while retaining
the full report. An empty release or unbound environment fails the check. Omit `--check` to report without gating.
On malformed input it leaves the previous report untouched. Always check the exit code and timestamps.
Archive timestamped input and output artifacts in CI for a history of rollouts and rollbacks.
A snapshot cannot establish when a deployment happened or who executed it.

| Status | Meaning |
| --- | --- |
| UNKNOWN | No complete observation for this service and environment |
| STALE | Observation older than the limit (default 24 hours) |
| STOPPED | A fresh export explicitly reports zero running versions |
| MIXED | More than one version observed |
| DRIFT | One version observed, different from this release |
| AMBIGUOUS | Several archived releases bind the same observed version to this target |
| OBSERVED | Exactly one archived binding matches a fresh, single observed version |

After a rollback the earlier release can be OBSERVED while the newer one shows DRIFT.
This does not change either approval. In the editor, open the deployment matrix and search by
change record to inspect the revision, reviewers and observations for each affected service.

### Corroborate a recorded decision

`approvedBy` records what the model says. To require GitHub review evidence as well, generate
a fresh receipt with `scripts/review-receipts.py` from trusted PR and review exports for the
exact reviewed head. A different squash or merge commit will not match. The check currently
supports one pull request per release. Supply it to the same comparison job.

```sh
python3 scripts/delivery-trace.py --changes "$changes" --check 2026.12 \
  --max-age-seconds 900 --repository example/demo --review review.json --require-review
```

Repeat `--review` for other archived releases if needed. The stricter check requires the named
reviewers for that release and an observation at or after their reviews. A later observation
cannot prove that approval preceded the deployment. Code review and permission to deploy are
separate decisions. Keep environment approval and artifact integrity checks in your delivery
platform. These local reports are unsigned. Protect the inputs, the scripts and their provenance
in CI, restrict access to reviewer identities and use a fresh checkout for each job.

## See also

- [System Evolution](/manual/system-evolution/): migrations, API versions and event versions
- [ITIL change control](/manual/itil-change-control/) for environment decisions, activation, incidents and rollback.
