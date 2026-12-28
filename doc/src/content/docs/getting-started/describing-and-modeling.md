---
title: Describing vs. Modeling
description: Some things help people understand a system; others define it. Modux keeps both, and keeps them apart
---

Two different needs hide behind the word "model":

- **Describing** a system is helping people understand it: a diagram for a meeting, a story told by whoever does the work, a document for another team.
- **Modeling** a system is defining it: saying what it is with enough precision to build it from there.

Both are worth doing. Confusing them is expensive: a set of diagrams can look complete for years while nobody knows whether the system does what they say.

## How to tell them apart

Ask what happens when something is missing or wrong.

| | Describing | Modeling |
|---|---|---|
| What it is for | People agree and understand | The system is built from it |
| When it is incomplete | It is still useful: it says what it says | Something cannot be generated, and you are told |
| When it is wrong | Somebody notices, perhaps | Validation, generation or compilation fails, or the system misbehaves |
| When the system changes | Somebody has to remember to update it | It changes first; the system follows |
| Several of them | Fine: each one tells a part, for a reader | There is one. Two would have to agree |

This is why a collection of diagrams, however good, does not define a system. Each diagram is a model of its own, so keeping them in agreement is up to you; nothing says when the whole is complete; and since nothing is built from them, the gaps go unnoticed.

## In Modux

**There is one model, and it defines the system.** You start from its structure (the project, its contexts and the services that run them) and go down to the operations. The code is generated from it. What cannot be said in the model has a place of its own, the [custom zone](/manual/generating-code/), where you write it by hand.

**Everything that describes is around that model, not beside it.** It is either drawn from the model or points to its elements, so it does not become a second truth:

| | What | What it does |
|---|---|---|
| **Defines** | Contexts, services, models, aggregates, use cases, events, flows, workflows, pages, roles… | Code, database, screens and deployment come out of it |
| **Describes, pointing to the model** | [Views](/manual/views-and-large-models/), [functional analyses, requirements and high-level designs](/manual/functional-analysis/), decisions | No code comes out of it. It explains what is there, and why |
| **Describes, worked out from the model** | The glossary, the design document, the EventStorming view, [Event Modeling](/manual/event-modeling/) | Nobody writes it, so it cannot disagree |
| **Helps to find out** | [Workshops](/manual/workshops/), EventStorming, [Domain Storytelling](/manual/stories/), a conversation at a whiteboard | It comes before the model. Its result goes into the model, and then it can be let go |

Some consequences:

- **Removing an element from a view does not remove it from the system.** A view chooses what to show.
- **A requirement does not make anything happen.** It says what is expected; the elements that resolve it do the work, and the tests of its scenarios prove it.
- **You can skip all the describing** and still have a system. You cannot skip the modeling.

## Which one do I need now?

| You want to… | Do this |
|---|---|
| Understand a business somebody else knows | Hold a workshop. See [Do you need a workshop?](/getting-started/authoring-path/#before-you-start-do-you-need-a-workshop) |
| Build or change the system | Change the model. See [The Authoring Path](/getting-started/authoring-path/) |
| Explain a part of it to someone | Draw a [view](/manual/views-and-large-models/) with only what matters to that reader |
| Agree on a design before building it | A [high-level design](/manual/functional-analysis/) over your views |
| Know whether what was asked for is there | [Requirements](/manual/functional-analysis/) and the state of each one |
