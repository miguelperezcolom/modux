# Plan: modux como iPaaS e IDP

> Estado: **en curso** (iniciado 2026-12-06). Documento de trabajo para retomar si se interrumpe:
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

### 3.1 Cerrar `feat/huecos-ipaas`
- [x] e2e del iPaaS verde desde cero con los huecos 1 y 2 (`sample/patterns/ipaas/e2e.sh`), 2026-12-06.
- [x] Test unitario del generador para la creación + despacho (`IpaasPatternGenerationTest`, sobre el propio patrón) (un modelo mínimo: CallUseCase →
      CallAggregateOperation CREATE con PublishDomainEvent → SaveAggregate; comprobar `X.of(`,
      `var xId = ...save(`, la publicación tras guardar y que no hay interfaz `Steps`).
- [x] Documentar en la skill `.claude/skills/modux-model/SKILL.md` y en el doc site: CREATE = factoría;
      eventos de dominio en la operación, no en el caso de uso.
- [ ] Commit + PR (sobre `main` cuando #72 se fusione).

### 3.2 Hueco 3 — transformaciones neutras en los mapeos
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

Pasos:
1. Spec del CRS de Estec (OpenAPI): reservas, cancelaciones, clientes; eventos de cambio.
2. Importar las specs: `mvn modux:import-openapi` (CRS, Salesforce, OHIP). Ver qué huecos del importador
   aparecen (auth OAuth2 de Salesforce y OHIP, paginación, tamaño de las specs).
3. Modelo canónico + un ACL por sistema + mapeos (con el catálogo de 3.2) + workflows de EC (proyectar
   reserva, cancelación, interlocutor, no-show) + frontoffice.
4. Dobles generados desde las specs importadas (ver 3.4), no escritos a mano.
5. e2e del ciclo (como `sample/patterns/ipaas/e2e.sh`).
6. Comparar con ec-demo1: líneas a mano, hooks, qué no se pudo modelar.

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
