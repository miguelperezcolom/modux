---
title: AI Agents, MCP Gateways & RAGs
description: The whole AI layer — internal and external agents, their tools, MCP gateways, knowledge bases and reactive triggers
---

[Review AI agent access](/manual/agent-review/) in the graphical editor before publishing an agent.

An **AI agent** is a first-class element of the model, at the same level as the
bounded contexts: an *automated consumer* of the system. Agents come in two kinds:

- **Internal agents** — ours. They act through tools, ground on knowledge, delegate
  to other agents, and can be *triggered by events*.
- **External agents** (`external: true`) — someone else's (a partner's copilot, a
  customer-facing assistant). They never touch internal elements directly: they enter
  through an **MCP gateway**, which curates and protects the surface they see.

```
  actor (person) ─────────▶ AI agent            event ──────▶ AI agent (reactive)
                               │
        ┌── tools ────────────┼──────────────────────────────────────┐
        ▼                     ▼                                      ▼
   use case (MCP)    query service · API or operation      external operation · MCP server
                     (real or proxy)                                 │
                              ├── delegates ──▶ another agent
                              └── knowledge ──▶ RAG ◀── read models · external tables ·
                                                        APIs · repos, webs, SharePoint…

  external AI agent ───▶ MCP gateway ───▶ MCP servers · APIs · operations · use cases · RAGs
```

## The connection matrix

| From | To | Declared as | Meaning |
|---|---|---|---|
| Actor | AI agent | `RoleEntity.aiAgentIds` | The person talks to the agent — a chat/supervision UI derives from it |
| Domain/application event | AI agent | `reactsToEventIds` | **Reactive agent**: the event triggers a run of it |
| AI agent | Use case | `allowedUseCaseIds` (flips `exposedAsMcp`) | Action tool, consumed through MCP |
| AI agent | Query service | `allowedQueryServiceIds` | Read tool |
| AI agent | API operation | `allowedApiOperationIds` | A published operation as a tool |
| AI agent | **Whole API — real or [proxy](/manual/graphical-editor/)** | `allowedApiIds` | Every operation of it, present and future, as tools |
| AI agent | External operation | `allowedExternalUseCaseIds` | Partner functionality as a tool |
| AI agent | External MCP server | `allowedMcpServerIds` | A whole external tool surface |
| AI agent | MCP gateway | `mcpGatewayIds` | One curated tool surface |
| AI agent | AI agent | `delegateAgentIds` | Delegation (agent-to-agent) |
| AI agent | RAG | `ragIds` | Knowledge: grounding before acting |
| MCP gateway | MCP server / API / operation / use case / RAG | `mcpServerIds` / `apiIds` / `apiOperationIds` / `useCaseIds` / `ragIds` | What the gateway aggregates and exposes |
| RAG | Read model | `sourceReadModelIds` | The domain projecting itself into an index |
| RAG | External system's table | `sourceExternalTableIds` | Structured legacy content, indexed in place |
| RAG | API — real or proxy | `sourceApiIds` | Content obtained by calling the contract |
| RAG | External system / bounded context | `sourceExternalSystemIds` / `sourceBoundedContextIds` | Coarse source: everything it owns |
| RAG | External content | `contentSources` (type + URI) | Unstructured content the RAG crawls |

## Agents

Create an agent from the context map's palette — **Agente IA** (internal) or
**Agente IA externo** (external, drawn dashed). Then drag its handle onto any tool,
another agent (delegation) or a RAG; every arrow above is a gesture, and Supr on the
arrow removes the link. API **proxies** count as APIs everywhere: dragging the agent
onto a proxy declares the same consumption, through the fronting system.

Deletion is symmetric by policy: **deleting an agent takes its links with it**, and
**deleting a tool** (an API, a proxy, an operation) **unlinks the agents** that
consumed it — never a dangling reference, never a blocked delete.

Lint keeps the layer honest:

- `agent-without-tools` (INFO) — an agent with no tool at all cannot act.
- `external-agent-direct-tools` (WARNING) — an external agent wired to internal
  elements directly; it should consume through an MCP gateway.
- `agent-delegation-cycle` (WARNING) — a delegation loop: the agent ends up
  delegating to itself.

## MCP gateways

An **MCP gateway** is *our platform component* that aggregates tool surfaces and
re-exposes them as one MCP endpoint:

- **aggregates** external MCP servers (published by external systems);
- **exposes** published APIs (whole, or single operations), use cases, and RAGs
  (retrieval as a tool).

It is the front door for external agents — and a convenient single surface for
internal ones. Create it from the palette (plug glyph) and drag its handle onto
whatever it should expose. `mcp-gateway-empty` (INFO) flags a gateway that exposes
nothing. How it is deployed and authenticated is a generation-time decision.

## Reactive agents

Dragging a **domain or application event onto an agent** declares that the event
triggers a run of it (`reactsToEventIds`): the agent stops being a purely passive
tool-holder and becomes an event consumer — triage an incident when `PagoRechazado`
arrives, draft an answer when `ReclamacionCreada` lands. The run's identity and
guardrails are a later decision; the model declares the reaction.

## RAGs

A **RAG** is a knowledge base an agent retrieves from. It declares *what it indexes*;
the pipeline (embeddings, chunking, refresh) is a later decision. Sources come in two
families — **structured** (elements of the map, declared as relations) and
**unstructured** (typed URIs):

| Source | Declared as | Gesture |
|---|---|---|
| **Read models** | `sourceReadModelIds` — the domain projecting itself into an index | Drag the RAG onto a read model |
| **External systems' tables** | `sourceExternalTableIds` — structured legacy content | Drag the RAG onto the table chip |
| **APIs (real or proxy)** | `sourceApiIds` — content obtained by calling the contract | Drag the RAG onto the API or proxy |
| **Whole external systems / contexts** | `sourceExternalSystemIds` / `sourceBoundedContextIds` — coarse: everything they own | Drag the RAG onto the system or the context |
| **External content** | `contentSources` — a typed URI | Select the RAG and use the **＋ Fuente** toolbar (type + URI) |

The curated type catalog for external content: `WEB`, `REPO`, `FTP`, `DATABASE`,
`BUCKET`, `SHAREPOINT`, `CONFLUENCE`, `DRIVE`, `FILESYSTEM`, `TICKETING`, `CRM` — the
field stays free-form in the meta-model on purpose, so an unforeseen kind can be
declared in the model's YAML without waiting for a release. Prefer the structured
relation over a URI whenever the source already exists on the map: the relation
survives renames, feeds the diff, and says *what* is indexed, not just *where*.

Content sources hang from the RAG as small dashed satellites on the context map;
structured sources draw teal «indexa» edges (a table hidden at the coarse level rolls
up to its system). Supr on a satellite or an edge removes that source; deleting the
read model, table, API or proxy unlinks the RAG automatically. Because read models
are kept fresh by [projections](/manual/projections/), a RAG fed from read models
knows exactly which events should refresh its index. A RAG exposed through an MCP
gateway serves retrieval to external agents too.

The `rag-orphan` lint rule flags a knowledge base no agent queries.

## In the EventStorming view

Agents with tools or knowledge join the narrative: agent → the commands it consumes
(MCP), agent → external systems (labelled with the operation or the MCP server), and
agent → RAG ← the read models feeding it.

## Governed in Baton

The AI a modux system uses is governed in [Baton](https://github.com/miguelperezcolom/ai-baton):
which tools an agent may call, with which roles, on which model and within which budget. When the
model has agents, generation writes Baton's catalogue entries (its GitOps format) into
`baton/catalogue/`:

- **`api-<service>-for-<agent>.yaml`** contains only admitted operations, their roles and an inline OpenAPI document.
- **`mcp-<service>-for-<agent>.yaml`** points at the matching Baton api-mcp endpoint.
- **`agent-<name>.yaml`** (`kind: agent`) — each internal agent: `systemPrompt`, the MCP servers of
  the services whose use cases it may call (`mcp`), its knowledge bases (`rag`), the agents it delegates to (`peers`), and
  `llm` (`default-llm` unless the agent names one: define that entry in Baton, keys never live in the
  repo). An agent with an **`outputModelId`** gets an `outputSchema` from that model — that is what
  publishes it to EventConductor.

```yaml
useCases:
- id: find-room
  name: FindRoom
  exposedAsRest: true
  aiOperationType: QUERY
  apiVersion: v2
  allowedRoles: [front-desk]
  outputModelId: room-summary
aiAgents:
- id: finder
  name: Finder
  allowedUseCaseIds: [find-room]
```

### Matching a seeded Baton deployment

Baton seeds a console-owned `assistant` and a model called `default-llm`. Modux publishes
Assistant as `modux-assistant`, including workflow and peer references. API and MCP ids
keep their existing service and agent slugs. A second agent resolving to the same id
stops generation. Review references and retire previously managed entries on upgrade.
Leave console-owned entries alone. Explicit `llm` values are preserved. If your deployment defines a
model called `default` (the previous fallback), write `llm: default` on the agents that use it. For a custom
seed or an empty deployment, provision the chosen model and check GitOps for skipped
or failed entries before activating the workflow.

### Reviewing the offer before publishing

Generate the full Spring project and inspect `baton/governance/contract.json` alongside the OpenAPI
spec in each API entry. Contract version 1 records the requested agent, operation, API version,
intent, access requirements, input and output classifications and decision. The API id joins
an allowed row to its specification. Point GitOps only at `baton/catalogue/`.

An internal agent must list the use case explicitly. A standalone `exposedAsMcp` flag grants
nothing to Baton. Without intent, token exchange, REST and role checks, the tool is withheld. So is a use case
with `allowedScopes`: the generated Spring services check roles, not scopes.
A QUERY may gather, transform and check preconditions. Review implementations separately for
side effects and resource access. A COMMAND is guarded in the service: an agent
[can only propose it](/manual/baton-commands/), and a person decides in the browser.
Delegation is a separate grant. Review the peer's tools as well.

Use a minimal DTO for each public shape. PII, SENSITIVE and unresolved nested shapes exclude the
operation. A restricted structured agent output stops generation. Only knowledge bases backed
entirely by resolved, unclassified read models are linked. Treat missing field labels as NONE
under the Modux model convention. Verify classifications, free text, actual retrieval indexes,
tenant isolation, workflow inputs, memory and trace redaction before enabling an agent.
Generation cannot inspect runtime values.

**Migration**. Retire previous service-wide entries, deleted agents and obsolete offers in Baton.
Check applied grants after reconciliation, including explicit empty lists. Review additions,
role or scope changes and schema diffs before rollout. Version incompatible APIs and test callers
before retiring the old version. Regenerating into the same folder deletes the files of offers that no
longer exist, and Baton's GitOps then deletes those entries. When the last agent leaves the model the
whole `baton/` folder goes, and Baton keeps what it had if its directory is missing: delete those
entries in Baton, or leave the directory empty.

### A workflow step done by an agent

The generated `docker-compose.yml` points the workflow engine at Baton when a workflow has an agent
step: `WORKFLOW_AGENTS_CATALOGUE_URL` (`BATON_WORKFLOW_AGENTS_URL`, by default
`http://baton-control-plane:8110/internal/workflow-agents`), read with the client credentials of
`workflow-agent-executor` at `BATON_TOKEN_URI` (by default the system's own Keycloak with a local
identity provider, else Baton's).


A step with **`agentId`** runs as EventConductor's `AGENT` step, executed by Baton: the step's
`description` is the task, the trigger event's fields are the input, and the answer (JSON) lands in a
process variable named after the step (`clasificar` below; read it with `json:parse(clasificar)`).
A later step's use case takes the fields the agent answered from that answer: an input field named
like a property of the agent's output model is sent as `${json:parse(clasificar).<field>}` (the rest as before).
It is not retried (a paid model call is not repeated) and times out in 5 minutes unless the step has
a `deadline`.

```yaml
steps:
- {id: clasificar, name: Clasificar, description: Clasifica esta petición especial, agentId: ag-clasificador}
```

`modux:validate` refuses (`agent-step`) a step whose agent does not exist, is external, or has no
output model.

### Deployment checks

An earlier agent-only workflow ran with Baton's control plane, EventConductor, the workflow
worker and Ollama. That exercise informed prompt formatting and the use of MCP identifiers.
Repeat it with the current catalogue before rollout. Check the effective tool list for each
agent, remove one grant and verify the removal. Confirm that delegated calls retain the
initiator's access restrictions. Verify that COMMAND tools return a pending review path and expose no approval headers.
Only an interactive decision at the service can execute a proposal.

### On behalf of the person

A tool keeps the roles of its use case (`requiredRoles`), and they are checked against **the person
the agent works for**, never a service identity with roles of its own:

- **With an identity provider in the model**, `mcp-<service>-for-<agent>` asks for a token for api-mcp
  (`callerToken: EXCHANGE`, `tokenAudience: baton-api-mcp`) and `api-<service>-for-<agent>` is called with
  `TOKEN_EXCHANGE` (api-mcp's client `baton-api-mcp`, audience = the service's client).
  - In a chat, that person is the user.
  - In an EventConductor workflow, it is **whoever started the process**: Baton's workflow worker
    exchanges the engine-signed task assertion (EventConductor task assertions) for the token.
  - api-mcp checks `requiredRoles` against that person's roles; the generated service validates the
    token and the use case checks the roles again. Each service takes only tokens meant for it: the
    generated `docker-compose.yml` sets `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_AUDIENCES` to its
    client (override with `<SERVICE>_JWT_AUDIENCES`).
  - With a **local** identity provider, the generated realm (`keycloak/<realm>-realm.json`, Keycloak
    26.4) has it all: a person's token carries every service and `baton-agent`/`baton-api-mcp` in its
    audience; the confidential clients `baton-agent`, `baton-api-mcp` and `workflow-agent-executor`
    (development secrets `dev-<client>-secret`) have standard token exchange, each allowed the
    audience it asks for (the agent runtime and the workflow worker: api-mcp; api-mcp: each service);
    the workflow client's service account has the role `workflow-agent-executor`. Checked against
    Keycloak 26.4: user → `baton-agent` exchange for api-mcp → `baton-api-mcp` exchange for the
    service, the person's roles kept at every hop. With an identity provider of your own, configure
    the same there.
  - No token for the person (task assertions off in the engine, IdP not trusting the engine): the
    step fails; it never falls back to a service identity.
- **Without an identity provider**, the agent gets no generated REST tools.
