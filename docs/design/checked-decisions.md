# Decisiones que se comprueban

> **Estado: propuesta, pendiente de aprobar (2026-12-29).** Última parte de la pieza 10b de [domo-plan.md](domo-plan.md).
> «Sustituye a», la decisión caducada y `modux:adr` ya están hechos y no dependen de esta nota.

## Qué debe poder hacerse

Hoy una decisión como «Facturación no llama directamente a Reservas» se escribe, se enlaza y se exporta, pero nadie se entera
si seis meses después alguien dibuja esa llamada. Con esto la decisión lleva una regla, y `modux:validate` dice quién la
incumple y **cita la decisión y su porqué**.

## Propuesta

Un campo opcional en la decisión, `rules`. Sin él, la decisión es como ahora.

```yaml
id: adr-7
name: Facturación no llama directamente a Reservas
decision: Facturación se entera de lo que pasa en Reservas por eventos.
rationale: Si Reservas se para, se tiene que poder seguir facturando.
status: ACCEPTED
rules:
- {kind: NO_CALLS, fromIds: [bc-facturacion], toIds: [bc-reservas]}
```

**Tres reglas, y ninguna más hasta que alguien la eche en falta:**

| `kind` | Qué exige | Ejemplo |
|---|---|---|
| `NO_CALLS` | `from` no llama a `to`: ni casos de uso, ni consultas, ni su API. Los eventos sí | Facturación y Reservas |
| `NO_DEPENDENCY` | `from` no sabe nada de `to`: tampoco escucha sus eventos ni copia sus datos | El núcleo no sabe nada de Marketing |
| `ONLY_FROM` | a `to` solo le llama `from` | Al sistema heredado solo se entra por su capa anticorrupción |

En los extremos van contextos, servicios o sistemas externos. Un servicio vale por los contextos que lleva dentro.

**Cuándo se comprueba:** depende de cómo esté la decisión, que ya se calcula.

| Decisión | Resultado |
|---|---|
| Aceptada | **Error**: no se genera |
| Propuesta | Aviso: dice qué habría que cambiar si se aceptase |
| Sustituida o retirada | No se comprueba |

**Lo que ya la incumple.** Al aceptar una decisión en un sistema que existe, casi siempre hay algo que no la cumple. Se
apunta en la regla con `exceptIds: [uc-factura-antigua]`: sigue saliendo como aviso, y lo nuevo sigue siendo un error. Una
excepción que ya no hace falta también se avisa, para borrarla. Sin fecha límite: el mismo modelo no puede dar un
resultado distinto mañana.

## Hasta dónde llega

Comprueba **el modelo**, y por tanto el código que se genera de él. No lee el módulo `-custom`: si alguien llama a
Reservas a mano desde un hook, no lo ve. La documentación lo dirá con esas palabras.

## Lo que no se hace

- Un lenguaje de reglas, expresiones ni comodines.
- Reglas de nombres, de tamaño o de número de elementos.
- Generar pruebas de ArchUnit para el código propio. Es la forma natural de cubrir el módulo `-custom` si se echa en falta.

## Pasos

Una sola PR: el campo y su esquema, las tres reglas con sus avisos, el panel de la decisión en el editor, la regla
dicha en palabras en `docs/adr/` y en el HLA, y la documentación.
