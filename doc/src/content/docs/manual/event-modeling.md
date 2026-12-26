---
title: Event Modeling
description: The whole system as a timeline of steps, worked out from the model, with the fields that come from nowhere
---

**Event Modeling**, in the editor's toolbar, tells the system as a line of steps: who starts each one, what is asked for, and the events it leaves for the next.

Nobody draws it. It is worked out from the model every time, so there is nothing to keep up to date, and nothing to change in it: change the model, and it follows. It [describes; it does not define](/getting-started/describing-and-modeling/).

## How to read it

Each column is a step. Each row answers a question:

| Row | What is there |
|---|---|
| **Who or what starts it** | Roles, screens, APIs and external systems; or what acts on its own: subscriptions, flows, workflows, scheduled triggers, AI agents. If it waits for an event, it says which. For something that is looked at, who looks |
| **What is asked for or looked at** | A use case (blue), a read model or a query (green), or something done with no use case, such as a notification (purple). With its fields |
| **Events**, one row per context | What the step leaves (solid) and what it hears (dashed) |

The steps are ordered by cause: what leaves an event goes before what hears it. Steps with no cause between them keep the order of the model, so their position says nothing. If the system goes round in circles, each step is told once.

Choosing anything goes to its element. With several contexts, you can look at only one.

## What it makes visible

- **A step nobody starts**: no role, screen or event in the model gets to it.
- **An event that is heard and nothing leaves**: it comes from outside, or something is missing.
- **Events that nothing leaves or hears**, listed below the table.
- **Fields with no origin.** **Check the fields** runs [`modux:validate`](/manual/generating-code/) and puts each `field-without-source` warning on its step: a value of an event the command does not bring, or a field of a read model no event fills. **See and fix** opens them all, with their one-click corrections.

Only what the model says is told. If a [custom](/manual/use-cases/) step publishes an event and only its text says so, the event does not appear as left by that step. Add a step that publishes it and it will.
