---
title: Feature Switches
description: Functions, parameters and settings that the business sets per level (global, group, unit, user), read by rules and forms
---

Some behaviour depends on configuration that the business changes without a release: *ask for a
deposit*, *the longest loan in days*, *kiosk or desk checkout*. A **feature switch** declares one.
Its value is set on a settings screen, per level, and rules and forms read the caller's value.

## Declaring them

`featureSwitches/{id}.yaml`, one per switch, owned by the bounded context whose rules read it:

```yaml
featureSwitches:
- {id: fs-deposits, name: deposits, boundedContextId: bc-lending, type: bool, defaultValue: "false",
   category: Lending, description: Ask for a deposit on every loan}
- {id: fs-max-days, name: maxLoanDays, boundedContextId: bc-lending, type: integer, defaultValue: "21",
   levels: [GLOBAL, UNIT]}
- {id: fs-mode, name: checkoutMode, boundedContextId: bc-lending, type: choice, values: [DESK, KIOSK],
   defaultValue: DESK}
```

| Property | Meaning |
|---|---|
| `name` | The key rules use: `feature('deposits')` |
| `type` | `bool` (default), `integer`, `string` or `choice` (one of `values`) |
| `defaultValue` | The value when no level sets one |
| `levels` | Which levels may set it: `GLOBAL`, `GROUP`, `UNIT`, `USER` (default: all) |
| `category`, `description` | For the people who set it |

## The levels: the most specific one wins

For the caller, the value is the first one found in this order:

1. **USER**: a row whose owner is the user's name;
2. **UNIT**: a row whose owner is the [scope](/manual/scopes/) the caller works in (a branch, a property);
3. **GROUP**: a row whose owner is that unit's group (`modux.features.group.<unit>=SPAIN`);
4. **GLOBAL**: a row with no owner;
5. the switch's `defaultValue`.

A level the switch does not allow is skipped, even if a row exists for it. A `choice` value outside
its `values` is ignored. Values are read in the caller's transaction, so a change applies from the
next request.

## The settings screen

A context with switches gets a **FeatureSetting** aggregate, `feature-settings-<context id>`: one row
per value (feature, level, owner, value), unique per (feature, level, owner), in the table
`{context}_feature_setting`. It is not split by scope: one screen holds every level. Put it in a
menu like any aggregate:

```yaml
menuItems:
- {id: mi-settings, label: Settings, aggregateId: feature-settings-bc-lending}
```

## In rules

`feature('key')` can be used wherever the comparison language of invariants is: invariants,
preconditions, [lifecycle guards](/manual/aggregates/#guards-one-operation-several-outcomes):

```yaml
invariants:
- name: LoanLength
  conditions:
  - {expression: "days <= feature('maxLoanDays')", errorMessage: "A loan is longer than this branch allows"}
operations:
- {id: op-renew, name: renew, type: CUSTOM, preconditions: "feature('renewals')"}
```

A `bool` switch is a condition. An `integer` one compares as a number, a `string` or `choice` one
as text: `feature('checkoutMode') == 'KIOSK'`.

## In forms

A field can depend on switches:

```yaml
fields:
- {name: deposit, basicType: true, type: number,
   visibleWhen: "feature('deposits')", requiredWhen: "feature('deposits')"}
- {name: kioskId, basicType: true, type: string, visibleWhen: "feature('checkoutMode') == 'KIOSK'"}
```

- `visibleWhen`: the CRUD form shows the field only while the condition holds for the caller.
- `requiredWhen`: the form marks it required, and the domain refuses an empty value with 400
  (`deposit: required`).

The conditions are evaluated on the server when the form is built, so they may only use switches,
not other fields of the form.

## In code

`domain.shared.Features` gives the domain and the custom zone `on(key)`, `integer(key)` and
`text(key)`. A test installs fixed values with `Features.use(key -> …)`.
`infra.out.features.{Context}FeatureSettings.valueFor(key, user, unit)` resolves a value for
someone other than the caller.

## Limits

- Menu entries cannot depend on a switch yet.
- `visibleWhen` and `requiredWhen` apply to the aggregates' CRUD forms, not yet to use-case forms.
