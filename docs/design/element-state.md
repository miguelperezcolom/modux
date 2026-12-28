# Estado de un elemento: lo que todavía no está y lo que se va

> **Estado: aprobada el 2026-12-28.** Pieza 9 de [domo-plan.md](domo-plan.md). Hechos los pasos 1 (futuro) y 2 (se va).
> Las etiquetas esperan a que alguien las eche en falta.

## Qué debe poder hacerse

- Dibujar lo que vendrá junto a lo que hay, **sin que se genere ni rompa lo de hoy**.
- Decir que algo se va, y que quien lo use se entere: el que modela, el que llama a la API y el que lee el código.
- Ver un diagrama «hoy» o «con lo que viene».

Lo que ya lo cubre en parte: una rama de Git es una variante completa del modelo
([system-and-solutions.md](system-and-solutions.md)), y `modux:changes` dice qué se ha quitado y a quién rompe. El
estado sirve para lo que se quiere ver **a la vez y en la misma rama**.

## Propuesta

Un campo opcional en el elemento. Sin él, el elemento es de hoy: ningún modelo que ya existe cambia.

```yaml
id: uc-reserve-tool
name: ReserveTool
state: FUTURE            # FUTURE | DEPRECATED
tags: [fase-2, web]
```

| | `FUTURE` | `DEPRECATED` |
|---|---|---|
| ¿Genera? | **No**: se genera como si no estuviera | **Sí**, igual que ahora |
| En el código | nada | `@Deprecated` en su clase; `deprecated: true` en su OpenAPI |
| `modux:validate` | error si algo de hoy lo necesita | aviso si algo que no se va lo usa |
| En el diagrama | borde discontinuo y claro | nombre tachado |
| En el HLA | en su propio apartado, «Previsto» | con su marca |
| En el catálogo del sistema | nada: se genera, y es el de hoy | `deprecated` en Backstage |

**¿Un elemento futuro genera código? No.** Si generase, sería de hoy. Pasar a hoy es borrar una línea, y
`modux:changes` lo cuenta como algo nuevo.

- **Lo de dentro sigue a lo de fuera:** lo que está en un contexto futuro es futuro.
- **También lo que solo une**: una relación o un disparador con un extremo futuro, y los datos que solo usa lo futuro. Ante
  la duda, un elemento es de hoy: si no puede vivir sin lo futuro es un error que alguien lee, no algo que desaparece.
- **Lo futuro puede apoyarse en lo de hoy; al revés, no.** El error dice los dos caminos: marcar también quien lo usa, o
  quitar la marca. Sin esa regla se generaría código que llama a algo que no existe.
- **Lo futuro se comprueba con lo futuro puesto**, pero sus faltas son avisos: todavía se está pensando.

**`REMOVED`, no.** Domo lo tiene porque no guarda historia. Aquí lo quitado está en Git y en `modux:changes`; dejarlo en
el modelo obliga a que todo lo demás aprenda a ignorarlo.

**Etiquetas:** palabras libres para buscar y filtrar en el catálogo y en los diagramas. No cambian el código ni
validan nada. No se hacen reglas sobre ellas.

## En qué elementos

En los que alguien planifica: sistemas, sistemas externos, contextos, servicios, agregados, casos de uso, eventos, APIs,
workflows, procesos y pantallas. Un campo o una operación sueltos, no: el estado es del elemento con fichero propio.

## Lo que no se hace

- Fechas por elemento. La línea de tiempo de Enterprise Architect sale de las etiquetas (`fase-2`) cuando alguien la pida.
- Interruptores en tiempo de ejecución: para eso están los [feature switches](../../doc/src/content/docs/manual/feature-switches.md).
- La base de datos de lo que se va: `DEPRECATED` no borra tablas ni columnas.

## Cómo se haría

1. **Futuro**: el campo, no generarlo, las dos comprobaciones y el borde discontinuo. Es la que más cambia lo que se
   puede hacer con modux, y sirve sola.
2. **Se va**: `@Deprecated`, OpenAPI, el aviso y el tachado.
3. **Etiquetas y el filtro** «hoy / con lo que viene».

**La prueba que tiene que pasar la primera:** un sistema con un caso de uso futuro genera, byte a byte, lo mismo que sin él.

## Qué se decidió

1. Que `FUTURE` no genera.
2. Que `REMOVED` no existe.
3. Que las etiquetas esperan; se hacen los pasos 1 y 2.
