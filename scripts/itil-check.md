# Optional operational change checks

This ITIL-inspired profile implements one local policy. It makes no certification claim. Use it when operators need to check the operational decision for each target separately from a code review. No command in this guide deploys software or calls an external service.

## Keep the evidence with the model

Use Python 3.10+ and the standard library. Pass the directory that holds the change records, for example `modux/changes`. Preflight reads the two files below and checks other archived bindings for version reuse. A collision stops the check before deployment.

- `released/r1/release.json` contains the archived `modux.release/v1` bindings for the release.
- `itil.json` contains the operational evidence. One entry covers one record for one release, revision, service and environment. Several keys accepted in that record share its decision. If the record applies to a second service, add a second entry for that service. The same ticket ID can appear on both.

This synthetic `itil.json` illustrates the fields after activation.

```json
{
  "schema": "modux.itil/v1",
  "changes": [{
    "changeId": "CHG-24",
    "record": "CHG-1.yaml",
    "release": "r1",
    "revision": "0123456789abcdef0123456789abcdef01234567",
    "serviceId": "sales",
    "environment": "PROD",
    "version": "1.3",
    "type": "NORMAL",
    "risk": "HIGH",
    "authorization": {
      "decision": "APPROVED",
      "by": "operator",
      "at": "2026-12-01T10:00:00Z",
      "reference": "CAB-13"
    },
    "activation": "ACTIVE",
    "incidents": ["INC-3"],
    "review": "PIR-1"
  }]
}
```

Record an explicit **operational** decision and its reference. For a standing policy, use the policy owner and policy reference. Use UTC with a trailing `Z`. Missing authorization means pending. The recorded decision can be `APPROVED` or `DENIED`. Code approvers and PR receipts cannot fill this field.

## Before rollout

```sh
python3 scripts/itil-check.py --changes modux/changes --release r1 --environment PROD --phase preflight
```

The check requires every archived target in the selected environment to have a complete rollout plan and exact operational coverage, including matching revision and artifact version. It rejects missing, denied and future decisions and rolled-back changes. An additional ITIL row for an unbound target in the same release and environment fails the check. Input format and uniqueness checks apply to the entire policy file.

| Type | Risk | Additional evidence |
|---|---|---|
| STANDARD | LOW | Reference the standing policy. |
| NORMAL | LOW, MEDIUM or HIGH | Reference the operational decision. |
| EMERGENCY | LOW, MEDIUM or HIGH | Link at least one incident before rollout and record a post-implementation review reference before verification. |

Use an empty `incidents` array when there are no links. Links are unique ticket IDs and carry no resolution status. The `review` field is optional except for emergency verification.

## After rollout

Collect a fresh `deployments.json` and regenerate `delivery-trace.json` (`modux.delivery/v1`) under the same change directory. Update activation from `PLANNED` to `ACTIVE` only with evidence from the activation owner. Then run the second check.

```sh
python3 scripts/itil-check.py --changes modux/changes --release r1 --environment PROD \
  --phase verify --max-age-seconds 900
```

Verification repeats preflight. It compares each archived binding with the trace, requires `OBSERVED` and cross-checks the exact version, observation time and source against the snapshot. The observation must follow or coincide with authorization and precede or coincide with trace generation. Both timestamps must be fresh. The smaller of the report age limit and the local cap applies. The local cap defaults to 86,400 seconds and accepts 1 through 31,536,000. Reusing the version for another release of the same service and environment is ambiguous, including when a new release archive appeared after trace generation.

- For staged deployments behind a feature flag, use `INACTIVE` and explicitly pass `--allow-inactive` during verification. The flag never accepts `PLANNED` or `ROLLED_BACK`.
- After rollback, set `activation` to `ROLLED_BACK` and supply `rollbackTo` with a different release label. Omit that field for all other states. Refresh the snapshot and trace, then verify the restored release separately. A rollback reference alone cannot establish what is running.

A successful command exits with zero and reports the number of bindings and targets checked. A failure exits nonzero and reports the first failed condition to stderr. Keep the checker, clock, archives and exports under trusted CI controls. These files are unsigned. The checker cannot authenticate the decision maker, confirm the authority behind a reference, inspect feature flags or resolve external tickets. It verifies consistency of the supplied records at check time.

Run the offline tests with `python3 -B -m unittest discover -s scripts/tests`.
