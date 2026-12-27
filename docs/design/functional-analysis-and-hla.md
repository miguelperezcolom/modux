# Del análisis funcional al HLA: requisitos y trazabilidad

> **Estado: aprobada el 2026-12-26.** Hechas las PR 1 a 3 de 5 (AF y requisitos; prueba; HLA sobre vistas). Pieza 4b de [domo-plan.md](domo-plan.md).
> Miguel dejó las cuatro decisiones del final a criterio de quien la escribió: valen las propuestas.

## Qué debe poder hacerse

Introducir un **análisis funcional (AF)** con sus requisitos funcionales, los no funcionales y sus casos de
uso; ver **con qué se resuelve** cada uno; y definir **HLA** sobre los diseños ya hechos.

```
AF ──► requisito ──► con qué se resuelve ──► HLA que lo explica
          │          (casos de uso, workflows,
          │           servicios, decisiones…)
          └────────► cómo se sabe que se cumple (escenario que pasa, o evidencia)
```

Se debe poder recorrer en los dos sentidos: qué resuelve este requisito, y por qué existe este elemento.

## Lo que hay hoy

- **Requisitos:** solo un dibujo de ArchiMate (`archimateElements`, `concept: Requirement`). No cuenta
  para nada ni distingue los no funcionales.
- **AF:** no existe. Las specs de `docs/specs/` son texto suelto, sin enlace con el modelo.
- **HLA:** `modux:hla` escribe **uno**, de todo el proyecto y con secciones fijas. No se puede elegir de
  qué trata, ni qué vistas enseña, ni a qué requisitos responde.
- **Pruebas:** un escenario nombra elementos (pieza 4) y `docs/tests.md` dice si pasa.

## El modelo: tres tipos nuevos

```yaml
functionalAnalyses:
  - id: af-payments
    name: Cobro de pedidos
    objective: Cobrar en la web sin intervención de nadie.
    outOfScope: Devoluciones.
    source: https://…/AF-cobros-v3.docx        # de dónde viene
    requirementIds: [req-single-payment, req-fast]
    useCaseIds: [uc-pay]                       # los del modelo, no una copia

requirements:
  - id: req-single-payment
    code: RF-07                                # como lo llama el negocio
    name: Un pedido se paga una sola vez
    kind: FUNCTIONAL
    resolvedByIds: [uc-pay]
  - id: req-fast
    code: RNF-02
    name: El pago responde rápido
    kind: NON_FUNCTIONAL
    category: performance
    criterion: El 95 % de los pagos responde en menos de 500 ms.
    resolvedByIds: [svc-payments, adr-async-receipt]
    evidence: https://…/prueba-de-carga-marzo

hlas:
  - id: hla-payments
    name: Cobro con pasarela externa
    analysisIds: [af-payments]                 # a qué responde
    summary: El cobro es síncrono; el recibo sale después.
    views:                                     # los diseños ya hechos, en orden
      - {view: views/payment.modux-view.yaml, comment: El camino feliz.}  # el fichero: una vista copiada conserva su viewId
    decisionIds: [adr-async-receipt]
```

- **El AF usa los casos de uso del modelo.** Al introducirlo basta con el nombre y la descripción. Mientras
  ningún contexto lo tenga, un caso de uso no genera código: es lo que toca, porque aún no hay diseño. El aviso de hoy por
  estar suelto (`orphan-use-case`) debe callar si el caso de uso es de un AF.
- **`resolvedByIds` apunta a cualquier elemento.** Un requisito no funcional casi nunca lo resuelve un caso
  de uso: lo resuelven un servicio, una pasarela, un ajuste o una decisión.
- **Todo es opcional.** Se puede tener requisitos sin AF, un HLA sin requisitos, o nada de esto.

## Cómo se sabe si está resuelto

Un enlace es una promesa. Un escenario que pasa es una prueba. No se mezclan:

| Estado | Qué significa |
|---|---|
| **Sin resolver** | Nada lo resuelve |
| **Diseñado** | Algo lo resuelve, pero nadie lo ha probado |
| **Pendiente** | Tiene escenarios, y alguno está sin escribir o sin ejecutar |
| **Falla** | Falla alguno de sus escenarios |
| **Probado** | Pasan todos sus escenarios |
| **Con evidencia** | No tiene escenarios; alguien enlazó una prueba hecha fuera |

- El escenario dice qué requisitos prueba: `requirementIds: [req-single-payment]`. Va en el escenario y no
  en el caso de uso porque uno mismo puede cumplir un requisito y fallar otro.
- El caso de uso de ese escenario cuenta como algo que lo resuelve, sin repetirlo en `resolvedByIds`.
- El estado se calcula. Nadie puede escribir «Probado» a mano. Sale de la última ejecución de los tests, y si
  el código ha cambiado desde entonces, no cuenta: queda «Pendiente».
- «Con evidencia» se enseña siempre como lo que es: la palabra de alguien, no algo que modux haya visto.

## Cómo se introduce un AF

1. **A mano en el editor**, con un panel propio: objetivo, tabla de requisitos y casos de uso.
2. **Desde un documento** (Word, PDF, una página): un agente lo lee con la skill `modux-model` y escribe
   los ficheros. Se revisa en la PR, como cualquier cambio. La IA solo traduce; no decide ningún estado.
   Si el documento cambia, los requisitos se reconocen por su `code` y se ve qué ha cambiado.
3. **Los requisitos ya dibujados** en ArchiMate se convierten con un clic y conservan su sitio en las
   vistas. Los que se importen de Archi entran ya como requisitos.

## Qué sale

- **`docs/af/<nombre>.md`**, con `mvn modux:af` (no con `generate`: un AF existe antes que el código): el AF, con su **matriz de trazabilidad**: cada requisito, con qué se resuelve,
  qué escenarios lo prueban y su estado. Lo que falta va primero.
- **`docs/hla/<nombre>.md`**: un documento por HLA. Primero lo que solo sabe una persona (resumen, vistas
  elegidas y comentadas, decisiones); después, una tabla de **cómo se resuelve cada requisito** del AF; y
  las secciones que hoy ya deriva `modux:hla`, limitadas a los elementos de esas vistas.
- `modux:hla` sigue escribiendo además el documento de todo el sistema, haya o no `hlas`.
- Los eventos que salen de un contexto y el outbox solo se cuentan en ese documento general: con unas pocas
  vistas delante no se puede afirmar que un evento «no sale».
- **`modux:validate` y Comprobar** avisan: requisito sin resolver, no funcional sin `criterion`, requisito
  de un AF que su HLA no explica. Solo si el modelo tiene requisitos de estos.
- **«Dónde se usa»** en cualquier elemento enseña qué requisitos resuelve y en qué HLA sale.

## La matriz en el editor

Un tipo en las filas y otro en las columnas: requisito × caso de uso, caso de uso × evento… Se resaltan las
filas y columnas vacías. En la primera versión **solo se lee**; pulsar una marca lleva al elemento.

**Hecha en la quinta PR.** Lo que sigue se resolvió leyendo también los nombres, y siguiendo la operación a la que
llama un caso de uso.

Límite que había que resolver antes: algunas relaciones se guardan por nombre y no por id (el evento que emite
una operación). Si la matriz no las entiende, enseñaría huecos que no existen.

## Lo difícil (resuelto en la cuarta PR: el SVG)

**Meter una vista dibujada en un documento.** Hoy el editor no exporta imágenes y Java no sabe pintar una
vista. Hay dos caminos: que el editor guarde un SVG al guardar la vista, o que Java la escriba en Mermaid con
sus elementos y relaciones, sin respetar las posiciones. Propongo el SVG: quien hizo el diseño espera
reconocerlo. Se probará al empezar esa parte, antes de comprometerla.

**Probado y elegido el SVG.** El lienzo ya dibuja en SVG, así que la imagen es la misma vista, limpia de lo que solo
sirve para editar. La escribe el editor al guardar, junto a la vista, y solo si algún HLA la cuenta: las demás no
añaden ficheros. La imagen lleva dentro qué enseñaba y con qué nombres; así `modux:hla` avisa si el modelo ha
cambiado después. Una relación nueva hecha desde otra vista no se detecta.

## As-is y to-be

No hace falta nada nuevo. `main` es lo que hay; una propuesta es una rama con su HLA y su PR; dos
alternativas son dos ramas. Ya se decidió así en [system-and-solutions.md](system-and-solutions.md).

## Lo que no entra

- Prioridad, responsable, versiones y aprobación: para eso están el gestor de tareas y la PR.
- Editar enlaces dentro de la matriz, como en Enterprise Architect.
- Importar de Jira o ReqIF, y exportar a Word o PDF.
- Medir los no funcionales: modux enlaza la prueba de carga, no la hace.

## Cómo se haría

Cinco PR, cada una útil por sí sola:

1. **AF y requisitos:** tipos, panel, avisos, `docs/af/` con la columna «con qué se resuelve», y la skill.
2. **Prueba:** `requirementIds` en los escenarios y los estados en el AF.
3. **HLA:** definirlos sobre vistas, y `docs/hla/`, con las vistas como lista enlazada.
4. **Vistas dentro del HLA** como imagen.
5. **Matriz** en el editor.

**Prueba que debe pasar el conjunto:** introducir como AF la spec `docs/specs/reservas-salas.md`, diseñarla,
definir su HLA y poder contestar, sin abrir el código, con qué se resuelve cada regla y cuáles están
probadas. Y al romper una regla en el código, su requisito pasa a «Falla» sin tocar el modelo.

## Decisiones

1. **El requisito tiene tipo propio**, en lugar del de ArchiMate: necesita clase, código, criterio y con qué
   se resuelve. Se sigue dibujando igual.
2. **Una evidencia externa vale para un no funcional**, con su propio estado y sin confundirse nunca con
   «Probado». Sin ella, casi todos quedarían abiertos para siempre.
3. **Un requisito sin resolver es un aviso**, no un error: un AF recién introducido los tiene todos así.
4. **Un documento por cada HLA**: se revisa y se comparte por separado.
