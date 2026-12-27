# Ontología del metamodelo de Modux

[`modux-ontology.yaml`](modux-ontology.yaml) formaliza el **metamodelo** de Modux (el DSL de
`.modux/`, no el dominio de ningún usuario): qué conceptos existen, cómo se relacionan y qué
reglas debe cumplir un modelo. Tiene tres usos previstos: validación semántica, contexto cerrado
para que un LLM traduzca intención → modelo, y mensajes de error que un LLM pueda usar para
autocorregirse.

Es **solo análisis**: no cambia nada del generador. Fuente de verdad: el código en el commit
indicado en `metamodelOf`. Lo que afirman los docs y el código no confirma está marcado
(`claimedByDocs`, `notes`, `openQuestions`).

## Cómo se ha construido

- **Atributos, tipos y cardinalidades**: extraídos mecánicamente del JSON schema que genera
  `ModelJsonSchemaGenerator` (copia en `sample/hla-booking/model-driven-store-schema.json`). Es
  el mismo schema que la skill `modux-model` llama «el metamodelo». Cada campo `*Id/*Ids` lleva
  `ref` con el concepto al que apunta según su nombre.
- **Definiciones, relaciones, artefactos generados y axiomas**: escritos a mano leyendo el código.
  Cada uno lleva `sources`, `enforcedAt` o `evidence` con `ruta#Método`. Un script comprobó que
  **todas** las rutas existen y que cada método citado aparece en su fichero.
- Vocabulario cerrado: un único `id` por concepto. Los sinónimos del código y los docs van en
  `synonyms` y en `vocabularyClashes`.

## Ficheros clave del código

| Qué | Dónde |
|---|---|
| Raíz del modelo (61 tipos de elemento) | `model-driven-generator/…/infra/out/persistence/file/AllData.java` (+ `ElementTypeRegistry`) |
| Records YAML de cada tipo | `…/infra/out/persistence/file/*Entity.java` |
| Schema del metamodelo | `…/infra/out/persistence/file/ModelJsonSchemaGenerator.java` → `model-driven-store-schema.json` |
| Lectura y parseo | `…/file/storage/{ModelYaml,GranularYamlStorageFormat,MonolithicYamlStorageFormat}.java`, `…/file/CommonFileRepository.java` (migraciones al cargar) |
| Desazucarado de operaciones | `…/file/OperationBodyDesugar.java` |
| Vocabulario de pasos y pureza por portador | `…/domain/aggregates/usecase/vo/{UseCaseStepType,StepPhase,OperationCarrier}.java` |
| Validación (lint) | `…/application/usecases/model/lint/{ModelLintService,LintRules,ConflictRules}.java`, `…/model/check/CheckModelUseCase.java`, `…/model/CatalogReflection.java` |
| Puerta de validación del plugin | `plugin/src/main/java/io/mateu/modux/plugin/{ValidateMojo,GenerateMojo,ModelGate,ModuxModel}.java` |
| Validaciones solo de edición | `…/infra/in/rest/EditorApiController.java`, `…/infra/out/persistence/WorkflowLoopValidator.java`, `editor/src/store/**` |
| Generación | `…/application/usecases/project/generatecode/GenerateCodeUseCase.java` + `model-driven-generator/src/main/resources/templates/*.ftl` |
| Topología módulo ↔ servicio | `…/application/usecases/model/topology/ModuleTopology.java` |

## Conceptos

66 conceptos, agrupados por nivel (`tier`). Los tiers `core` e `integration` están
descritos a fondo; el resto lleva definición, atributos y fuentes.

| Tier | Significado | Conceptos |
|---|---|---|
| `core` | concepto DDD/hexagonal que dirige la generación | Project, Deployment, Service, Module, BoundedContext, ContextMapRelation, Aggregate, Operation, Step, Lifecycle, Invariant, Entity, ValueObject, Model, ModelField, Enum, DomainService, DomainEvent, ApplicationEvent, UseCase, QueryService, QueryOperation, ReadModel, Projection, ScheduledTrigger, Workflow, WorkflowGateway, ModelMapping, BusinessRule, Role |
| `integration` | fontanería entre fronteras (mensajería, sistemas externos, APIs) | IntegrationEvent, Subscription, Gateway, GatewayOperation, ExternalSystem, Api, ProxyApi, IdentityProvider, Notification, Document, EtlFlow |
| `legacy` | se conserva por modelos antiguos; tiene sucesor | Saga, Process, Solution |
| `intent` | capa de intención que se expande en otros conceptos | Flow |
| `ui` | capa de UI de la aplicación generada (Mateu) | UiAdapter, Page, UiShell, Ui, Component, ButtonGroup, Url |
| `ai` | agentes de IA y superficie MCP | AiAgent, Rag, McpGateway |
| `doc` | solo documentación o visualización; no genera código | Interaction, Decision, ArchimateElement, ArchimateRelation, View, Diagram, Note, Area, BddScenario, CustomCode, Transformation |

Lo que **no** es un concepto del DSL, aunque se hable de ello:
- **Command / Query**: un `UseCase` es la orden o la consulta; su `inputModelId` es el Command
  generado.
- **Policy**: un `UseCase` con `policy: true`.
- **Field**: `ModelField`.
- **Actor**: un `Role`.

## Diagrama (núcleo)

```mermaid
flowchart LR
  Project -->|serviceIds| Service
  Service -->|moduleIds| Module
  Service -->|gatewayIds| Gateway
  Module -->|boundedContextId| BoundedContext
  ContextMapRelation -->|source: upstream| BoundedContext
  ContextMapRelation -->|target: downstream| BoundedContext

  BoundedContext -->|aggregateIds| Aggregate
  BoundedContext -->|entityIds| Entity
  BoundedContext -->|valueObjectIds| ValueObject
  BoundedContext -->|useCaseIds| UseCase
  BoundedContext -->|domainEventIds| DomainEvent
  BoundedContext -->|subscriptionIds| Subscription
  BoundedContext -->|projectionIds| Projection
  BoundedContext -->|sagaIds| Saga
  BoundedContext -->|scheduledTriggerIds| ScheduledTrigger
  QueryService -->|boundedContextId| BoundedContext
  ReadModel -->|boundedContextId| BoundedContext
  IntegrationEvent -->|boundedContextId| BoundedContext

  Aggregate -->|modelId| Model
  Aggregate -->|operations| Operation
  Aggregate -->|invariants| Invariant
  Aggregate -->|lifecycle| Lifecycle
  Lifecycle -.->|operationId| Operation
  Entity -->|parentAggregateId| Aggregate
  Entity -->|modelId| Model
  Model -->|fields| ModelField
  ModelField -.->|enumId| Enum
  ModelField -.->|"nombre {agg}Id (convención)"| Aggregate

  UseCase -->|input/outputModelId| Model
  UseCase -->|steps| Step
  Operation -->|steps| Step
  Step -.->|aggregateId / operationId| Aggregate
  Step -.->|domainEventId| DomainEvent
  Step -.->|gatewayId| Gateway
  Step -.->|useCaseId| UseCase
  Operation -.->|"emits (texto, sin resolver)"| DomainEvent

  DomainEvent -->|modelId| Model
  IntegrationEvent -->|sourceDomainEventId| DomainEvent
  Projection -->|readModelId| ReadModel
  Projection -.->|handlers.domainEventId| DomainEvent
  Subscription -.->|"topicName (texto)"| IntegrationEvent
  Subscription -->|actions| UseCase
  Saga -->|triggeringEventIds| DomainEvent
  ScheduledTrigger -->|useCaseId| UseCase
  Workflow -->|"trigger*Id (home)"| Aggregate
  Workflow -->|steps.targetUseCaseId| UseCase
  Role -->|allowedUseCaseIds| UseCase
```

Flechas continuas: pertenencia o estructura. Flechas discontinuas: uso desde un paso, o vínculos
que solo son textuales o una convención de nombre (no se validan).

## Axiomas

99 axiomas: **68 enforced** (13 bloquean con ERROR),
**18 implicit** y **13 proposed**. Numeración: AX-0xx enforced, AX-1xx
implicit, AX-2xx proposed.

Cada axioma lleva `violationExample` (YAML mínimo inválido) y `errorMessage`: qué está mal,
dónde (fichero o ruta YAML) y cómo corregirlo. En los enforced, `ruleId` es el id del hallazgo
de lint que ya emite modux, para enlazar el mensaje real con su explicación.

`scope` dice dónde corre la comprobación. **Solo `validate` la ve un LLM que edita los YAML y
ejecuta `mvn modux:validate`.** Las de `editor` solo protegen a quien usa el editor gráfico.

### Enforced

| Id | Regla | Severidad | Scope | Regla de lint |
|---|---|---|---|---|
| AX-001 | Todo campo que acaba en Id o Ids (salvo id e idempotencyKeyField) nombra un id que existe en el modelo. | ERROR | validate | `referential-integrity` |
| AX-002 | Un id identifica a un solo elemento en todo el modelo. Única excepción: un elemento y el Model al que apunta su modelId pueden compartir id. | ERROR | validate | `duplicate-id` |
| AX-003 | Dentro de un BoundedContext, dos elementos de la misma familia (agregados+entidades, casos de uso, eventos de dominio, read models) no generan la mis… | ERROR | validate | `type-name-collision` |
| AX-004 | Los campos de un Model tienen nombres distintos (sin distinguir mayúsculas) y ninguno es palabra reservada de Java. | ERROR | validate | `field-name-conflict` |
| AX-005 | Los Services tienen nombres (slug: minúsculas, espacios y _ → -) y puertos distintos. | ERROR | validate | `service-collision` |
| AX-006 | Los BoundedContexts generan paquetes distintos (nombre en minúsculas, solo [a-z0-9]). | ERROR | validate | `context-package-collision` |
| AX-007 | Un Module lo despliega como mucho un Service. | ERROR | validate | `module-in-many-services` |
| AX-008 | Un Lifecycle es una máquina de estados coherente: initialState, cada fromState y cada toState están en states. | ERROR | validate | `lifecycle-coherence` |
| AX-009 | El cuerpo de una Operation solo usa tipos de Step legales para su portador. Agregado: CheckPrecondition, SetField, PublishDomainEvent, CallAggregateO… | ERROR | validate | `operation-step-illegal-for-carrier` |
| AX-010 | Las dependencias entre pasos de un Workflow (dependsOnStepIds) forman un DAG. | ERROR | validate | `workflow-dag` |
| AX-011 | Todo Workflow puede arrancarse desde un BoundedContext: su trigger (agregado, servicio de dominio o caso de uso) o el targetUseCaseId de algún paso p… | ERROR | validate | `workflow-home` |
| AX-012 | Los dependsOnStepIds de un paso de Workflow nombran pasos del MISMO workflow. | ERROR | validate | `workflow-depends-scope` |
| AX-013 | Un KPI con measure distinta de COUNT declara valueField. | ERROR | validate | `kpi-value-field` |
| AX-014 | Para generar, el Project declara packageName (o lo da el pom con modux.packageName) e id. | — | generate | — |
| AX-015 | Un repositorio contiene exactamente un Project. | — | generate | — |
| AX-016 | pageTemplate de un UseCase es DASHBOARD, TODO_LIST, CALENDAR, SMART_SEARCH, ITEM_OVERVIEW o FORM. TODO_LIST, CALENDAR y SMART_SEARCH necesitan un cam… | — | generate | — |
| AX-020 | Todo Module lo despliega algún Service. | WARNING | validate | `module-not-in-service` |
| AX-021 | Todo UseCase pertenece a un BoundedContext (aparece en algún useCaseIds). | WARNING | validate | `orphan-use-case` |
| AX-022 | La operationId de una transición de Lifecycle es una operación del MISMO agregado. | WARNING | validate | `lifecycle-coherence` |
| AX-023 | Todo estado del Lifecycle es alcanzable desde initialState. | WARNING | validate | `lifecycle-coherence` |
| AX-024 | Todo Workflow declara triggerEvent. | WARNING | validate | `workflow-trigger` |
| AX-025 | Todo paso de Workflow arranca un UseCase (targetUseCaseId). | WARNING | validate | `workflow-step-target` |
| AX-026 | Un Flow que cruza contextos (salvo NOTIFIES) tiene detrás una ContextMapRelation con source = contexto del disparador (upstream) y target = contexto… | WARNING | validate | `flow-context-relation` |
| AX-027 | Una Subscription es idempotente (idempotencyEnabled). | WARNING | validate | `subscription-idempotency` |
| AX-028 | Un IntegrationEvent tiene DLQ (deadLetterQueueEnabled). | WARNING | validate | `integration-event-dlq` |
| AX-029 | Una Projection alimentada por eventos declara rebuildStrategy. | WARNING | validate | `projection-rebuild` |
| AX-030 | Una Projection tiene una fuente: handlers, sourceAggregateId, sourceExternalUseCaseId o sourceExternalTableId. | WARNING | validate | `projection-source` |
| AX-031 | Una Policy (UseCase con policy: true) la invoca alguna reacción: acción de Subscription, Flow, paso de Process o paso de Workflow. | WARNING | validate | `policy-without-trigger` |
| AX-032 | Una Policy no se expone como UI. | WARNING | validate | `policy-exposed-as-ui` |
| AX-033 | Los pasos de un UseCase no leen, modifican ni guardan agregados de OTRO BoundedContext: el dato ajeno se consume por su API (query service) o materia… | WARNING | validate | `cross-context-data-access` |
| AX-034 | Un UseCase que consume un QueryService de otro Service requiere que ese QueryService esté expuesto por gRPC. | WARNING | validate | `cross-service-consumption` |
| AX-035 | Un Flow que materializa campos PII en otro contexto es una decisión consciente. | WARNING | validate | `pii-cross-context` |
| AX-036 | Un paso HUMAN de Process asigna roleId. | WARNING | validate | `process-human-role` |
| AX-037 | Una AccessPolicy de un contexto tiene expression. | WARNING | validate | `access-policy-expression` |
| AX-038 | Toda operación de Api apunta a un contexto o caso de uso que la implementa. | WARNING | validate | `api-operation-unwired` |
| AX-039 | Las referencias de una Interaction (trigger y extremos de mensajes) resuelven a elementos del catálogo; con triggerKind EVENT, a un nombre de evento. | WARNING | validate | `interaction-dangling-participant` |
| AX-040 | Todo mensaje de una Interaction se apoya en un mecanismo declarado (llamada, suscripción, flujo…). | WARNING | validate | `interaction-message-without-backing` |
| AX-041 | Un AiAgent externo solo consume a través de McpGateways. | WARNING | validate | `external-agent-direct-tools` |
| AX-042 | La delegación entre AiAgents no forma ciclos. | WARNING | validate | `agent-delegation-cycle` |
| AX-045 | Un paso de Saga con efectos (CallUseCase, CallAggregateOperation, SaveAggregate, CallGateway) tiene compensación. | INFO | validate | `saga-compensation` |
| AX-046 | Un Aggregate con operaciones declara invariantes. | INFO | validate | `aggregate-invariants` |
| AX-047 | Un Aggregate event-sourced declara snapshotFrequency. | INFO | validate | `event-sourcing-snapshot` |
| AX-048 | Un campo PII declara anonymizationStrategy distinta de NONE. | INFO | validate | `pii-anonymization` |
| AX-049 | Un Aggregate audited se beneficia de event sourcing. | INFO | validate | `audited-event-sourcing` |
| AX-050 | Un paso de Process con deadline declara escalationRoleId. | INFO | validate | `process-deadline-escalation` |
| AX-051 | Un BoundedContext declara subdomainType (CORE, SUPPORTING o GENERIC). | INFO | validate | `subdomain-classification` |
| AX-052 | El Project declara tenancyStrategy (en su Deployment), aunque sea NONE. | INFO | validate | `tenancy-declared` |
| AX-053 | Si hay Flows NOTIFIES, el proyecto declara algún ExternalSystem. | INFO | validate | `notifies-external-system` |
| AX-054 | Una Decision PROPOSED es una pregunta de diseño abierta. | INFO | validate | `open-decisions` |
| AX-055 | Todo Model lo usa algún elemento (agregado, entidad, read model, página, caso de uso, evento, suscripción, mapping o consulta). | INFO | validate | `model-orphan` |
| AX-056 | Un BoundedContext con agregados tiene un lado de lectura: QueryService, ReadModel, Page, o lectura delegada (readSideBoundedContextId / readSideExter… | INFO | validate | `boundedContext-read-path` |
| AX-057 | Un BoundedContext con agregados tiene un lado de escritura: casos de uso, suscripciones, triggers, procesos o flows que lo apunten. | INFO | validate | `boundedContext-write-path` |
| AX-058 | Un UseCase con pasos escribe, compone, tiene un Custom o declara outputModelId (pipeline: reunir → transformar → escribir o devolver). | INFO | validate | `use-case-pipeline` |
| AX-059 | Un Step Custom declara intent en lenguaje natural. | INFO | validate | `custom-step-intent` |
| AX-061 | Una Operation de agregado fija estado, emite eventos, devuelve un modelo o declara intent. | INFO | validate | `operation-pipeline` |
| AX-062 | Higiene del tier de IA: un RAG lo consulta algún agente; un agente tiene alguna herramienta; un McpGateway expone algo. | INFO | validate | `rag-orphan, agent-without-tools, mcp-gateway-empty` |
| AX-060 | Un ciclo en el grafo de un Workflow solo es válido si una arista de salida tiene una condición no vacía en un WorkflowGateway SPLIT/EXCLUSIVE (bucle… | — | editor | — |
| AX-063 | No se puede borrar un BoundedContext con agregados, un Aggregate con entidades, ni un elemento que otro aún usa (caso de uso llamado, read model con… | — | editor | — |
| AX-064 | Solo los Aggregates y DomainServices emiten DomainEvents; solo los UseCases emiten ApplicationEvents. | — | editor | — |
| AX-065 | El puerto de un Service es un entero entre 1 y 65535 y es único. | — | editor | — |
| AX-066 | Un UseCase no se llama a sí mismo (CallUseCase). | — | editor | — |
| AX-067 | Todo BoundedContext tiene un Module principal ({bcId}-main, main: true); si falta, se crea al cargar. | — | load | — |
| AX-068 | Los step types de Workflow se adoptan al vocabulario de EventConductor al cargar: SPLIT→FORK; TASK o sin type→USER_TASK si tiene roleId o formPageId,… | — | load | — |
| AX-101 | Cada campo *Id/*Ids apunta a un elemento del TIPO que su nombre indica (aggregateIds → Aggregate, modelId → Model…). | ERROR/WARNING | validate | `typed-reference` |
| AX-105 | Todo Aggregate, Entity, ValueObject, DomainEvent, Subscription, Saga, Projection y ScheduledTrigger aparece en la lista *Ids de exactamente un Bounde… | ERROR/WARNING | validate | `context-membership` |
| AX-106 | Los nombres de los elementos que generan tipos Java (Aggregate, Entity, ValueObject, DomainEvent, UseCase, Saga, Subscription, Gateway, Projection) s… | ERROR/WARNING | validate | `java-type-name` |
| AX-122 | Un elemento sin name no rompe la generación. | ERROR/WARNING | validate | `java-type-name` |
| AX-123 | Ningún name ni id contiene separadores de ruta, `..` ni caracteres de control: dan nombre a ficheros generados (la generación se niega). | ERROR | validate + generate | `unsafe-name` |
| AX-214 | Los modelos nuevos no usan Saga ni Process: la orquestación es un Workflow cuyos pasos invocan UseCases (targetUseCaseId) y declaran su compensación… | WARNING | validate | `legacy-orchestration` |

### Implicit (el generador lo asume, nadie lo valida)

| Id | Regla | Qué falla si se incumple |
|---|---|---|
| AX-102 | Dos ficheros del mismo tipo no comparten id. | Al cargar, el catálogo se indexa por (tipo, id) y gana el último fichero en orden alfabético; el otro desaparece sin aviso. duplicate-id solo ve los duplicados ENTRE tip… |
| AX-103 | El nombre del fichero coincide con el id (sanitizado) del elemento que contiene. | No se compara: el fichero se carga igual, sea cual sea su nombre. Dos ids que, sanitizados, dan el mismo nombre de fichero colisionan al guardar (SKILL.md, «File names c… |
| AX-104 | Un campo que no existe en el schema no existe en el modelo. | Jackson ignora las propiedades desconocidas (FAIL_ON_UNKNOWN_PROPERTIES=false): el campo se pierde sin error. Solo el schema (additionalProperties: false) lo detecta, y… |
| AX-107 | Todo Aggregate tiene modelId que resuelve a un Model con al menos un campo. | Sin modelId, o si no resuelve, se genera un agregado con solo el id, una tabla con solo id y un CRUD sin campos. |
| AX-108 | Las Operations que deben generar código tienen type: CUSTOM. | Solo se generan las operaciones CUSTOM; las de tipo CREATE, UPDATE, DELETE, QUERY o sin tipo se ignoran sin aviso, aunque los docs las presentan como tipos válidos. |
| AX-109 | Cada nombre en Operation.emits es el name de un DomainEvent del mismo contexto. | emits es texto libre y nunca se resuelve: se convierte en un comentario '// emit <name>' o en un PublishDomainEvent con domainEventId nulo. Nada se publica y un nombre m… |
| AX-110 | Un ModelField tiene exactamente un tipo: basicType+type, enumId, modelId, valueObjectId o entityId; y un campo no básico singular solo puede ser enum. | valueObjectId, entityId y collection no los lee el generador. Un campo no básico singular (modelId, valueObjectId o entityId) se tipa como vo.{FieldName}, una clase que… |
| AX-111 | Los pasos de un UseCase o una Saga que usan un agregado o gateway lo toman del MISMO module que el caso de uso. | usecase.ftl y saga.ftl importan {pkg}.{moduleSlug}.application.out.{Agg}Repository / {Gw}Gateway del módulo propio: un agregado de otro módulo (aunque sea del mismo cont… |
| AX-112 | Una Subscription consume el topic en el que publica el evento que espera. | Productor y consumidor se emparejan solo por el texto del topic: domain event → slug(name); integration event → topicName; subscription → topicName o {svc}.{slug(name)}.… |
| AX-113 | Todo BoundedContext tiene exactamente un Module con main: true. | Si no hay ninguno, se crea al cargar (AX-067). Si hay módulos y ninguno es main, ModuleTopology toma el primero. Si hay dos main, el resultado depende del orden. |
| AX-114 | ContextMapRelation.type es uno de los valores de ContextMapRelationType. | En el schema es un string libre. FlowContextMapCoherenceService#parseType devuelve null en silencio, y ProjectFileRepository hace valueOf y lanza una excepción. |
| AX-115 | Un ScheduledTrigger tiene useCaseId que resuelve, y el caso de uso no necesita argumentos. | Sin useCaseId válido, el trigger se omite sin aviso. Si lo tiene, el Command se invoca con argumentos nulos. |
| AX-116 | Un Gateway que usa un UseCase está en services[].gatewayIds del servicio que despliega ese caso de uso. | Solo se generan los gateways listados en services[].gatewayIds (gateways[].serviceId no basta), en el paquete del PRIMER módulo del servicio. Si el servicio no tiene mód… |
| AX-117 | Un ValueObject se describe con type + dataType/valuesJson/fieldsJson; modelId e invariants no tienen efecto en la generación. | valuesJson y fieldsJson se parsean como listas separadas por comas (no como JSON). modelId (VO RECORD) e invariants se ignoran: el VO generado no comprueba sus invariant… |
| AX-118 | En un Lifecycle, cada operación tiene a lo sumo un toState por fromState. | Si hay varias transiciones desde el mismo estado con la misma operación, gana la primera declarada. |
| AX-119 | Una Projection por eventos tiene como clave de upsert el primer campo básico del payload, y los campos del read model se llaman igual que los del eve… | Los campos se emparejan por nombre; los que no coinciden quedan sin rellenar. Si el primer campo básico no es el id, el upsert escribe en la fila equivocada. |
| AX-120 | Una entidad declara parentAggregateId. | Sin él, se genera en el paquete aggregates/shared, y el agregado no referencia nunca sus entidades. |
| AX-121 | Un Enum usado por varios campos genera un enum Java por cada campo, no uno compartido. | Si dos agregados comparten estado-pedido, se generan dos clases incompatibles entre sí. |

### Proposed (regla DDD que Modux no contempla)

| Id | Regla | La afirman los docs | Decisión |
|---|---|---|---|
| AX-201 | Un UseCase de escritura modifica como mucho UN Aggregate (una instancia) por transacción. El resto se coordina con eventos, workflows o llamadas a ot… | sí | — |
| AX-202 | El name de un DomainEvent está en participio pasado (PedidoConfirmado, BookingConfirmed). | sí | — |
| AX-203 | Todo DomainEvent lo emite un Aggregate (desde una Operation, con un step PublishDomainEvent) o un DomainService del mismo BoundedContext. Nunca un Us… | sí | **aceptada** |
| AX-204 | Una Saga o Workflow no muta agregados directamente: sus pasos invocan UseCases (o emiten eventos), y es el caso de uso el que carga, opera y guarda. | — | **aceptada** |
| AX-205 | Un ValueObject no tiene identidad: su Model (modelId) no tiene campos identifier ni un campo llamado id, y un VO no se referencia por id desde otros… | sí | — |
| AX-206 | Un Aggregate referencia a otro Aggregate solo por id: ningún ModelField de su Model se tipa con el Model de otro agregado (modelId/entityId) ni con u… | — | — |
| AX-207 | Una Subscription que consume un evento publicado en OTRO BoundedContext tiene detrás una ContextMapRelation (publicador upstream → consumidor downstr… | sí | — |
| AX-208 | Un DomainEvent se consume dentro de su contexto (Projection, Saga) o, entre contextos, solo tras promoverlo a IntegrationEvent y a través de una Subs… | sí | — |
| AX-209 | Un Aggregate, sus Entities y los ValueObjects que usa pertenecen al mismo BoundedContext. | — | — |
| AX-210 | Los ids de referencia tienen tipo: cada campo *Id/*Ids declara a qué tipo apunta (en el schema, p. ej. x-modux-ref), y validate comprueba el tipo, no… | — | — |
| AX-211 | Una Entity no se persiste ni se referencia fuera de su Aggregate: ningún Step, Page, Projection o QueryService apunta directamente a una entidad. | sí | — |
| AX-212 | Un UseCase de consulta (sin pasos de fase WRITE ni COMPOSE) no publica eventos y declara outputModelId; un UseCase de escritura no se expone como pag… | — | — |
| AX-213 | Un UseCase solo publica ApplicationEvents. Un step PublishDomainEvent dentro de un UseCase es un error: si el hecho es un cambio de estado de un agre… | — | **aceptada** |

De los ejemplos del encargo, **ninguno está validado hoy**:
- Escritura sobre un solo agregado → AX-201.
- Evento en pasado → AX-202.
- Evento con un único emisor → AX-203, **aceptada**: lo emite un agregado o un servicio de
  dominio. Lo que publica un caso de uso es un ApplicationEvent (AX-213). Hoy el evento ni
  siquiera sabe quién lo emite.
- Saga que solo emite comandos → AX-204, **aceptada** vía AX-214: Saga y Process pasan a
  Workflow, cuyos pasos solo invocan casos de uso. El ejemplo de saga actual la contradice.
- VO sin identidad → AX-205.
- Agregados referenciados solo por id → AX-206; hoy es una convención de nombre (NC-08).
- Subscription a través de una ContextMapRelation → AX-207; solo los Flows tienen esa regla
  (AX-026).

## Huecos: reglas implicit que deberían validarse

Por impacto (cuánto daño hace incumplirla × cuánto le cuesta a un LLM no incumplirla sin
feedback):

Ya validados (rama `feat/lint-huecos`, 2026-12-06): **AX-101** (`typed-reference`), **AX-105**
(`context-membership`), **AX-106 + AX-122** (`java-type-name`) y **AX-214** (`legacy-orchestration`), en
`CatalogRules`. Queda de AX-210 declarar el tipo en el schema (`x-modux-ref`), para que el editor
también lo sepa. Los que siguen:

1. **AX-110 — `ModelField` no básico singular, y `valueObjectId`/`entityId` ignorados.** El
   schema anuncia algo que el generador no cumple, así que un LLM que lee el schema lo usará.
2. **AX-109 + AX-108 — `emits` sin resolver y operaciones no CUSTOM ignoradas.** Hay
   comportamiento declarado que desaparece en silencio.
3. **AX-112 — emparejar productor y consumidor por topic.** Integración rota en ejecución, no en
   compilación: es la más difícil de detectar.
4. **AX-102 / AX-104 — ids duplicados del mismo tipo y campos desconocidos.** Pérdida silenciosa
   al cargar. La segunda se arregla validando contra el schema, que ya existe.
5. **AX-111, AX-116, AX-113, AX-114, AX-115, AX-118–121**: menor frecuencia o impacto acotado.
### Cambios que piden las decisiones del 2026-12-06

- **G-EV: publicar los eventos de dominio desde el agregado.** Hoy el generador solo publica
  desde pasos `PublishDomainEvent` de casos de uso. Las operaciones de agregado no publican nada:
  `emits` acaba en un comentario y sus pasos son hooks vacíos. Hace falta que el agregado
  **registre** los eventos en su operación y que el caso de uso (o el repositorio al guardar,
  vía outbox si está activo) los **despache** tras el commit. Después hay que migrar:
  - los eventos CRUD que crea el editor (`editor/src/store/scaffold.ts`, `CrudLifecycleEvents`),
    a las operaciones create/update/delete del agregado;
  - `sample/patterns/saga` (`uc-crearPedido`);
  - y, solo entonces, añadir la regla de lint de AX-213 (antes avisaría en todos los modelos
    con eventos CRUD, sin forma de corregirlo).
- **G-WF: retirar Saga y Process.** El lint de deprecación ya está (`legacy-orchestration`). Falta: migración automática al cargar
  o con un goal (el editor ya tiene `migrate-sagas-to-workflows` y
  `migrate-processes-to-workflows`), retirar `saga.ftl` y `generateSaga`, reescribir
  `sample/patterns/saga` y `sample/patterns/proceso-humano` como workflows, y quitar `StartSaga`
  de las acciones de Subscription.

A esto se suma **OQ-11**: las reglas del editor (borrado, emisores de eventos, rango de puertos,
auto-llamadas) no corren en `validate`, así que el LLM no recibe el feedback que sí recibe una
persona.

## Decisiones tomadas

- **DEC-01** (2026-12-06) — OQ-01: ¿Sagas y Processes siguen vivos? **No: son legacy y su sucesor es Workflow. Los modelos nuevos no los usan.** Consecuencias: AX-214 (aceptada); AX-204 se cumple migrando a Workflow (resuelve también OQ-05: una Saga ya no muta agregados); pendiente: lint de deprecación, retirar saga.ftl, migrar sample/patterns/saga.
- **DEC-02** (2026-12-06) — OQ-04: ¿Quién emite un DomainEvent? **Un Aggregate (desde una Operation) o un DomainService. Lo que emite un UseCase es, por definición, un ApplicationEvent.** Consecuencias: AX-203 y AX-213 (aceptadas); AX-064 deja de ser una contradicción; pendiente: que el generador publique desde la operación (el agregado registra, el caso de uso o el repositorio despachan tras guardar) y migrar los eventos CRUD del editor.

## Preguntas abiertas

- **OQ-02**: invariants[] de primer nivel: no tienen dueño ni nadie los referencia, y el skill dice que las invariantes solo van anidadas. ¿Se eliminan del schema?
- **OQ-03**: Operation.type: solo CUSTOM genera código; CREATE, UPDATE, DELETE y QUERY aparecen en los docs pero se ignoran. ¿type sobra (toda Operation es CUSTOM) o hay que darles semántica?
- **OQ-06**: ModelField.valueObjectId, entityId y collection están en el schema pero el generador no los lee, y un campo no básico singular no compila. ¿Hoja de ruta o se retiran? Mientras tanto, ¿debe el LLM evitarlos?
- **OQ-07**: ContextMapRelation es solo informativa (no genera nada y solo la consulta flow-context-relation). ¿Debe restringir Subscriptions y llamadas entre contextos (AX-207)?
- **OQ-08**: Promoción de implícitas a enforced: ¿con qué severidad? Algunas (AX-101, AX-105, AX-106, AX-110) romperían modelos existentes como ERROR. ¿Un periodo como WARNING?
- **OQ-09**: Idioma de la ontología: las definiciones y errorMessages están en español (convención de docs/). Si el LLM trabaja sobre proyectos en inglés, ¿se mantienen en inglés, como los mensajes del lint?
- **OQ-10**: Alcance: el inventario incluye los 61 tipos del store, pero solo core/integration se describen a fondo. ¿Los tiers ui, ai y doc entran en el contexto del LLM o se excluyen?
- **OQ-11**: Las reglas de borrado (AX-063) y las del editor (AX-064 a AX-066) no corren en mvn modux:validate. ¿Deben pasar al lint, para que un LLM que edita YAML reciba el mismo feedback que el editor?
- **OQ-12**: Los sufijos de topic de estado ({agg}estado, {agg}borrado) están en español y fijos en el código. ¿Es intencionado para proyectos en inglés?
- **OQ-13**: Gateway: services[].gatewayIds manda y gateways[].serviceId se ignora en la generación. ¿Cuál es la fuente de verdad? (Lo mismo con readModels[].boundedContextId frente a boundedContexts[].readModelIds.)

## Mantenimiento

La ontología describe el commit de `metamodelOf`. Cuando cambien el schema (`mvn modux:schema`),
`LintRules` o `GenerateCodeUseCase`:
- revisa los `attributes` contra el schema nuevo;
- añade los axiomas de las reglas de lint nuevas;
- vuelve a comprobar que siguen existiendo las fuentes citadas.
