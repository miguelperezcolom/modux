# La escalera: de hola mundo a todo modux

Nueve documentos inventados, cada uno más difícil que el anterior. Están escritos **como los escribiría el negocio**: no
dicen contextos, servicios ni eventos, porque sacarlos de ahí es el trabajo.

Sirven para tres cosas: aprender modux paso a paso, probarlo de punta a punta desde el editor, y grabar un vídeo por
escalón.

| | Spec | Qué estrena |
|---|---|---|
| 1 | [Hola mundo](1-hola-mundo.md) | Generar y arrancar un sistema |
| 2 | [Agenda de contactos](2-contactos.md) | Guardar datos: listado, ficha, búsqueda y validaciones |
| 3 | [Préstamo de herramientas](3-prestamo-herramientas.md) | Reglas, estados, usuarios y permisos |
| 4 | [Clases de un gimnasio](4-gimnasio.md) | Cosas que pasan solas: eventos, tareas programadas, avisos y paneles |
| 5 | [Talleres de coches](5-taller-coches.md) | Varias sedes, ficheros, idiomas y opciones por taller |
| 6 | [Pizzas a domicilio](6-pizzeria.md) | Varios servicios que se hablan, fallan y se recuperan |
| 7 | [El almacén y su programa de siempre](7-almacen-antiguo.md) | Convivir con un sistema antiguo que no se puede tocar, y retirarlo por partes |
| 8 | [Ayudas de comedor](8-ayudas-comedor.md) | Personas que deciden, plazos y un historial completo |
| 9 | [Red de puntos de recarga](9-recarga-electrica.md) | Todo lo anterior a la vez, y lo que falta |
| 10 | Agencias de viajes *(por escribir)* | La escala: varios sistemas y subsistemas |

El 9 usa todas las piezas, pero es un solo sistema. **El 10 será un sistema de sistemas**, como son los de verdad: varios
sistemas y subsistemas, un análisis funcional por área, varios HLA, C4 a cada nivel, varias interfaces, y CQRS,
proyecciones y event sourcing donde el negocio los pida. Se escribe al llegar, con lo aprendido. Hueco ya conocido: los
sistemas propios y sus subsistemas se dibujan en el editor, pero el generador no los conoce.

## Cómo se recorre cada una

Todo desde el editor, sin tocar YAML a mano:

1. Del documento al **análisis funcional**: requisitos con su código, y las dudas como dudas.
2. **Storytelling** y **EventStorming**, si ayudan. En los escalones 1 y 2 no hacen falta.
3. **C4**: contexto, servicios y lo de dentro, hasta que **Comprobar** no deje huecos sin explicar.
4. **Generar y desplegar**, y pasar «Cómo se comprueba» en el navegador.
5. **Apuntar** cada sitio donde hubo que salirse de la interfaz o escribir código, y arreglarlo antes de subir otro escalón.

Las **dudas abiertas** están a propósito, y algunas son requisitos que chocan. Quien modela no las resuelve por su
cuenta: las pregunta, y la respuesta queda como requisito o como decisión.

## Qué parte del modelo toca cada una

Cada tipo de elemento sale en el escalón donde aparece por primera vez. Es lo previsto antes de modelar: si al hacerlo
sobra o falta algo, se corrige aquí.

| | Tipos que estrena |
|---|---|
| 1 | `projects`, `services`, `modules`, `boundedContexts`, `useCases`, `models`, `pages`, `uis` |
| 2 | `aggregates`, `invariants`, `valueObjects`, `enums`, `queryServices`, `uiAdapters` |
| 3 | `roles`, `codeTables`, `uiShells`, `requirements`, `functionalAnalyses`, `workshops`, `bddScenarios` |
| 4 | `entities`, `domainEvents`, `applicationEvents`\*, `subscriptions`, `scheduledTriggers`, `projections`, `readModels`, `notifications`, `components`, `domainServices`, `businessRules` |
| 5 | `contentTypes`, `contentStores`, `featureSwitches`, `documents`\*, `modelMappings`, `transformations`\*, `urls`, `buttonGroups`\*, `contextMapRelations` |
| 6 | `integrationEvents`, `gateways`, `externalSystems`, `apis`, `proxyApis`, `sagas`\*\*, `flows`, `interactions`, `deployments`, `views` |
| 7 | `etlFlows`\* |
| 8 | `workflows`, `workflowGateways`, `processes`, `identityProviders`, `decisions`, `hlas`, `customCodes`\* |
| 9 | `eventAggregations`, `aiAgents`, `rags`, `mcpGateways`\*, `domains` |

\* **Hoy solo documentan: no generan código.** En los escalones 5, 7 y 9 se notará: la factura en documento y el fichero
para el programa antiguo habrá que resolverlas de otra forma, o hacerlas antes en modux.

\*\* Las sagas se fusionaron con los workflows: en un modelo nuevo se usa un workflow con compensación.

No están `notes`, `areas`, `diagrams`, `archimateElements` ni `archimateRelations`, que son dibujo y valen en cualquiera,
ni `solutions`, que se retiró.

Además de los tipos: event sourcing (8 y 9), filas por sede o por empresa (5 y 9), importar contratos de fuera (6, 7 y 9),
outbox y reintentos (6), leer tablas de otro sistema y traducir su lenguaje (7), entornos y despliegue por partes (9), y
cambios que rompen a otros (9).

## Lo que crece de escalón en escalón

Quién entra, qué puede hacer y quién más usa el sistema no son un tema del final. Se añaden poco a poco, y cada vídeo
enseña lo que su escalón estrena:

| | Autenticación y autorización | APIs publicadas | MCP y agentes |
|---|---|---|---|
| 1–2 | Público a propósito, y el aviso de **Comprobar** se explica | | |
| 3 | Entrar con usuario; qué puede hacer cada rol | | |
| 4 | Lo que cada persona ve: lo suyo y nada más | La primera API: clases y reservas, con su contrato y sus permisos | |
| 5 | Permisos por taller | | El primer MCP: un asistente consulta y pide cita, con los permisos de quien le habla |
| 6 | Entre servicios: identidad y mensajes firmados | APIs de otros: gateway, límites y versiones | |
| 7 | | Una API delante del programa antiguo | |
| 8 | Proveedor de identidad externo y quién aprobó qué | | |
| 9 | Todo a la vez, por empresa | API para terceros | Agentes que actúan, con sus límites |

**Autenticar y autorizar van por separado** (decisión de Miguel, 26 de diciembre de 2026). El proveedor de identidad dice
quién es la persona, y nada más. Los permisos son nuestros: se guardan y se gestionan en el sistema. El API gateway
valida el token del proveedor, busca los permisos de esa persona y pasa hacia dentro un token propio, firmado y con los
permisos puestos; los servicios solo miran ese. Hoy modux hace la mitad: entra con el proveedor y usa dentro una
credencial propia firmada, pero **los roles los lee del proveedor**. Lo que falta, antes de grabar el escalón 3: dónde se
guardan los permisos y su pantalla, que el gateway los añada, qué pasa al quitarle un permiso a alguien que ya está
dentro (cuánto vive el token), y que siga funcionando quien hoy los tiene en el proveedor.
La propuesta entera está en [permisos propios](../../design/permissions.md).

Al llegar a cada escalón se añade a su documento lo que el negocio diría de esto, con sus palabras.

## Las otras specs

Las de [la carpeta de arriba](..) son anteriores. Dicen más sobre cómo se construye, así que sirven de
ejemplo, y no para este recorrido.
