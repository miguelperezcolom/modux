# Catálogo IDP: el sistema descrito por su propio modelo

> Estado: **v1 hecha** (2026-12-22): JSON + Markdown (#152) y app Mateu (#153), integrada en el despliegue
> (menú del shell, docker-compose, Kubernetes, `up.sh`, CI) y movida a `idp-catalog/` (#162). v2 hecha (#172: read
> models, sistemas externos y ACLs, mapeos, tablas de códigos, datos personales, pasos de workflows,
> Backstage + OpenAPI). v3 hecha (contratos, registro de cambios contra la última versión publicada,
> scorecards del lint por servicio). Relacionado:
> [`ipaas-idp-plan.md`](./ipaas-idp-plan.md) (el IDP como proyecciones del modelo),
> [`catalog-and-views.md`](./catalog-and-views.md) (el catálogo **del modelo** y sus vistas, para
> trabajar con modelos grandes), [`model-evolution.md`](./model-evolution.md) (el diff entre versiones
> del modelo).

## 1. La idea

Un **Internal Developer Platform** necesita un catálogo: qué servicios hay, de quién son, qué APIs y
eventos ofrecen, qué reglas protege cada agregado, quién llama a quién. En la mayoría de empresas ese
catálogo se mantiene **a mano** (un Backstage con `catalog-info.yaml` que alguien escribe, una wiki,
un Excel de eventos) y miente en cuanto el código cambia.

Modux tiene una ventaja que no tiene casi nadie: el sistema **sale** del modelo. Así que el catálogo
es una proyección más, como el OpenAPI o el AsyncAPI:

- **Derivado, nunca mantenido a mano.** Se regenera con cada `modux:generate`; si el modelo dice que
  un evento lo consume un workflow, el catálogo lo dice, y si deja de consumirlo, deja de decirlo.
- **Una fuente, varias vistas.** El catálogo es primero un **JSON** (para herramientas), y de él salen
  el Markdown (para leer en el repositorio y en los PR), la app navegable y la exportación a Backstage.
- **Neutro.** Habla del modelo (agregados, invariantes, comandos, eventos), no del lenguaje: el mismo
  catálogo vale para el código Java de hoy y para otro generador mañana.

No hay que confundirlo con el catálogo de [`catalog-and-views.md`](./catalog-and-views.md): aquel es el
**almacén** del modelo (`.modux/`, un fichero por elemento) y sus vistas para editarlo; este es el
**escaparate** del sistema resultante, para quien lo usa, lo integra o lo gobierna.

## 2. Para quién

| Quién | Qué pregunta |
|---|---|
| Un equipo que integra | ¿Qué API llamo, con qué rol, en qué versión? ¿Qué evento escucho y qué trae? |
| Un equipo dueño de un servicio | ¿Quién depende de mí? Si cambio este evento, ¿a quién rompo? |
| Negocio / analista | ¿Qué reglas protege la reserva? ¿En qué estados puede estar y qué la mueve? |
| Arquitectura / gobierno | ¿Qué servicios incumplen las reglas? ¿Dónde hay datos personales? ¿Qué cambió entre versiones? |
| Un agente de IA | Todo lo anterior, como JSON, sin leer el código. |

## 3. Qué contiene (el catálogo completo)

Cada entrada sale de elementos que el modelo ya tiene; la última columna dice de dónde.

| Sección | Qué se ve | Del modelo |
|---|---|---|
| **Servicios y bounded contexts** | servicio → módulos → contexto; dueño (`owner`), descripción, tipo de subdominio (core/supporting/generic), repositorio, puerto | `ServiceEntity`, `ModuleEntity`, `BoundedContextEntity` |
| **APIs** | operación (`MÉTODO /vN/ruta`), caso de uso, versión, roles y scopes, modelo de entrada/salida, otras exposiciones (gRPC, SOAP, MCP), enlace al OpenAPI del servicio | `UseCaseEntity` (`exposedAs*`, `apiVersion`, `allowedRoles`) |
| **Eventos** | topic, evento, esquema (JSON Schema/Avro), `schemaVersion`, formato, productores y consumidores (suscripciones y workflows), DLQ, compatibilidad | `DomainEventEntity`, `IntegrationEventEntity`, `SubscriptionEntity`, `WorkflowEntity.triggerEvent` |
| **Agregados** | campos (tipo, obligatorio, identificador, clasificación de datos), invariantes (condición + mensaje), ciclo de vida (estados, inicial, transiciones con su comando y guarda), comandos (operaciones: tipo, entrada, qué eventos registran), eventos de dominio | `AggregateEntity` (`invariants`, `lifecycle`, `operations`), `ModelEntity`, `EntityEntity` |
| **Read models y proyecciones** | read model, de qué eventos o agregado se alimenta, estrategia de rebuild, query services | `ProjectionEntity`, `ReadModelEntity`, `QueryServiceEntity` |
| **Workflows** | definición de EventConductor, quién lo arranca (evento / caso de uso / agregado), pasos (caso de uso que llaman, compensación, tarea humana con su rol, agente) | `WorkflowEntity`, `WorkflowStepEntity` |
| **Sistemas externos y ACLs** | sistema, protocolo, dirección, dueño, gateway y sus operaciones, ACL que traduce, doble de pruebas | `ExternalSystemEntity`, `GatewayEntity`, `AclEntity` |
| **Tablas de códigos** | enumerados y tablas `LOOKUP` de los mapeos (qué códigos traduce cada integración) | `EnumEntity`, `MappingTransform.LOOKUP` |
| **Clasificación de datos** | qué campos son datos personales (`PII`) o sensibles (`SENSITIVE`), en qué agregados/eventos/APIs viajan, estrategia de anonimización | `ModelFieldEntity.piiClassification`, `anonymizationStrategy` |
| **Grafo de dependencias** | quién llama a quién (síncrono), quién consume a quién (asíncrono), qué workflow orquesta a qué servicio, qué servicio usa qué sistema externo; relaciones del mapa de contextos | pasos de casos de uso (`CallUseCase`, `CallGateway`…), suscripciones, workflows, `ContextMapRelationEntity` |
| **Registro de cambios** | qué cambió entre dos versiones del modelo, clasificado `SAFE` / `NEEDS_DEFAULT` / `BREAKING` (API o evento quitado, campo quitado o con otro tipo, topic renombrado…) | diff de dos catálogos, o `ModelChangeSet` de [`model-evolution.md`](./model-evolution.md) |
| **Scorecards (gobierno)** | por servicio: hallazgos del lint (errores/avisos por regla), cobertura (APIs con roles, eventos con versión, agregados con invariantes, dueño declarado) | `ModelLintService` + reglas |
| **Búsqueda** | texto libre sobre todo lo anterior: un evento, un campo, un rol, una regla | índice plano sobre el JSON |

## 4. Entrega

### 4.1 JSON: la fuente para herramientas

`docs/catalog.json` en el proyecto generado. Ya existe (#121) con `apis` y `topics`; crece con nuevas
claves **sin romper las que hay** (`project`, `apis`, `topics` siguen igual), así que quien ya lo lee
no se entera:

```json
{
  "project": "tienda",
  "catalogVersion": 2,
  "apis": [ … ],
  "topics": { … },
  "services": [ { "name": "pedidos", "owner": "equipo-pedidos", "boundedContexts": ["pedidos"], … } ],
  "aggregates": [ {
      "name": "Pedido", "service": "pedidos", "boundedContext": "pedidos",
      "fields": [ { "name": "email", "type": "string", "classification": "PII" } ],
      "invariants": [ { "name": "ImportePositivo", "conditions": [ { "expression": "importe > 0", "message": "…" } ] } ],
      "lifecycle": { "stateField": "estado", "initial": "Borrador", "states": [ … ],
                     "transitions": [ { "from": "Borrador", "to": "Confirmado", "command": "Confirmar" } ] },
      "commands": [ { "name": "Confirmar", "type": "UPDATE", "input": "…", "emits": ["PedidoConfirmado"] } ],
      "events": ["PedidoConfirmado"]
  } ],
  "workflows": [ … ],
  "dependencies": [ { "from": "procesos", "to": "pedidos", "kind": "orchestrates", "via": "ConfirmarPedido" } ]
}
```

Lo construye un paquete propio del generador (`generatecode/catalog/`: un modelo de datos del
catálogo, un constructor que lo saca del `ModelStore` y renderizadores), para no engordar
`GenerateCodeUseCase`: allí solo queda la llamada.

### 4.2 La vista navegable: una app Mateu generada

Tres candidatas:

| Opción | A favor | En contra |
|---|---|---|
| **App Mateu generada** (`idp-catalog/` en el proyecto generado) | *dogfooding*: el catálogo del sistema se ve con la misma tecnología que sus pantallas; se despliega con el sistema y entra en el menú del shell; listados con búsqueda y filtros, detalle por agregado, sin escribir UI | hace falta una JVM para verlo |
| Sitio de documentación de modux (`doc/`) | ya existe, estático | es la documentación **de modux**, no la de cada sistema generado: mezclaría catálogos de clientes con el manual |
| HTML estático generado | se abre sin nada | otra UI a mantener (JS a mano), justo lo que modux evita |

**Decisión: app Mateu generada** (confirmada por el dueño el 2026-12-22: **todas las UIs se hacen con
Mateu**, también los portales del IDP; que modux quitara en su día su propia UI Mateu no cambia esto
para lo que se genera). Es el argumento de modux en pequeño: la
UI sale del modelo (aquí, del modelo del catálogo). Es una app independiente, sin base de datos ni
Kafka (como el shell): lee `catalog.json` empaquetado como recurso y ofrece listados de solo lectura
(servicios, APIs, eventos, agregados, invariantes, comandos, transiciones, dependencias) con búsqueda
de texto. Si el proyecto tiene shell, aparece en su menú. El Markdown sigue siendo la vista sin JVM:
GitHub lo pinta y se revisa en los PR.

### 4.3 Exportación a Backstage (opcional)

Para quien ya tiene un Backstage: un `catalog-info.yaml` por servicio con `Component` (el servicio,
`spec.owner`, `spec.system` = el proyecto), `API` por servicio (`type: openapi` con el OpenAPI generado,
`type: asyncapi` con el AsyncAPI), `providesApis` / `consumesApis` / `dependsOn` del grafo, y
`System`/`Domain` del proyecto y los contextos. Se activa con una opción del proyecto; no es la vista
principal, es una salida para no obligar a elegir.

## 5. Fases

| Fase | Qué | Estado |
|---|---|---|
| **v1** | JSON + Markdown con **agregados** (campos con clasificación de datos, invariantes, ciclo de vida, comandos, eventos que registran), **eventos** y **APIs** (lo de #121) y el **grafo de dependencias**; servicios con su dueño; **app Mateu** navegable | ✅ hecha |
| v2 | workflows (pasos, quién los arranca), read models y proyecciones, sistemas externos y ACLs, tablas de códigos, clasificación de datos agregada por API/evento, exportación Backstage | ✅ hecha |
| v3 | registro de cambios (diff de dos `catalog.json`: el de la última versión publicada contra el nuevo), compatibilidad de eventos en el catálogo, scorecards del lint, búsqueda global en la app | ✅ hecha |

### 5.1 v1 al detalle

1. **Modelo del catálogo** (`SystemCatalog`): records inmutables, serializables tal cual a JSON.
2. **Constructor** (`SystemCatalogBuilder`): recorre servicios → módulos desplegados → contextos y
   lee agregados, operaciones, invariantes, ciclo de vida, eventos, casos de uso y suscripciones; el
   grafo sale de:
   - `calls` (síncrono): un paso de caso de uso que llama a un caso de uso de **otro** servicio;
   - `uses` (síncrono): un paso que llama a un gateway → el sistema externo;
   - `consumes` (asíncrono): una suscripción a un topic que publica otro servicio;
   - `orchestrates`: un workflow (el servicio que hospeda EventConductor) llama a un caso de uso de
     un servicio, y `triggers`: el servicio que publica el evento que arranca el workflow.
3. **Salidas**: `docs/catalog.json` (claves nuevas al lado de las de #121) y `docs/catalog.md` con
   secciones nuevas (servicios, agregados con su diagrama de estados en Mermaid, dependencias en
   Mermaid).
4. **App Mateu** `idp-catalog/` (pom, aplicación, home con menús, un listado por sección).
4b. **Integración** (después de #153): la carpeta es `idp-catalog/` y no `catalog/` (un servicio llamado
   `catalog` es habitual y la pisaba); la app se sirve en `/idp-catalog` (puerto 8099). Con shell, es
   una entrada más de su menú (`RemoteMenu("/_idp-catalog")`, «Catálogo»/«Catalogue») y el gateway la
   enruta como a cualquier app remota (`/_idp-catalog/**` → `/idp-catalog/**`, `IDP_CATALOG_URL`). Se
   despliega con el sistema: servicio `idp-catalog` en docker-compose (detrás del gateway si hay shell;
   si no, en el 8099), un Deployment + Service más en `deploy/k8s/<entorno>.yaml` (sin shell, con host
   propio `idp-catalog.<dominio>`), su `Dockerfile`, `up.sh`/`down.sh` y un paso en el CI generado.
5. Documentación en el sitio (`manual/generating-code.md` o página propia) y en la skill del modelo.
6. Prueba sobre los ejemplos (`sample/biblioteca`, `sample/hla-booking`, `sample/patterns/ipaas`):
   generar y revisar el catálogo.

### 5.2 v2 al detalle

- **Claves nuevas** en `catalog.json` (solo se añaden; `catalogVersion` sigue en 2): `readModels`
  (con sus `projections`: fuente `events` / `aggregate` / `external-use-case` / `external-table`),
  `queryServices`, `externalSystems` (gateway, operaciones con timeout y reintentos, el doble
  generado `doubles/mappings/<gateway>.json`, `acls`, `usedBy`), `mappings` (reglas con su
  transformación, quién la aplica y hacia qué sistema), `codeTables`, `enums`, `lookups` (los pares
  de cada `LOOKUP` y su comodín `*`) y `personalData`; los `workflows` ganan `steps`.
- **ACL** = un contexto cuyos casos de uso llaman a un sistema externo (paso `CallGateway` o
  `CallExternalUseCase`); sus mapeos son los de los pasos `ApplyModelMapping` de esos casos de uso.
  No hace falta declarar nada más: es lo que el patrón iPaaS ya modela.
- **Sistemas externos** que entran: los que usa algún servicio o cuyo gateway tiene uno.
- **Datos personales**: campos `PII`/`SENSITIVE`, también anidados (`cliente.email`), en agregados,
  entrada y salida de cada API, eventos y read models.
- **App**: un listado por sección nueva, solo si el sistema tiene filas (un sistema pequeño conserva
  el menú corto); todas entran en la búsqueda.
- **Backstage**: un solo `docs/backstage/catalog-info.yaml` con varias entidades (`System`,
  `Component` por servicio y por sistema externo, `API` openapi/asyncapi por servicio) en vez de uno
  por servicio, y **siempre** (no detrás de una opción del proyecto: es un fichero derivado más, no
  cuesta nada y no obliga a añadir un campo al modelo). Sin `Domain`: los contextos van como `tags`
  del componente. Para el `API` de tipo openapi se genera `docs/openapi/<servicio>.openapi.yaml`
  (no existía: el OpenAPI solo se servía en ejecución).
- Las **traducciones de tablas de códigos** que añada el generador (trabajo en paralelo) entrarán
  en `lookups`/`codeTables` cuando estén en el modelo.

### 5.3 v3 al detalle

- **Contratos** (`contracts`): lo que lee o envía un consumidor — petición y respuesta de cada API,
  topic y payload de cada evento, campos anidados con punto. Es lo que compara el registro de cambios
  campo a campo (el catálogo v2 solo tenía los ids de los modelos).
- **Registro de cambios** (`CatalogDiff`): compara dos `catalog.json`, no dos modelos — así vale
  contra cualquier versión publicada, aunque el modelo de entonces ya no exista. Niveles de
  [`model-evolution.md`](./model-evolution.md): `BREAKING` (API o evento quitado; método, ruta o topic
  cambiados; campo que lee un consumidor quitado o con otro tipo; campo obligatorio nuevo en una
  petición; rol que deja de poder llamar; API que pasa a pedir roles; campo, comando o estado de un
  agregado quitados; persistencia cambiada), `NEEDS_DEFAULT` (campo obligatorio nuevo, o que pasa a
  serlo, en un agregado) y `SAFE` (lo añadido, lo opcional, un campo que la petición deja de leer, un
  invariante nuevo — avisando de que los datos de antes pueden no cumplirlo). Los eventos que llegan
  de fuera (topics sin productor en el sistema) no cuentan: no son nuestros. Una línea base sin
  `contracts` (v1/v2) se compara solo por operaciones y topics.
- **Línea base** (pregunta abierta del §7, decidida): `docs/catalog.baseline.json` si existe (se copia
  al publicar una versión; es del equipo, el generador no lo toca), si no el `docs/catalog.json` del
  último tag de git del repositorio del sistema generado; sin ninguna, no hay `changeLog`. El
  registro de artefactos queda para cuando haya uno.
- **Scorecards**: el lint completo del modelo (`ModelLintService`) en cada generación; cada hallazgo
  va al servicio que despliega el elemento (contextos, agregados y su modelo, casos de uso y sus
  modelos, eventos, suscripciones, read models, proyecciones, query services, tablas de códigos,
  gateways). Puntuación 100 − 10·errores − 3·avisos − 1·consejos (mínimo 0) y cobertura
  `cubiertos/total`. Si el lint falla, el catálogo sale sin scorecards (con un aviso en el log).
- **App**: listados *Contracts*, *Changes*, *Scorecards* y *Lint findings* (solo con filas); la
  búsqueda global ya estaba desde v1.

## 6. Decisiones y límites

- **Nada a mano.** No hay campos «solo para el catálogo» que alguien tenga que rellenar: si falta
  algo (un dueño, una descripción), el catálogo lo muestra vacío y el lint (scorecard, v3) lo señala.
- **Compatibilidad del JSON.** Solo se añaden claves; `catalogVersion` sube cuando cambie la forma de
  una existente.
- **Ámbito.** Una generación por vista (`--modux.view`) no escribe catálogo (sería parcial y mentiría):
  el catálogo es del sistema entero, como ya pasa con `catalog.json` hoy.
- **Datos personales.** El catálogo dice dónde están, no los contiene: describe esquemas, nunca datos.

## 7. Preguntas abiertas

- ¿Un catálogo **entre proyectos** (varios repositorios modux de la misma empresa)? El JSON por
  proyecto es la pieza; agregarlos es trabajo de la app (leer varios `catalog.json`) o de Backstage.
- ~~¿Contra qué compara el registro de cambios?~~ Decidido en v3 (§5.3): `docs/catalog.baseline.json`
  o el último tag de git; el registro de artefactos, cuando exista.
