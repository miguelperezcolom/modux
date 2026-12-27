---
title: Review AI agent access
description: Trace an agent's declared tools, delegates, workflows and data sources in the graphical editor.
---

Before publishing an agent, review what it can ask for and what may come back. For example, an order assistant may need the shipping status while its support delegate also has access to a customer's contact details.

## Follow an agent from the catalog

1. Open a Modux view in IntelliJ. When the model contains an agent, the catalog offers **AI agent review** below the deployment matrix.
2. Select an agent. The panel lists the use cases in its `allowedUseCaseIds`. A separate section for each linked MCP gateway shows that gateway's use cases and retrieval sources. The panel also lists IDs of linked APIs, API operations, query services, external operations and MCP servers. Review these additional interfaces independently.
3. Check REST and MCP separately. A check mark records the corresponding exposure flag on the use case. The operation kind comes from `aiOperationType` when available. Older or unrecognized declarations show **Unknown**. Never assume an unknown operation is read-only.
4. Review the declared roles, scopes and permission ID. **Public** marks explicit public access. **Anonymous** identifies an anonymous actor linked to a use case. **No explicit access rule** calls for review of project defaults, the generated service and the deployed identity configuration.
5. Follow the workflow and step names to see where the agent runs. Each reachable delegate has its own section, including its own tools. A shared delegate appears once, even in a cycle. Delegation does not establish an authorization grant.
6. Select a linked name to close the review and open **All fields** for that element. Use the existing [agent connections](/manual/ai-agents/) to change the model, then reopen the review. The panel reads the in-memory model, including unsaved edits.

## Set the operation type

Select a use case and open **Main → AI operation type**. Choose **QUERY** for a read-only operation or **COMMAND** for an action with side effects. Choose **Unknown** to remove the declaration. Save and reopen the review to confirm the value. Changing this field leaves the agent's tool selection, exposure flags and access rules unchanged. Use a generator that supports `aiOperationType` before saving a classified operation.

## Read the data paths

The input, result and structured answer sections show field paths marked `PII` or `SENSITIVE`. For example, `buyers[].contact.phone` identifies a nested field in a collection. The review follows model references, mixins, entities and value objects with a declared model. It flags unresolved and recursive paths as **Unknown** and bounds each traversal to keep the editor responsive.

For each RAG, inspect the referenced read models, content source types and declared external sources. A read model without an explicit shape uses its source aggregate's model when available. The panel does not fetch external data, open content URLs or display prompts, example payloads or source URIs.

A dash in a data column means the traversal found no classified field. Unmarked data may still contain personal information. Review custom transformations, free text, retrieved documents, tool responses and logs. Verify the generated tool catalog and test authorization with representative callers before rollout. The panel only reads declarations and never invokes an agent or grants permissions.
