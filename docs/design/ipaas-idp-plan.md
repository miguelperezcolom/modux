# Plan: modux como iPaaS e IDP

> Estado: **en curso** (iniciado 2026-12-06; ciclo completo v1 verde el 2026-12-08). Documento de trabajo para retomar si se interrumpe:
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

## 3. Pendiente, en orden

### 3.1 Cerrar `feat/huecos-ipaas` (todo hecho salvo el PR, que espera a #72)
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
   Pendiente: interlocutor, no-show.
4. ⏳ Dobles: hoy son stubs de WireMock escritos a mano (`e2e/stubs`); generarlos es 3.4.
5. ✅ e2e del ciclo verde (2026-12-08; cancelación 2026-12-17): `~/IdeaProjects/crs-pms-crm/e2e/e2e.sh` —
   camino feliz (CRS → Opera, Salesforce, frontoffice), compensación (Salesforce cae → se cancela en
   Opera), cancelación (booking-cancelled → estancia Anulada + cancelada en Opera), cancelación de
   algo nunca proyectado (COMPLETED, nada a Opera) y rechazo de Opera (COMPENSATED, estancia Activa). Cero líneas en
   las zonas custom. Repo local `crs-pms-crm`, primer commit `ab3bae8` (sin remoto todavía).
6. ✅ (primera cifra) Comparación con ec-demo1. crs-pms-crm: 421 líneas de YAML propio + 339 modelos
   importados de la spec de OHIP + 214 de e2e/stubs → 7.111 líneas de Java generado. ec-demo1, a mano
   (main/test): `crs-integration-service` 1.628/975, `pms-integration-service` 6.798/4.039,
   `mapping-service` 5.118/2.721, `customer-mdm-service` 8.776/3.621. **No es la misma superficie**:
   ec-demo1 hace además alta de integración, check-in, cargos, folios, interlocutores y la tabla de códigos
   gobernada. Para comparar en serio, igualar el alcance (cancelación, interlocutor, no-show, 3.5).

### 3.4 IDP: proyecciones (después del ciclo, o cuando el ciclo las pida)
- [ ] Dobles de los sistemas externos generados desde gateway + modelos (WireMock), con fallos declarables.
- [ ] Exportar AsyncAPI de los eventos; Avro + schema registry como alternativa a JSON, con lint de
      compatibilidad.
- [ ] gRPC y WSDL como proyecciones de la misma operación síncrona.
- [ ] Catálogo de APIs / eventos (quién produce, quién consume, versiones) como vista del modelo.
- [ ] Tests de contrato generados.

### 3.5 IA gobernada con ai-baton
`~/IdeaProjects/ai-baton` (Baton): plataforma para gobernar y ejecutar agentes — catálogos de modelos,
servidores MCP, APIs (OpenAPI/WSDL) expuestas como herramientas MCP, RAG, agentes, rutas y presupuestos;
GitOps en YAML; paso `AGENT` de EventConductor con salida estructurada. Los sistemas definidos con modux
deberían usarla (decisión de Miguel, 2026-12-06):
- [ ] Generar la entrada del catálogo de Baton (GitOps) para las APIs de los servicios: sus casos de uso
      como herramientas MCP, con los roles del modelo y la auth del servicio.
- [ ] Agentes declarados en el modelo → agentes del catálogo de Baton; un paso de workflow con agente →
      paso `AGENT` de EventConductor ejecutado por el worker de Baton.
- [ ] En el ciclo completo (3.3): un agente útil de verdad, p. ej. el de la tabla de códigos CRS → Opera
      (en ec-demo1 lo hace `mapping-service` con un agente vía MCP).

## 4. Cómo comprobar

```sh
mvn -f model-driven-generator/pom.xml test                       # 376+ tests, 0 fallos
mvn -f model-driven-generator/pom.xml package -DskipTests        # el jar que usa e2e.sh
sample/patterns/ipaas/e2e.sh                                     # ~10-15 min (EventConductor tarda en arrancar)
# puertos ocupados: PUERTO_RESERVAS=28081 PUERTO_INTEGRACIONES=28082; KEEP=1 deja el stack levantado
```

`EventConductorSchemaDriftTest` compara con `~/IdeaProjects/eventconductor`: si falla, copiar el esquema
que indica y revisar que el cambio no afecte a lo generado.
