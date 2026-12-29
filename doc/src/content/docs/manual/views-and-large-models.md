---
title: Views & Large Models
description: Work with a huge model — a granular store, referential integrity, views (curated and computed), scoped generation and partial loading
---

A real enterprise model has thousands of elements across many bounded contexts. Modux treats the model
as a **catalog** of elements referenced by id (it already is one internally) and lets you cut it into
**views** — named, cross-cutting projections — to navigate, edit, generate and load only the part you
care about. The guiding rule: **a view only references elements, it never owns or copies them**, so
there is a single source of truth.

For the design rationale see the
[catalog-and-views RFC](https://github.com/miguelperezcolom/modux/blob/main/docs/design/catalog-and-views.md).

## Find an element without changing your view

Open a project view and use **Find by name, ID, type or owner** in the **Catalog**.
Try a requirement code such as `RF-07`, paste an element ID, or combine a name with
its immediate owner, such as `CancelRoom Sales`. If two contexts have a use case
with that name, check the owner and ID under each result. Owner names appear
where the catalog records ownership. Search ignores accents and case.

- The search covers the loaded catalog, including collapsed folders and rows beyond
  **Show more**. Exact IDs and requirement codes rank ahead of name matches.
  Relationships from the current view follow catalog matches.
- Use **↑** and **↓** to move between results, or **Page Up** and **Page Down**
  to move through pages of 40. Press **Enter** to inspect the highlighted result
  (the first one by default). For an element already in the diagram the editor
  brings it into view. Focus stays in the search box.
- **Outside this view** means you can inspect the element without changing diagram
  membership. To add it, double-click the result or drag it to the canvas.
- Press **Esc** in the search box to clear the query and return to your folders.
  Large folders initially show 120 rows plus the selection if needed.

## Show a view to somebody without modux

**↗ Export this view as a web page**, next to the zoom buttons, writes the view as one HTML file beside it
(`payment.modux-view.html`) and opens it in your browser. Send that file to anybody: it works without modux,
without an IDE and without a connection.

Whoever opens it can move and zoom the drawing, find an element by name or type, and choose one to read its
description. From there:

- **What it touches**: the elements one line away.
- **Everything that leads to it** and **Everything it leads to**: every element reached by following the arrows,
  against them or along them, however far.
- **The way to…**: the shortest way to another element. The page says when the arrows do not go that way, or when
  nothing in the view joins the two.

- **Walk step by step**: the workflows, processes and use cases of the view, one step at a time, with what each step
  touches lit on the drawing. **←** and **→** move too. A workflow that is not in the view is offered when it goes
  through two or more of its elements; a use case, when it is in the view and has at least two steps.

Three things to know:

- It follows the lines **of this view**. An element or a relation that the view does not show is not in the page
  either. For everything a change can reach in the model, use the **Analysis** tab of the element.
- An element counts with what is drawn inside it, and a line without an arrow is followed both ways.
- It is a picture of that day, which the page tells. It does not follow the model: export it again when the view
  changes. It carries the names and the descriptions of what the view shows, and the steps of its walks, so look at them before sending it out.

Over SSH or in a container VS Code may have no browser to open; it tells you where the file is.

## Referential integrity

Whatever the size, a dangling reference (an `…Id` pointing at an element that no longer exists) is easy
to introduce. Validate the whole model — handy as a CI gate (fails the build when broken):

```bash
mvn modux:validate
```

## Granular storage

A large model is painful to diff, merge and edit as one giant YAML, which is why a model is a
**granular tree** — one file per element, grouped by type — the layout `mvn modux:*` and the
IntelliJ plugin work on (see [Editing the Model](/getting-started/yaml-editing/#layout)):

```
modux/
├── aggregates/{id}.yaml
├── useCases/{id}.yaml
└── …
```

Older models kept everything in one `model-driven-store.yaml`; the format is auto-detected on load
(a directory → granular, a file → monolithic), and [converting one](/getting-started/yaml-editing/#older-models-the-single-file-store)
is a single command. Granular storage diffs and merges cleanly — the real lever for working on a
huge model with several people.

:::note
The view commands below (`--modux.view`, scoped `--modux.generate`, `--modux.load-view`) are
options of the generator's own command line, not Maven plugin goals yet: run them from the modux
sources, in `model-driven-generator/`, adding `--modux.model-file=<path to the model>` to the
arguments.
:::

## Views

A view is an element of the model (`views/{id}.yaml`). It can be **curated** — listing its members
— or **computed** — naming a seed and deriving its members:

```yaml
# modux/views/view-checkin.yaml
id: view-checkin
name: Check-in
kind: CURATED
memberIds: [uc-crearEstancia, reserva]
```

```yaml
# modux/views/view-frontoffice.yaml
id: view-frontoffice
name: FrontOffice bounded context
kind: COMPUTED
seedId: mod-frontoffice          # the whole bounded context, recomputed as the model changes
```

Because members (and the seed) are plain references, `mvn modux:validate` checks them too. Inspect what a
view actually touches — its **dependency closure**, following every reference transitively (a use case
pulls in its aggregate, gateway, event and input model):

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--modux.view=view-checkin
```

A **computed** view is the powerful one for a large model: seed it with a bounded context to get the
whole context, with a use case to get the use case plus everything it depends on, with a service to
get everything in it — one uniform mechanism, and it recalculates itself as the model evolves.

## Generating a slice

Generate just a view's closure instead of the whole project — its domain code is emitted inside the
normal project skeleton, so the slice still builds (out-of-scope contexts are simply empty):

```bash
mvn spring-boot:run \
  -Dspring-boot.run.arguments="--modux.generate=<projectId> --modux.view=view-frontoffice"
```

With a huge model you regenerate one bounded context at a time instead of the whole thing.

## Partial (lazy) loading

On a granular store you can load **only a view's closure** into memory — open one bounded context of a
huge model without loading everything. The partial catalog is read-only:

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--modux.load-view=view-frontoffice
```

:::note[Honest limits]
Partial loading optimizes editing, navigation and *scoped* generation. **Full-project generation still
loads the whole graph** (it resolves cross-context flows and references), as does booting the modux
server today — so lazy loading does not speed up a full generate. Saving while partially loaded is
disabled (read-only) so a slice can't clobber the rest of the model on disk.
:::

## How it fits the hierarchy

Views sit **on top of** the project → bounded context → module → aggregate hierarchy; they don't replace
it. The hierarchy says where an element lives and who owns it; a view is a curated cross-cut (a saga
spanning three contexts).

## Creating curated views from the canvas

The [Graphical Editor](/manual/graphical-editor/) can create CURATED views directly:
shift+click (or rubber-band) a set of elements on any diagram and press **⊞ View** —
the selection becomes the view's members. The editor's **Vista:** selector then scopes
the canvas to any curated view, which doubles as a quick visual check of what a slice
contains before generating it.

With a view active the canvas scopes to the members — including the strategic/AI
pieces (actors, AI agents, MCP gateways, RAGs, APIs) — and also **maintains** the
view, always editing `memberIds` and never the elements themselves:

- **«☰ Tree»** opens the **catalog tree**: the whole project grouped by kind, with a
  membership checkbox per element (aggregates nested under their context; greyed rows
  ride in implicitly through their container). Checking adds the element to the view,
  unchecking takes it out — the element stays in the project, and both are undoable.
- the **«Añadir a la vista…»** search box offers every catalog element not yet in the
  view (contexts, external systems, aggregates, flows, processes, workflows, actors,
  agents, gateways, RAGs, APIs) — pick one and **＋ Añadir** incorporates it;
- pressing **Del on a member** opens a picker: *Delete …, or only remove it from the
  view?* — the second option only edits the view's `memberIds`, never the
  element itself. Computed views reject member edits (their members derive from the
  seed).
