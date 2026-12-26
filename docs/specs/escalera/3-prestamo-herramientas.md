# 3. Préstamo de herramientas

Un taller compartido presta herramientas a sus socios. Se apunta en una pizarra, y se pierden cosas.

## Quién lo usa

- **Encargado:** lleva el inventario, los socios y las averías.
- **Socio:** mira lo que hay y ve sus préstamos.

## Palabras del negocio

- **Herramienta:** código, nombre, categoría y estado (disponible, prestada, averiada o retirada).
- **Categoría:** la lista la decide el taller, y cambia con el tiempo.
- **Socio:** número, nombre, correo y si está al corriente de pago.
- **Préstamo:** una herramienta en manos de un socio, desde un día hasta otro.

## Qué tiene que hacer

- **RF-01.** El encargado da de alta y cambia herramientas, categorías y socios.
- **RF-02.** El encargado presta una herramienta a un socio, por 7 días.
- **RF-03.** Solo se presta lo disponible, y solo a socios al corriente de pago.
- **RF-04.** Un socio no puede tener más de 3 herramientas a la vez.
- **RF-05.** El encargado apunta la devolución. Si vuelve rota, queda averiada con una nota.
- **RF-06.** Una herramienta averiada se repara o se retira. La retirada no vuelve a prestarse nunca.
- **RF-07.** Cada socio ve sus préstamos, y no los de los demás.

## Cómo tiene que ser

- **RNF-01.** Hay que identificarse para entrar.
- **RNF-02.** Al rechazar algo, el mensaje dice el motivo con palabras que entienda el encargado.

## Dudas abiertas

- ¿Se puede ampliar un préstamo? ¿Cuántas veces?

## Cómo se comprueba

1. Presto un taladro a Luis: queda prestado y vence en 7 días.
2. Intento prestárselo a Marta: se rechaza porque está prestado.
3. Luis tiene 3 herramientas y pide otra: se rechaza.
4. Devuelvo el taladro roto: queda averiado y no se puede prestar.
5. Entro como Marta: no veo los préstamos de Luis.
