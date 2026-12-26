---
title: Code Tables & Shared Fields
description: Lists of codes in one entry each, and field sets shared by several models
---

## Code tables

Most business systems carry dozens of **code tables**: genres, reasons, sources, markets, room
features… Each one is a code, a description, whether it is still in use and its place in a list —
sometimes per company or per site, sometimes with a column or two of its own. Modelled as
aggregates, every one of them needs an aggregate, a model and its use cases. A code table is one
entry instead, in `codeTables/`:

```yaml
# codeTables/ct-genre.yaml
id: ct-genre
name: Genre
title: Genres
boundedContextId: bc-catalogue
fields:                         # beyond the standard columns, optional
- {id: f-g-colour, name: colour, basicType: true, type: string}
```

```yaml
# codeTables/ct-shelf.yaml — codes unique per branch
id: ct-shelf
name: ShelfLocation
boundedContextId: bc-catalogue
scoped: true
mixinModelIds: [model-audit]    # shared fields, see below
fields:
- {id: f-s-floor, name: floor, basicType: true, type: integer}
```

| Field | Description |
|---|---|
| `name` | The table's name (PascalCase); its class, its table (`genre_entity`) and its list (`/lov/genre`) come from it |
| `boundedContextId` | The bounded context it belongs to (and is generated with) |
| `title` | Optional human title for the screen |
| `scoped` | `true`: a `scopeId` column, and codes unique per scope instead of globally |
| `translatable` | `true`: the description has translations per language (see below) |
| `fields` | Extra columns, written like a model's fields |
| `mixinModelIds` | Shared field sets its rows also have |

What it generates, with no domain events or use-case files of its own:

- **The table**: `code`, `description`, `active`, `sequence` (and `scopeId`), then its own fields;
  a unique index on `code` (`(scopeId, code)` when scoped).
- **The CRUD screen** of the table, always (no menu entry or page needed), with the 409 of the
  unique key when a code is repeated.
- **The list of values**: `GET /lov/{name}` answers the active codes in their sequence as
  `[{code, description}]` (a scoped table needs `?scopeId=`). A row whose `active` was never set
  counts as active. One controller per bounded context (`{Context}LovController`) serves all of
  its tables.

A field references a code table like an aggregate, with its id:
`{name: genre, basicType: true, type: string, referenceAggregateId: ct-genre}` — the form picks
one from a searchable list and listings show its label. A menu item can name it too
(`aggregateId: ct-genre`).

### Descriptions in each user's language

With `translatable: true`, every code has its translations: a grid of **language** and
**description** in the code's form, stored as child rows of the code (`genre_translation`).

```yaml
# codeTables/ct-genre.yaml
id: ct-genre
name: Genre
boundedContextId: bc-catalogue
translatable: true
```

The list of values then answers each description in the caller's language: `?locale=fr`, else the
`Accept-Language` header, in order of preference. A translation for the language alone (`fr`)
also serves its regions (`fr-CA`). A code with no translation for any of them keeps its own
description. `GET /lov/genre` with `Accept-Language: fr-CA,fr;q=0.8` answers
`[{code: NOV, description: Roman}, {code: POE, description: Poetry}]` when only the novel has a
French description.

Only code tables have translatable descriptions so far. The CRUD screen and the labels of
lookups still show the code's own description.

Under the hood a code table is an aggregate with the code table's id, built when the code is
generated and never written to the model.

## Shared field sets (mixins)

Fields several models have — who created a row and when, the scope, the columns of every code
table — are declared once in a model and mixed into the others with `mixinModelIds`:

```yaml
# models/model-audit.yaml
id: model-audit
name: Audit
fields:
- {id: f-a-by, name: createdBy, basicType: true, type: string, readOnly: true}
- {id: f-a-at, name: createdAt, basicType: true, type: dateTime, readOnly: true}
# models/model-book.yaml
id: model-book
name: Book
mixinModelIds: [model-audit]
fields:
- {id: f-b-title, name: title, basicType: true, type: string}
```

The mixins' fields come first, in the order of `mixinModelIds`, then the model's own; a field of
its own with the same name as a mixin's replaces it in place. A mixin may have mixins of its own (a
cycle is reported and ignored). The merge happens when the code is generated: the domain class, the
table, the commands and the screens of `Book` have `createdBy` and `createdAt`, while the model
files stay as written.
