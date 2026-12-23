---
title: Scheduled Triggers
description: Cron-based tasks in Modux
---

A **Scheduled Trigger** defines a task that runs automatically on a schedule, like a cron job. Use them for recurring background work: sending reminders, expiring stale records, generating reports, cleaning up data.

## Creating a scheduled trigger

Add `modux/scheduledTriggers/{id}.yaml` and list the id in its bounded context's `scheduledTriggerIds`. The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

Or on the [context map](/manual/graphical-editor/): drag **Trigger programado** from
the palette onto a bounded context (it starts with a daily cron), then **drag the
trigger's handle onto the use case or policy it fires** — an amber dashed edge
labelled with the cron shows the wiring at the detail level. Supr on the edge
unpoints it, Supr on the chip deletes the trigger; both undoable.

## Configuration

| Field | Description |
|---|---|
| **Name** | Trigger name (PascalCase, e.g. `ExpireBookingsTrigger`) |
| **Cron expression** | A cron of six fields (e.g. `0 0 0 * * *` for daily at midnight) |
| **Description** | What this trigger does |
| **Use case** (`useCaseId`) | What it runs. It carries no input: every field of the command is empty |
| **Time zone** (`timezone`) | The zone of the cron; without it, the server's |
| **Per scope** (`perScope`) | One run for each [scope](/manual/scopes/), working in it |
| **After** (`after`) | `BUSINESS_DATE_ROLLED`: it runs when a day is closed, not at a time |

The model also accepts a maximum time, retries, a misfire policy and a lock. Nothing is generated from them
yet, so **with several instances of the service, each one runs it**.

## Cron expression format

Six fields, as Spring reads them:

```
┌─────────── second (0–59)
│ ┌─────────── minute (0–59)
│ │ ┌─────────── hour (0–23)
│ │ │ ┌─────────── day of month (1–31)
│ │ │ │ ┌─────────── month (1–12)
│ │ │ │ │ ┌─────────── day of week (0–7, 0 and 7 = Sunday)
│ │ │ │ │ │
* * * * * *
```

| Expression | Meaning |
|---|---|
| `0 0 * * * *` | Every hour |
| `0 0 9 * * 1-5` | Every weekday at 9:00 |
| `0 0 0 1 * *` | First day of every month at midnight |
| `0 */15 * * * *` | Every 15 minutes |

One of five fields is an error when the model is validated: the service would not start.

## Once for each scope

```yaml
projects:
- scope: {field: "branchId", label: "Branch", globalAggregateIds: ["agg-branch"],
          values: {aggregateId: "agg-branch", field: "code"}}     # the rows that say which there are
scheduledTriggers:
- {id: "st-night", name: "NightAudit", cronExpression: "0 0 3 * * *", useCaseId: "uc-audit", perScope: true}
- {id: "st-release", name: "ReleaseHeld", after: "BUSINESS_DATE_ROLLED", useCaseId: "uc-release"}
```

- Each run works in one scope: it reads and writes only its rows, and *today* is its business date.
- One that fails is logged, and the rest go on.
- The list comes from `scope.values`, when that aggregate is in the same context; otherwise, from
  `modux.scope.values` (`MAD,BCN,VLC`). An empty list is an error in the log, not a silent run for nobody.
- **After `BUSINESS_DATE_ROLLED`**, it runs for the scope whose [day](/manual/business-date/) was closed, once
  the new date is stored. If closing it is undone, it does not run. When the default date moves, it runs for
  every scope without a date of its own. In a context without scopes, it runs once.
- It is not kept anywhere: if the service stops right after a day is closed, that run is lost.

## What gets generated

For an `ExpireBookings` trigger, `infra/in/scheduler/ExpireBookingsScheduler.java`: it runs the use case as the
system user, and its cron can be changed with the variable `EXPIREBOOKINGS_CRON`. What it does is in the
[use case](/manual/use-cases/).

## Next steps

- Emit [Domain Events](/manual/domain-events/) from a scheduled trigger to notify other parts of the system
- Use [Sagas](/manual/sagas/) for multi-step scheduled workflows
