---
title: Entities & Value Objects
description: Domain entities and value objects in Modux
---

## Entities

An **Entity** is a domain object with a distinct identity that belongs to an aggregate. Unlike the aggregate root, entities are only accessible through their aggregate root and cannot be persisted independently.

### Creating an entity

Add `modux/entities/{id}.yaml` with its `parentAggregateId` and `modelId`, and list the id in its bounded context's `entityIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

### Entity configuration

| Field | Description |
|---|---|
| **Name** | Entity name (PascalCase) |
| **Identity field** | The field that uniquely identifies this entity within its aggregate |
| **Fields** | List of fields with name, type, and constraints |

### What gets generated

For each entity:

- `{Entity}.java` — domain entity class
- `{Entity}Id.java` — typed identity value object
- Foreign key constraint script for the entity's database table

### Child collections: rows of a child table

The lines of an order, the dated prices of a price list, the cells of an allocation: a collection
of an entity that belongs to the aggregate and has to be **queried on its own** (by date, by
code) is a *child collection*. Declare the entity with its `parentAggregateId` and
`isCollection: true`, and give the aggregate's model a field that names it with `entityId` and
`collection: true`:

```yaml
# entities/ent-price.yaml
id: ent-price
name: Price
modelId: model-price            # sku, validFrom (date), validTo (date), amount (money)
parentAggregateId: agg-price-list
isCollection: true
# models/model-price-list.yaml (part)
- {id: f-pl-prices, name: prices, basicType: false, entityId: ent-price, collection: true}
```

What it generates:

| Piece | What it is |
|---|---|
| The table | `price`: its own `id`, `parent_id` (a foreign key to the aggregate's table, `ON DELETE CASCADE`), `line_no` (the row's position) and one column per field of the entity's model, plus an index on `(parent_id, line_no)`. The aggregate's table has no column for the collection |
| `PriceEntity` | The JPA entity of a row. `PriceListEntity` owns the rows: `@OneToMany(cascade = ALL, orphanRemoval = true)` with a join column and an order column, so they are written, reordered and deleted with their aggregate |
| `PriceEntityRepository` | Spring Data queries: by parent, by any column (`findBySku…`), and by range for dates, times and numbers (`findByValidFromBetween…`, also within one parent) |
| `PriceQueryService` + `PriceDto` | A port in `application/query` (implemented by `PriceDBQueryService`) for use cases and hooks: «every price valid in January», across every price list |
| `Price` | A plain record in the domain package, the shape of one row |
| The form | An inline grid (`@InlineEditing`) with a column per field of the entity's model, as for a list of a model |

The aggregate, its commands and the form carry the collection as JSON (the same contract as a
`type: array` list of a model); the persistence adapter turns it into rows and back. Saving the
aggregate replaces its rows. Both read strategies work: with `dataAccess: JDBC` or
`STORED_PROCEDURE` the rows are read from the child table apart from the aggregate's row.

A list of a model (`type: array` + `modelId`, no entity) is still the cheap option: one JSON
column, edited the same way, but not queryable by its fields. An event-sourced aggregate keeps a
child collection as JSON too: its events, not its tables, are the source of truth.

---

## Value Objects

A **Value Object** is an immutable object defined entirely by its attributes. Value objects have no independent identity — two value objects with the same attributes are considered equal.

### Creating a value object

Value objects are defined in two ways in Modux:

**Inline (as a field type):** When you define a field on an aggregate or entity with type `ValueObject`, Modux automatically generates a strongly-typed wrapper class.

**Standalone:** Via the **Value Objects** section of a bounded context for shared value objects used across multiple aggregates.

### Value object configuration

| Field | Description |
|---|---|
| **Name** | Name of the value object (PascalCase) |
| **Primitive type** | Underlying Java type: `String`, `Integer`, `Long`, `BigDecimal`, etc. |
| **Validation** | Optional validation rule (e.g. regex, min/max, not blank) |

### What gets generated

```java
public record Email(String value) {
    public Email {
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("email is required");
    }
}
```

The internal accessor is always named `value`, regardless of the field name. This ensures consistency across all generated value objects.

### ID value objects

Every aggregate automatically gets an ID value object:

```java
public record BookingId(UUID value) {}
```

These are used throughout the generated code to avoid primitive obsession and make the domain model type-safe.

### Name value objects

If an aggregate has a `name` field, Modux also generates:

```java
public record BookingName(String value) {}
```

---

## When to use each

| Concept | Has identity | Mutable | Use when |
|---|---|---|---|
| **Aggregate** | Yes (own lifecycle) | Yes | Core business concept with its own lifecycle |
| **Entity** | Yes (within aggregate) | Yes | Part of an aggregate with its own identity |
| **Value Object** | No | No | Descriptive concept defined by its attributes |
