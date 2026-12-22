---
title: Money & Currencies
description: Amounts with their currency, rounded by the rules of each currency, with a default currency per scope
---

A `money` field is an amount. On its own it is a decimal shown with two decimals. Give it a
currency and the rules of money, and the generated domain keeps it right on every change.

## An amount and its currency

`currencyField` names the field that holds the amount's ISO 4217 code:

```yaml
models:
- id: model-tariff
  name: Tariff
  fields:
  - {name: dailyPrice, basicType: true, type: money, currencyField: priceCurrency}
  - {name: currency,   basicType: true, type: string}
  - {name: deposit,    basicType: true, type: money, currencyField: currency}
  - {name: fuelCharge, basicType: true, type: money, currencyField: currency}
  - {name: adminFee,   basicType: true, type: money}
```

- When the model has no field with that name (`priceCurrency`), the generator adds it right after
  the amount: a text of three letters at most, with its own column, form field and listing column.
- When the model has it (`currency`), several amounts share it: one currency for the whole row.
- Without `currencyField` (`adminFee`), the amount is in the caller's default currency.

On every create, edit and operation, the aggregate:

1. fills an empty currency with the caller's default currency and upper-cases the rest;
2. refuses a code that is neither ISO 4217 nor one of the model's currencies (400,
   `priceCurrency: unknown currency XXQ`);
3. rounds each amount to the scale of its currency with its rounding mode (`10.125` CHF becomes
   `10.12` with `HALF_EVEN`, `1234.5` JPY becomes `1235`).

It runs before the invariants, so a rule like `deposit >= 0` sees the rounded amount.

Each amount can also be read as one value: `getDailyPriceMoney()` returns a `Money`.

## The rules: the project's `money`

```yaml
projects:
- id: rental
  money:
    defaultCurrency: EUR      # when a row names none (each scope can have its own, below)
    rounding: HALF_UP         # every currency without a rounding of its own
    currencies:
    - {code: CHF, rounding: HALF_EVEN}
    - {code: PTS, scale: 0}   # a currency ISO does not know: loyalty points
```

A currency that is not listed rounds to its ISO decimals (EUR 2, JPY 0, BHD 3). Without `money`,
only the amounts with a `currencyField` are rounded, by those ISO rules. Amounts without one stay
plain decimals, which is how models written before this behave.

## What the context gets

A context with at least one such amount gets:

- `domain.shared.Money`: an amount in a currency (`plus`, `minus`, `times`, `convertedTo(code,
  rate)`, `negated`, `compareTo`). Every result is rounded to its currency. Arithmetic that mixes two
  currencies throws, so a deposit in JPY never adds up with a price in CHF by mistake.
- `domain.shared.Currencies`: the model's rules (`scale(code)`, `rounding(code)`,
  `round(amount, code)`, `isKnown(code)`) and `defaultCurrency()`. A test can fix the default one
  with `Currencies.use(() -> "USD")`.
- `infra.out.money.{Context}MoneySettings`: installs the default currency on start.

## The default currency per scope

With a [scope](/manual/scopes/), the default currency is the caller's scope's own:

```properties
modux.money.default-currency=EUR          # every scope without its own (else the model's)
modux.money.default-currency.ZRH=CHF      # branch ZRH works in francs
```

A user working in branch `ZRH` who leaves the currency empty gets CHF, and an amount with no
currency field is rounded as CHF. Another branch gets EUR. To take the currency from your own data,
for example a column of the branch, add a bean in the custom zone that calls
`Currencies.use(() -> …)` after start.

## Limits

- The rounding is applied by the aggregate. Read models, events and operation inputs carry the
  amount as it is (an operation input with a `currencyField` gets the currency field too).
- Listings show amounts with two decimals whatever their currency.
- Exchange rates are not modelled. `Money.convertedTo(code, rate)` takes the rate you pass.
