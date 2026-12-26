# Permisos propios: autenticar fuera, autorizar dentro

**Estado: propuesta** (idea de Miguel, 26 de diciembre de 2026). Nada de esto está hecho.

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

## En qué orden

1. El formato y la librería, con sus pruebas. Es lo que luego cuesta cambiar.
2. El catálogo de permisos en el modelo y las comprobaciones generadas.
3. El contexto de accesos, con sus roles y grupos, y el gateway.
4. La herramienta.

El escalón 3 de [la escalera](../specs/escalera/README.md) (préstamo de herramientas) es el primero que lo usa, y con él se
prueba.
