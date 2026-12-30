---
title: Taking Over an Existing System
description: Replacing an old system part by part, with its data and a way back
---

An old system is seldom replaced in one night. Here each part (the customers, the orders) goes at its own
pace, in three moments:

1. **It is kept there.** Here there is a copy, always up to date, that nobody can change.
2. **It is turned.** From that moment it is kept here, and what still changes there is ignored.
3. **The old part is switched off**, when nobody uses it any more. Until then there is a way back.

## Which part first

Before the first part, two questions: which one, and what breaks when it leaves. The compiled code answers a good deal
of them, even when nobody can build it any more:

```bash
mvn modux:read-code -Dmodux.system="Old ERP" -Dmodux.code=/copy/erp.war -Dmodux.package=com.acme.erp
```

It writes `docs/legacy/old-erp.md`, for people, and `old-erp.json`, for tools:

| Section | What it tells |
|---|---|
| **Modules** | The packages, with their size, who uses whom and in how many places. `-Dmodux.depth=2` makes the modules smaller |
| **Tables** | Which module writes and which reads each table, and **those that several write**: whoever takes one has to give the others another way to change it |
| **Cycles** | The modules that need each other, the lines of code to cut so that they do not, and the classes that hold them together: often one that is only in the wrong place |
| **What is not seen** | Where there is reflection, Spring files, SQL with the table put in while running, or stored procedures: somebody has to look there |

Look for a module that few use, whose tables nobody else writes, and that is in no cycle or needs few cuts to leave it.

- **The names of the tables are checked** against the ones imported with
  [`modux:import-database`](/manual/importers/#import-database-a-system-that-already-exists-from-its-tables) under the same
  system, and those the `.sql` files of the system create. With neither, a word of a query may pass for a table, and it says so.
- **It says what the code does, not whether it is right**, nor whether anybody still uses it. An old mistake is not a
  business rule: what the new part has to do is asked to the business.
- **A table that a class maps** (JPA) is also touched by whoever uses that class: that is in *Modules*. The tables that
  only an XML file maps are not read yet.
- A constant of another module does not appear: the compiler copies its value.
- It is the same document for the same code: keep it in Git and see what changes.

## In the model

The tables of the old system come from its database, with
[`modux:import-database`](/manual/importers/#import-database-a-system-that-already-exists-from-its-tables).
Say how their changes are captured (`changeCapture`), and draw a line from the
[subscription](/manual/subscriptions/) that listens to the table to the aggregate:

```yaml
aggregates:
- {id: "customer", name: "Customer", modelId: "model-customer", uniqueKeys: [[code]]}
subscriptions:
- id: "sub-customers"
  name: "ErpCustomers"
  externalTableId: "tbl-customers"
  actions:
  - {id: "copy", name: "copy", type: "KeepAggregate", aggregateId: "customer", modelMappingId: "map-customer", roles: ["ADMIN"]}
```

- **Which one each row is** is known by the first unique key of the aggregate.
- **Only the fields the mapping fills**, or that are called the same there, come from there. The rest keep
  what they have here.
- **What it points to** is called there by its key and here by its id: a field with
  `referenceAggregateId` is translated. If an order arrives before its customer, it waits for it.
- What is copied was already so there: no rule is checked and no event is published.
- `roles` says who may look at how it goes and turn it. When the model has roles, it is required.

## How it goes

| Call | What it does |
|---|---|
| `GET /takeover/{module}` | Each part: where it is kept, since when, how many wait for something that has not arrived, and whether somebody still changes it there |
| `GET /takeover/{module}/{aggregate}/differences` | Every row there against what there is here: what is only there, only here, not the same, or cannot be copied and why |
| `POST /takeover/{module}/{aggregate}/again` | Copies everything again, and removes what is not there any more. If some row cannot be copied, nothing is removed |
| `POST /takeover/{module}/{aggregate}/here` | From now on it is kept here |
| `POST /takeover/{module}/{aggregate}/there` | The way back |

To compare and to copy again, the service reads the table: `{SYSTEM}_JDBC_URL`, `{SYSTEM}_JDBC_USER` and
`{SYSTEM}_JDBC_PASSWORD`. A user that can only read is enough.

## The day it is turned

1. Nobody writes there any more: the old screens of that part are closed.
2. `differences` says 0.
3. `here`. While something is not the same, or waits for something that has not arrived, it is refused;
   `?anyway=true` does it all the same.
4. Look at `ignored` during the next days: if it goes up, somebody still uses the old one.

:::caution
What is done here after turning it **does not go back to the old system by itself**. The way back is refused
while there are differences: take them there first, by hand or with a
[use case of the external system](/manual/use-cases/). With `?anyway=true` followed by `again`, what was done
here is lost.
:::

## Not covered yet

- What is spread over several tables, like an order and its lines: join them with an
  [aggregation](/manual/event-aggregations/), and let the subscription listen to its event. It is copied and
  turned the same, but there is no table to compare with.
- An event-sourced aggregate, and one whose rows belong to a scope that is not a field of its model.
- Files: a field that holds one is not copied.
- When only the primary key of a deleted row is known and the unique key is another one, the deletion cannot
  be copied: `ALTER TABLE customers REPLICA IDENTITY FULL` there.

There is a whole example in `sample/patterns/relevo`.
