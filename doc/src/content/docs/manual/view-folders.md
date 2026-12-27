---
title: Organize views in folders
description: Create and find IntelliJ view documents by domain, feature and design stage.
---

A view is a physical `*.modux-view.yaml` file. Several diagrams can show the same use case from different angles. Each file keeps its own membership, positions and routing. The definitions of the use case and its related elements stay in the shared model catalog.

## Choose a layout

Keep the `views/` directory beside `modux/` or `.modux/`. A useful convention is `views/<domain>/<feature>/{01-af,02-hla,03-dt}/`. The stage names are ordinary directory names. Modux does not require this convention.

```text
.modux/
views/
  sales/
    orders/
      01-af/
        overview.modux-view.yaml
        scenarios.modux-view.yaml
      02-hla/
        overview.modux-view.yaml
        integrations.modux-view.yaml
      03-dt/
        order-lifecycle.modux-view.yaml
  inventory/
    reservations/
      01-af/
        overview.modux-view.yaml
```

| Stage | Question | Example content |
| --- | --- | --- |
| 01-af · Functional analysis | What does the business need? | Actors, requirements, use cases and scenarios |
| 02-hla · High-level architecture | Which components collaborate? | Contexts, services, APIs, events and infrastructure |
| 03-dt · Technical design | How will each component work? | Aggregates, commands, projections, policies and storage |

## Create a view

From the IntelliJ project tree, select the project root and choose **New → Modux View**. Enter `views/sales/orders/01-af/Overview`. You can also select an existing stage folder and enter just `Overview`. Paths are relative to the selected directory.

From an open Modux canvas, choose **Views**. The creation field already shows the `views/` prefix. Enter `sales/orders/02-hla/Overview` and choose **New view**. This creates missing directories and opens the new document. An existing document at that path opens with its contents intact.

Use forward slashes and omit the file extension. Only the title becomes a filename slug. The plugin gives each new document a unique `viewId`, so both Overview diagrams can coexist. Drag existing elements from the catalog to reuse them. Save, close and reopen to verify the layout.

## Find and maintain views

Choose **Views** and search by title, domain, feature or stage. The list shows the path relative to the model root. Select the exact path to open it. Existing flat views and legacy typed filenames remain usable. Discovery skips hidden directories, generated output folders, symbolic links and projects with their own catalog.

[High-level designs](/manual/functional-analysis/) refer to the full relative path, for example `views/sales/orders/02-hla/overview.modux-view.yaml`. When moving or renaming a file in IntelliJ, keep its `viewId`, update the affected HLA references and save the view again to refresh its adjacent SVG. A filesystem copy retains the original ID. To make an independent copy, assign a new ID or start with **New view**.
