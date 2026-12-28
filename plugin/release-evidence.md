# Bind a release to its approved changes

When CI knows which service versions it built and where they should go, pass a JSON file to the existing release goal. This is optional. Releases without bindings retain the previous archive format.

1. Generate the catalog and run `mvn modux:changes -Dmodux.changes.fail=false`. Review the changes since the previous baseline. Create and review records under the model's `changes/` directory. Each record must give a reason, approvers and the exact keys it accepts.
2. Prepare a [bindings file](src/test/resources/release/bindings.json) from the build. Use the full lowercase 40-character Git revision, modeled service IDs, exact environment names and the image versions the deployment collector reports. Prefer immutable digests. The release label can differ from each service version.
3. After the review, close the release once in the model project.

```sh
mvn modux:changes -Dmodux.changes.release=2026.12 \
  -Dmodux.changes.strict=true -Dmodux.changes.bindings=bindings.json
```

The goal writes [release.json](src/test/resources/release/release.json) beside the archived records in `changes/released/2026.12/`. Retain that directory with the release. The current change report resets when the baseline advances. The archive keeps the original keys, approver labels and rollout completeness for each target.

## Rules

- Use bindings only when closing a release with accepted changes. For the initial baseline, omit bindings.
- List each service and environment pair once. A record can apply to multiple targets. Each target must name one or more distinct filenames selected in the current report's `acceptedIn`. Every mandatory change must have a target. A record binds all the current changes it accepts to each listed target. Split the record if different changes require different targets.
- Use explicit strings in YAML. Quote numeric or boolean-looking reviewer labels and evidence references. Use distinct approver names, ideally the login names used in the review system. The bindings file cannot override them.
- Unknown services, unselected records, malformed bindings or missing mandatory coverage stop the release before the records move. The existing pending-change and strict rollout gates still apply.

## What this proves

The manifest records the build's intended targets and declarations from reviewed YAML. It does not authenticate reviewers, verify that a revision produced a given artifact, deploy anything or confirm a running version. Keep binding production and archive publication in trusted CI. Verify reviews against the same revision and compare against a fresh [runtime snapshot](../scripts/deployment-report.md) independently. A true `rolloutComplete` means all four rollout fields contain text. It makes no claim that the steps were executed.

## Interrupted archive

The goal stages the receipt before moving records. Only a completed archive publishes
`release.json`. A remaining `release.json.tmp` means the archive may be incomplete.
Stop the delivery job. Restore the change directory, baseline and schemas together from
the pre-release workspace and rerun the goal. Do not promote the temporary file manually.
