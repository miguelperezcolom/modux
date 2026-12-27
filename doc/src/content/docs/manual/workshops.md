---
title: Workshops
description: Write notes about what happens, and turn them into elements of the model
---

A **workshop** is a board of notes about what happens in the business, in order, before knowing what each
thing is in the model. It serves for an EventStorming session, or to take in a document. It
[describes](/getting-started/describing-and-modeling/), it does not define: **a note generates no code until it
is converted**, and all of it is optional. Who already knows the element draws it directly.

## In the editor

Create it with **+ New element of any type → Workshop**. Its board opens under the canvas, and opens again when it
is chosen in the catalog.

1. **Write** a note and press Enter. Paste a list to have one note per line. `Command: Lend book` says the kind of
   its note, in English or in Spanish; the other lines are of the kind chosen on the left.
2. **Choose the context** where what comes out goes. It can be left for later: what was already converted and is
   in no context goes there then.
3. **Convert** all the notes, or those chosen. They become elements and, unless you say otherwise, are drawn in
   the open view. Undo takes back both at once.

| Note | Becomes |
|---|---|
| Event | A domain event |
| Command | A use case |
| Policy | A use case marked as a policy |
| Actor | A role |
| Aggregate | An aggregate |
| Read model | A read model |
| External system | An external system |
| Hotspot | Nothing by itself: it is a question. Remove it when it is answered, or make it a requirement or a decision |

- **What is already there is linked**, not made again: `Lend book` finds the use case `LendBook`. For an event,
  integration and application events count too.
- **A converted note points at its element.** If the element is renamed, the note shows the new name. **Where it is
  used**, in the element, shows the workshop it came from.
- **If the element is deleted**, its note is a sketch again.
- **Names that become classes are written as code needs them** (`LendBook`). What you wrote is kept as the
  title or the description. A note that does not start with a letter is left as it is, and the board says so.
- **Relations are not guessed.** That a command is next to an event does not say that it publishes it: draw it.

## In the model

```yaml
workshops:
  - id: ws-loans
    name: Loans
    boundedContextId: loans
    notes:                        # in the order things happen
      - {id: n1, kind: COMMAND, text: Lend book, elementId: uc-lend-book}   # already an element
      - {id: n2, kind: EVENT, text: Book lent}                              # still a sketch
      - {id: n3, kind: HOTSPOT, text: "What if they already have three?"}
```

`modux:validate` says, only as advice, which questions are open and how many notes are not in the model yet.

## From a command to its implementation

After conversion, a command or policy linked to a use case shows whether the use case lacks a bounded context, steps or scenarios. Choose **Review use case** to open **All fields** for that use case. Add the behavior and examples there. Reopen the workshop to see the updated hints.

These hints check membership and list presence only. Review custom steps and run the generated tests before accepting the change.
