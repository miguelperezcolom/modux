# Traer Domo Modeler a modux: plan

> Aprobado el 2026-12-26. Comparación: [domo-modeler-comparison.md](domo-modeler-comparison.md).
>
> **Siguiente paso:** el paso 2 de la pieza 14 ([working-together.md](working-together.md)): `modux:merge`. El 1, que el editor junte los cambios, está hecho. Las piezas 10 a 13a están hechas, y la 13b espera un sistema propio con el que probarla; de la 11, más lenguajes y registries esperan a que alguien los pida. De la 9, las etiquetas esperan a que alguien las eche en falta. La integración
> con IntelliJ y VS Code está hecha ([nota](ide-plugin.md), §7.1).
>
> Al cerrar una pieza: marcar su casilla, poner al lado su PR y cambiar esta línea.

## Principio

**El modelado directo es el centro; las técnicas son formas de entrar.** En Domo la unidad es la
técnica: cada una tiene su lienzo y su modelo, y luego se enlazan. En modux, como en Archi, es el
elemento: se dibuja lo que existe y las vistas lo enseñan; aquí, además, genera código.

- **Describir no es modelar.** Hay cosas que ayudan a que un sistema se entienda (vistas, historias, talleres,
  HLA) y otras que lo definen. Modux tiene un solo modelo que define; lo que describe sale de él o apunta a
  sus elementos, y nunca es una segunda verdad. Cada pieza de este plan dice en qué lado cae. Lo cuenta la
  documentación en *Describing vs. Modeling*.
- Quien ya sabe lo que quiere no pasa por ningún taller: ninguna técnica es obligatoria. Para modelar no
  hacen falta; sirven para averiguar qué modelar cuando lo sabe otra persona, o cuando varias no se ponen
  de acuerdo. Lo dice la documentación (*The Authoring Path*); al cerrar las piezas 7 y 8, quitar de ahí que
  modux no tiene lienzo para ellas.
- Storytelling y EventStorming son entradas opcionales: sus notas son bocetos que se convierten en
  elementos, y la historia queda enlazada como el porqué de cada uno.
- Event Modeling es una vista más, calculada del modelo.

## Reglas

- **Un solo modelo en YAML.** Historias y talleres nacen como bocetos que no generan código y se
  convierten en elementos reales cuando se decide. No hay nada que sincronizar.
- **Una pieza, una PR a `main`**, pequeña, con tests y documentación. Si una dobla lo estimado, se
  para y se pregunta.
- **◆ empieza por una nota de diseño** que se aprueba antes de programar.
- **Determinista.** La IA traduce lenguaje natural al modelo; lo demás se calcula.

## Fase 0. Base

- [x] Comparación rehecha contra `main` (0.7.0).

## Fase 1. Calidad del modelo

- [x] 1. **Completitud de campos** en `modux:validate`: regla `field-without-source`. Usa la misma
  resolución con la que se escribe el código (`GenerateCodeUseCase.fieldGaps`), no una copia.
- [x] 2. **La misma información en el editor**, con corrección de un clic: botón **Comprobar**. Como
  **Cambios**, lo hace Maven (`modux:validate -Dmodux.report`) y el editor enseña la respuesta: todos
  los avisos del lint, no solo la completitud. Se comprueba cuando se pide, no al teclear.
- [x] 3. **Glosario por contexto**: `docs/glossary.md`, generado. Las definiciones son las descripciones
  que ya tiene el modelo; no hay una lista aparte. Enseña lo que nadie ha definido y las palabras que
  usan varios contextos.
- [x] 4. **Escenarios enlazados**: Given/When/Then por id, sobre los `scenarios` que ya existen. El
  texto libre sigue valiendo. `modux:validate` avisa si hablan de un campo o un valor que no existe.
- [x] 4b. ◆ **Análisis funcional, requisitos y HLA, con trazabilidad.** Introducir un AF con sus
  requisitos funcionales, los no funcionales y sus casos de uso; ver con qué se resuelve cada uno y si
  está probado; definir HLA sobre las vistas ya hechas; y una matriz con los huecos a la vista. Nota:
  [functional-analysis-and-hla.md](functional-analysis-and-hla.md). Son cinco PR.

## Fase 2. Descubrimiento

- [x] 5. **Vista Event Modeling** derivada del modelo, con la completitud encima. Describe: no se escribe
  nada en ella. Los huecos son los de `field-without-source`, los mismos de **Comprobar**. Sin estado por
  hilo: llegará con la pieza 9, si hace falta.
- [x] 5b. **Los pasos *Custom* dicen lo que hacen** (añadida por Miguel el 2026-12-26): qué publican, cambian y
  leen, y `modux:validate` lo compara con el código (`custom-code-differs`). Salió de la pieza 5: lo que solo
  estaba en el `intent` no existía para el modelo. Fuera: las llamadas a otros casos de uso y a otros sistemas.
- [x] 6. ◆ **Bocetos en el modelo**: la base común de las dos siguientes. Prueba que
  tiene que pasar su nota de diseño: convertir una nota en un elemento real no cuesta más que
  dibujarlo directamente. Si cuesta más, nadie usará los talleres.
- [x] 7. **Domain Storytelling**, con reproducción e importación de Egon (`.egn`). El dibujo se calcula. Fuera: poner una
  historia en un HLA y exportar a Egon.
- [x] 8. **Taller de EventStorming** editable, con hotspots y línea de tiempo.
- [ ] 8b. **Ensayo de punta a punta, todo desde el editor** (lo pidió Miguel el 2026-12-26): de un documento
  o unas specs a un AF, una historia y un taller; de ahí al modelo con C4, hasta un sistema definido del
  todo y desplegado. Sin tocar YAML a mano. Se apunta cada sitio donde haya que salirse de la interfaz.
  Primero una pasada sin grabar, se arregla lo que estorbe, y luego se graba y se publica como vídeo. Por eso
  el documento de partida es inventado o anonimizado: nada de un cliente real.
  Las specs son [la escalera](../specs/escalera/README.md): de hola mundo a todo modux, con un sistema antiguo por el camino. Se suben por
  orden, y no se pasa de escalón con huecos sin arreglar o sin apuntar.
  - **Escalón 1, hola mundo (2026-12-26):** hecho desde el editor, sin código a mano (`editor/e2e/hello.e2e.ts`).
    Arreglado: la pantalla de un caso de uso no se ofrecía en el panel principal, solo REST; y un caso de uso al
    que nadie puede llegar se generaba sin decirlo (`use-case-without-way-in`). Kafka y Zookeeper se desplegaban
    aunque nadie los usara. El aviso «Saludar: done» sobraba (lo vio Miguel): la pantalla ya enseña el saludo.
    Apuntado, sin hacer: el primer paso a mano se llama `step1`; `idp-catalog` se despliega siempre.
  - **Escalón 2, agenda de contactos (2026-12-26):** hecho desde el editor, sin código a mano
    (`editor/e2e/contacts.e2e.ts`), de fuera adentro: sistema, contexto, agregado. Arreglado: el listado no se
    podía filtrar por tipo; quitar el correo a un contacto se rechazaba por «mal escrito»; la condición de una
    regla y «no se repite» solo estaban en Todos los campos; soltar un contexto dentro de un sistema no lo metía
    en él; y con un agregado y su modelo del mismo nombre no se podía decir cuál resuelve un requisito.
    Apuntado, sin hacer: el idioma del proyecto solo se pone en Todos los campos; «New Contacto» y «Item saved
    successfully» salen en inglés (son de Mateu); la etiqueta de un campo es su nombre, sin acentos.
  - **Escalón 3, préstamo de herramientas (2026-12-28):** hecho desde el editor (`editor/e2e/tools.e2e.ts`): análisis
    funcional, taller, historia, sistema, contexto y el resto en «Todos los campos». Sin código a mano: genera, se
    despliega y pasa las cinco comprobaciones de la spec en el navegador. Arreglado: el modelo validaba sin errores y no
    generaba (una guarda que pregunta por lo que recibe la operación); los requisitos no se podían pegar como lista ni
    guardaban aparte su código; una frase de la historia creaba un caso de uso repetido; un campo no podía referirse a
    una tabla de códigos; y al devolver se elegía entre «luis, luis, luis».
    Rodando el vídeo se arregló que se eligiera entre «T1» y «T2» en «Tool id» (ahora, «T1 · Drill» en «Tool»), y que
    copiar y pegar no llegara a los campos dentro de IntelliJ. El rechazo por estado decía «Cannot lend in state LENT» y ahora «Cannot lend: the tool is lent» (RNF-02).
    Apuntado, sin hacer: la devolución ofrece también los préstamos ya devueltos; el socio
    ve el menú de socios y el botón «New» si el modelo no dice quién puede, y nadie avisa. Las reglas, las operaciones y
    los pasos se escriben casi todos en «Todos los campos»: es donde más se nota que falta un camino guiado.
  - **Vídeos (lo pidió Miguel el 2026-12-26).** Cada escalón se cuenta por niveles C4, de fuera adentro: contexto,
    contenedores y lo de dentro. Después de generar se enseñan el código y los tests, y se pasan. El hola mundo tiene
    dos versiones: la corta va directa al modelo; la larga llega al mismo sistema empezando por el storytelling y el
    eventstorming, y espera a las piezas 7 y 8. El del escalón 3 es el episodio 26, rodado entero en IntelliJ y en el
    sistema desplegado (sin subir). El 21 está por regrabar en IntelliJ.

## Fase 3. Explicar el sistema

- [x] 9. ◆ **Estado** (Future, Deprecated, Removed) **y etiquetas**. Hay que decidir si un elemento
  Future genera código.
  Decidido: no genera. Nota: [element-state.md](element-state.md).
- [x] 10. **Recorridos paso a paso** y documento arc42. En tres partes:
  - [x] **Una vista en un HTML suelto** que se explora sin modux: enfocar un elemento, seguir las flechas
    hacia arriba o hacia abajo y el camino entre dos. Sigue lo que dibuja la vista, no el modelo entero.
  - [x] Recorrer un workflow, un proceso o un caso de uso paso a paso sobre el dibujo, en el editor y en la
    página exportada. No elige ramas ni ejecuta nada: es orden de lectura. El vídeo del recorrido espera a que alguien lo pida.
  - [x] El documento de arquitectura arc42 (`modux:arc42`): `template.md` es de quien lo escribe y `architecture.md` se
    escribe cada vez. Eso cubre también las plantillas propias. No hay informe HTML navegable de todo el modelo.
- [x] 10b. **Decisiones (ADR) que cuentan.** En Domo son solo un registro. Aquí ya se enlazan a
  elementos (`decisionIds`); no cambian el código, pero sí pueden validar el modelo:
  - [x] «Sustituye a» (`supersedesDecisionIds`) y exportación a `docs/adr/` (`modux:adr`).
  - [x] **Decisión caducada:** `modux:validate` avisa (`stale-decision`) si un elemento se apoya en una decisión
    sustituida o retirada. Que esté sustituida se deduce de la que la sustituye; no se escribe dos veces.
  - [x] ◆ **Decisión que se comprueba** ([nota](checked-decisions.md)): una ADR como «Facturación no llama directamente a Reservas»
    lleva una regla que `modux:validate` hace cumplir. Pocas reglas, de un catálogo cerrado; no un
    lenguaje nuevo.
- [x] 11. **Ciclo de vida de contratos**, y más lenguajes y registries.
  - [x] 11a. **Retirar un contrato por pasos**: `sunsetDate` en casos de uso, APIs y eventos; se anuncia, se avisa a quien
    lo usa y, llegado el día, quitarlo es un cambio seguro. De paso, `modux:changes` compara bien las versiones de una API.
  - [x] 11b. **El cambio de una PR dibujado**: `docs/changes.md` empieza con un diagrama Mermaid de lo que cambia y a quién
    rompe, y se puede poner como comentario en la PR. De paso, las proyecciones, agregaciones y avisos cuentan como consumidores.
  - Más lenguajes y registries: cuando alguien los pida.
- [x] 12. **Vistas C4 y de nube**; Business Model Canvas, Mind Map e Impact Map; mockups sueltos.
  - [x] 12a. Contenedores (nivel 2 de C4) y despliegue de cada entorno de Kubernetes, en `docs/architecture.md` del sistema
    generado y en los capítulos 5 y 7 de `modux:arc42`. Salen de lo que se genera y despliega. El contexto y los componentes ya estaban.
  - [x] 12b. Mapa de impacto derivado del análisis funcional, en el documento de `modux:af`.
  - Business Model Canvas, Mind Map, mockups sueltos y exportar a `.excalidraw` y `.pptx`: cuando alguien los pida (decidido el 2026-12-29).

## Fase 4. Lo grande, cada una con su propio plan

- [x] 13a. **Importar el esquema de una base de datos** (de Enterprise Architect): tablas a modelos y
  sistemas externos. Ya estaba: `modux:import-database` (#215). Al probarlo con un PostgreSQL de verdad se añadieron
  los comentarios de las columnas y los nombres que son palabras de Java.
- [ ] 13b. ◆ **Análisis de código heredado**: Java primero, determinista, proyectado al modelo.
  Nota de diseño aprobada: [legacy-code.md](legacy-code.md). **Hecho el paso 1** (`modux:read-code`: módulos, tablas y ciclos),
  probado con un sistema de código abierto; falta probarlo con uno propio antes del paso 2.
- [ ] 14. ◆ **Colaboración en tiempo real, sin conexión y permisos.** Choca con «el modelo son
  ficheros en Git»: antes hay que decidir cómo conviven.
  Decidido: sin edición simultánea; se edita en el IDE y se junta con PR. Nota de diseño aprobada: [working-together.md](working-together.md).

## Lo que aporta archify

[tt-a1i/archify](https://github.com/tt-a1i/archify) (Apache-2.0) es una skill con la que un agente
dibuja diagramas interactivos en un HTML suelto. No es un modelo ni genera sistemas, así que no
cambia el plan; da ideas a cuatro piezas. Visto solo en su README y su ROADMAP, sin probarlo.

- **Pieza 10:** exportar una vista a **un HTML suelto que se explora sin modux**: enfocar un
  elemento, seguir todo lo que hay aguas arriba o abajo, ruta entre dos. Y el recorrido como vídeo.
- **Pieza 11:** el **cambio de una PR pintado sobre el diagrama** (antes, diferencia, después), con
  comentario en la PR. `modux:changes` ya sabe qué cambia y a quién rompe; falta dibujarlo.
- **Pieza 13b:** su análisis de código (ciclos, acoplamiento, hotspots, capas; incluye Java) también
  da un HTML sin conexión. Antes de escribir uno propio, probar si sirve como motor.
- **Pieza 12:** exportar a `.excalidraw` y `.pptx`.

## Lo que aportan Archi y Enterprise Architect

Archi 5.12.1, leído en su web. Enterprise Architect 17.x, solo por resultados de búsqueda sobre su guía
oficial (su web no admite lectura automática): de él no se ha visto todo. Ninguno se ha probado.

**Aprobado el 2026-12-26 como pieza propia:** requisitos, trazabilidad y matriz de relaciones (4b), e
importar el esquema de una base de datos (13a).

**Cabe en una pieza que ya está:**

- Recorrer un workflow paso a paso, como la simulación de EA sin preparación previa: pieza 10.
- Informe HTML navegable de todo el modelo (Archi): con el HTML suelto de la pieza 10.
- Plantillas propias para el documento de arquitectura (EA): con el arc42 de la pieza 10.
- Líneas de tiempo del modelo (EA): con el estado de la pieza 9.

**Más adelante, si alguien lo pide:** exportar e importar CSV, puntos de vista que filtran la paleta,
etiquetas con expresiones e iconos propios por especialización (Archi); exportar a ArchiMate
([archimate-export.md](archimate-export.md)).

**No:** scripts sobre el modelo (jArchi), porque son ficheros YAML y cualquier lenguaje los lee;
revisiones, discusiones y chat dentro de la herramienta (EA), porque para eso está la PR; simulación
estadística de procesos (EA), porque es otro producto.

## Sistemas que ya existen, módulo a módulo

**Aprobado el 2026-12-28 como prueba**, para después de los usuarios reales del primer sistema en
producción. La idea es de Simon Martinelli
([Specify the System, Module by Module](https://martinelli.ch/specify-the-system-module-by-module/)): en un
sistema antiguo se especifica el módulo que se va a cambiar, ni el sistema entero ni solo el cambio.

modux ya importa la estructura (tablas, OpenAPI, AsyncAPI, WSDL) y sabe
[sustituir por partes](../../doc/src/content/docs/manual/taking-over.md). Falta el comportamiento: el código
dice qué hace el sistema, pero no si está bien, y un fallo antiguo no debe acabar siendo una regla.

1. **Probar con un módulo de un sistema antiguo real**, leyendo una copia de su código, sin cambiar nada en
   él. El agente propone casos de uso, entidades y reglas, y de cada regla dice de qué fichero sale. El
   negocio las revisa: confirmada, fallo o pregunta abierta.
2. **Escribir lo que funcione** en la guía y en la skill del modelo.
3. **Solo si se echa en falta**, añadir al modelo el origen y el estado de cada regla, y no generar a partir
   de una sin confirmar.

Termina bien si el negocio corrige o descubre al menos una regla que nadie había contado, y si revisar el
módulo lleva horas y no semanas.

## Fuera de la pieza 4, por si alguien lo pide

- Avisar si un escenario espera un evento que el caso de uso no publica (un paso a mano podría hacerlo).
- Escribir el test sin IA a partir de los valores: hoy lo escribe el desarrollador o `ai-complete`.
- Lo mismo en los `bddScenarios` de un contexto, que siguen siendo texto.

## Fuera de la pieza 1, por si alguien lo pide

- Que los **tipos** de origen y destino coincidan (Domo lo comprueba; modux solo mira el nombre).
- Campos que **nadie usa** (el destino que falta, en Domo un aviso descartable).
- Proyecciones que leen de una tabla o una API externas, y lo que un caso de uso pide a otro del
  mismo servicio (hoy es un hook, que ya lo pide a la vista).
