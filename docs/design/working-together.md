# Trabajar varios en el mismo modelo

> **Estado: aprobada el 2026-12-30**, sin edición simultánea: modux está pensado para editar desde el IDE y hacer PR. Pieza 14 de [domo-plan.md](domo-plan.md).

## Propuesta en tres líneas

1. **El modelo sigue siendo ficheros en Git.** No hay servidor de modux, ni edición simultánea con cursores, ni usuarios propios.
2. **Lo que hay que arreglar es que juntar dos trabajos sea fácil.** Hoy no lo es: dos personas que añaden cada una un agregado
   distinto al mismo contexto ya tienen un conflicto.
3. Una sola pieza nueva, **juntar dos modelos entendiendo lo que son**, usada en dos sitios: después de un `git merge` y en el
   editor, cuando el modelo cambia en el disco mientras alguien dibuja.

## Lo que hace Domo y lo que hay aquí

| | Domo | modux hoy | Con esta nota |
|---|---|---|---|
| **Trabajar sin conexión** | Sí | Sí: son ficheros en tu máquina | Igual |
| **Varios a la vez** | Tiempo real, con bloqueo por elemento | Una rama cada uno, con conflictos que no deberían serlo | Una rama cada uno, y solo choca lo que choca de verdad |
| **Permisos** | Dentro de la herramienta | Los del repositorio | Los del repositorio |

No es la primera vez que se decide: modux tuvo su propio merge, con sus ramas y su pantalla de conflictos, y se borró porque Git
y el IDE lo hacen mejor ([ide-plugin.md](ide-plugin.md), §4.8). Esto no lo trae de vuelta. Git sigue juntando; modux solo
resuelve lo que Git no puede saber.

## Qué pasa hoy

Probado el 2026-12-30 sobre `sample/biblioteca`, con las órdenes del editor: dos ramas, un cambio en cada una y `git merge`.
La última columna es un prototipo que junta por id y no por línea.

| Cada persona… | Git | Por id |
|---|---|---|
| crea un agregado distinto en el mismo contexto | **conflicto** | bien |
| crea un caso de uso distinto en el mismo contexto | **conflicto** | bien |
| añade un campo distinto al mismo modelo | **conflicto** | bien |
| añade una invariante distinta al mismo agregado | **conflicto** | bien |
| añade una caja distinta a la misma vista | **conflicto** | bien |
| cambia el tipo de un campo distinto | bien | bien |
| renombra un agregado / añade un campo a su modelo | bien | bien |
| mueve una caja distinta de la misma vista | bien | bien |
| cambia el tipo del **mismo** campo a algo distinto | conflicto | conflicto |
| mueve la **misma** caja a sitios distintos | conflicto | conflicto |
| borra un agregado / crea un caso de uso que lo usa | bien, **y el modelo queda roto** | igual |

- **La causa es una sola:** lo nuevo se añade al final de una lista, y dos añadidos en el mismo sitio son un conflicto para
  Git. Un fichero por elemento no lo evita, porque el contexto lleva la lista de lo suyo.
- **La última fila no la ve ningún merge.** `modux:validate` sí la detecta (8 referencias rotas en la prueba). Por eso
  hay que validar después de juntar, aunque Git no haya protestado.

**En el editor pasaba algo peor** (arreglado en el paso 1)**.** Si el modelo cambia en el disco (un `git pull`, un agente, otra ventana) con cambios sin
guardar, pregunta si se conserva lo tuyo o se descarta. Y conservar lo tuyo, avisa él mismo, puede pisar lo de fuera si es el mismo
fichero. No hace falta otra persona: basta con dibujar mientras un agente trabaja en el modelo.

## Cómo se junta

Con tres versiones de cada fichero: la de partida, la mía y la tuya.

- **Un elemento de una lista se reconoce por su `id`**, no por su posición. Lo que añade cada uno, se queda; lo que
  quita uno y el otro no ha tocado, se va.
- **Un campo que cambia solo uno, se queda con ese cambio.**
- **Es conflicto, y lo decide una persona:** el mismo campo con dos valores distintos, algo que uno borra y el otro cambia, y
  una lista que los dos ordenan de forma distinta. En los pasos de una operación el orden es lo que hace.
- **Una lista de objetos sin `id`** que cambian los dos es conflicto. No se adivina.
- **Nunca se elige en silencio.** Ante la duda, conflicto.

## Dónde se usa

**1. Después de un merge: `mvn modux:merge`.** Git se para con conflictos, como siempre. El goal mira los ficheros del modelo y las
vistas que han quedado en conflicto, resuelve los que puede, los deja listos para el commit y dice los que faltan, con palabras:

```text
Modux: 3 files merged.
Modux: 1 needs you: Loan.dueDate is DATE in yours and DATE_TIME in theirs (models/model-loan.yaml)
```

Al final comprueba las referencias, como `modux:validate`. No hace el commit ni toca los ficheros que Git ya juntó. Vale igual
para `rebase` y `cherry-pick`.

**2. En el editor.** Cuando el modelo cambia en el disco y hay cambios sin guardar, los junta. El aviso de hoy queda solo
para lo que choca de verdad, y dice qué es.

### Por qué un goal y no un *merge driver* de Git

Git permite registrar un programa que junte ciertos ficheros, y así fue el prototipo. Pero hay que configurarlo en cada
máquina, se ejecuta una vez por fichero (con Maven, varios segundos cada vez) y, según
[soporte de GitHub en 2017](https://github.com/orgs/community/discussions/9288), su web no hace caso de esa configuración. El
goal no pide configurar nada y se ejecuta una vez para todo.

**Lo que no arregla:** una PR con conflictos en GitHub los seguirá teniendo. Hay que traer `main` a la rama, ejecutar el goal y subirla.

## Permisos

**Quién puede cambiar qué lo decide el repositorio**, con ramas protegidas y revisión obligatoria. Un permiso dentro del editor
no protegería nada: el modelo es un fichero, y quien lo puede abrir lo puede cambiar.

Falta una cosa que Git no puede saber. `CODEOWNERS` reparte por carpetas, y las carpetas del modelo son por tipo (`useCases/`,
`models/`), no por contexto: hoy no se puede decir «lo de Préstamos lo revisa su equipo». modux sí sabe de qué contexto es
cada fichero y podría escribirlo. **Queda para cuando lo pida alguien con varios equipos en un repositorio.**

## Lo que no se hace

- **Edición simultánea con cursores.** Exige un servidor siempre encendido, cuentas, y una segunda copia del modelo que
  habría que llevar a Git: justo lo que este plan prohíbe («un solo modelo en YAML»). Para dibujar entre varios en una reunión, uno
  comparte pantalla. Para un taller con el negocio valen las notas de los [bocetos](sketches.md).
- **Bloquear elementos.** Evita conflictos impidiendo trabajar, y sin conexión no funciona.
- **Comentarios y chat.** Para eso está la PR, como ya dice el plan.

## Los pasos

Cada uno es una PR y vale por sí solo.

1. **Hecho. El editor junta** en vez de preguntar. Va primero porque es lo que ya pasa hoy: una persona dibujando y un agente en el
   mismo modelo. La tabla de arriba son sus tests, más borrar contra cambiar y reordenar.
2. **Hecho. `modux:merge`**, para cuando se junta por ramas. Es Java y el editor es TypeScript, así que la misma regla estará escrita
   dos veces. Para que no se separen, los dos pasan los mismos casos, que son ficheros.
3. **Hecha. Documentación:** «Working together», con ramas, juntar, validar después y quién revisa.

## Lo que ha dicho el paso 1

- **Se perdían datos sin preguntar.** El editor guarda solo, ficheros enteros, segundo y medio después de cada cambio, y el aviso del disco puede
  llegar tarde. Lo que otro escribía en ese rato se borraba. Ahora mira el disco justo antes de guardar.
- **IntelliJ lee de una copia suya**, así que antes de mirar hay que pedirle que la actualice.
- **Dos pasos nuevos en el mismo sitio de una operación son conflicto**: el orden es lo que hace. Dos campos nuevos, no.
- La vista se junta igual que el modelo. Si solo cambia la vista en el disco, se ve al guardar o al recargar el modelo, no en el acto.
- Los casos de prueba son datos (`editor/src/store/__tests__/merge-cases.json`), para que `modux:merge` pase los mismos.

## Lo que ha dicho el paso 2

- **El fichero que escribe es igual que el del editor**: el diff de una fusión son las líneas nuevas y nada más.
- **En un `rebase`, Git llama «ours» a lo de los demás.** `mine` es siempre lo de quien ejecuta el goal.
- Lo que choca se deja como lo dejó Git, o se elige lado con `-Dmodux.keep`; solo afecta a lo que choca.
- Al final mira las referencias rotas; lo demás de `modux:validate`, no.

## Lo que no se sabe

- **Cuánto duele hoy.** Los conflictos de la tabla son de laboratorio. En los sistemas hechos hasta ahora no hay dos personas
  dibujando a la vez; lo habitual es una persona y varios agentes, que es el caso del paso 1.
- **Los comentarios escritos a mano en un YAML** se pierden si ese fichero se junta, igual que hoy cuando lo guarda el
  editor. Solo afecta a los ficheros en conflicto. El goal debe decirlo cuando pase.
- **Un sistema grande** no se ha probado: la prueba tiene un cambio por rama.
