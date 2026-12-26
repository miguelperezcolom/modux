# 5. Talleres de coches

Una cadena con tres talleres quiere dejar de llevar las reparaciones en papel. Cada taller trabaja por su cuenta, y la
central quiere verlos todos.

## Quién lo usa

- **Recepción** y **mecánicos** de cada taller: solo ven lo de su taller.
- **Central:** ve los tres, y decide precios y opciones.
- **Cliente:** recibe un enlace, sin tener cuenta.

## Palabras del negocio

- **Orden de reparación:** un coche que entra, con lo que cuenta el cliente. Pasa de abierta a presupuestada, aceptada,
  en curso, terminada y entregada. También puede ser rechazada.
- **Presupuesto:** líneas de piezas y de mano de obra, con su precio y su IVA.
- **Pieza:** referencia, nombre, precio y existencias en cada taller.
- **Foto:** cómo ha entrado el coche, y lo que encuentra el mecánico.

## Qué tiene que hacer

- **RF-01.** Recepción abre una orden con la matrícula, los kilómetros, lo que cuenta el cliente y las fotos.
- **RF-02.** El mecánico hace el presupuesto. El total se calcula solo, con el IVA.
- **RF-03.** El cliente recibe un enlace que caduca a los 7 días, con el presupuesto y las fotos. Lo acepta o lo rechaza.
- **RF-04.** Al empezar la reparación se descuentan las piezas. Si no hay bastantes, se avisa y no se empieza.
- **RF-05.** Un presupuesto aceptado no se cambia. Si aparece otra avería, se hace un presupuesto adicional.
- **RF-06.** Al terminar, se avisa al cliente y se emite la factura con su documento.
- **RF-07.** La central activa por taller si se piden fotos obligatorias, y el descuento máximo que se puede hacer.
- **RF-08.** La historia de un coche se ve entera, aunque haya pasado por varios talleres.

## Cómo tiene que ser

- **RNF-01.** Un empleado no puede ver las órdenes de otro taller, ni escribiendo la dirección a mano.
- **RNF-02.** La aplicación está en español y en inglés.
- **RNF-03.** Las fotos admiten hasta 10 MB, y solo son imágenes.

## Dudas abiertas

- RF-08 y RNF-01 chocan: ¿qué ve un taller de lo que se hizo en otro?
- ¿Se puede reservar una pieza para una orden aceptada que aún no ha empezado?

## Cómo se comprueba

1. Abro una orden en Palma; entro como recepción de Inca y no aparece.
2. Presupuesto de 100,00 € en piezas y 50,00 € de mano de obra, con IVA del 21 %: el total es 181,50 €.
3. Abro el enlace a los 8 días: ha caducado.
4. Hacen falta 4 pastillas de freno y hay 2: no se empieza, y dice qué falta.
5. La central exige fotos en Inca: allí no se abre una orden sin fotos, y en Palma sí.
