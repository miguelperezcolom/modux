# Permisos propios: autenticar fuera, autorizar dentro

**Estado: hecho en local, sin publicar** (idea de Miguel, 26 de diciembre de 2026). Cómo se usa:
`doc/src/content/docs/manual/own-permissions.md`. El ejemplo que lo prueba: `sample/access-orders`.

Lo que se decidió de la lista de «Lo que hay que decidir»:

1. **Ámbitos que caben:** el token no pasa de 6.144 caracteres. Por encima se rechaza la petición y se dice por qué; no hay
   referencia todavía.
2. **Quitar un permiso:** el gateway pregunta en cada petición y el token interno dura 60 segundos.
3. **Si el contexto de accesos no contesta:** no entra nadie (503). Se puede guardar la respuesta un rato
   (`MODUX_PERMISSIONS_CACHE`), a cambio de que una baja tarde ese rato.
4. **Lo que no pasa por el gateway:** las tareas de la propia aplicación actúan como el sistema. Las llamadas entre servicios,
   los workflows, gRPC, SOAP y MCP no están: **Comprobar** los rechaza.
5. **El primero que entra:** una orden que solo funciona una vez y desde la máquina que tiene la base de datos.
6. **Quien tiene los roles en el proveedor** sigue igual: sin `authorization`, se genera lo mismo que antes.

## La idea

- **El proveedor de identidad dice quién es la persona.** Nada más: ni roles ni permisos.
- **Los permisos son nuestros.** Se guardan y se gestionan en un contexto más del sistema, con su pantalla.
- **El API gateway los junta.** Valida el token del proveedor, pide los permisos de esa persona y pasa hacia dentro un
  token interno, firmado y corto de vida. Los servicios solo miran ese.
- **Permisos, no scopes.** Un permiso es una acción concreta (`pedidos.anular`). Un rol es solo una forma cómoda de dar
  varios a la vez, y no viaja en el token.
- **Van codificados en bits**, para que quepan muchos en poco sitio.
- **Dependen del contexto.**
- **Una herramienta tipo jwt.io** los traduce en los dos sentidos, para los desarrolladores.

## El contexto de accesos

Es un contexto dentro de nuestro sistema, como Ventas o Almacén, y se modela con modux como los demás.

| | Qué es |
|---|---|
| **Permiso** | Una acción concreta de un área. No se crea aquí: sale del catálogo del modelo |
| **Rol** | Un conjunto de permisos con nombre («encargado de tienda») |
| **Grupo de usuarios** | Un conjunto de personas («turno de tarde»). Puede venir de un grupo del proveedor de identidad, si se quiere |
| **Asignación** | Un rol, a una persona o a un grupo, en un ámbito: «encargado, para el turno de tarde, en Palma» |

Lo que alguien puede hacer es la suma de sus asignaciones y las de sus grupos. Nada quita permisos: con sumas y restas
nadie sabe responder por qué alguien puede algo. Cada cambio queda registrado: quién, cuándo y qué.

**Los usuarios se dan de alta y de baja aquí, y Keycloak lo sigue.**

- **Alta:** crea el usuario en Keycloak, y él le manda el correo para poner su contraseña. Nuestro sistema no la ve nunca.
- **Baja:** quita sus permisos en el acto, cierra sus sesiones y lo desactiva en Keycloak. Desactivar y no borrar, para que
  el historial siga diciendo quién hizo qué; borrarlo del todo es otra acción, para cuando lo pida la ley.
- **Si Keycloak no contesta,** el cambio queda guardado, se reintenta solo, y la pantalla dice «pendiente en Keycloak». Las
  dos partes no se guardan a la vez, así que esto pasará. En una baja no espera nadie: los permisos ya no están.
- **Si alguien cambia algo a mano en Keycloak,** una comprobación periódica lo enseña y no lo corrige sola.
- **Con un proveedor que no es nuestro** (el directorio de un cliente) no se escribe en él: la persona aparece aquí la
  primera vez que entra, sin permisos. Es una opción de cada proveedor.
- La cuenta con la que hablamos con Keycloak solo puede gestionar usuarios de su *realm*.

**Su pantalla es de Mateu**, así que funciona sola y también montada dentro de un *control plane*, junto a las de otros
servicios. Tiene que contestar dos preguntas: qué puede hacer esta persona, y por qué.

## Qué quiere decir «depende del contexto»

Son dos cosas, y hacen falta las dos:

| | Ejemplo | Cómo se resuelve |
|---|---|---|
| **El área del sistema** | Ventas, Almacén | Cada contexto del modelo tiene su propio catálogo de permisos y sus propios bits |
| **Sobre qué datos** | Anular pedidos, pero solo en la tienda de Palma | Los permisos se dan *en* un ámbito: una tienda, una empresa, o todas |

## Cómo iría en el token

```json
{
  "sub": "ana",
  "exp": 1798300000,
  "perm": {
    "ventas":  { "v": 7, "*": "BQ", "tienda:palma": "Hw" },
    "almacen": { "v": 3, "*": "AQ" }
  }
}
```

Por área, la versión de su catálogo y una cadena por ámbito. `*` vale en todos; lo de un ámbito concreto se suma.

- **Cadena y no número.** Un número de JSON pierde precisión a partir de 53 bits en JavaScript. En base64url, 100 permisos
  son 18 letras.
- **Un bit no cambia nunca de dueño.** El catálogo solo crece: un permiso retirado deja su bit vacío para siempre. Si se
  reutilizara, un token antiguo daría un permiso que nadie concedió. El número de cada permiso se guarda en el modelo, y
  **Comprobar** rechaza el cambio.
- **Un bit desconocido no da nada.** Un servicio con el catálogo antiguo ignora los permisos que aún no conoce.

## Lo que hay que decidir

1. **Cuántos ámbitos caben.** Alguien con permisos distintos en 500 tiendas no cabe en una cabecera (el límite habitual es
   de unos 8 KB). Propuesta: hasta un tope van en el token, y por encima va una referencia y el servicio los pide.
2. **Quitar un permiso.** Sigue valiendo hasta que el token caduca. Propuesta: 5 minutos, y un aviso que lo corta antes
   para los casos graves.
3. **Si el contexto de accesos no contesta.** Propuesta: el gateway usa lo último que supo durante un rato corto, y
   después no deja entrar.
4. **Lo que no pasa por el gateway:** mensajes, tareas programadas y agentes. Cada uno necesita su token interno, con los
   permisos de la persona en cuyo nombre actúa o los suyos propios.
5. **El primero que entra.** Alguien tiene que poder dar permisos cuando todavía no los tiene nadie.
6. **Quien hoy tiene los roles en el proveedor** tiene que poder seguir igual: es una opción del proyecto.

## La herramienta para desarrolladores

Pegas un token y dice, por área y ámbito, qué permisos lleva, con su nombre. Marcas permisos y te da la cadena.

- **Todo ocurre en el navegador.** Un token es una llave: no puede salir de la máquina de quien lo pega.
- **Lee el catálogo** que modux genera (`permissions.json`), y avisa si el token es de otra versión.
- **Comprueba la firma** con la clave pública. **No firma**: para probar en local, un token lo da el propio sistema.

## Dónde vive

- **En el sistema:** el contexto de accesos, el gateway y las comprobaciones en cada servicio. Los pone modux, con el
  catálogo de permisos en el modelo.
- **En un proyecto aparte, con su repositorio** (propuesta): el formato escrito, la librería que lo lee (Java y
  TypeScript) y la herramienta para desarrolladores. Así sirven también a sistemas que no usan modux.

## Se hace con modux

El contexto de accesos se modela y se genera con modux, todo desde el editor, como un escalón más de la escalera y con su
vídeo. Es la prueba más honrada que hay: un sistema que vamos a usar, no un ejemplo.

| Lo que necesita | Lo que tendría que salir del modelo |
|---|---|
| Usuarios, grupos, roles y asignaciones | Agregados, reglas, estados y sus pantallas |
| Alta y baja en Keycloak, con reintentos | Eventos, gateway y workflow |
| Permisos de una persona, para el API gateway | Un modelo de lectura y una API entre servicios |
| Quién cambió qué | El historial |
| Montar su pantalla en un control plane | La app de Mateu federada |

A mano, como pasos propios, solo deberían quedar dos cosas: pasar los permisos a bits y firmar el token. **Todo lo demás que
haya que escribir a mano es un hueco de modux**, se apunta y se arregla allí antes de seguir.

## En qué orden

1. El formato y la librería, con sus pruebas. Es lo que luego cuesta cambiar.
2. El catálogo de permisos en el modelo y las comprobaciones generadas.
3. El contexto de accesos, con sus roles y grupos, y el gateway.
4. La herramienta.

El escalón 3 de [la escalera](../specs/escalera/README.md) (préstamo de herramientas) es el primero que lo usa, y con él se
prueba.
