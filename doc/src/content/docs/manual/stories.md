---
title: Domain stories
description: Tell how somebody does their work, sentence by sentence, and turn it into elements of the model
---

A **story** tells how a piece of work is done today, or how it will be: who does what, with what and for whom, one
sentence after another. It is the technique called *Domain Storytelling*. It serves when one person knows the work and
it is not you: they tell a real case, and you write it down while the drawing appears.

Like a [workshop](/manual/workshops/), it [describes](/getting-started/describing-and-modeling/), it does not define:
**it generates no code until it is converted**, and all of it is optional.

## In the editor

Create it with **+ New element of any type → Story**. Its board opens under the canvas, and opens again when it is
chosen in the catalog.

1. **Tell** a sentence: who, does, with what and, if it goes on, for whom. Tab goes to the next box and Enter adds it.
   Who and what are already in the story are used again, however they are written.
2. **See it drawn.** People appear once, and things once per sentence. Nobody has to place anything: the same story
   always gives the same drawing.
3. **Play** it, to tell it back sentence by sentence and hear what is missing. What has not been told yet is not shown.
4. **Say what is already there.** People say *lends the tool* and the model has `LendTool`. Choose it next to the
   sentence, and converting uses that one instead of making another.
5. **Convert** all of it, or only the sentences chosen, with who and what they name. Undo takes everything back at once.

| In the story | Becomes |
|---|---|
| Actor | A role |
| External system | An external system |
| Thing | A model, or the aggregate or entity with that name if there is one. Choose *Aggregate* to make it one |
| Sentence | A use case named after what is done and with what, allowed to the role that does it |
| Sentence of an external system | Nothing: another system does it, so it is not a use case of yours |

- **What is already there is linked**, not made again. **Who may use it is not changed**: if the role that does it in the
  story may not use the use case, the board says so, and you decide.
- **Only sentences become use cases, not relations.** What each one reads, changes or publishes is modeled in the use case.
- **If an element is deleted**, its note or its sentence is a sketch again.

## Bring a story from Egon

**Import from Egon…** reads a story drawn with [Egon.io](https://egon.io): its `.egn` file, or a `.dst` of an older
version. Its content can also be pasted where sentences are written.

- The numbered arrows, which leave an actor, are the sentences, in their order. What follows from thing to thing is the
  rest of the sentence. If it divides into several arrows, they are told one after another.
- Two shapes of the same kind with the same name are the same person or the same thing.
- An actor with the *System* picture is an external system. Change it if it is yours.
- The description and the text annotations go to the description of the story.
- Groups, colours, positions and pictures are left out. The board says how many groups and loose arrows there were.

It only reads: modux does not write files of Egon.

## In the model

```yaml
stories:
  - id: st-lend
    name: A member takes a book
    boundedContextId: loans
    notes:                                    # who and what, each one once
      - {id: a1, kind: ACTOR, text: Librarian, elementId: role-librarian}   # already an element
      - {id: a2, kind: ACTOR, text: Member}                                 # still a sketch
      - {id: o1, kind: WORK_OBJECT, text: Loan}
    sentences:                                # in the order they are told
      - {id: s1, actorNoteId: a1, activity: writes down, objectNoteId: o1, then: [{activity: for the, noteId: a2}]}
```

`kind` is one of `ACTOR`, `EXTERNAL_SYSTEM`, `WORK_OBJECT` or `AGGREGATE`. `modux:validate` says, only as advice, how
much of a story is not in the model yet.
