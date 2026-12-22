# Plan: modux como iPaaS e IDP

> Estado: **en curso** (iniciado 2026-12-06; ciclo completo v1 verde el 2026-12-08;
> revisado el 2026-12-21: **lo pendiente, por orden, está en 3.6**, en espera de Mateu y EC). Documento de trabajo para retomar si se interrumpe:
> qué se decidió, qué está hecho, qué falta y cómo comprobarlo. Actualízalo al cerrar cada paso.

## 1. La idea

Modux construye un **iPaaS** que no es un motor que interpreta configuración en tiempo de ejecución:
de la especificación (el modelo) sale **código puro** que se compila, se testea y se despliega.

- Cada sistema externo se define una vez (gateway + modelos + mapeos) y de ahí sale su **ACL**: un
  bounded context sin estado cuyos casos de uso hablan el modelo canónico y traducen al del sistema.
- **Síncrono**: un caso de uso llama al del ACL por HTTP y espera la respuesta.
- **Asíncrono**: un evento arranca un **workflow de EventConductor**, que orquesta (reintentos,
  compensación) llamando a los mismos casos de uso de los ACLs. EC orquesta, no traduce.
- **Dos zonas**: el código generado se sobrescribe siempre; los huecos van en `{servicio}-custom`, a mano
  o con `mvn modux:ai-complete`. Objetivo: que haya los menos posibles.

Y, por encima, modux como **IDP** (Internal Developer Platform). El modelo es el punto **neutro y
agnóstico**, y todo lo demás son proyecciones suyas:

| Proyección | Síncronas | Asíncronas |
|---|---|---|
| Protocolo | OpenAPI (REST), gRPC, WSDL (SOAP) | AsyncAPI, Avro + schema registry |
| Documentación | referencia de cada API, catálogo (quién produce / consume, versiones), HLA | ídem |
| Pruebas | dobles de los sistemas externos, tests de contrato, e2e | ídem, compatibilidad de esquemas |
| Gobernanza | lint de reglas sobre el modelo | ídem |

**Seguridad**: el repositorio solo guarda definiciones; todo el código se genera de forma controlada
(se auditan las plantillas, no N servicios; un parche llega a todos regenerando). Fronteras a vigilar:
las zonas custom y cualquier código incrustado en el modelo.

Decisiones de metamodelo en las que se apoya: `docs/ontology/README.md` (DEC-01 workflows en vez de
sagas/procesos, DEC-02 quién emite un DomainEvent).

## 2. Hecho

| Qué | Dónde | Rama / PR |
|---|---|---|
| Patrón iPaaS de ejemplo (3 externos: hoteles síncrono, ERP y CRM asíncronos con compensación), WireMock, `e2e.sh` | `sample/patterns/ipaas/` | `feat/lint-huecos`, PR #72 |
| Generador: pipeline del caso de uso (mapeo → gateway → respuesta), mappers con expresiones, gateway por módulo que lo llama, compensaciones de EC, topics creados antes de que EC se suscriba, EC lee topics nuevos desde el principio | `GenerateCodeUseCase`, `EventConductorWorkflowDefinition`, plantillas | PR #72 |
| Lint de la ontología (`CatalogRules`) | `application/usecases/model/lint/` | PR #72 |
| **Hueco 1 — el hook de creación**: un agregado nuevo nace de lo que hay a mano (comando + respuestas de llamadas previas) con `X.of(...)`; su id queda a mano tras guardar | `GenerateCodeUseCase` (`aggregateCreation`, `aggregateValue`, `PipelineValue.exprs`), `usecase.ftl` | `feat/huecos-ipaas` |
| **Hueco 2 — G-EV**: el evento lo registra una operación del agregado (paso `PublishDomainEvent`); el caso de uso lo despacha tras el `SaveAggregate` de ese agregado. Una operación **CREATE** es la factoría del agregado | ídem (`registeredEvents`, `eventsRegisteredBy`) | `feat/huecos-ipaas` |
| El patrón iPaaS sin zona custom (0 hooks) | `sample/patterns/ipaas/model-driven-store.yaml`, `e2e.sh` | `feat/huecos-ipaas` |

## 3. Pasos (3.1–3.5, historia; 3.6, lo pendiente)

### 3.1 Cerrar `feat/huecos-ipaas` ✅
- [x] e2e del iPaaS verde desde cero con los huecos 1 y 2 (`sample/patterns/ipaas/e2e.sh`), 2026-12-06.
- [x] Test unitario del generador para la creación + despacho (`IpaasPatternGenerationTest`, sobre el propio patrón) (un modelo mínimo: CallUseCase →
      CallAggregateOperation CREATE con PublishDomainEvent → SaveAggregate; comprobar `X.of(`,
      `var xId = ...save(`, la publicación tras guardar y que no hay interfaz `Steps`).
- [x] Documentar en la skill `.claude/skills/modux-model/SKILL.md` y en el doc site: CREATE = factoría;
      eventos de dominio en la operación, no en el caso de uso.
- [x] Commit + PR: #72 y #113 fusionados (2026-12-17).

### 3.2 Hueco 3 — transformaciones neutras en los mapeos ✅
Hoy `ModelMappingExpression.outputExpression` es Java literal: ata el modelo al lenguaje y es una puerta
a código arbitrario. Propuesta: un catálogo **cerrado** de transformaciones, declarativas, que el
generador traduce a cada lenguaje:
- fechas: `formatDate(pattern)`, `parseDate(pattern)`;
- números: `scale(n)` / céntimos, redondeo;
- texto: `template("Reserva {localizador} confirmada")`, mayúsculas/minúsculas, `concat`;
- valores: `constant`, `default`, tabla de códigos (`lookup`: el diccionario de códigos CRS → Opera de
  ec-demo1 es exactamente esto).

`outputExpression` queda como escape **marcado** (lint WARNING: código incrustado). Migrar el iPaaS al
catálogo y comprobar con su e2e.

Hecho (2026-12-06): `MappingTransform` (FORMAT_DATE, PARSE_DATE, SCALE, TEMPLATE, CONSTANT, DEFAULT,
LOOKUP, UPPER, LOWER, TRIM) + `argument` en `ModelMappingExpressionEntity`; traducción y validación en
`generatecode/MappingTransforms`; lint `mapping-transform` (ERROR) y `mapping-embedded-code` (WARNING) en
`CatalogRules`; el iPaaS sin Java; docs (`manual/model-mappings.md`, skill). `LOOKUP` estático hecho;
en el ciclo completo la tabla de códigos debería ser un dato gobernado (con aprobación, como el
`mapping-service` de ec-demo1), no una lista fija en el modelo; y `inputExpression` neutro (condiciones).

### 3.3 Ciclo completo: CRS (Estec) – CRM (Salesforce) – PMS (Opera Cloud) + frontoffice
Referencia: `~/IdeaProjects/ec-demo1`, que ya hace esta integración **a mano** (`crs-integration-service`,
`pms-integration-service`, `mapping-service`, `systems/front-office`, `systems/pms/opera-mock`; procesos
en `ec-definitions`: `proyectar-reserva`, `proyectar-cancelacion`, `proyectar-interlocutor`,
`registrar-no-show`, …; guion en `docs/poc-acl/demo.md`). Rehacerla con modux da la comparación
«a mano frente a generado».

Decisiones tomadas (2026-12-06):
- **CRS = el sistema de Estec**. No tiene spec: se escribe una OpenAPI a partir de `~/IdeaProjects/estec-ng`
  (reescritura spec-first sobre la misma BD; `docs/specs`). **No copiar nada de `estec-legacy`**: tiene
  secretos en claro.
- **Salesforce y Opera Cloud simulados** (WireMock) a partir de sus specs oficiales; el e2e corre sin
  credenciales.
- **Frontoffice**: el de ec-demo1 (`systems/front-office`).

Inventario de ec-demo1 y estec-ng (2026-12-06), lo que importa para el diseño:
- ec-demo1 lee el CRS con eventos **finos** en Kafka (`crs-bookings`: `booking-created|modified|cancelled`
  con `bookingId, hotelCode, version, occurredAt`) y **relee** la reserva por REST (`GET /bookings/{id}`):
  cabecera, titular, `rooms[]{roomTypeCode, ratePlanCode, boardCode, adults, childrenAges, guests[],
  nightlyRates[]}`, pagos, cancelación. Esquemas en `ec-demo1/contracts/schemas/*/v1.schema.json`.
- OHIP: token `POST /oauth/v1/tokens` (client credentials, Basic + `x-app-key` + `enterpriseId`); cada
  llamada con `Bearer`, `x-app-key`, `x-hotelid`. Reservas: `GET|POST /rsv/v1/hotels/{h}/reservations`,
  `PUT /{id}`, `POST /{id}/cancellations`; perfiles `/crm/v1/profiles`. Specs oficiales:
  github.com/oracle/hospitality-api-docs (no están en ec-demo1).
- Salesforce: token `POST /services/oauth2/token` (client credentials); upsert de Contact por id externo
  `PATCH /services/data/{v}/sobjects/Contact/MDM_Id__c/{id}`.
- Tabla de códigos (`mapping-service`): `mapping_entry{type, hotelCode, sourceCode, targetCode, status
  PROPOSED→APPROVED…}`; un hueco abre una «causa» y el proceso espera; un agente (MCP) propone y una
  persona aprueba.
- estec-ng: la reserva es `Basket` (`vu_basket`: `bktlocator`, agencia `bktidcus`, titular, estado OK/
  CANCELLED, `bktfrom/bktto`, importes), con servicios de hotel (`vu_servicebooking`: hotel `hbkidest`,
  régimen `hbkbtycode`, estado OK/OR/REJECTED/CANCELLED), líneas (`vu_serviceline`: habitaciones,
  adultos, niños y edades, `hblroomcode`) y pasajeros (`vu_passenger`; el primero es el titular). Su única
  API es el puerto SOAP CAVAL (`getAvailableHotels`); no hay REST: la spec del CRS hay que escribirla.

**Alcance v1** (de punta a punta con lo esencial; lo demás de ec-demo1 —alta de integración, check-in,
cargos, folios, interlocutores— queda para después):
- **CRS (Estec)**: OpenAPI `GET /bookings/{locator}` (vista del `Basket`) + eventos finos
  `booking-created` / `booking-cancelled` en Kafka (AsyncAPI). Doble: WireMock + un productor en el e2e.
- **Salesforce**: upsert del Contact del titular por `MDM_Id__c` (OAuth2 client credentials).
- **Opera Cloud**: crear y cancelar la reserva (OAuth2 + `x-app-key` + `x-hotelid`).
- **Frontoffice generado con modux**: servicio con el agregado `Estancia` y su UI Mateu (no el de ec-demo1).
- **Workflows de EC**: `ProyectarReserva` (CRS → Contact en Salesforce → reserva en Opera → estancia en el
  frontoffice, compensando la reserva de Opera si falla lo siguiente) y `ProyectarCancelacion`.
- **Códigos CRS → Opera**: transformación `LOOKUP` en el mapeo (v1, estática). v2: dato gobernado con
  aprobación y agente de Baton que propone (3.5).
- Un repositorio aparte (no dentro de modux): `~/IdeaProjects/crs-pms-crm` con el modelo en `modux/`,
  como lo usaría un cliente; en modux, como mucho, un enlace desde la documentación.

**Huecos del generador que el ciclo destapa** (antes de modelar; en este orden):
- [x] **A. Estructuras anidadas en los gateways.** El importador convierte un array de `$ref` en un
      `String` sin tipo de elemento, y la firma del gateway pasa los campos anidados como `String xId`.
      OHIP envía y recibe cuerpos anidados (`reservations.reservation[].roomStay…`). Arreglo: arrays de
      `$ref` → lista tipada (`basicType: false`, `type: array`, `modelId`); DTOs y firmas con
      `List<Item>` / el record anidado.
- [x] **B. Mapeos con rutas.** Una regla une campos de primer nivel. Arreglo: `sourcePath` /
      `targetPath` (`reservations[].roomStay.arrivalDate`): el mapper construye el árbol de records
      anidados y lee rutas sin romperse con nulos. Si el modelo es de un gateway, el mapper usa los DTOs
      del gateway (no unos suyos), para que lo que produce se pueda pasar tal cual a la llamada.
- [x] **C. Credenciales de los gateways desde la configuración.** Hoy ApiKey/Bearer/Basic quedan como
      `""` con un TODO, y OAuth2 client credentials no existe. Arreglo: todo por propiedades/entorno
      (`MODUX_GATEWAY_{NOMBRE}_…`), OAuth2 con token cacheado y renovado, cabeceras fijas extra
      (`x-app-key`) por configuración.
- [x] **D. Importar solo las operaciones elegidas.** `rsv.json` de OHIP pesa 1,9 MB. Arreglo: lista de
      operaciones (`operationId` o `MÉTODO /ruta`) en `import-openapi`, y solo los modelos que alcanzan.

- [x] **E. Lo que destapó la spec real de OHIP** (`rsv.json`, Swagger 2.0, 742 esquemas): `allOf` que
      envuelve un `$ref`, varios media types (uno vacío), parámetros compartidos (`$ref`), credenciales
      como cabeceras, definiciones que son solo una lista, campos que son palabras reservadas (`package`),
      campos sin tipo, nulos en el cuerpo, parámetros de ruta/cabecera de la llamada. Arreglado; probado
      de verdad: servicio generado contra un Opera simulado (WireMock) — token OAuth2 reutilizado,
      cabeceras, cuerpo anidado con `LOOKUP`, respuesta con campos desconocidos → `operaId`.
- [x] Un código sin equivalente (`LOOKUP`) es un error de negocio del servicio (400, con el código), no un 500.
- [x] **F. Lo que destapó el e2e del ciclo** (2026-12-08): el `RestTemplate` generado iba sobre
      `HttpURLConnection`, que rechaza PATCH (el upsert de Salesforce) → `JdkClientHttpRequestFactory`,
      fijado a HTTP/1.1 (sobre http plano el cliente del JDK intenta subir a h2c y WireMock corta el
      stream); Kafka del compose con `restart: on-failure` (si ZooKeeper tarda, el broker salía y todo lo
      demás esperaba para siempre).

- [x] **G. Cargar un agregado por su clave natural** (2026-12-17). La cancelación solo trae el
      localizador; `ReadAggregate` cargaba por id. Ahora, si el comando no trae `id` ni
      `{agregado}Id` pero sí un campo del modelo marcado `identifier: true` (texto), el puerto del
      repositorio gana `findBy{Campo}` (JPA: `findFirstBy…`) y el caso de uso carga por él; lo que
      tiene el agregado queda a mano para los pasos siguientes y para el resultado.
- [x] **H. Una operación que solo es una transición del ciclo de vida, sin hook** (2026-12-17).
      `anular` (Activa → Anulada) generaba una clase de operación y un `Default…Operation` en la zona
      custom. Una operación CUSTOM sin entrada, cuerpo, `sets`, precondiciones, eventos ni `intent`,
      con una transición que la nombra, es un método del agregado (guarda y mueve el estado), y el
      caso de uso la llama tal cual. `NaturalKeyAndTransitionGenerationTest`.
- [x] **I. «No está» como respuesta en un workflow.** Un workflow arrancado por un evento sobre algo
      que quizá nunca llegó a este sistema fallaba con 404 tras reintentos. Arreglo: `whenNotFound: END`
      en el paso: `successStatus` acepta el 404, la variable `{paso}Found` lo dice, y un `CHOICE` + un
      `END` propio terminan el proceso sin error. `EventConductorWorkflowDefinitionTest`.
- [x] **J. Reimportar una spec era destructivo.** Importar una operación más (`-Dmodux.operations=
      putReservation`) sustituía las operaciones del gateway (desaparecían las que usan los casos de
      uso), un reimport completo les daba ids nuevos, el base URL volvía al de la spec y se reescribían
      todos los YAML (adiós comentarios). Arreglo (#117): las operaciones se fusionan por nombre (id y
      resiliencia se conservan), un import acotado suma, el base URL configurado se queda, y el almacén
      granular solo escribe lo que cambió.
- [x] **K. Los enums con nombre eran modelos vacíos.** OHIP referencia enums por `$ref`
      (`profileType: profileTypeType`); el importador hacía un record vacío que no puede llevar
      `Company`. Arreglo (#118): un esquema escalar con nombre es un campo básico de su tipo.
- [x] **L. Fechas con zona.** `date-time` es RFC 3339 (`…T09:00:00Z`); suscripciones y proyecciones
      usaban `LocalDateTime.parse` y el consumidor se envenenaba con un evento real (los del e2e iban
      sin zona). Arreglo (#119): `ISO_DATE_TIME`.

Pasos:
1. ✅ Spec del CRS de Estec (OpenAPI + AsyncAPI), escrita a partir de estec-ng.
2. ✅ Importar las specs (CRS, Salesforce, OHIP con solo las operaciones elegidas, eventos del CRS como
   consumidor). Los huecos que aparecieron son A–E.
3. ✅ (v1) Modelo canónico + un ACL por sistema + mapeos + workflow `ProyectarReserva` con compensación +
   frontoffice. ✅ `ProyectarCancelacion` (2026-12-17): `booking-cancelled` → el ACL del CRS publica
   `ReservaAnulada` → EventConductor: el frontoffice busca la estancia por su localizador, la pasa a
   `Anulada` y devuelve el id de Opera que guardó; el ACL de Opera la cancela con su propio motivo
   (`uc-cancelar-en-opera`, distinto de deshacer). Destapó G y H. ✅ Bordes (2026-12-17, hueco I):
   - **Cancelar algo que nunca se proyectó** no es un error: no hay nada que cancelar. El paso que
     busca la estancia lleva `whenNotFound: END`: el 404 de su caso de uso es una respuesta (sin
     reintentos), un `CHOICE` sigue solo si la encontró y si no, un `END` propio («Nada que hacer»):
     el proceso acaba `COMPLETED` y a Opera no le llega nada. Decisión: no crear un incidente, porque
     no hay nada que un operador pueda arreglar (el CRS cancela reservas que el ACL descartó o que
     nunca llegaron a un hotel con Opera).
   - **Opera rechaza la cancelación** (409, p. ej. ya hizo check-in): el paso de la estancia tiene
     `compensationUseCaseId: uc-reactivar-estancia` (transición `Anulada → Activa`): EventConductor
     compensa, la estancia vuelve a `Activa` y el proceso acaba `COMPENSATED` — lo que se ve en la
     consola para que alguien hable con el hotel.
   ✅ **No-show** (2026-12-17, decisión de Miguel: un endpoint/evento del CRS con cargo, como
   ec-demo1): `POST /bookings/{locator}/no-show` + `booking-no-show` en el CRS; el ACL relee la
   reserva (`noShow.chargeAmount/chargeCurrency`) y publica `NoShowRegistrado`; `RegistrarNoShow`:
   estancia → `NoShow` (transición pura, `whenNotFound: END`) y comentario con el cargo en Opera
   (`putReservation`: OHIP no tiene llamada «No Show»).
   ✅ **Interlocutor** (decisión de Miguel: las agencias de Estec son perfiles de empresa en Opera):
   `GET /agencies/{code}` + `agency-changed` en el CRS (a partir de `master-data.md` de estec-ng);
   `ProyectarInterlocutor`: perfil `Company` con el código de la agencia como `CorporateId`
   (`crm.json` `postProfile`). v1 solo da de alta; v2: buscar por CorporateId y actualizar, y enlazar
   las reservas de la agencia con su perfil. Destaparon J, K y L.
4. ✅ (parcial) Dobles generados (#120): Salesforce ya es el doble que genera modux, con su 503
   declarado (`testDouble`). CRS y Opera siguen a mano: sus respuestas llevan intención (el id de
   Opera hecho con el localizador, la reserva E2E-NS con cargo); se pueden declarar con cuerpos con
   plantilla — siguiente paso.
5. ✅ e2e del ciclo verde (2026-12-08; cancelación 2026-12-17): `~/IdeaProjects/crs-pms-crm/e2e/e2e.sh` —
   camino feliz (CRS → Opera, Salesforce, frontoffice), compensación (Salesforce cae → se cancela en
   Opera), cancelación (booking-cancelled → estancia Anulada + cancelada en Opera), cancelación de
   algo nunca proyectado (COMPLETED, nada a Opera), rechazo de Opera (COMPENSATED, estancia Activa),
   no-show (estancia NoShow + comentario con cargo en Opera) e interlocutor (perfil Company). Cero líneas en
   las zonas custom. Repo local `crs-pms-crm`, primer commit `ab3bae8` (sin remoto todavía).
6. ✅ (primera cifra) Comparación con ec-demo1. crs-pms-crm: 421 líneas de YAML propio + 339 modelos
   importados de la spec de OHIP + 214 de e2e/stubs → 7.111 líneas de Java generado. ec-demo1, a mano
   (main/test): `crs-integration-service` 1.628/975, `pms-integration-service` 6.798/4.039,
   `mapping-service` 5.118/2.721, `customer-mdm-service` 8.776/3.621. **No es la misma superficie**:
   ec-demo1 hace además alta de integración, check-in, cargos, folios, interlocutores y la tabla de códigos
   gobernada. Para comparar en serio, igualar el alcance (cancelación, interlocutor, no-show, 3.5).

### 3.4 IDP: proyecciones (después del ciclo, o cuando el ciclo las pida)
- [x] Dobles de los sistemas externos generados desde gateway + modelos (WireMock), con fallos
      declarables (#120): `doubles/mappings/{gateway}.json` + `gateway.testDouble`.
- [x] Exportar AsyncAPI de los eventos (#121): `docs/asyncapi/{servicio}.asyncapi.yaml`.
- [x] Avro + schema registry como alternativa a JSON, con lint de compatibilidad (#124): registry
      Apicurio (API compatible con Confluent), `project.eventFormat` por defecto y
      `serializationFormat` por evento; lint BACKWARD contra `modux/schemas/avro/<Evento>.avsc`;
      AVRO prohibido en eventos que escucha un workflow (EventConductor lee JSON).
- [x] gRPC (#125, `exposedAsGrpc`: .proto por módulo, Spring gRPC en puerto HTTP+1000) y WSDL
      (#126, `exposedAsSoap`: XSD por módulo, Spring-WS en `/ws/<módulo>.wsdl`) como proyecciones
      de la misma operación síncrona.
- [x] Catálogo de APIs / eventos (quién produce, quién consume, versiones) como vista del modelo
      (#121): `docs/catalog.md` + `docs/catalog.json`.
- [x] Tests de contrato generados (#127): `<Gateway>GatewayContractTest` llama a cada operación con
      el adaptador generado contra su doble (WireMock en proceso) y lee la respuesta en los DTOs.
      crs-pms-crm: el e2e ya corre solo con dobles generados (CRS/Opera con `testDouble`).
- [x] Interlocutor v2 (crs-pms-crm): buscar el perfil por CorporateId y actualizarlo (PUT) o darlo
      de alta — `whenNotFound: <paso>` en workflows, `notFoundWhenEmpty` en casos de uso,
      `whenQueryIs` en dobles, la query del gateway solo con los parámetros con valor.
- [x] **Catálogo IDP completo** derivado del modelo (nunca a mano): servicios con dueño, APIs, eventos,
      agregados (invariantes, ciclo de vida, comandos), workflows, read models, sistemas externos,
      tablas de códigos, datos personales, grafo de dependencias, registro de cambios, scorecards y
      búsqueda; JSON como fuente, app Mateu navegable, exportación a Backstage. Diseño y fases:
      [`idp-catalog.md`](./idp-catalog.md). v1: agregados + invariantes + ciclo de vida + comandos +
      eventos + APIs + grafo de dependencias. ✅ v1 (2026-12-22): `docs/catalog.json`/`.md` ampliados
      (#152) y la app Mateu (#153), ahora `idp-catalog/`, en el menú del shell y desplegada con el
      sistema (compose, k8s, `up.sh`) (#162). ✅ v2: pasos de workflows, read models y proyecciones,
      query services, sistemas externos con sus ACLs y mapeos, tablas de códigos y traducciones LOOKUP,
      datos personales por API/evento, `docs/backstage/catalog-info.yaml` + `docs/openapi/`.
      ✅ v3: contratos de APIs y eventos, registro de cambios (BREAKING / NEEDS_DEFAULT / SAFE) contra
      `docs/catalog.baseline.json` o el último tag, y scorecards del lint por servicio, en la app.

### 3.5 IA gobernada con ai-baton
`~/IdeaProjects/ai-baton` (Baton): plataforma para gobernar y ejecutar agentes — catálogos de modelos,
servidores MCP, APIs (OpenAPI/WSDL) expuestas como herramientas MCP, RAG, agentes, rutas y presupuestos;
GitOps en YAML; paso `AGENT` de EventConductor con salida estructurada. Los sistemas definidos con modux
deberían usarla (decisión de Miguel, 2026-12-06):
- [x] Generar la entrada del catálogo de Baton (GitOps) para las APIs de los servicios: sus casos de uso
      como herramientas MCP, con los roles del modelo y la auth del servicio. → `baton/catalogue/api-<servicio>.yaml`
      (OpenAPI inline, `requiredRoles`, expuestos solo los ofrecidos a IA, BASIC con el usuario de sistema).
- [x] Agentes declarados en el modelo → agentes del catálogo de Baton; un paso de workflow con agente →
      paso `AGENT` de EventConductor ejecutado por el worker de Baton. → `agent-<nombre>.yaml` (outputSchema
      desde `outputModelId`); `agentId` en el paso → `AGENT`; lint `agent-step`. Probado contra el stack de
      Baton (GitOps + EC + worker + Ollama): proceso COMPLETED con la respuesta del agente.
- [ ] En el ciclo completo (3.3): un agente útil de verdad, p. ej. el de la tabla de códigos CRS → Opera
      (en ec-demo1 lo hace `mapping-service` con un agente vía MCP). → Pasa a 3.6, B4.1.

### 3.6 De la demo al iPaaS operable (revisión del 2026-12-21)

> **En espera**: no se empieza a implementar hasta que termine el trabajo en curso en Mateu y
> EventConductor (decisión de Miguel, 2026-12-21). Este es el orden vigente de lo pendiente.

Lo anterior demuestra que modux **genera** las integraciones; falta lo que permite **operarlas** en
producción. Todo está probado con dobles y en docker-compose, nunca contra un Salesforce u Opera reales.
Lo que sigue sale de contrastar el plan con el código.

**Bloque 1 — fiabilidad, solo en modux**
- [ ] **B1.1 Resiliencia de los gateways.** `timeoutMs`, `retryMaxAttempts`, `circuitBreaker*`,
      `rateLimit*` y `globalTimeoutMs` están en el modelo y no se generan; el `RestTemplate` no tiene
      timeouts (`application.ftl`, `gateway-impl.ftl`). Un timeout por defecto aunque no se declare.
      Los reintentos, solo en operaciones idempotentes hasta tener B3.1.
      *Hecho*: un doble lento corta por timeout y abre el circuito; un test por campo.
- [ ] **B1.2 Consumidores que no pierden mensajes.** `retryCount` y `deadLetterTopic` no llegan a los
      bindings (`application-yaml.ftl`); inbox activado por defecto.
      *Hecho*: un mensaje envenenado acaba en la DLQ, el siguiente se procesa y uno repetido no
      tiene efecto dos veces.
- [ ] **B1.3 Publicación fiable.** Outbox por defecto en los servicios que publican eventos que arrancan
      workflows (hoy, solo con `outboxEnabled`), y clave de mensaje = id del agregado, para el orden.
      *Hecho*: con el broker caído al guardar, el evento sale al volver; el orden por agregado se
      mantiene con varias particiones.
- [ ] **B1.4 Lint.** ERROR si hay secretos en el modelo (`authPassword`, `authBearerToken`,
      `authOAuth2ClientSecret`); WARNING si se declara un campo que el generador ignora.
      *Hecho*: un modelo con `authPassword` no valida; cada campo sin efecto avisa.
- [ ] **B1.5 Diseño de la idempotencia** (solo el documento; se implementa en B3.1). Se adelanta porque
      duplicar una reserva es el fallo más caro: los pasos `HTTP_CALL` salen con `retries: 2` y sin
      clave, así que un timeout tras crear puede crear dos veces. Clave derivada de proceso + paso,
      propagada hasta el gateway; qué hacer si el externo no la admite (buscar antes de crear).
      *Hecho*: diseño revisado por Miguel.

**Bloque 2 — capacidades, solo en modux**
- [ ] **B2.1 CI.** El e2e del iPaaS no corre en CI y `EventConductorSchemaDriftTest` se salta sin el
      checkout hermano. Llevar también `crs-pms-crm` a un remoto (al cerrar 3.3 no lo tenía).
      *Hecho*: ambos verdes en CI sin repos hermanos.
- [ ] **B2.2 Observabilidad.** No se genera actuator, métricas, trazas ni id de correlación.
      *Hecho*: una traza une petición, evento, paso del workflow y llamada externa (el tramo de EC
      depende de lo que EC propague).
- [ ] **B2.3 Disparadores y protocolos.** Lock del programado (`lockProvider` y `misfirePolicy` se
      ignoran: con dos réplicas se ejecuta dos veces), polling con cursor, fichero/SFTP, cliente SOAP
      (hoy el WSDL es solo de exposición) y firma de webhooks.
      *Hecho*: un ejemplo de cada uno en `sample/patterns`, sin zona custom.
- [ ] **B2.4 Conectores reutilizables.** Publicar un ACL (gateway + modelos + mapeos) como artefacto
      versionado e importarlo en otro modelo. Requiere diseño previo.
      *Hecho*: dos modelos usan la misma versión del ACL de OHIP y uno sube de versión sin el otro.

**Bloque 3 — con EventConductor**
- [ ] **B3.1 Idempotencia y política de reintentos por paso**, según B1.5.
      *Hecho*: timeout + reintento deja una sola reserva en el doble.
- [ ] **B3.2 Versión de los workflows.** Hoy `version: 1` fijo (`EventConductorWorkflowDefinition`).
      *Hecho*: se cambia un workflow con un proceso en vuelo y este termina bien.
- [ ] **B3.3 Kubernetes y entornos.** `deploy-k8s.ftl` no despliega EC ni pasa `MODUX_GATEWAY_*`. Revisar
      también la versión fijada de la imagen de EC (2.38.1).
      *Hecho*: el e2e pasa sobre un entorno de Kubernetes, y el mismo modelo se promociona a otro.
- [ ] **B3.4 Reproceso.** De la DLQ y de los incidentes.
      *Hecho*: un operador reprocesa un mensaje y un proceso sin tocar Kafka ni la base de datos.

**Bloque 4 — después**
- [ ] **B4.1 Tabla de códigos gobernada** (CRS → Opera): un código sin equivalente deja el proceso en
      espera, un agente de Baton propone y una persona aprueba. Es lo pendiente de 3.5 y la v2 del
      `LOOKUP`; toca EC, Mateu y Baton.
      *Hecho*: e2e con un código desconocido que termina tras la aprobación.
- [ ] **B4.2 `inputExpression` neutro**: condiciones de los mapeos sin código incrustado (resto de 3.2).
      *Hecho*: el lint `mapping-embedded-code` no tiene excepciones en los ejemplos.
- [ ] **B4.3 Sistemas reales**: probar contra un sandbox de Salesforce y de OHIP. Los tests de contrato
      generados usan un doble salido de la misma spec: comprueban coherencia, no el sistema real.
      *Hecho*: el camino feliz y la cancelación pasan contra los sandboxes.

**Aplazado**: multi-tenant, CDC, grandes volúmenes, más inversión en gRPC / SOAP expuesto / Avro (Avro
no sirve para eventos que escucha un workflow) y la comparación de líneas con ec-demo1.

## 4. Cómo comprobar

```sh
mvn -f model-driven-generator/pom.xml test                       # 376+ tests, 0 fallos
mvn -f model-driven-generator/pom.xml package -DskipTests        # el jar que usa e2e.sh
sample/patterns/ipaas/e2e.sh                                     # ~10-15 min (EventConductor tarda en arrancar)
# puertos ocupados: PUERTO_RESERVAS=28081 PUERTO_INTEGRACIONES=28082; KEEP=1 deja el stack levantado
```

`EventConductorSchemaDriftTest` compara con `~/IdeaProjects/eventconductor`: si falla, copiar el esquema
que indica y revisar que el cambio no afecte a lo generado.
