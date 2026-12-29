# Leer el código de un sistema que ya existe

> **Estado: propuesta.** Pieza 13b de [domo-plan.md](domo-plan.md). No hay nada programado.

## Qué debe poder hacerse

Alguien tiene un sistema Java antiguo y quiere sustituirlo por partes. modux ya lee sus tablas (`modux:import-database`) y
sabe [llevarse una parte cada vez](../../doc/src/content/docs/manual/taking-over.md). Falta la primera pregunta: **por qué
parte se empieza, y qué se rompe al sacarla.** Hoy se contesta de memoria o leyendo código durante semanas.

## Propuesta

Un goal que lee el sistema compilado y escribe un documento. No cambia nada en el sistema antiguo.

```bash
mvn modux:read-code -Dmodux.system="ERP viejo" -Dmodux.code=/copia/erp.war -Dmodux.package=com.acme.erp
```

Escribe `docs/legacy/erp-viejo.md`, con lo mismo en `erp-viejo.json` para herramientas y agentes:

| Apartado | Qué dice |
|---|---|
| **Módulos** | Los paquetes, al nivel que se pida (`-Dmodux.depth`), con su tamaño y un dibujo de quién usa a quién |
| **Tablas** | Qué módulo lee y cuál escribe cada tabla, y **las que escriben varios** |
| **Entradas** | Por dónde se entra en cada módulo: direcciones HTTP, colas, tareas programadas y `main` |
| **Ciclos** | Los módulos que se usan entre sí, y las llamadas exactas que habría que cortar |
| **Por dónde empezar** | Los módulos ordenados por lo que cuesta sacarlos |

**El orden sale de una cuenta que se enseña**, no de una nota mágica: cuántos módulos lo usan, cuántos usa él, cuántas de
sus tablas escriben otros y si está en un ciclo. Primero, el que menos tenga. Cada número enlaza con la lista de donde sale.

## De dónde salen los datos

**De las clases compiladas** (`.jar`, `.war` o una carpeta), no del código fuente:

- Funciona aunque ya no compile, falten dependencias o se haya perdido parte del fuente.
- Las llamadas ya vienen resueltas: no hay que adivinar a qué clase se refiere un nombre.
- Lee cualquier versión de Java, y Kotlin o Groovy de regalo en lo que compilen igual.

**Las tablas** salen de las anotaciones JPA, los XML de Hibernate y MyBatis, y el SQL escrito como texto. Si las tablas ya se
importaron con `modux:import-database`, solo cuentan los nombres que existen de verdad; el resto se da como dudoso.

### Lo que he comprobado

Un prototipo de 40 líneas, con la librería ASM que ya trae Spring:

| Qué leyó | Resultado |
|---|---|
| El generador de modux: 1.368 clases, 70.731 llamadas | 0,4 segundos; 7 parejas de paquetes que se usan entre sí |
| Un servicio generado por modux | Su tabla, encontrada en la anotación y en el SQL |

También tomó por tabla una palabra de una frase en inglés (`its`). Por eso hacen falta las tablas importadas para dar un
nombre por bueno. **No se ha probado con un sistema antiguo de verdad**: es el primer paso.

## Hasta dónde llega

El documento lo dirá con estas palabras:

- **No ve** lo que se llama por reflexión, lo que se cablea en XML de Spring, el SQL que se monta a trozos ni los
  procedimientos almacenados. Dice dónde ha visto que los hay.
- **No sabe qué se usa.** Un módulo con código puede llevar años sin que nadie entre en él.
- **Dice qué hace el código, no si está bien.** Un fallo antiguo no es una regla de negocio.

## Lo que no se hace

- **Convertir el código en modelo.** El plan decía «proyectado al modelo». Un modelo sacado del código viejo copia su
  estructura, que es lo que se quiere dejar atrás. El módulo elegido se especifica con el negocio, como dice «Sistemas que
  ya existen, módulo a módulo» en el plan; este documento dice cuál y con qué fronteras.
- **Un modelo de lenguaje.** El resultado es siempre el mismo para el mismo código. Un agente puede leer el JSON después.
- **Otros lenguajes**, hasta que haya un sistema concreto que lo pida.
- **Medir la calidad del código** (complejidad, duplicados, estilo): para eso está SonarQube.
- **Los ficheros que más cambian en Git.** Ayudan, pero muchos sistemas antiguos no tienen historia. Después, si se echa en falta.

**Sobre archify**, que el plan pedía probar antes: propongo no usarlo como motor. Por lo que dice su documentación, da un
HTML para mirar, y lo que aquí importa es cruzar los módulos con las tablas ya importadas. No lo he probado.

## Pasos

1. **Módulos, ciclos y tablas**, con el documento, probado con un sistema antiguo real. Si no ayuda a elegir por dónde
   empezar, se para aquí.
2. **Entradas y el orden propuesto.**
3. **Los XML** de Hibernate, MyBatis y Spring, si el sistema de la prueba los usa.

## Lo que hay que decidir

1. ¿Vale que sea **un documento y no elementos del modelo**?
2. **¿Con qué sistema Java antiguo se prueba?** Hace falta una copia de su `.war` o sus `.jar`, que se lee en local y no sale
   de la máquina.
