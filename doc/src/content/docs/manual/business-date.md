---
title: Business Date & Date Ranges
description: The day the business is on, per scope, and periods of days as one value
---

## The business date

Many businesses do not change day at midnight. A hotel's day closes when its night audit runs,
maybe at 3 a.m. A branch in another country changes day in its own time zone. Until then, "today"
for prices, arrivals and cut-offs is still the previous day. Modux generates that date, one per
[scope](/manual/scopes/).

It is used wherever the model says *today*:

| In the model | Reads |
|---|---|
| `systemValue: TODAY` or `BUSINESS_DATE` on an operation's input | The business date of the caller's scope |
| `systemValue: BUSINESS_NOW` | That date with the time of day in the scope's zone |
| `today` (or `businessDate`) in an invariant or a precondition | The same date: `pickUp >= today`, `arrival <= today` |
| `systemValue: NOW` | Still the clock: «recorded at» is a real instant |

A context whose model says one of those gets:

- `domain.shared.BusinessDate`: the domain's static access (`BusinessDate.today()`). A test installs
  a fixed date with `BusinessDate.use(() -> LocalDate.of(2027, 3, 1))`.
- `application.out.BusinessDates`: the port. `today(scope)`; `roll(scope)`, which the night audit
  (end of day) calls to move the scope to the next day; and `set(scope, date)` for a go-live or a
  correction.
- Its adapter over a `{context}_business_date` table, with one row per scope plus `*`, the default
  for scopes that have no row of their own. It is installed as the domain's calendar on start.
- `BusinessDateRolled(scope, from, to)`: a Spring application event published after a roll. An
  `@EventListener`, a scheduled job or a workflow start can follow the night audit with it.

Until a date is set, the business date is the server's date in the scope's zone:
`modux.business-date.zone.<scope>`, else `modux.business-date.zone`, else the server's zone. The
scope is the one the caller works in, from the [scope context](/manual/scopes/). Without one
(or for a caller who has selected none) it is the default `*`. To keep the dates somewhere else,
for example an external property system, declare a `@Primary` bean of `BusinessDates` in the
custom zone.

```java
// the end-of-day use case (custom zone)
var newDate = businessDates.roll(propertyCode);
```

## Date ranges

A field of type `dateRange` is a period of days, both ends included. An empty end is open (since
always, or for ever).

```yaml
models:
- id: model-tariff
  fields:
  - {name: vehicleClass, basicType: true, type: string}
  - {name: validity, label: Validity, basicType: true, type: dateRange}
```

For `validity` the generator writes:

- **Two date columns**, `col_validity_from` and `col_validity_to`. The forms, listings and APIs
  show them as `validityFrom` and `validityTo` ("Validity (from)", "Validity (to)").
- **One value on the aggregate**: `getValidity()` returns a `DateRange` with `contains(date)`,
  `overlaps(range)`, `covers(range)` and `days()`.
- **A check** that the range ends on or after it starts, on every create, update and operation.
- **An overlap query** on the repository port, `findOverlappingValidity(from, to)`: the rows whose
  validity shares at least one day with `[from, to]`. Either end may be open, on the rows and in
  the question. Rows outside the caller's scope are left out.

### No two may overlap

Write it as an invariant condition:

```yaml
aggregates:
- id: agg-tariff
  invariants:
  - name: OneTariffPerDay
    conditions:
    - expression: "validity does not overlap within vehicleClass"
      errorMessage: "Another tariff of this vehicle class covers some of those days"
```

The persistence adapter checks it before every save. Another row (not the one being saved) with
the same `within` fields, in the same scope, whose range shares a day with this one is refused
with 409 and the message. Without `within`, no two rows of the aggregate may overlap at all.
`must not overlap` and `no overlap` are accepted too.

Not covered yet: day-of-week masks, half-open (exclusive end) ranges, ranges inside child
collections, and database exclusion constraints. The check runs in the application, so give the
`within` columns an index when the table is large.
