# Follow a change to an observed version

Open **Deployment matrix** in the IDE and choose **Trace changes**. The editor reads two files relative to the model directory on each open. A CI job or an operator supplies both files. The editor never contacts a cluster, modifies a release or approves a change.

- `changes/deployments.json` contains the deployment snapshot used by the matrix.
- `changes/delivery-trace.json` is the optional `modux.delivery/v1` report for that snapshot. Without it, the matrix works as before.

Search for a change record such as `CHG-41`, a service ID, environment, release, version or commit. One row represents one change in one release for one service and environment. Use **Previous** and **Next** to page through 20 matches at a time. **Back to matrix** returns to the desired and observed versions.

Read the columns together:

1. Check the change record and exact change description.
2. Check the approvers recorded in the model and whether the rollout fields were completed. Expand the pull request, when present, for the reviewers, review IDs and timestamps for the entire release. An observation before a review is flagged even if the version matches.
3. Compare the release, version and full revision with the service, environment, version list, observation time and source.

The display reports evidence supplied by the files. It does not authenticate reviewers or prove which commit produced an image. Use immutable image references and independently controlled approval and collection workflows. A tag can move.

| Status | Meaning |
| --- | --- |
| OBSERVED | Exactly one observed version matches one release binding for this target. |
| AMBIGUOUS | More than one release binds this same version to this target. |
| DRIFT | One other version was observed. |
| MIXED | More than one version was observed. |
| STOPPED | The collector reported an empty version list. |
| UNKNOWN | No observation was supplied. |
| STALE | The observation exceeded the report's age limit. |

An observed release can differ from the current desired version. The matrix compares a snapshot to deployment intent. The trace compares that same snapshot to **each release**. Neither comparison is an authorization decision.

The editor checks observation times, versions and source against the open snapshot. A malformed report, a future report or a disagreement leaves the deployment matrix visible with a warning. Regenerate the report from the current snapshot and reopen the matrix. While the trace is open, a visible observation changes to STALE at expiry. Reopen to load newer files.
