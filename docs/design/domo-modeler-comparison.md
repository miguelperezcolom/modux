# Domo Modeler frente a modux

> Revisado el 2026-12-26 sobre <https://modeler.domo.tools> (Kalele, Vaughn Vernon), con su
> documentación pública y una cuenta Guest.
>
> **Qué está probado y qué no.** Probado a mano: panel, crear producto/dominio/modelo, y en Event
> Modeling la rejilla, los campos y el aviso de completitud. Todo lo demás sale de su documentación.
> Published Language, UI Mockups, CodeDig! y exportar exigen plan de pago y no se han visto.
>
> La columna de modux se ha contrastado con `main` en 0.7.0 buscando en código y documentación, no
> probando cada función. Qué se trae y en qué orden: [domo-plan.md](domo-plan.md).

## 1. Qué es cada uno

| | Domo Modeler | modux |
|---|---|---|
| Centro | Descubrir y acordar el diseño, en equipo | Generar el sistema desde el modelo |
| Dónde vive el modelo | SaaS, en su nube | YAML en el repositorio, junto al código |
| Coherencia | Muchos modelos enlazados que se sincronizan | Un solo modelo y muchas vistas |
| Salida | Diagramas, documentos y contratos; CodeUp! (código) está anunciado, «coming soon» | Aplicación Spring Boot, UI, migraciones, contratos, despliegue |
| Colaboración | Tiempo real, bloqueo por elemento, sin conexión | Git |
| Precio | 0 / 7 / 12 $ por usuario y mes (anual), Enterprise aparte | MIT |

Domo es más fuerte **antes** del modelo (taller, historia, línea de tiempo) y **al explicarlo**.
modux lo es **después**. Cuando salga CodeUp! competirán también en la generación.

## 2. Funcionalidades

| Domo | En modux | Hueco |
|---|---|---|
| EventStorming como lienzo de taller, con hotspots | Vista EventStorming derivada, de solo lectura | Sí: no hay taller previo al modelo |
| Event Modeling: hilos × carriles, estado por hilo | No | Sí |
| Completitud: cada campo con origen y destino, y corrección con un clic | Regla `field-without-source` de `modux:validate` (pieza 1 del plan) | Parcial: falta verla en el editor |
| Origen de un campo derivado (calculado, decidido, generado, reloj, cargado, externo, sesión) | `systemValue` (`CURRENT_USER`, `NOW`, `TODAY`, `SEQUENCE`) | Parcial |
| Escenarios Given/When/Then enlazados a elementos, con ejemplos | `scenarios` de un caso de uso, en lenguaje llano; cada uno es un test de la zona custom | Parcial: no referencian elementos |
| Domain Storytelling, Replay e importación de Egon (`.egn`) | No | Sí |
| Context Map con patrones DDD | Sí; además, las relaciones se calculan de dependencias reales | No |
| Domain Model táctico | Sí, y genera código | No |
| Recorridos (walkthroughs) reproducibles sobre un diagrama | Secuencias derivadas y de autor, sin reproducción | Parcial |
| Estado Live / Future / Deprecated / Removed, con filtro | No | Sí |
| Etiquetas con mostrar / enfocar / ocultar | Vistas curadas | Parcial |
| C4, hexagonal, Flow, cloud | Mapa del sistema y ArchiMate | Parcial: sin C4 ni iconos de nube |
| ADR con estado y «supersede», Nygard/MADR | `decisions` enlazadas a elementos y lint `open-decisions` | Menor: sin «supersede» ni exportación a `docs/adr/` |
| Glosario generado del Domain Model | No | Sí |
| Documento arc42 / C4 (Markdown, Word, PDF) | `HLA.generated.md` | Menor |
| Published Language: SemVer, ciclo de vida, compatibilidad, paquetes de versión | AsyncAPI, Avro con registry y lint BACKWARD, gRPC, WSDL, catálogo; `modux:changes` dice qué rompe un cambio, a quién y quién lo aceptó | Parcial: sin ciclo de vida del contrato |
| Contratos en 9 lenguajes y envío a 6 registries de nube | Java; registry Apicurio (API de Confluent) | Parcial |
| UI Mockups | Diseñador de páginas sobre el modelo, que genera la UI real | No: modux va más allá |
| CodeDig!: análisis determinista de código Java/.NET, proyectado a modelos e informes | Importadores de OpenAPI, WSDL, AsyncAPI, ArchiMate | Sí, y grande |
| Esquema con búsqueda y filtros | Explorador con búsqueda | Menor |
| Enlaces a un elemento y enlaces externos por elemento | No comprobado | — |
| Business Model Canvas, Mind Map, Impact Map | No | Sí |

Lo que modux tiene y Domo no documenta: workflows ejecutables, sagas, invariantes que comprueba el
código generado, mapeos entre modelos, pasarelas con dobles y tests de contrato, migraciones,
despliegue, agentes de IA gobernados.

## 3. Qué traernos

Todo, por decisión del 2026-12-26, con un solo modelo y por piezas: ver [domo-plan.md](domo-plan.md).
Lo que no se trae es la forma de Domo de mantener la coherencia: modelos separados que se
sincronizan. modux evita ese problema teniendo uno solo.
