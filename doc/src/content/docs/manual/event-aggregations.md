---
title: Event Aggregations
description: Several changes, or events, that are one for the business
---

An order in somebody else's database is a row in `orders`, several in `order_lines` and one in
`payments`. Capturing their changes gives five messages, in any order, and none of them is what the rest
of the system wants to know: *the order is confirmed*. An **Event Aggregation** joins them by key, waits
until it is complete, and publishes one [integration event](/manual/domain-events/), once.

```yaml
eventAggregations:
- id: "agg-order"
  name: "WholeOrder"
  boundedContextId: "orders"
  sources:
  - {id: "s-order", name: "order",   externalTableId: "tbl-orders",   keyField: "id"}
  - {id: "s-lines", name: "lines",   externalTableId: "tbl-lines",    keyField: "order_id", many: true}
  - {id: "s-pay",   name: "payment", externalTableId: "tbl-payments", keyField: "order_id"}
  completeWhen: "order.status == 'CONFIRMED' and lines.size() == order.num_lines"
  timeoutSeconds: 3600
  onTimeout: "WAIT"
  integrationEventId: "ev-confirmed"
  changedEventId: "ev-changed"
  values:
  - {id: "v-total", field: "total", value: "#sum(lines, 'amount')"}
```

## What it joins

| Field of a source | Description |
|---|---|
| **Name** | How conditions and values call it |
| **External table** / **Event** | A table with `changeCapture`, or an event with a topic. One of the two; an aggregation can mix them |
| **Key field** | The column that says which group it belongs to |
| **Id field** | What tells one from another. `id` in a table; an event without it is told by its message |
| **Many** | There are several per key: the lines, not the order |
| **Optional** | It can be complete without any |
| **Model mapping** | From each row or event to what the published event says ([mappings](/manual/model-mappings/)) |

## When it is complete

| Field | Description |
|---|---|
| **Complete when** | A SpEL condition over the sources. Without it, when there is something of every source that is not optional |
| **Quiet seconds** | Complete, it still waits for this long without changes: for when nothing says how many lines are to come |
| **Timeout seconds** | How long it is waited for since its first change |
| **On timeout** | `WAIT` (by default: it says so in the log and goes on waiting), `PUBLISH` what there is, or `DISCARD` |
| **Include existing** | Publish too what was already complete the first time the tables are read. Without it, that is not news |

These times are those of the topics, not of the clock: nobody is given up for late while there is
something published to be read. A service that was stopped catches up before deciding.

A `NUMERIC` column comes as text from Debezium, so as not to lose decimals: compare it with
`#num(order.total) > 100`, and add with `#sum(lines, 'amount')`.

## What it publishes

`integrationEventId` is what is published when it is complete. Each field of its model comes from the
column of that name in a source that is one per key; a list, from the source that is many; the rest,
from `values`.

Afterwards, a change is told with `changedEventId`: another event, or the same one again. It is sent only
if what it would say is different. Without it, what comes later is ignored and what was kept is deleted.

It is published in the same transaction that marks the group as done. With the outbox of the service
(`outboxEnabled`) it goes out exactly once, even if the service stops halfway; the lint warns without it.

## What comes next

The event can start a [workflow](/manual/workflows/): draw a line from it to the workflow. A step that runs
once per element (`forEach: {items: lines, as: line}`) gives its use case the fields of each line. So three
tables of an ERP become one order, and the order a use case run per line, with nothing written by hand.

## Drawn

An event aggregation is in the palette, under *Integration*. A line from a table or an event to it asks
whether it waits for one or for several; a line from it to an integration event, whether it is what it
publishes when it is complete or when something changes afterwards.

There is a whole example in `sample/patterns/agregacion`.
