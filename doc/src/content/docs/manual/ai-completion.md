---
title: AI-Assisted Code Completion
description: Use Claude AI to generate proposals for the custom code that Modux cannot derive from the spec alone
---

The generator writes the structure of a system. The business rules are hooks in the custom zone: each one states what the model intends and fails until someone implements it. `mvn modux:ai-complete` implements them with your local AI command line.

```bash
mvn modux:generate
mvn modux:ai-complete
```

For each Spring Boot service with pending hooks, the goal:

1. Sends the command line those hooks and the generated contracts they may use (domain, outbound ports, the read side — read models and their queries —, commands, results and the use case itself, so a hook never repeats what the use case does after it).
2. Writes the answer, only inside `{service}-custom/src/main/java`.
3. Compiles the service. If it does not compile, it sends the errors back, up to three attempts.
4. If it never compiles, restores the hooks as they were and fails.
5. Writes the tests of the [scenarios](/manual/tests/) still pending, in `src/test/java`, runs them and says which hold.

A hook is pending while it still says so, so hooks already implemented are never touched and running the goal twice is harmless. The exception is a hook the **model changed under it**: when the service no longer compiles because a hook was written for an older contract (a call added before it now hands it the answer, say), the goal sends that hook too, marked as outdated with the compiler's errors, and asks for it to be adapted keeping its logic. Review the result before committing it: it compiles, but only you can tell whether it does what the business needs.

## Portable proposals

For [experimental service profiles](/manual/services/#generation-target), `mvn modux:ai-complete`
offers proposals for untouched hooks only. It sends the operation contract, intent and pristine
scaffold to the configured local command. It writes the response as plain text in
`{service}/.modux/proposals/{profile}/{Operation}.txt`. A proposal is never imported, compiled
or run by the goal. The goal skips existing proposals and hooks whose bytes differ from the
pristine scaffold. It uses no filenames supplied by the AI.

Each new proposal gets a companion `{Operation}.json` with its creation time, service, profile,
operation, intended hook path and SHA-256 fingerprints of the generated service model, operation
(including intent), scaffold and proposed text. The record contains no command arguments or source
text. JSON object key order is ignored. Array order and source bytes matter. The record helps
detect changes. It does not certify authorship, approval or correctness.

After regenerating from the current model, check the proposals in CI with

```bash
mvn modux:generate
mvn modux:ai-complete -Dmodux.ai.checkProposals=true
```

This second command requires at least one generated portable service and checks existing proposal pairs for each active profile. It invokes
no AI or build commands. A stale, edited, incomplete, unrecognized or orphaned pair fails the
check. A legacy text file without a companion record needs manual review. An untouched hook
without a proposal is allowed. Inactive profiles are checked when selected again. The comparison
uses the generated manifest, so changing only the YAML requires regeneration first. Even a change
to another operation in the same service prompts review.

Ordinary completion reports stale proposals and leaves both files alone. If the model or hook
changes while the local command runs, completion discards that answer. Review the proposal
against the current model, copy the approved code into the matching
`{service}-custom` hook, build and run the HTTP contract tests. Commit the reviewed hook as
developer-owned source. If the signature changes later, reconcile it manually against the
new scaffold. Archive or remove both proposal files after review and before asking for a replacement.

## Writing intents that work

The result is only as good as the model. State the rule and the outcome on the step's `intent`, and name where each value comes from. A field the model never explains, such as "who opened it", stays empty.

## Configuration

| Property | Default | |
|---|---|---|
| `modux.ai.command` | `claude -p --output-format text` | Reads the prompt on stdin and answers on stdout |
| `modux.ai.build` | `mvn -q compile -DskipTests` | How to check the result |
| `modux.ai.testBuild` | `mvn -q test-compile` | How to check the tests written from the scenarios |
| `modux.ai.test` | `mvn -q test -Dsurefire.failIfNoSpecifiedTests=false` | How to run them; `-Dtest=` is added |
| `modux.ai.timeoutMinutes` | `15` | For each call |
| `modux.outputPath` | The model's `outputPath` | |
