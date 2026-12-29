---
title: Importing Existing Specs
description: Bootstrap your Modux model from OpenAPI, WSDL and AsyncAPI files, or from the tables of an existing database
---

Instead of defining every gateway, operation, event and subscription by hand, Modux can read existing API contracts and write the model elements for you. The importers are goals of the [Maven plugin](/reference/maven-plugin/), run from the project that holds the model:

| Goal | Source | Creates |
|---|---|---|
| `import-api` | OpenAPI 3.x YAML / JSON, or WSDL 1.1 | A **first-class API** with its operations (+ typed models for OpenAPI) |
| `import-openapi` | OpenAPI 3.x YAML / JSON | A **gateway** + its operations (something the system calls) |
| `import-database` | A database that already exists | An **external system** with its tables, and a model for what a row of each one is |
| `import-asyncapi` | AsyncAPI 2.x / 3.x YAML | Domain events + subscriptions of a bounded context (+ payload models) |

All importers use **upsert** semantics with deterministic ids: if an entity with the same id/name/topic already exists it is updated in place; otherwise a new entity is created. You can re-import as the external spec evolves and Modux will keep the model in sync.

## `import-database`: a system that already exists, from its tables

```bash
export MODUX_DB_PASSWORD=…
mvn modux:import-database -Dmodux.system="Old ERP" \
  -Dmodux.dbUrl=jdbc:postgresql://localhost:5432/erp -Dmodux.dbUser=reader -Dmodux.dbSchema=sales
```

An old system often has no contract, but it has tables. This reads **their structure, never a
row**, and leaves in the model an external system with its tables and, for each one, a model
of what a row is: its columns with their types, and which are required. Its key and the
tables it points to are said in the description. What the database says of a column (its comment) is the
label of the field when it is short, and goes in the description of the table when it is long. From there a table is
[read or captured](/manual/projections/) and
[translated](/manual/model-mappings/) to your own words like anything else.

- **Where the database is does not go to the model**, nor who reads it. The password comes from
  the environment variable `MODUX_DB_PASSWORD` (another one with `-Dmodux.dbPasswordVariable`).
  A user that can only read is enough.
- `-Dmodux.dbTables='orders|order_.*'` reads only those tables: the part being worked on, not
  the whole database. Views are not read.
- A column called like a word of Java gets an underscore: `class` is the field `class_`. Its values are read
  just the same.
- **Reading it again** brings the columns that are new and takes out the ones that are gone,
  with a warning. What was added by hand stays: names, labels, how changes are captured, the
  fields that say what happened to a row.
- PostgreSQL works as is. For another database add its driver to the `<dependencies>` of the plugin.

## `import-api`: a contract as a first-class API

```bash
mvn modux:import-api -Dmodux.filePath=contracts/payments.yaml
```

The format is detected (a `.wsdl`, or a contract that declares `definitions` and mentions
neither `openapi` nor `swagger`, is a WSDL). The contract **is** the element: it lands as a
**first-class API** on the map (`apis/api-<title>.yaml`, named after the contract's title),
its operations waiting to be **wired to whoever implements them** — a bounded context
(coarse), a use case or a policy (fine). Wire each operation by dragging its handle in the
[graphical editor](/manual/graphical-editor/) (or by setting its target in the YAML);
re-importing an evolved contract updates the operations and **preserves the wiring**. The
`api-operation-unwired` lint rule flags published operations nobody implements.

`-Dmodux.apiId=<id>` lands the operations on an API that already exists instead of creating
one from the title. `-Dmodux.modelPath` points at the model when it is not `modux/` (or
`.modux/`).

:::note
The importers that turned a contract into operations of an **external system**, or into
use-case stubs of a **bounded context** (REST from OpenAPI, plain from WSDL), were part of
the modux web UI and have no Maven goal yet.
:::

## OpenAPI → Gateways

An OpenAPI file describes an external HTTP API your system depends on. Modux maps it to a `Gateway` with one `GatewayOperation` per HTTP method + path combination.

### From the command line

```bash
mvn modux:import-openapi \
  -Dmodux.filePath=/path/to/openapi.yaml \
  -Dmodux.serviceId=my-service-id
```

They write into the project's model: `modux/` (or `.modux/` when there is no `modux/`);
`-Dmodux.modelPath=…` points them elsewhere.

`serviceId` is optional. When provided, the gateway is automatically added to the service's `gatewayIds` list.

`operations` imports only the operations an integration uses — by `operationId` or as `METHOD /path`,
separated by commas — and only the models they reach, nested ones included. Big specs need it: a hotel PMS's
reservation API alone can have hundreds of operations. A name that matches no operation fails
the import.

```bash
mvn modux:import-openapi -Dmodux.filePath=apis/pms-reservations.json \
  -Dmodux.operations="postReservation,DELETE /hotels/{hotelId}/reservations/{reservationId}"
```
The gateway is written to the repository's model (`modux/`, or `.modux/` when there is no
`modux/`), like every other goal; `-Dmodux.modelPath` points it elsewhere.

### What gets created

Given this OpenAPI fragment:

```yaml
info:
  title: Payment API
servers:
  - url: https://api.payments.example.com
paths:
  /payments:
    post:
      operationId: createPayment
  /payments/{id}:
    get:
      operationId: getPayment
    delete:
      operationId: deletePayment
```

Modux creates:

- One `Gateway` named **PaymentApi** (the title turned into a valid identifier) with `baseUrl = https://api.payments.example.com`
- Three `GatewayOperation` entries: `createPayment`, `getPayment`, `deletePayment`
- One **typed `Model`** per schema in `components.schemas`, with a field per property (primitives mapped to Modux field types; `$ref` properties become references to the corresponding model)

### Typed request/response models

Each operation's `inputModelId` and `outputModelId` are wired to the models derived from its request body and `2xx` response schema (a `$ref`, or an array of `$ref` for list responses). The generated gateway adapter then exposes **typed methods** instead of untyped stubs. A field that is another schema becomes that model's record, and an array of one a typed list
(`List<Reservation>`), so nested bodies travel as they are; [model mappings](/manual/model-mappings/)
reach into them with paths.

### Real-world specs

Published specs are rarely tidy; the importer reads them as they are (a hotel PMS's reservation API, Swagger 2.0
with hundreds of schemas, imports and generates without touching it):

- A reference wrapped in `allOf` to attach an example is the reference.
- A schema that is only a list of another one is not a model: a field pointing at it is a list.
- Shared parameters (`$ref`) are resolved. Credentials are not arguments: an `Authorization` header and
  an application/API key header become the gateway's auth (read from configuration), and optional
  headers shared by the whole API (a trace id, a locale) are left out.
- A field whose name is not a Java identifier (`package`, `x-rate`) gets a safe Java name and keeps
  its own on the wire.
- A field the spec leaves untyped (an inline object, an array of plain values) keeps the JSON it
  receives as text instead of failing the answer.
- Request bodies leave out empty fields.

### Path and query parameters

OpenAPI `path`, `query`, `header` and `cookie` parameters are captured per operation and become typed method arguments. The generated adapter binds them automatically: path placeholders (e.g. `/pets/{petId}`) and query parameters are expanded from the call's arguments, header parameters are set on the request headers, and cookie parameters are added to the `Cookie` header. Parameter names that aren't valid Java identifiers (e.g. `X-Trace-Id`) are turned into camelCase arguments while the original name is used on the wire.

A use case's `CallGateway` step fills each parameter from what it has at hand, by name, or by the same
name once case, separators and a leading `x-` are set aside (`x-hotelid` ← `hotelId`); a required one
nothing provides turns the step into a hook.

Parameters are also editable by hand: each gateway operation has a parameters list in the gateway's YAML, and a re-import preserves it.

### Auth detection

The gateway's `authType` is inferred from the OpenAPI `securitySchemes`:

| OpenAPI security scheme | Modux `authType` |
|---|---|
| `apiKey` | `ApiKey` (header name captured) |
| `http` + `bearer` | `BearerToken` |
| `http` + `basic` | `Basic` |
| `oauth2` (client credentials) | `OAuth2ClientCredentials` (token URL + scopes captured) |

Fill in the actual credentials (keys, tokens, client secret) after import.

A schema that is only a named value — an enum such as a PMS's `profileTypeType: {type: string, enum: [Guest, Company, …]}`, or a constrained string or number — is not a model: a field that references it is a **basic field** of that type (so a mapping can set `profileType` to `Company`).

### Re-importing

Running the importer again with the same file updates the gateway's operations and the derived models in place. The gateway ID, any credentials you configured, its base URL (once set) and rate-limit configuration are preserved; operations and models are refreshed:

- an operation already in the gateway (by name) **keeps its id** — use-case steps point at it — and its timeout, retry and circuit-breaker settings; its method, path, models and parameters follow the spec;
- new operations are added;
- with `-Dmodux.operations` the import is **narrowed**, so it adds to the gateway: operations it did not bring stay (import `postReservation` today and `putReservation` next month);
- a whole-spec import drops the operations the spec no longer has.

Only the elements that changed are written: a hand-written model file keeps its comments and layout. (An element the loader normalises — a workflow step without a `type` — is written out normalised the first time anything is saved.)

---

## AsyncAPI → Domain Events and Subscriptions

An AsyncAPI file describes the event-driven interface of an application: which messages it sends and which it receives. Modux reads it from the point of view of that application, as the AsyncAPI spec defines it, and writes the elements into a bounded context:

| AsyncAPI 2.x | AsyncAPI 3.x | Becomes |
|---|---|---|
| `subscribe` (the application **sends**) | `action: send` | a **domain event** published on the channel's topic (`publishAsIntegrationEvent: true`) |
| `publish` (the application **receives**) | `action: receive` | a **subscription** to the channel's topic (idempotent) |
| the message `payload` (an object schema) | the message `payload` | a **model**: the event's `modelId`, the subscription's `inputModelId` |

:::caution
In AsyncAPI 2.x the verbs are from the point of view of the *other* side: `publish` means
"others publish here, the application consumes". Earlier versions of Modux read them the other way round.
:::

### From the command line

```bash
mvn modux:import-asyncapi -Dmodux.filePath=contracts/streetlights.yml
```

A provider usually publishes **its own** contract: what it sends, your context receives. Import it
with `-Dmodux.asConsumer=true` and it reads the other way round — its sends become your
subscriptions:

```bash
mvn modux:import-asyncapi -Dmodux.filePath=specs/crs-events.asyncapi.yaml \
  -Dmodux.boundedContextId=bc-acl-crs -Dmodux.asConsumer=true
```

The bounded context that owns what is imported is `-Dmodux.boundedContextId=<id>`. When the model
has exactly one bounded context it is that one; when it has several the goal fails, listing them,
and writes nothing. The context lists every event and subscription it owns (`domainEventIds`,
`subscriptionIds`), so they are generated with it. Like `import-openapi`, it writes to the
repository's model (`-Dmodux.modelPath` to change it).

### What gets created

Given this AsyncAPI fragment:

```yaml
asyncapi: "2.6.0"
info:
  title: Order Service
channels:
  order.created:
    subscribe:            # the application sends
      operationId: publishOrderCreated
      message:
        name: OrderCreated
        payload:
          type: object
          properties:
            orderId: {type: string}
  order.shipped:
    publish:              # the application receives
      operationId: onOrderShipped
      message:
        name: OrderShipped
```

Modux creates, and adds to the bounded context:

- `domainEvents/ev-publish-order-created.yaml`: the domain event **PublishOrderCreated**, `topicName: order.created`, `modelId: model-aapi-order-created-payload`
- `models/model-aapi-order-created-payload.yaml`: **OrderCreatedPayload** with its `orderId` field
- `subscriptions/sub-on-order-shipped.yaml`: the subscription **OnOrderShipped**, `eventName: OrderShipped`, `topicName: order.shipped`

Names come from the `operationId` (else the message name, else the channel), PascalCase. A payload
that `$ref`s a schema is named after it (`model-aapi-<schema>`); an inline one after its message.
A subscription is created without actions: wire what it does (call a use case, feed a projection…)
in the model.

A channel with parameters (`orders.{region}.created`) is kept verbatim as the topic, with a warning:
a Kafka topic name cannot contain braces, so set the real topic in the model.

### Re-importing

Ids are deterministic (`ev-<name>`, `sub-<name>`, `model-aapi-<name>`), so importing an evolved
contract again updates the same elements: the topic, name, payload model and description are
refreshed; what you configured afterwards (actions, consumer group, retries, DLQ…) is kept. An
element imported earlier under another id is found by its topic and updated in place.

---

## Typical bootstrap workflow

1. Collect the OpenAPI / AsyncAPI files from the teams or services you integrate with
2. Run the importers to seed the model
3. Fill in the missing model references (by hand, with an AI agent or in the graphical editor) until `mvn modux:validate` is clean
4. Run `mvn modux:generate` to generate the full project

```bash
# Import external REST APIs as gateways
mvn modux:import-openapi -Dmodux.filePath=apis/payments.yaml -Dmodux.serviceId=orders-svc
mvn modux:import-openapi -Dmodux.filePath=apis/inventory.yaml -Dmodux.serviceId=orders-svc

# Import the async event contracts
mvn modux:import-asyncapi -Dmodux.filePath=events/orders-events.yaml -Dmodux.boundedContextId=bc-orders

# Generate the full project
mvn modux:generate
```

**Objects declared in place** (`reservationProfiles: {type: object, properties: …}`, or an array whose
`items` is such an object) become models of their own, named after where they are
(`hotelReservationTypeReservationProfiles`), so their fields are typed instead of JSON text.

**Schemas shared by two specs** of one vendor (a PMS's `companyType` in its reservation and its profile
APIs) land on the same model: importing one keeps the fields only the other has, so a mapping that
writes them does not break.

## ArchiMate

A team that already has an architecture model in [Archi](https://www.archimatetool.com/) (its
`.archimate` file) or in any EA tool that exports the **Open Group Model Exchange File Format** can
bootstrap the catalog from it:

```bash
mvn modux:import-archimate -Dmodux.filePath=architecture/hotel.archimate
```

| ArchiMate | modux |
|---|---|
| ApplicationComponent | bounded context (property `subdomain` = CORE/SUPPORTING/GENERIC sets its subdomain) |
| ApplicationComponent with property `modux` = `external` | external system |
| ApplicationEvent that a component triggers, flows to, realizes, is assigned or composes | domain event of that context |
| anything else (actors, nodes, data objects, motivation…) | ArchiMate element: drawn and related, no code |
| every relationship | ArchiMate relation (except the one that made an event its context's) |

Only the model is read, not the diagrams. Ids derive from the ArchiMate ids, so importing an evolved
model again updates names, descriptions and subdomains in place and keeps what was modelled in modux
since (aggregates, use cases, fields of the events…). The file is read with DTDs disabled.
