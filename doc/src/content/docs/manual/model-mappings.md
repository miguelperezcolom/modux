---
title: Model Mappings
description: Defining transformations between models in Modux
---

A **Model Mapping** defines how to transform data from one model to another. It is used in use case steps of type `ApplyModelMapping` to convert an input model into a different output model — for example, translating an external DTO into a domain command, or a domain aggregate into a response DTO.

## Creating a model mapping

Add `modux/modelMappings/{id}.yaml` with `sourceModelId`, `targetModelId` and its field rules. The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

Or on the **Mapeados** view of the [graphical editor](/manual/graphical-editor/):
every model is a node, every mapping a labeled edge — **draw a line between two
models** and the mapping is born (named `Source2Target`; rules grow in its form).
The view also derives the **mapping debt**: a page button calling a use case whose
request model differs from the page's viewmodel shows an amber dashed «falta mapear»
edge; wiring the two models settles it. To APPLY a mapping, **drop it from the
palette's Catálogo onto a button** in the page designer — the button transforms the
viewmodel with it before calling its use case.

## Configuration

### Basic fields

| Field | Description |
|---|---|
| **Name** | Mapping name (e.g. `BookingRequestToCreateBookingCommand`) |
| **Source model** | The model to transform from |
| **Target model** | The model to transform into |
| **Has custom part** | Whether part of the mapping requires hand-written logic (generates a `{Mapping}CustomMapping` two-zone hook you implement in the `{service}-custom` module) |

### Rules

Each rule maps one field from the source model to one field in the target model:

| Field | Description |
|---|---|
| **Source field** | Field name in the source model |
| **Target field** | Field name in the target model |
| **Expressions** | One or more conditional expressions (see below) |

When no expressions are defined for a rule, Modux generates a direct assignment (`target.field = source.field`).

### Paths into nested models

Real APIs nest: Oracle Hospitality wants `{reservations: [{roomStay: {arrivalDate…}}]}`. A rule then
names its field by path instead of id — `sourcePath`, `targetPath` — each segment a field of the model
the previous one leads to, and `[]` a list:

```yaml
rules:
  - {id: r-in,  sourceFieldId: f-entrada, targetPath: "reservations[].roomStay.arrivalDate"}
  - {id: r-loc, sourceFieldId: f-loc,     targetPath: "reservations[].externalReference"}
  - {id: r-id,  sourcePath: "reservationIdList[].id", targetFieldId: f-opera-id}
```

Written, the mapper builds the tree of records the paths go through (a list of one where there is
`[]`); read, a path takes the first element of a list and gives an empty value when any step is
missing, never an error. Transformations apply as usual. The lint checks that every step exists and
that only models are entered. A mapping over a model one of the context's gateways speaks uses the
gateway's own records, so what it builds goes into the call as is.

### Transformations

A rule that does more than copy its field names a **transformation** from a closed catalog. The model
keeps a definition, not code, and the generator writes the code for it:

| `transform` | `argument` | Gives |
|---|---|---|
| `FORMAT_DATE` | a date pattern, `yyyyMMdd` | the source date (or date-time) as text |
| `PARSE_DATE` | a date pattern | the source text as a date (or date-time, by the target's type) |
| `SCALE` | a power of ten: `2` euros → cents, `-2` cents → euros | the source number times 10ⁿ (an integer target is rounded) |
| `TEMPLATE` | text with source fields in braces: `Reserva {localizador} confirmada` | the text, fields filled in |
| `CONSTANT` | a value of the target's type | always that value (the rule needs no source field) |
| `DEFAULT` | a value of the target's type | the source field, or that value when it is empty |
| `UPPER`, `LOWER`, `TRIM` | — | the source text changed |

```yaml
rules:
  - {id: r-chkin, sourceFieldId: f-entrada, targetFieldId: f-chkin,
     expressions: [{id: x-chkin, transform: FORMAT_DATE, argument: yyyyMMdd}]}
  - {id: r-cents, sourceFieldId: f-importe, targetFieldId: f-cents,
     expressions: [{id: x-cents, transform: SCALE, argument: "2"}]}
```

Every transformation is null-safe: an empty source gives an empty target. The lint checks each one
before generating (`mapping-transform`): a missing pattern, a template naming a field the source model
lacks, a constant that is not of the target's type.

### Expressions (Java)

The escape hatch, for what the catalog does not cover:

| Field | Description |
|---|---|
| **Input expression** | Java condition over `source`, the source DTO. Leave empty to always apply. |
| **Output expression** | Java expression giving the target value (e.g. `source.firstName() + " " + source.lastName()`) |

Multiple expressions on the same rule are evaluated in order; the first whose input expression holds
wins. They are Java written into the model: they tie it to one language and run whatever they say,
so the lint flags them (`mapping-embedded-code`, a warning). Prefer a transformation, or the
mapping's custom part for logic that deserves code.

## What gets generated

A model mapping is generated when it is referenced by a use-case or saga `ApplyModelMapping` step. For each one Modux generates:

- `application/mappers/dto/{SourceModel}.java` and `{TargetModel}.java` — self-contained record DTOs derived from the model fields, so the mapper compiles regardless of how those models are represented elsewhere
- `application/mappers/{Name}Mapper.java` — a `@Component` with one `map(Source source)` method that builds the target from the declarative field rules
- If **Has custom part** is enabled, a [two-zone hook](/manual/generating-code/#generated-code-vs-your-code-two-zones): a generated `{Name}CustomMapping` interface (`apply(source, mapped)`) that the mapper calls after the declarative rules, plus a write-once `Default{Name}CustomMapping` in the `{service}-custom` module for you to fill in

## Usage in use cases

Reference a model mapping from a use case step:

1. Add a step of type **ApplyModelMapping**
2. Select the mapping in the **Model mapping** field

The generated use case will instantiate the mapper and invoke it inline as part of the step sequence.
