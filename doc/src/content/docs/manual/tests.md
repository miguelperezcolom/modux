---
title: Tests and scenarios
description: What modux tests by itself, how to describe the rest in plain words, and the report of what is checked
---

## What is generated

Every use case gets a unit test, and one more for each required field: a command without it is
rejected. Gateways and CRUD pages get theirs. They are regenerated with the code.

**Each rule of an aggregate is tried.** The validations of its fields and the invariants written as
comparisons get one test with values that keep them all, and one per rule with values that break only
that one, which also checks the message:

```java
@Test
void refuses_a_contact_needs_a_phone_or_an_email() { … }
```

modux looks for those values itself. When it cannot tell them (a rule in plain words, a format only your
pattern knows, an aggregate with money), it writes no test for that rule: say it with a scenario.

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

Each plain-text scenario becomes a test in the custom zone, `{service}-custom/src/test/java`:

- **It is red until it is written**, by you or by `mvn modux:ai-complete`. A pending test never passes.
- **It is yours.** It is created once and never overwritten. You may rename or move it: modux finds it
  by its `modux-scenario:` line.
- **If the text changes later, the generation says so** and leaves the test as it was.

`ai-complete` writes what the scenario says, runs it and tells which ones hold. When one does not,
it changes neither the code nor the test: one of the two is wrong, and that is for you to decide.

Say the values: "With the name Ana, it answers Hello, Ana!" can be checked; "it greets properly" cannot.

### Requirements

`requirementIds` says which [requirements](/manual/functional-analysis/) a scenario proves. They are proven
while all their scenarios pass.

### Given, when, then

A scenario can also name the elements it talks about, with example values. Use it instead of `text`, or
with it:

```yaml
    scenarios:
      - id: paid
        name: An open order is paid
        given:
          - {aggregateId: agg-order, values: {status: OPEN}}
        when: {orderId: "7"}
        then:
          - {eventId: ev-paid, values: {total: "10.00"}}
      - id: twice
        name: It is not paid twice
        given:
          - {eventId: ev-paid}
        then:
          - {invariantId: inv-paid-once}
```

- **`given`**: events that have happened (`eventId`) and how the aggregates are (`aggregateId`).
- **`when`**: values for the input of the use case.
- **`then`**: the events and aggregates it leaves, or the rule that refuses it (`invariantId`).
- **`result`**: values of what it answers.

In the editor, the elements are chosen from a list in the properties of the use case. The test receives
it in words: *Given Order: status = OPEN*, *When Pay: orderId = 7*…

Because they name the model, `mvn modux:validate` warns when a scenario gives a value to a field that no
longer exists or a value its enumeration does not have, and **Where it is used** shows the use cases
whose scenarios name an event or an aggregate.

## Executable mapping examples

For a use case built entirely from declarative `ApplyModelMapping` steps, supply a concrete
command and the answer you expect. For example, a greeting that takes a name can specify

```yaml
scenarios:
  - id: greet-ana
    name: Greet Ana by name
    when: {name: "Ana"}
    result: {message: "Hello, Ana!"}
```

With nonempty `when` and `result`, the generated JUnit test validates the command, calls
`handle` with the actual mappers and checks every named result field. Decimal amounts
compare by value. Supply all required inputs. Missing optional inputs are null. Use
strings, integers, decimals, booleans or ISO local dates, times and date-times.
This exercises the mapping logic directly. Test HTTP, role checks and persistence separately.

The test lives with generated code and changes on regeneration. If a custom test already
carries the same `modux-scenario:` marker, it retains ownership. Text, `given`, most `then` facts,
unknown fields, custom steps and unsupported examples still need a custom test.
When upgrading, review existing pending tests before removing any that you want to
replace with generated examples.

Aggregate checks now enforce required scalar fields on domain changes. `NotNull` rejects
null, `NotEmpty` also rejects empty text and `NotBlank` also rejects whitespace-only text.
Review callers and existing data that may supply missing values before deploying.

## Executable domain event examples

A use case with one unconditional `PublishDomainEvent` step can specify a single
`then` event instead of a return value. Use the event ID from the step and name
at least one field from its payload model.

```yaml
scenarios:
  - id: sent-once
    name: Publish one notice
    when: {recipient: "Ana", count: "3"}
    then:
      - eventId: sent
        values: {recipient: "Ana", count: "3"}
```

The generated test calls the real use case and captures the event at the Spring
Cloud Stream boundary. It checks the destination, event type, exactly one send and
all named payload values. It cannot establish broker delivery. Conditional sends,
integration publishers, multiple steps, combined result and event expectations,
and examples requiring stored state still need developer-owned tests.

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

## Require passing results in CI

```bash
mvn modux:generate
mvn modux:test-report -Dmodux.test.strict=true
```

By default the goal reports failing tests without failing Maven. Strict mode writes the
reports and then fails for failed, pending or skipped tests, a discovered service with
no tests, results older than service sources, or a declared scenario without a passing
test. Only a test of the service that runs the use case counts, as the modules of the
model say: the same mark in another service proves nothing. A compilation failure stops the build before reporting. For a release, generate
from the current model in a clean workspace and run the default clean test command.
Source timestamps alone cannot establish that the model was regenerated.
Use cases without scenarios remain visible in the report and do not block this gate.
