---
title: Use Cases
description: Defining application-layer use cases in Modux
---

A **Use Case** is the primary unit of application behaviour in Modux. It sits in the application layer and orchestrates domain objects to fulfil a single business intent — create a booking, approve an order, send a notification. In hexagonal architecture terms it is the entry point driven by any inbound adapter (REST controller, UI page, message consumer, scheduler).

## Creating a use case

Add `modux/useCases/{id}.yaml` — name, input/output models, exposure options and the `steps` of its orchestration — and list the id in its bounded context's `useCaseIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Configuration

### Basic fields

| Field | Description |
|---|---|
| **Name** | Use case name (PascalCase, e.g. `CreateBooking`, `ApproveOrder`) |
| **Input model** | The model (DTO / value object) received as input |
| **Output model** | The model returned as output (optional) |
| **API version** | Version string for this use case's API contract |
| **Timeout (ms)** | Maximum execution time before the use case is aborted |
| **Transaction boundary** | `LOCAL` (single DB), `DISTRIBUTED` (2PC / XA), `SAGA` (compensating transactions) |
| **Policy** | `policy: true` marks reaction/automation logic that has the *shape* of a use case but expresses no business case — the lilac sticky of an EventStorming. Policies stay out of business catalogs and UI derivations; they exist to be invoked by event reactions (subscriptions, flows, processes, workflows). The linter warns when a policy has no trigger (`policy-without-trigger`) or derives a UI (`policy-exposed-as-ui`) |

### A model inside the input

A field of the input, or of the output, may be a whole model: the address of an order. It keeps its
name and travels whole — callers send it as an object (`"destino": {"calle": "…"}`), the OpenAPI
contract describes it as one, events publish it as one, and a workflow carries it from step to step.
Inside the generated code it is its JSON text, and an aggregate with a field of the same model keeps
it as it came. On screen, the form asks for its parts one by one (`Destino: calle`, `Destino: ciudad`).

When the model is that of an **aggregate**, the field is a reference to it instead: `cliente` is
`clienteId`, an id, in the command, the contract, the events and the workflows.

### What the system says, not the caller

A field of the input with `systemValue` is filled by the use case: `CURRENT_USER` (who runs it), `CURRENT_USER_NAME`, `NOW`,
`TODAY` / `BUSINESS_DATE` or `BUSINESS_NOW` (the [business date](/manual/business-date/)). The form does not
ask for it and a value that comes in a call is ignored, so a rule such as «somebody else approves it» can
rely on it.

### Required fields on the default form

For a use case exposed as UI, the default Mateu form and the command share the same
required-field rules for scalar inputs. `NotNull` requires a value. On text, `NotEmpty`
and `NotBlank` reject whitespace-only input. On numbers, booleans and dates both
become `NotNull`. A missing value differs from zero or false. Other rules such as
`Positive` still apply.

For default forms with scalar inputs and outputs and at least one required input,
the generated use case test invokes the form action with an empty form. It checks
the missing labels in the project's display language, verifies that the use case
was never called and exercises Jakarta Validation on the actual page fields.
This test runs with `mvn test` and needs no browser. Test keyboard navigation,
responsive layouts and specialized page templates separately.

### Page template (the UI first)

A use case exposed as UI is drawn, by default, as a form: its input, a button, its result. A query
use case usually wants one of **Mateu's page templates** instead — say which with `pageTemplate`,
and map the template's slots to the output's fields with `templateFields`:

| `pageTemplate` | What it draws | `templateFields` |
|---|---|---|
| `DASHBOARD` | The output's numbers as a band of KPIs (`MetricCard`), its `html`/`markdown` fields as tiles, its lists as tables | `items`, `chartLabel`, `chartValue` (a bar chart of one list), `chartType` |
| `TODO_LIST` | The output's list as a to-do list, bucketed | `id`, `title`, `group`, `caption` |
| `CALENDAR` | The output's list as events on a calendar | `id`, `title`, `date`, `endDate` |
| `SMART_SEARCH` | The input as search facets, the output's list as results (plus free text) | — |
| `ITEM_OVERVIEW` | One item: its key values on top, a tab per `html`/`markdown` content and per list. Opened by id from the URL, or from another page | `title` |

`itemUseCaseId` names the `ITEM_OVERVIEW` use case (same bounded context) a row, an event or a card
opens. The lists are output fields of type `array` of a model; that model's fields are the columns.

```yaml
id: uc-porRevisar
name: PorRevisar
outputModelId: m-pendientes          # publicaciones: array of m-pendiente-fila
pageTemplate: TODO_LIST
templateFields: { id: ref, title: titulo, group: tipo, caption: solicitadaPor }
itemUseCaseId: uc-previsualizar      # an ITEM_OVERVIEW
```

### Exposure

A use case can be exposed through one or more inbound adapters simultaneously:

| Flag | Description |
|---|---|
| **Exposed as REST** | Generates a Spring MVC `@RestController` endpoint |
| **Exposed as gRPC** | Generates a gRPC service stub |
| **Exposed as MCP** | Exposes as an MCP tool for LLM agents |
| **Exposed as async** | Consumed from a message broker topic |
| **Exposed as UI** | Generates a screen for it: a form with its input, a button and the result |

In the editor, **Screen** and **REST** are in the use case's main panel; the rest are under **All fields**.
A use case that a context owns and nobody can get to — none of these flags, and no page, event, schedule,
workflow or other use case that calls it — is generated all the same, so the check says it
(`use-case-without-way-in`).

#### REST options

| Field | Description |
|---|---|
| **HTTP method** | `GET`, `POST`, `PUT`, `DELETE`, or `PATCH` |
| **REST path** | URL path (e.g. `/bookings/{id}/approve`) |

#### gRPC options

| Field | Description |
|---|---|
| **gRPC service name** | Proto service name (default: `<Module>Service`; the first one set in the module wins) |
| **gRPC method name** | Proto method name (default: the use case's class name) |

The `exposedAsGrpc` use cases of a module become **one gRPC service** — the same operation as its
REST endpoint, projected to another protocol:

- the contract, `src/main/proto/<module>.proto` in the module (and `docs/grpc/` in the generated
  system): an rpc per use case, `<UseCase>Request` from the input model and `<UseCase>Reply` from
  the output model (empty when it has none). Scalars are proto3 `optional` (not sent ≠ zero),
  dates travel as ISO strings, nested models become messages, arrays `repeated`. Field numbers
  follow the model's field order: add new fields at the end.
- the stubs are compiled from it at build time (`protobuf-maven-plugin`, which fetches `protoc`),
  and `<Service>GrpcEndpoint` runs the use case, crossing request and reply through their JSON
  form, so there is no hand-written mapping. A request that does not fit the command answers
  `INVALID_ARGUMENT`; a failure, `INTERNAL`.
- the service runs a gRPC server (Spring gRPC) on its HTTP port + 1000 (`8081` → `9081`,
  `GRPC_PORT` overrides it), with reflection and health on, so `grpcurl -plaintext localhost:9081 list`
  shows it. Like the use cases' REST endpoints it is a service-to-service border: add credentials
  (Spring gRPC security) when the deployment needs them.

#### SOAP (`exposedAsSoap`)

The `exposedAsSoap` use cases of a module become **one WSDL**, the same operations as their REST
endpoints:

- the schema, `src/main/resources/soap/<module>.xsd` (and `docs/soap/` in the generated system): a
  `<UseCase>Request` and a `<UseCase>Response` element per use case, from its input and output
  models (every element optional, arrays unbounded, nested models as complex types, dates as
  `xs:date`/`xs:dateTime`). Namespace: `http://<package>/<module>`.
- Spring-WS builds the WSDL from it, served at `/ws/<module>.wsdl`; requests go to `/ws`.
- `<Module>SoapEndpoint` runs the use case, crossing the request element to the command and the
  result to the response element through their JSON form — no hand-written mapping.
- Like the REST endpoints, `/ws/**` is a service-to-service border (no login): tighten it when the
  deployment needs it.

#### MCP options

| Field | Description |
|---|---|
| **MCP description** | Human-readable description of the tool shown to LLM agents |

#### Async options

| Field | Description |
|---|---|
| **Topic name** | Message broker topic to consume from |
| **Consumer group** | Consumer group identifier |
| **Retry count** | Number of retries on processing failure |
| **Dead letter queue** | Topic for messages that exceed the retry limit |
| **Ordering key** | Field used to preserve message ordering |

### Performance

| Field | Description |
|---|---|
| **Cacheable** | Whether the result can be cached |
| **Cache TTL (seconds)** | How long the cached result is valid |

### Reliability

| Field | Description |
|---|---|
| **Idempotency enabled** | Deduplicate repeated calls with the same key |
| **Idempotency key field** | Input field used as the idempotency key |
| **Rate limit enabled** | Throttle incoming calls |
| **Rate limit (req/s)** | Maximum allowed requests per second |

### Security

| Field | Description |
|---|---|
| **Allowed roles** | RBAC roles permitted to invoke this use case |
| **Allowed scopes** | OAuth2 scopes required to invoke this use case |

## Steps

Steps describe the orchestration logic of the use case. They are executed in order and can be mixed freely:

| Type | Description |
|---|---|
| **Custom** | Hand-written logic (generates a `{Name}Steps` hook you implement in the `{service}-custom` module) |
| **ReadAggregate** | Load an aggregate root from its repository: by the command's `id` / `{aggregate}Id`, or by a natural key — a model field marked `identifier: true` (a locator) that the command carries under the same name |
| **CallAggregateOperation** | Invoke a named operation on an aggregate |
| **SaveAggregate** | Persist an aggregate root via its repository |
| **CallGateway** | Call an outbound gateway operation |
| **PublishDomainEvent** | Publish a domain event to the message broker |
| **CallUseCase** | Delegate to another use case |
| **CallQueryService** | Read from a query service operation |
| **ApplyModelMapping** | Transform data between two models via a mapping definition |

### What a custom step does

The code of a `Custom` step is yours, and modux does not write it. But the model can say what it does:

```yaml
steps:
  - id: step-find
    name: find
    type: Custom
    intent: Marks the loans that are late and announces each one.
    publishesEventIds: [loan-late]
    changesAggregateIds: [loan]
    readsIds: [member]          # aggregates, read models or query services it only looks at
```

It is optional, it generates no behaviour, and it is worth it: Event Modeling, the matrix, the scenarios and
«where it is used» then know about that code. The generated hook says it too, for whoever writes it.

Once the system is generated, `modux:validate` compares it with the code of the `{service}-custom` module and
warns with `custom-code-differs`:

- the code publishes an event or changes an aggregate **and the model does not say so** (if it only reads it, it is advice);
- the model says it publishes or changes something **and the code is not seen to do it**. Code nobody has written yet does not count.

**Check**, in the editor, shows the same, with a button to declare each thing.

It looks at the generated repositories, publishers and queries the code is given, and at the classes of the
custom module it leans on. SQL of your own or a message sent by hand is not seen, so no warning does not
prove that it does nothing else.

### From the graphical editor

Steps are also born on the context map (detail level). Drag **«Paso de caso de uso»**
from the palette onto a use case to add a `Custom` step — its *intent* is then stated
in the form. Steps with a counterpart on the map are created by drawing the relation
from the use case instead, and the relation types the step: another use case
(`CallUseCase`), a query service (`CallQueryService`), an application event
(`PublishApplicationEvent`), an external operation (`CallExternalUseCase`) or an
**aggregate** (`CallAggregateOperation` — when the aggregate has exactly one
operation it wires itself; otherwise the operation is picked in the form). The
use-case→aggregate relation draws an amber «opera sobre» edge, and Supr on any of
those edges removes the step behind it.

A call to a use case is placed **before** the first custom step (or the first publication):
it brings what the decision needs. When the called use case runs in **another service**, the
call goes over REST with nothing else to declare: the callee answers at `/v1/{use-case}` (to
signed-in callers: the caller's identity travels with the call), the caller gets a client (`application/out/remote/{UseCase}Client`, at `{SERVICE}_URL`), and the
custom steps after the call receive its answer as a parameter:

```java
ComprarResult comprar(ComprarCommand command, ConsultarPrecioClient.Response consultarPrecio);
```

A call to an **external system's operation** (`CallExternalUseCase`, drawn from the use case to
the operation) is the same kind of call, to a real process: `POST {path}` (default `/{name}`) at
`{SYSTEM}_URL`, whose default is the system's `baseUrl`. The operation declares what it receives
and answers (`inputModelId`, `outputModelId`; without an input model the use case's own input
travels), and its answer reaches the steps after it. The compose file passes `{SYSTEM}_URL` on,
pointing a `localhost` default at the host (`host.docker.internal`), since the partner is not part
of the compose network.

Either way, when the other side says no (a 4xx), the caller rejects with the same
`BusinessRuleException` and the message the other side gave, not an unexpected error.

### The pipeline shape

Every operation of an information system has the same shape: **gather data → transform it → write it somewhere or return it**. Each step type plays one of those roles:

| Phase | Step types | Role |
|---|---|---|
| **Gather** | `ReadAggregate`, `CallQueryService` | bring data in |
| **Transform** | `ApplyModelMapping` | reshape it (declaratively; use `Custom` when the logic deserves code) |
| **Custom** | `Custom` + `intent` | logic that deserves code: state the *intent* in natural language — it becomes javadoc in the scaffold and [`ai-complete`](/manual/ai-completion/) proposes the implementation |
| **Write** | `CallAggregateOperation`, `SaveAggregate`, `PublishDomainEvent`, `CallGateway` | produce an effect |
| **Return** | the use case's **output model** | give data back to the caller |
| — | `CallUseCase` | compose another pipeline |

If a use case doesn't fit *gather → transform → write/return*, that is usually a sign it is two use cases. The linter asks the pipeline questions for you: `use-case-pipeline` flags use cases whose steps only gather/transform with no output model, and `operation-pipeline` flags aggregate operations that neither set state, emit events nor return.

Each step has:

| Field | Description |
|---|---|
| **Name** | Step label (used in generated code and tracing) |
| **Type** | One of the types above |
| **Aggregate** | Target aggregate (for `ReadAggregate`, `CallAggregateOperation`, `SaveAggregate`) |
| **Operation** | Aggregate operation to invoke (for `CallAggregateOperation`) |
| **Gateway** | Target gateway (for `CallGateway`) |
| **Gateway operation** | Gateway method to call (for `CallGateway`) |
| **Domain event** | Event to publish (for `PublishDomainEvent`) |
| **Use case** | Nested use case to invoke (for `CallUseCase`) |
| **Model mapping** | Mapping definition to apply (for `ApplyModelMapping`) |

### What the steps have at hand

A step takes its inputs from what the use case has at hand, **matched by field name, newest first**:
the command, then what each earlier step produced — a mapping's target, a gateway's answer, another
use case's response, an aggregate it created or loaded and, once that one is saved, its
`{aggregate}Id`. When every input is at hand the step is real code; when one is missing it becomes a
hook. Naming fields alike across the models a pipeline chains is what lets it generate.

**A new aggregate is born from the pipeline.** A `SaveAggregate` of an aggregate nothing loaded, or a
`CallAggregateOperation` of an operation of type `CREATE` (the aggregate's factory), builds it from
what is at hand. **A domain event is emitted by its aggregate**: the `PublishDomainEvent` step goes
in the aggregate operation that causes it, and the use case dispatches it right after saving that
aggregate. The iPaaS pattern's `ConfirmarReserva` — a call to another service, a new reservation and
its event — generates whole, with no hook:

```java
var bloquearHabitacion = bloquearHabitacionClient.call(new BloquearHabitacionClient.Request(
        command.localizador(), command.hotelCodigo(), command.fechaEntrada(), command.fechaSalida()));
var reserva = Reserva.of(command.localizador(), command.hotelCodigo(), command.fechaEntrada(),
        command.fechaSalida(), command.nombreCliente(), command.emailCliente(), command.importe(),
        bloquearHabitacion.codigoBloqueo());
var reservaId = reservaRepository.save(reserva);
reservaConfirmadaPublisher.publish(new ReservaConfirmada(String.valueOf(reservaId.value()), ...));
result = new ConfirmarReservaResult(String.valueOf(reservaId.value()), ...);
```

A field of the aggregate that nothing at hand has (or a value object, or a list) leaves the creation
as a hook, with that as its intent. The lifecycle's state field may be missing: the factory sets it.
So may a field the `CREATE` operation sets to a plain number, `true` or `false`: a `SetField` of `paid` to `0` is an
invoice born with nothing paid. A `SetField` with any other value leaves the creation as a hook.

### What an event carries is not what the caller gets

An event published after the last custom step takes each field from the **result** first, then from the
**command**. A field it needs that is in neither — a confirmation link, a token, a pickup code — is handed
over by that custom step next to the result, in a generated `{UseCase}Outcome` record:

```java
public record SuscribirmeOutcome(SuscribirmeResult result, String suscriptorId, String enlace) {}
```

The event is built from the outcome; the caller only gets `outcome.result()`. So give the use case the
output model the caller should see and the event the model its consumers need: a double opt-in returns
«check your email», not the link that the email carries.

## What gets generated

For each use case Modux generates:

- `{Name}UseCase.java` — concrete Spring `@Service` (locked, regenerated) that runs every step; non-`Custom` steps are fully generated
- For each `Custom` step: a `{Name}Steps` interface (the hook, in the generated module) plus a write-once `Default{Name}Steps` `@Component` scaffolded in the `{service}-custom` module. The use case calls the hook via Spring; you fill in the body. See [Generating code → two zones](/manual/generating-code/#generated-code-vs-your-code-two-zones)
- `{Name}Command.java` — the command/request record
- REST controller, gRPC stub, MCP tool registration, or async consumer — depending on exposure flags
- Security annotations (`@PreAuthorize`) based on allowed roles and scopes
- Caching annotations (`@Cacheable`) if cacheable is enabled

## Who may call it over REST

A use case's REST endpoint (`/v1/{use-case}`, also when it exists because a workflow, an ACL or
another service calls it) answers **signed-in callers only**: the system's login cookie, the
identity provider's JWT, or HTTP Basic (scaffold users, the workflow engine's system identity).
Anonymous calls get `401`. On top of that, `allowedRoles` decides which of them may run it.

Mark a use case `publicAccess: true` only when it really is public — a price lookup a public
web page calls, say. Its endpoints (its own and the operations of drawn APIs that run it: that
method and path, nothing else) then answer without signing in. It lifts the sign-in only: a use
case that also names roles still runs only for them, so an anonymous caller gets `403`.

```yaml
name: ConsultarPrecio
publicAccess: true
```

A model with no roles and no identity provider declares no authorization at all: its services
stay open, as before.

