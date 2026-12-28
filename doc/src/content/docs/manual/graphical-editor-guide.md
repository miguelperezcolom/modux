---
title: Graphical Editor Guide
description: A hands-on walkthrough of the graphical editor — get around the canvas, add and wire elements, tidy the diagram, and carve focused views. Task by task, with links to the full reference.
---

<div style="max-width: 920px; margin: 1.5rem 0; aspect-ratio: 16 / 9; border-radius: 14px; overflow: hidden;">
  <iframe src="https://www.youtube-nocookie.com/embed/H7crXzm3wN8?rel=0" title="The graphical editor" loading="lazy" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" referrerpolicy="strict-origin-when-cross-origin" allowfullscreen style="width: 100%; height: 100%; border: 0; display: block;"></iframe>
</div>

*The graphical editor* — the editor on a real system, recorded. [The whole series: modux in N minutes](https://www.youtube.com/playlist?list=PLUJRhYAO8b3U)

This is a **task-oriented walkthrough** of the graphical editor: how to actually get
things done on the canvas. It is the friendly companion to the
[Graphical Editor reference](/manual/graphical-editor/), which documents every view
and gesture exhaustively — reach for that when you want the fine print.

The one idea to keep in mind: **the canvas edits the spec, not a drawing.** Every
gesture emits a command that changes the model files, so everything is validated and
**undoable**, and the positions live apart from your elements (in the spec's
`diagrams` section) — you never dirty the model just by tidying a diagram.

## Open the editor

With the [IntelliJ plugin](/getting-started/installation/#the-intellij-plugin)
installed, select an empty project folder and choose **New → Modux Model**.
One dialog asks for everything before any file is written. As it comes, it creates a
model that can be checked and run, and opens a first view to start drawing.
Review the project name and Java package. The project name determines the catalog ID
and Maven artifact ID. If the folder has no Maven project, **Add a Maven project** sets up
the Modux Maven plugin for Check and Run; there you can also edit the Maven group and enable
Java formatting. Clear it, or **Open a first view**, to do without. This optional setting writes the JDK 21 compiler exports for
Google Java Format to `.mvn/jvm.config`. Existing POM and JVM configuration files are preserved. Use JDK 21 and Maven with the matching plugin version available
in your repositories or installed locally.

For an existing model, open a `*.modux-view.yaml` file or use **New → Modux View**.
[Organize views in folders](/manual/view-folders/) to find them by domain, feature and stage.
Choose a diagram using the [view selector](#pick-a-view). Try dropping **Context**
and **Service (deployment)** onto the canvas. Save the view and reopen it to
check both the catalog and layout.

## Try a saved project

Open one of the [four IntelliJ projects](https://github.com/miguelperezcolom/modux/tree/main/sample/visual)
in a local checkout. In **greetings** open `greeting.modux-view.yaml` and select Greet.
Change the greeting in its mapping and check the result after generation. In **contacts**
follow the connection from the Directory app to Contact and inspect the phone or email
invariant. In **branches** compare the REST permission with the scope field. In **tools**
follow Review to Approved, then locate the separate timeout route to Expired.

## Find your way around

- **Zoom** with the mouse wheel; **pan** by holding **space** and dragging (or drag
  the background where a view allows it).
- **⌖ Fit** fits the whole diagram to the window.
- The **minimap** (bottom-right) shows the entire scene — click it to recenter there,
  or grab the visible-area box and drag it to pan. In the IntelliJ editor, use **Hide minimap**
  below the zoom controls to reclaim that space. **Show minimap** fits the drawing beside or above it.
- **⛶ (or `F`)** takes the diagram fullscreen; **Esc** (or `F` again) leaves.
- **Hover a node** to spotlight its neighbourhood: the node, everything one edge away
  and their connecting lines stay lit while the rest fades — the fastest way to read
  a dense map. The hover tooltip also shows the element's **description** (the free-text
  field you edit in its ficha), so you can read what a box means without opening it.

### Reading a functional analysis

Put a requirement and a use case that resolves it on the same view. The editor draws a dashed
realization arrow toward the requirement from each element in `resolvedByIds`. If you already drew
the same realization, the editor keeps that line and its label. Deleting the last explicit realization
for this pair also removes the matching resolver from the requirement. An analysis with no saved positions
opens with related boxes grouped together. Existing positions are preserved.

In a free-form view, a straight connection that crosses a third box can take a detour automatically.
Move an endpoint and the editor recalculates the path. Drag a bend to choose a route yourself.
Save the view to keep those bends when you reopen it. Automatic detours stay out of the view file.

### Three surfaces

The same scene renders three ways; toggle them from the toolbar:

- **2D** — the flat canvas (the default), where all editing happens.
- **⬦ 3D (or `V`)** — the diagram tilted into stacked plates, height = containment
  depth. Interactive: click selects, double-click opens an element, drag moves a plate.
- **∿ Yugo** — the model as a foldable tree.

## Pick a view

The **view selector** (top-left) switches what the canvas draws. Each view is a lens
on the same model:

| To work on… | Choose |
|---|---|
| The whole landscape, contexts and their relations | **System map** |
| Services, modules and infrastructure | **Distribution** |
| Aggregates, entities and references | **Aggregates** |
| A flow's pipeline | **Flows** |
| A [workflow](/manual/workflows/) and its steps | **Workflows** |
| Apps, pages and their wiring | **UI** |
| Data models and their [mappings](/manual/model-mappings/) | **Mappings** |
| ETL integrations | **Integraciones** |
| The causal narrative (read-only) | **EventStorming** |
| UML sequences | **Sequences** |

Each view keeps **its own sheet** — positions and per-element expansion are
remembered per view. See the [reference](/manual/graphical-editor/#views) for exactly
what each one shows.

## Read the system map

On **System map** every element starts as a **chip**. Click its **chevron** to
expand it: its children arrive as free boxes tied back by a grey **composition edge**
(filled diamond on the owner's side), cascading down to API operations. Strategic
relations are solid lines with DDD abbreviations; flows are dashed. A relation whose
endpoint you fold away **re-anchors to the nearest visible ancestor** rather than
vanishing. Flow colour reads live **coherence** — green OK, amber a missing relation,
orange a reversed one.

## Compare deployed versions in IntelliJ

In **Catalog**, open **Deployment matrix**. Each row represents a model service,
including services outside the current diagram. Columns combine model deployment
environments with the labels in `.modux/changes/deployments.json`. Labels are
case-sensitive. The editor reads this file whenever you open the dialog. Your
delivery process supplies the snapshot. Check the observation time and source
before acting on a version difference.

```json
{
  "environments": ["DEV", "PROD"],
  "deployments": [
    {
      "serviceId": "sales",
      "environment": "PROD",
      "desired": "1.3",
      "versions": ["1.2", "1.3"],
      "observedAt": "2026-12-01T10:00:00Z",
      "source": "delivery"
    }
  ]
}
```

The example shows **MIXED** in PROD and **UNKNOWN** in DEV. Omit `versions`
when there is no observation. An empty array confirms **STOPPED**. Supply an
ISO timestamp with a UTC offset whenever you include `versions`. A single
version shows **RUNNING** without a desired version, **MATCH** for an exact
match or **DRIFT** otherwise. List each version once and supply at most one
record per service and environment. The editor rejects unknown targets and
duplicate records. Closing the dialog leaves the diagram and snapshot unchanged.

## Add and wire elements

This is the heart of the editor. A few gestures cover most editing:

- **Add an element** — drag it from the **palette** onto the canvas. Dropping it *on*
  another element nests it where that makes sense (a page dropped on an app hangs from
  its menu, an aggregate on a context belongs to it).
- **Connect two elements** — select a node and drag its **blue handle** onto
  the target; on the map you then **pick the relation type**. Many nodes offer extra,
  colour-coded handles for typed links (an app's *home*, a CRUD page's *detail*/*new*…).
- **Rename** — press **`F2`** (or double-click the label on views where that edits text).
- **Draw it from the outside in** (C4 style) — in a view, drop a **System** and trace a line from an
  actor to it: it says *uses*. If nobody signs in, tick **Does not sign in** in the actor's properties. The same line goes to
  a **Service**, to another system or to an external one. It is told, and generates nothing. One view
  per level: the system and who uses it, the services it is made of, and what is inside each.
- **Retype a relation** — **double-click its label** to change the relation type.
- **Delete** — select and press **`Del`**. It removes the relation, or the empty
  element, with the usual integrity guards; deleting never silently loses wiring.
- **Undo / redo** — **`Ctrl+Z`** / **`Ctrl+Shift+Z`**, or the **Undo / Redo**
  buttons. Model changes and node moves share one history.

Press **`?`** at any time for the full shortcut list; the toolbar's footer also spells
out the gestures for the current view.

## Tidy the diagram

- **✨ Auto-layout** re-lays the current view with a proper graph algorithm — it places
  the nodes AND routes the lines **orthogonally** (horizontal/vertical) around the
  boxes, so the diagram reads like a wiring schematic. One **undo** brings back your
  previous arrangement.
- **Select first to scope it**: with elements selected, **✨ Auto-layout (N)** rearranges
  *only those* — kept where they are (their centroid doesn't move) so the rest of the
  diagram stays put. With nothing selected it re-lays the whole view.
- **A model with no geometry yet** (written by hand, or from a spec) needs none of this:
  the first time you open a view of it, it comes already laid out the same way.
- **↻ Lines** re-routes the **lines only**, on the current node positions — the
  companion for when you've placed the nodes yourself and just the lines look stale
  (e.g. after dragging a box). It moves nothing; it redraws each edge clean and
  orthogonal, and leaves them *live* so they follow later drags. A selection scopes it
  to that node's lines.
- **↔ Align / ↕ Align** line up the selected nodes (two or more): **↔** puts them
  on a shared row (same height), **↕** on a shared column (same vertical). They snap to
  the selection's centre so the group moves the least, and their lines re-route clean.
- Lines route around the boxes on their own as you drag; a line you **drag** splits into
  an adjustable bend point and becomes yours (the auto-router then leaves it alone).
- Node positions and bends are saved to the view's sheet automatically — no save button.

## Focus on a slice: curated views from a selection

Big models get busy. Carve a **curated view** that scopes the canvas to just the pieces
you care about:

1. **Select** what the view should contain — a **single click** picks one element,
   **Shift+click** adds more, or **shift+drag** the background to rubber-band a region.
2. A **⊞ View (N)** button appears in the toolbar — N is how many catalog members your
   selection maps to (a pure edge or note maps to none, and makes no view).
3. Type a **name** and press **Enter** (or click the button). The view is created and
   **opened**, seeded with the sheet you were looking at.

With no selection at all, **⊞ View** captures everything currently on screen instead.

Switch views with the **Vista:** selector; «todo el modelo» returns to the full model.
A view scopes the canvas to its members — relations and flows show when both endpoints
are in, entities follow their aggregates. Maintain membership from the **☰ Tree**
(tick elements in/out — it never deletes anything). Full details in
[Views & Large Models](/manual/views-and-large-models/).

## Design a page

On the **UI** view, **double-click a page** to open the **page designer**: a live
mockup inferred from the page's viewmodel. You edit *declarations* (a field's
stereotype, width, label; the layout), never pixels — the preview re-infers itself.
Drop layouts and components from the palette, wire a use case onto a button for its
action, a model for the viewmodel, a query for the listing. See [Pages](/manual/pages/).

## Trace a scenario

The **Sequences** view draws UML sequence diagrams over the catalog. Either **derive**
an ephemeral one from an entry point (a use case, API operation or event) and 📌 pin it,
or author one by hand: drop participants and drag lifeline → lifeline to draw messages.
A message with no mechanism behind it shows an amber warning with a **✨ materialize**
button that creates the backing piece. **⧉ Mermaid** copies it for a design doc.

## Everything is the spec

Nothing on the canvas is throw-away pixels. Elements and their wiring are real spec
changes (validated, undoable, visible in the YAML files). Geometry — positions,
sizes, edge bends, each sheet's expansion — lives in the spec's `diagrams` section,
which only *references* elements by id, so coordinates never leak into the elements
themselves. Delete a diagram sheet and you lose only the layout, never the model.

---

**Next:** the [Graphical Editor reference](/manual/graphical-editor/) for the exhaustive
per-view details, or [Views & Large Models](/manual/views-and-large-models/) to go
deeper on curated views.

## From requirements to services and contracts

In the IntelliJ editor, open **Design review** on the toolbar. Work in a single-project
catalog. Choose an existing functional analysis with uncontracted cases or start a new one.
Enter the objective and one requirement per line. The final category is optional.

```text
ORD01 | Sell | Issue a ticket when payment succeeds
ORD02 | Expire | Release a hold once its deadline passes
ORD03 | Renew | Extend a valid hold within two seconds | Performance
```

Preview and apply the analysis. Each case is linked to its requirement. The review reads
the current criteria through these links and preserves manually written descriptions.

For each case, enter the owning service, port, context and role. Reusing the same name
reuses the object, including one created earlier in this preview. A service can host several
contexts. Give Sell the Seller role and the user interface. Give Expire and Renew a separate
Scheduler role and choose internal execution or REST only. The default is internal. Nothing
schedules a task automatically. Configure the timer or workflow separately.

Enter fields such as `quantity:integer reference:string`. Use a space between fields.
The additional scope field, for example `propertyId`, travels alongside tenantId in the
input, result and optional event. These fields describe data, they do not enforce property
access. Configure access policies separately. Declaring an idempotency key likewise records
intent. Verify deduplication in the target service before relying on retries.

The preview runs the editor's command validation on a copy of the catalog. Review role
changes and paths before applying. REST routes store a relative path and display the
generated v1 URL. A context with a screen gets a model-backed form. The event suffix
creates a versioned contract per context. Configure producers and projections separately.
Use **All fields** to change existing contracts or complex access policies. Apply records
a single undo step through the editor's regular save mechanism. Add the new catalog
elements to the views where you want them shown.

### Compare analyses and revise architecture

Choose **Design review → Compare** and enter a reference project path. The other catalog
is read-only. Filter the list by origin, analysis title or requirement code. Select **Compare**
beside a reference. Review the codes, acceptance criteria and any conflicts. **Apply** imports
the functional analysis, requirements and case identities with local IDs. It leaves service
wiring and role grants in the source project. A repeated comparison reports zero changes.
Resolve conflicting codes, names and external resolvers explicitly before importing.

In **Architecture**, start a design or select an earlier HLA. Use **Refresh views**, enter
a new revision title and summary, then select analyses and view files. Review the additions,
retained paths and removals. Check unavailable paths before saving. Applying creates a
separate HLA preserving retained view comments, order and linked decisions. The comparison
is by file path. It does not snapshot the contents of diagrams that share the same path.
