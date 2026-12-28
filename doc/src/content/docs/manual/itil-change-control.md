---
title: ITIL change control
description: Link a planned change to environment authorization, runtime observations, activation, incidents and recovery.
---

A reviewer accepts a new sales API. The delivery team has permission to install it in test.
Production still runs the old API. Which of those facts should a release manager act on?

The optional Modux profile keeps the three decisions separate. It draws on the practices
described in the [ITIL overview from PeopleCert](https://www.peoplecert.org/help-and-support/faq-itil).
The fields and checks below are a Modux policy example, not certification criteria. Teams
that do not supply the profile can keep their existing change workflow.

## Decide what each record proves

| Question | Evidence | Limitation |
| --- | --- | --- |
| Who accepted the contract change? | Archived change record, optionally corroborated by a GitHub review receipt | Acceptance alone confers no permission to deploy |
| Who authorized this service version in this environment? | Decision from the organization's change system, with an authority and reference | The offline checker reads an assertion. It cannot authenticate the decision maker |
| Which version was running? | Complete timestamped deployment snapshot and release trace | A snapshot cannot establish the exact start of a rollout |
| Who can use it? | Activation state from the release owner or feature control system | A running process can still serve the old behavior |
| What went wrong and what restored service? | Incident, rollback target and follow-up review references | A link to an incident does not tell you if it is resolved |

Keep the ticket history and authority rules in your service management system. Export the
minimum identifiers into `changes/itil.json`. Use a trusted CI job to refresh that file, protect
the checker and archive the evidence for each decision. Never let a change author self-authorize
a deployment by editing an unsigned file. Enforce the actual permission in your delivery platform.

## 1. Classify the change

Consider reversibility, blast radius, how quickly an error will surface, and the business
consequence of a repeated write. A small code change that can double a payment may be high risk.

| Type | When to use it | Required decision in this profile |
| --- | --- | --- |
| STANDARD | A rehearsed, low-risk operation covered by a standing policy | LOW risk and a recorded policy decision with owner and reference |
| NORMAL | A planned change such as moving a consumer to a new contract | Explicit decision for the target. Apply the team's authority rules for LOW, MEDIUM or HIGH risk |
| EMERGENCY | An urgent correction to restore service | A recorded decision and incident reference. Verification also requires a post-implementation review reference |

## 2. Try a preflight without a deployment

Use a scratch directory with the [synthetic release archive](/itil/release.json) and
[example change profile](/itil/itil.json). The following commands run from the root of a
Modux checkout. They do not contact a ticket system or start any workloads.

```bash
changes=$(mktemp -d) &&
mkdir -p "$changes/released/r1" &&
cp doc/public/itil/release.json "$changes/released/r1/" &&
cp doc/public/itil/itil.json "$changes/" &&
python3 scripts/itil-check.py --changes "$changes" --release r1 \
  --environment PROD --phase preflight
```

Open the scratch copy at `$changes/itil.json`. Ticket `CHG-24` references the archived `CHG-1.yaml` for service `sales`,
version `1.3`, environment `PROD` and the full Git revision. The release archive records
`alex` as the reviewer. The environment decision names `operator` and records reference `CAB-13`.
These are synthetic labels. A successful preflight only means the supplied records satisfy
the local checks.

Change the decision in the scratch copy to `DENIED` and run the following check. The command
should fail even though the archive still contains an approver.

```bash
if python3 scripts/itil-check.py --changes "$changes" --release r1 --environment PROD --phase preflight
then
  echo "Unexpected acceptance"
else
  echo "Check the diagnostic for the denied decision"
fi
```

Remove the authorization object to represent a pending decision.
Restore the original profile before continuing. A decision for TEST cannot cover PROD.

## 3. Observe the rollout and record activation

For a real job use the model's changes directory and the actual archive from
[Change Management](/manual/change-management/). Include a profile entry for every distinct
record on each service and environment covered by the release. Source the decision from
the authorized system and use UTC timestamps ending in Z. Run preflight before deploying.
After rollout, refresh the snapshot and release trace. Update activation from the actual
control system. Use PLANNED before rollout, INACTIVE for an installed but disabled feature,
ACTIVE once enabled and ROLLED_BACK after a reversal.

```bash
# Replace both values with those for the actual rollout.
changes=modux/changes
release=2026.12
python3 scripts/delivery-trace.py --changes "$changes" --max-age-seconds 900 &&
python3 scripts/itil-check.py --changes "$changes" --release "$release" \
  --environment PROD --phase verify --max-age-seconds 900
```

The two sample files alone cannot pass verification. An observation must be fresh, unambiguous,
consistent with the deployment snapshot and no earlier than the decision. A later observation
does not prove when deployment began. Use `--allow-inactive` only when the explicit milestone is
installation behind a disabled feature. Repeat verification without that flag after activation.

In the editor, open **Changes** and expand the ITIL section. Search for the ticket, inspect
the target, decision reference and activation, then compare the reported observation with
the deployment matrix. If evidence is missing or stale, refresh the source reports before
drawing conclusions. The editor displays records and never approves or deploys a release.

## 4. Rehearse a reversal

Suppose version 1.3 is active but confirmations stall. Freeze further rollout, identify affected
requests and open `INC-3`. Preserve the original evidence. Check that the prior version can
read the current data and that replay cannot charge twice. If the authorized recovery plan
allows a return to release `r0`, restore it through the deployment platform and take a new
snapshot. Keep the original release identity on the failed change.

```json
{
  "activation": "ROLLED_BACK",
  "incidents": ["INC-3"],
  "rollbackTo": "r0",
  "review": "PIR-1"
}
```

Merge this fragment into the existing entry. Keep the rest of the profile intact. The original release should no longer pass verification.
Verify the restored version against its own evidence. Reconcile pending confirmations and
payments with the system of record before closing the incident. Document impact, discovery
time, recovery time and a regression test in the follow-up review. If the fault recurs, link
the incidents to a problem investigation in the service desk.
