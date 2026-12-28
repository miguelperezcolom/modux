# Bocetos: de la nota al elemento

> **Estado: aprobada el 2026-12-26**, con las tres propuestas del final. Hechas las tres PR. Pieza 6 de [domo-plan.md](domo-plan.md), base de la 7
> (Domain Storytelling) y la 8 (taller de EventStorming).

## Qué debe poder hacerse

Contar una historia o hacer un taller **en el editor**, y que lo que salga acabe en el modelo sin volver a
escribirlo. Un boceto **describe**: no genera código ni bloquea nada. Lo que se convierte, **define**.

**La prueba que tiene que pasar:** convertir una nota no cuesta más que dibujar el elemento directamente.

| | Gestos |
|---|---|
| Dibujarlo hoy | arrastrar de la paleta + escribir el nombre |
| Con boceto | escribir la nota + **Convertir** |
| Con boceto, varias a la vez | escribir las notas + seleccionar + **Convertir** una vez |

Si al construirlo sale más caro, se para y se rehace antes de seguir con la 7 y la 8.

## El modelo: dos tipos nuevos, una pieza común

```yaml
workshops:                                    # EventStorming
  - id: ws-loans
    name: Préstamos
    boundedContextId: loans                   # a dónde va lo que se convierta; se puede dejar para luego
    notes:                                    # en el orden en que pasa
      - {id: n1, kind: COMMAND, text: Prestar libro, elementId: uc-lend}      # ya convertida
      - {id: n2, kind: EVENT, text: Libro prestado}                           # todavía boceto
      - {id: n3, kind: HOTSPOT, text: "¿Y si el socio ya tiene tres?"}

stories:                                      # Domain Storytelling
  - id: st-lend
    name: Un socio se lleva un libro
    notes:
      - {id: a1, kind: ACTOR, text: Bibliotecario, elementId: role-librarian}
      - {id: o1, kind: WORK_OBJECT, text: Préstamo}
    sentences:                                # quién hace qué, con qué y para quién, numerado por su orden
      - {id: s1, actorNoteId: a1, activity: apunta, objectNoteId: o1, elementId: uc-lend}
```

- **La nota no se copia: apunta.** `elementId` dice en qué se convirtió. Desde entonces enseña el nombre del
  elemento, y si este se renombra, la nota también. No hay nada que sincronizar.
- **El porqué queda enlazado solo.** «Dónde se usa», en el elemento, enseña la historia o el taller del que salió.
- **Las posiciones** van en un fichero de vista, como siempre, que dice qué taller o historia enseña. Se abre
  como cualquier otra vista y sirve para un HLA.

## En qué se convierte cada nota

| Nota | Elemento |
|---|---|
| Evento | Evento de dominio |
| Comando | Caso de uso |
| Política | Caso de uso marcado como política |
| Actor | Rol. Si es un sistema, se cambia el tipo de la nota |
| Agregado | Agregado |
| Lectura | Read model |
| Sistema externo | Sistema externo |
| Objeto de trabajo (historia) | Modelo, o agregado si se elige |
| Frase de una historia | Caso de uso, permitido al rol de su actor |
| **Hotspot** | Nada: es una pregunta. Se cierra, o pasa a requisito o a decisión |

**Convertir** hace tres cosas, en un solo paso que se puede deshacer:

1. Si ya hay un elemento de ese tipo con ese nombre, **enlaza** con él. No crea otro.
2. Si no, lo crea, y lo pone en el contexto del taller. Sin contexto, nace suelto, como
   al dibujarlo; al elegir el contexto más tarde, va todo a él.
3. Avisa de lo que no ha podido convertir, y por qué.

**No adivina relaciones.** Que un comando esté al lado de un evento no dice que lo publique. Se convierte lo
que está escrito: la frase de una historia dice quién y qué; una línea dibujada, lo mismo que en el lienzo.

## Lo que no hace

- **No genera código** ni sale en Event Modeling, en la matriz o en el glosario mientras sea boceto.
- **No bloquea.** `modux:validate` solo aconseja: hotspots abiertos y notas sin convertir, por taller.
- **No impide borrar.** Si se borra el elemento, la nota vuelve a ser boceto, con lo que se escribió en ella.
- **No es obligatorio.** Quien ya sabe lo que quiere, dibuja el elemento y nunca ve esto.

## PR

1. **Hecha: los talleres y Convertir**, con su tablero: escribir notas, pegar una lista (una nota por línea) y
   convertirlas. Las historias llegan con su lienzo, en la pieza 7.
   **La prueba, medida en el navegador:** una nota, dos gestos, los mismos que dibujar; una lista de cinco, los
   mismos dos. Convertir también la dibuja en la vista abierta: sin eso habría que arrastrarla, y costaría más.
2. **Hecha: pieza 7, Storytelling:** la historia frase a frase, su dibujo, reproducirla paso a paso e importar de Egon.
   Tres cosas cambian respecto a lo escrito arriba:
   - **Una frase puede seguir** (`then`: «para el», socio). Las historias reales son cadenas, y con solo actor, actividad y
     objeto se perdía a quién.
   - **El dibujo se calcula**, no se coloca a mano, así que no hay posiciones que guardar ni fichero de vista. A cambio,
     una historia todavía no se puede poner en un HLA.
   - **Lo que hace otro sistema no se convierte**, y enlazar con un caso de uso que ya existía no cambia quién puede usarlo:
     se avisa y se decide.
3. **Hecha: pieza 8, EventStorming:** la línea de tiempo (momentos que se ordenan arrastrando o con el teclado, y notas a la
   vez con `together`), los colores y los hotspots, que se preguntan sobre una nota y se quedan en su momento.
   Fuera, hasta que el ensayo diga si hacen falta: eventos pivote y fases, y un contexto distinto por nota (hoy se convierte por partes).

Y después, **el ensayo**: de un documento al sistema desplegado, todo desde el editor.

## Decisiones (aprobadas)

1. **¿La nota se queda en el tablero al convertirse?** Propuesta: sí, y se ve que ya es un elemento. Si
   desapareciera, el taller quedaría lleno de agujeros y se perdería el porqué.
2. **¿Los talleres y las historias se guardan con el modelo?** Propuesta: sí, en sus carpetas y en git, con un
   fichero por taller. Lo contrario serían dos sitios que mantener.
3. **¿Convertir debe deducir relaciones por cercanía?** Propuesta: no. Ahorra algún gesto, pero mete en el
   modelo cosas que nadie ha dicho.
