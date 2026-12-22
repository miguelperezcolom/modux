---
title: Tests and scenarios
description: What modux tests by itself, how to describe the rest in plain words, and the report of what is checked
---

## What is generated

Every use case gets a unit test, and one more for each required field: a command without it is
rejected. Aggregates, gateways and CRUD pages get theirs. They are regenerated with the code.

Those tests know the shape of the system, not what the business expects of it. That is said with
scenarios.

## Scenarios

A scenario is what a use case must do in one concrete case, in plain words. Write it in the
properties of the use case in the editor, or in the model:

```yaml
useCases:
  - id: uc-greet
    name: Greet
    scenarios:
      - id: with-name
        name: With a name
        text: With the name Ana, it answers "Hello, Ana!".
```

Each one becomes a test in the custom zone, `{service}-custom/src/test/java`:

- **It is red until it is written**, by you or by `mvn modux:ai-complete`. A pending test never passes.
- **It is yours.** It is created once and never overwritten. You may rename or move it: modux finds it
  by its `modux-scenario:` line.
- **If the text changes later, the generation says so** and leaves the test as it was.

`ai-complete` writes what the scenario says, runs it and tells which ones hold. When one does not,
it changes neither the code nor the test: one of the two is wrong, and that is for you to decide.

Say the values: "With the name Ana, it answers Hello, Ana!" can be checked; "it greets properly" cannot.

## The report

```bash
mvn modux:test-report
```

It runs the tests and writes `docs/tests.md` in the generated system: which use cases have a scenario
that passes, which have none, the tests of each service and its coverage. `docs/tests.html` is the
same as a page to publish, and `docs/tests-badge.svg` a badge for a README:

```markdown
[![tests](generated/docs/tests-badge.svg)](generated/docs/tests.md)
```

A covered line was run by some test; that does not mean a test checked it. The scenarios say that.

The raw results are in the usual formats, for any tool that reads them: JUnit XML in
`target/surefire-reports` and JaCoCo XML in `{service}-app/target/site/jacoco-aggregate`.
