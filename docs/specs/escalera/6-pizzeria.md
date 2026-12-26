# 6. Pizzas a domicilio

Una pizzería con reparto propio quiere vender por su web. Cocina, cobros y reparto trabajan cada uno a su ritmo: si se
cae uno, los otros tienen que seguir.

## Quién lo usa

- **Cliente:** pide, paga y sigue su pedido.
- **Cocina:** ve lo que hay que preparar, por orden.
- **Repartidor:** ve lo que lleva y a dónde.
- **Empresa de cobros:** es de fuera. Cobra las tarjetas y a veces tarda o no contesta.

## Palabras del negocio

- **Carta:** pizzas con tamaños, ingredientes y precio.
- **Pedido:** lo que pide un cliente, con su dirección. Está recibido, pagado, en cocina, en camino, entregado o cancelado.
- **Cobro:** un pago con tarjeta, autorizado, cobrado o devuelto.
- **Reparto:** el viaje de un repartidor con uno o varios pedidos.

## Qué tiene que hacer

- **RF-01.** El cliente ve la carta y hace un pedido. El mínimo son 12,00 €.
- **RF-02.** El pedido se cobra antes de ir a cocina.
- **RF-03.** Si el cobro se rechaza, el pedido se cancela y se dice por qué.
- **RF-04.** Si cocina no puede hacerlo, el pedido se cancela y se devuelve el dinero.
- **RF-05.** Al salir del horno, se asigna a un repartidor libre.
- **RF-06.** El cliente ve en todo momento cómo va su pedido.
- **RF-07.** Si la empresa de cobros no contesta en 30 segundos, se reintenta. Al tercer fallo se cancela.
- **RF-08.** Una web de comparación de comida puede consultar la carta y crear pedidos.

## Cómo tiene que ser

- **RNF-01.** Un pedido no se cobra dos veces, aunque se repita el aviso.
- **RNF-02.** Con el reparto caído se sigue vendiendo. Al volver, no se ha perdido ningún pedido.
- **RNF-03.** Si la empresa de cobros falla mucho, se deja de llamarla durante un rato.
- **RNF-04.** La web de comparación hace como mucho 60 consultas por minuto.

## Dudas abiertas

- ¿Hasta cuándo puede cancelar el cliente? ¿Con devolución entera?
- ¿Un repartidor puede llevar varios pedidos de la misma zona?

## Cómo se comprueba

1. Pido una pizza de 14,00 €, pago y la veo pasar por cocina y por reparto hasta entregada.
2. Pago con una tarjeta sin saldo: se cancela y dice el motivo.
3. Cocina rechaza un pedido pagado: aparece la devolución de 14,00 €.
4. Paro el reparto, hago dos pedidos y lo vuelvo a arrancar: los dos llegan.
5. La empresa de cobros avisa dos veces de lo mismo: hay un solo cobro.
