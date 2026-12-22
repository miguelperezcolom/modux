---
title: Scopes & Row-Level Access
description: Rows that belong to a tenant, a branch or a company, and access policies on each row
---

Many business systems keep the data of several units in the same tables: the branches of a car
rental, the companies of a group, the tenants of a SaaS. Every row belongs to one of them, a user
works in one at a time (or sees several), and nobody may reach a row of a unit they are not
granted. Modux generates this from two declarations: the project's **scope** and the bounded
contexts' **access policies**.

## The project's scope

```yaml
# projects/rental.yaml
tenancyStrategy: SHARED_SCHEMA
scope:
  field: branchId          # the column every scoped row carries (default tenantId)
  label: Branch            # how people call it, in messages
  claim: branches          # the token claim with the scopes a user is granted (default: field)
  header: X-Scope          # the header (or cookie) that selects the one to work in (default X-Scope)
  allScopesRoles: [SYSTEM] # who sees every scope (default SYSTEM, SISTEMA: the system identity)
  globalAggregateIds: [agg-brand]   # tables shared by every scope
```

`tenancyStrategy: SHARED_SCHEMA` with no `scope` means a `tenantId` scope with the defaults.

For every aggregate that is not global, the generator:

- **adds the column** (`col_branch_id`) to its table, the JPA entity and the migrations. An existing
  database gets it through the next migration. When the aggregate's model already has a field with
  that name, that field is the column (and a form may fill it in).
- **stamps the row when it is created** with the caller's scope: the one it names, if the caller is
  granted it; else the one the caller works in. A user granted several who has selected none gets
  an error asking them to choose. An update never moves a row to another scope.
- **filters every read and write** through a generated `{Aggregate}Access`: the repository's
  `findById`, `findAll`, the natural-key lookups (the same key may exist in each scope), the
  listings, their labels and the lookups on screens. A row out of reach is *not found*. Saving or
  deleting one is refused (`AccessDeniedException`, 403). A JDBC listing filters in its SQL
  (`col_branch_id IN (…)`).

### Where the caller's scopes come from

Each bounded context gets a `ScopeContext` port and its implementation `RequestScopeContext`:

| | From |
|---|---|
| **Granted scopes** | The token claim `claim` (a list, or comma-separated text). Without one, `modux.scope.grants.<username>` in the configuration (handy for the scaffold users) |
| **The one worked in** | The `header` of the request, or the cookie of the same name, or the selector on the app's header (below), when it is among the granted. A user with only one granted scope works in it |
| **Every scope** | The roles in `allScopesRoles` (`modux.scope.all-scopes-roles` overrides them). The system identity, which runs workflows, subscriptions and scheduled triggers, sees everything |

The rule: with a scope selected, only its rows. With none selected, the rows of every granted
scope. To take the scopes from somewhere else (a directory, a table of assignments), declare a
`@Primary` bean of the context's `ScopeContext` in the custom zone.

### The selector on the app's header

A generated Mateu app whose service has scoped rows gets a selector on its header, labelled with
the scope's `label`. Its choices are the scopes the user is granted. Users who see every scope get
the ones listed in `modux.scope.values` (`MAD,BCN,VLC`). The pick travels with every action, and
every screen reads and writes that scope's rows. It works like the header, so a value the user is
not granted is ignored.

### Beyond plain aggregates

- **Event-sourced aggregates** are scoped on their current-state snapshot. The snapshot carries the
  column and is stamped and checked like any row, and the event history screen lists only the
  history of the aggregates within reach. Access policies apply to them too.
- **Child collections** (lines stored as child rows) belong to their parent's scope. Their query
  services (`findByParent`, `findBy<column>`) return only the lines of parents within reach.
- **Read models** are scoped when their model declares the scope field (`branchId`): the projection
  fills it in like any other field, and the query service (and so the listing) returns only the
  caller's rows. A read model listed in `globalAggregateIds`, or without the field, is visible to
  every scope.

## Access policies

An access policy on a bounded context restricts which rows of an aggregate a caller may reach,
on top of its scope:

```yaml
# boundedContexts/bc-fleet.yaml
accessPolicies:
- {id: ap-own-desk, name: OwnDeskOrManager, appliesToId: agg-contract,
   expression: "resource.deskUser == subject.username or subject.hasRole('MANAGER')"}
- {id: ap-region, name: Region, appliesToId: agg-vehicle,
   expression: "resource.region is empty or resource.region in subject.regions"}
```

The expression is compiled into the `{Aggregate}Access` predicate: every row read is filtered by it,
and a row is only written when it passes both before (as stored) and after (as written).

| In the expression | Means |
|---|---|
| `resource.<field>` | A field of the row |
| `subject.username`, `subject.roles` | Who calls |
| `subject.<scope field>` | The scopes the caller works in: the selected one, else every granted one, everything for the system identity |
| `subject.<anything else>` | A claim of the caller's token, possibly with several values |
| `==`, `!=`, `in` | A comparison with a `subject` side holds when **any** of its values matches |
| `subject.hasRole('X')`, `is empty`, `is not empty`, `and`, `or`, `not`, `( )`, `'text'`, numbers, `true`/`false` | As written |

`subject.branchId == resource.branchId` thus lets a user granted three branches see the rows of
the three.

An expression the generator does not understand is **not** ignored: the generation log warns, the
policy is written into the generated class with *NOT UNDERSTOOD*, and every row is denied until it
is rewritten. A policy that silently let everything through would be worse than none.

A listing whose aggregate has a policy reads its rows through JPA, since the policy is a Java
predicate, even when the aggregate's data access is JDBC.

## Not covered yet

Policies that apply to a read model or a use case (`appliesToId`) generate nothing. Uniqueness per
scope is the job of the aggregate's unique keys. Long-running (streamed) actions do not see the
selector on the app's header: they get the request's header or cookie.
