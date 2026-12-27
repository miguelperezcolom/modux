# Patrones HLA — modelos didácticos

Una tienda (`model-driven-store.yaml`) por patrón empresarial habitual, mínima
pero completa y comentada en español, pensada para **explorarse desde una
instancia de modux**: abre el modelo en el editor, mira cómo se conectan las
piezas y genera la aplicación para ver cómo aterriza el patrón en código.

| Carpeta | Patrón | Qué demuestra |
|---|---|---|
| `bff/` | Backend for Frontend | Una fachada sin lógica (`bffs:` + `exposedUseCaseIds`) que expone los casos de uso del núcleo a un cliente SPA, con `authRequired`. |
| `acl/` | Anti-Corruption Layer | Núcleo nuevo conviviendo con un PMS legacy: traducción de modelo (`acls:`), escritura vía gateway con auth y lectura por polling ETL de la tabla legacy a un read model. |
| `cqrs/` | CQRS | Dos servicios: la escritura (agregado + operaciones + eventos) nunca se consulta; la lectura se materializa por eventos (proyección → read model → query service). |
| `event-driven/` | Coreografía con flows | Tres arquetipos de flow sobre el mismo evento (TRIGGERS, MATERIALIZES, NOTIFIES) más una suscripción manual: las dos vías de consumo. |
| `saga/` | Saga orquestada | `CheckoutSaga` con compensación en orden inverso (`compensatingStepId`), persistencia, reintentos y DLQ. |
| `event-sourcing/` | Event Sourcing | Agregado `EVENT_SOURCED` con snapshots cada N, eventos con `schemaVersion` (upcaster) y precondiciones de negocio. |
| `proceso-humano/` | Proceso con tarea humana | Proceso con paso `HUMAN` (rol, plazo ISO-8601, escalado a otro rol, página de formulario) y worklist derivada. |
| `integraciones/` | Integraciones | Los cinco estilos de integración en un mapa: gateways REST con auth distinta (ApiKey, Basic) y resiliencia declarada, ETL desde tabla legacy, evento de integración saliente con DLQ, suscripción entrante idempotente, y MCP (servidor externo + agente interno). |
| `ipaas/` | iPaaS | Integración síncrona y asíncrona con tres sistemas externos: un ACL por sistema (gateway + modelos + mapeos), una llamada síncrona que espera respuesta y un workflow de EventConductor con reintentos y compensación. Trae simulaciones WireMock (`stubs/`) y una prueba de punta a punta (`e2e.sh`). |
| `agregacion/` | Agregación de eventos | Los cambios (CDC) de tres tablas de un ERP, el pedido, sus líneas y su pago, se juntan por clave y salen como un único evento de integración cuando están completos; si algo cambia después, sale otro. |
| `pedidos/` | De unas tablas ajenas a un proceso | El pedido de `agregacion` arranca un `workflow` que hace un caso de uso por cada línea (`forEach`), con los campos de la línea. El rol dice quién más puede hacerlo. |
| `relevo/` | Relevo de un sistema que ya existe | Los clientes y los pedidos de un ERP se copian aquí y nadie los cambia (`KeepAggregate`) hasta que cada parte pasa a llevarse aquí. Con comparación, cambio de manos y vuelta atrás. |
| `traduccion/` | Traducción de lo que llega | Filas de tablas ajenas y mensajes de un topic convertidos a los modelos de aquí antes de llegar a un caso de uso o a un read model, con inbox (una sola vez) y orden por número (`CONSECUTIVE`). |

## Cómo explorarlos

- **Instalador**: `./install.sh` copia estas carpetas a `~/.modux/examples/` y
  registra cada patrón como repositorio LOCAL (`Patrón · …`) en
  `~/.modux/repositories.yaml`. Al abrir modux aparecen en el selector de
  repositorios. (Reinstalar sobrescribe los cambios hechos ahí; si quieres
  modificarlos, copia la carpeta a otro sitio.)
- **A mano**: crea un repositorio de tipo LOCAL apuntando a cualquiera de estas
  carpetas, o usa la CLI:

  ```sh
  modux --modux.model-file=sample/patterns/cqrs/model-driven-store.yaml --modux.check
  modux --modux.model-file=sample/patterns/cqrs/model-driven-store.yaml --modux.generate=cqrs --modux.output=/tmp/out-cqrs
  ```

Cada tienda pasa `--modux.check` (referencialmente limpia), `--modux.lint`
(sin errores) y genera un proyecto que compila (`mvn package`).
