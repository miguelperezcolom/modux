# Traer Domo Modeler a modux: plan

> Aprobado el 2026-12-26. Comparación: [domo-modeler-comparison.md](domo-modeler-comparison.md).
>
> **Siguiente paso:** pieza 2, la completitud de campos en el editor.
>
> Al cerrar una pieza: marcar su casilla, poner al lado su PR y cambiar esta línea.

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
- [ ] 2. **La misma información en el editor**, con corrección de un clic. El editor web no ejecuta
  Java: hay que decidir si pregunta al host (plugin de IntelliJ, servidor) o si basta con leer un
  informe que deje `modux:validate`.
- [ ] 3. **Glosario por contexto**: `docs/glossary.md`.
- [ ] 4. **Escenarios enlazados**: Given/When/Then por id, sobre los `scenarios` que ya existen.

## Fase 2. Descubrimiento

- [ ] 5. **Vista Event Modeling** derivada del modelo, con la completitud encima.
- [ ] 6. ◆ **Bocetos en el modelo**: la base común de las dos siguientes.
- [ ] 7. **Domain Storytelling**, con reproducción e importación de Egon (`.egn`).
- [ ] 8. **Taller de EventStorming** editable, con hotspots.

## Fase 3. Explicar el sistema

- [ ] 9. ◆ **Estado** (Future, Deprecated, Removed) **y etiquetas**. Hay que decidir si un elemento
  Future genera código.
- [ ] 10. **Recorridos paso a paso**; ADR con «supersede» y exportación; documento arc42.
- [ ] 11. **Ciclo de vida de contratos**, y más lenguajes y registries.
- [ ] 12. **Vistas C4 y de nube**; Business Model Canvas, Mind Map e Impact Map; mockups sueltos.

## Fase 4. Lo grande, cada una con su propio plan

- [ ] 13. ◆ **Análisis de código heredado**: Java primero, determinista, proyectado al modelo.
- [ ] 14. ◆ **Colaboración en tiempo real, sin conexión y permisos.** Choca con «el modelo son
  ficheros en Git»: antes hay que decidir cómo conviven.

## Lo que aporta archify

[tt-a1i/archify](https://github.com/tt-a1i/archify) (Apache-2.0) es una skill con la que un agente
dibuja diagramas interactivos en un HTML suelto. No es un modelo ni genera sistemas, así que no
cambia el plan; da ideas a cuatro piezas. Visto solo en su README y su ROADMAP, sin probarlo.

- **Pieza 10:** exportar una vista a **un HTML suelto que se explora sin modux**: enfocar un
  elemento, seguir todo lo que hay aguas arriba o abajo, ruta entre dos. Y el recorrido como vídeo.
- **Pieza 11:** el **cambio de una PR pintado sobre el diagrama** (antes, diferencia, después), con
  comentario en la PR. `modux:changes` ya sabe qué cambia y a quién rompe; falta dibujarlo.
- **Pieza 13:** su análisis de código (ciclos, acoplamiento, hotspots, capas; incluye Java) también
  da un HTML sin conexión. Antes de escribir uno propio, probar si sirve como motor.
- **Pieza 12:** exportar a `.excalidraw` y `.pptx`.

## Fuera de la pieza 1, por si alguien lo pide

- Que los **tipos** de origen y destino coincidan (Domo lo comprueba; modux solo mira el nombre).
- Campos que **nadie usa** (el destino que falta, en Domo un aviso descartable).
- Proyecciones que leen de una tabla o una API externas, y lo que un caso de uso pide a otro del
  mismo servicio (hoy es un hook, que ya lo pide a la vista).
