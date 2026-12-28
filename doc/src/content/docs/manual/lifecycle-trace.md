---
title: Trace a requirement through the lifecycle
description: Follow requirements, functional analyses, architecture views, decisions and evidence in the editor.
---

Open a requirement, functional analysis or HLA in the visual editor. In **Main**, expand **Lifecycle trace**. The panel reads existing links. Selecting a link opens the original element for inspection or editing.

## Review a change

Suppose a cancellation now requires a second approver.

1. Select the cancellation requirement. Follow its functional analyses to identify which designs refer to them. Open each relevant HLA and check its revision.
2. In the HLA trace, search for the requirement by title or ID. You can also search by resolver or scenario name. The list shows 20 requirements per page. A requirement shared by several analyses appears once with its sources.
3. Check the criterion and open the linked use case. Resolvers include explicit assignments, drawn relationships and use cases with scenarios that cite the requirement. Select a scenario to open its use case and check that it exercises rejection as well as approval.
4. Open a saved view showing the resolver. Check where the approval happens and inspect the linked architecture decisions. Save any changes to view membership before comparing again.
5. Expand **Lifecycle fields recorded**. Review revision, governance, acceptance, maintenance and retirement. Record the change reference under governance. The count measures populated fields only. Verify the actual review and release approvals in [Changes](/manual/change-management/).
6. Run `mvn modux:af` and inspect the results. A linked scenario or evidence reference alone cannot establish that the check passed.

## Interpret gaps

Use **Only requirements with gaps** to isolate missing criteria, missing resolvers, unresolved references and requirements lacking both a scenario and an evidence reference. Missing analyses, decisions and view files are reported separately from the requirement count.

In an HLA, the panel also flags requirements when none of their known resolvers appears directly in a saved design view or among the cited decisions. This is a local check of saved membership. The Maven report can follow additional transitive relationships. When the host has no view inventory or a listed file is missing, the panel skips the absence check. Resolve missing references before interpreting coverage.
