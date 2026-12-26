# 7. El almacén y su programa de siempre

Un mayorista de ferretería lleva el almacén con un programa de 1998. Funciona, y nadie se atreve a tocarlo: quien lo hizo
se jubiló. La empresa quiere vender por web y dejar el papel, **sin parar el almacén ni un día**, y retirar el programa
antiguo poco a poco.

## Quién lo usa

- **Mozo de almacén:** prepara pedidos. Hoy, con hojas impresas.
- **Comercial:** mira existencias y hace pedidos para sus clientes.
- **Tienda cliente:** pedirá por la web.
- **Administración:** seguirá con el programa antiguo hasta el final.

De fuera:

- **Programa antiguo.** Guarda artículos, clientes, existencias y pedidos. Se pueden leer sus tablas, pero no cambiarlas
  ni escribir en ellas. Solo admite pedidos nuevos por un fichero que recoge cada 15 minutos.
- **Empresa de transporte.** Tiene un servicio de hace veinte años, con su propia descripción, que no va a cambiar.

## Palabras del negocio

- **Artículo:** en el programa antiguo se llama `ARTMAE`, con un código de 8 cifras. Para la gente es «artículo», y su
  código lleva letras de familia: `TOR-00012345`.
- **Existencias:** lo que hay en cada estantería.
- **Pedido:** lo que pide una tienda. El programa antiguo solo distingue `P` (pendiente), `S` (servido) y `X`. La `X`
  quiere decir anulado o devuelto, según el año.
- **Preparación:** recoger lo de un pedido por las estanterías. El programa antiguo no sabe nada de esto.

## Qué tiene que hacer

### Primera parte: mirar sin tocar

- **RF-01.** Buscar artículos y ver sus existencias, con los nombres que usa la gente, y no los del programa.
- **RF-02.** Lo que cambie en el programa antiguo se ve en la web en menos de 5 minutos.

### Segunda parte: pedir por la web

- **RF-03.** Una tienda hace un pedido, y llega al programa antiguo en su fichero.
- **RF-04.** Se sabe si el programa antiguo lo ha recogido. Si en 30 minutos no lo ha hecho, se avisa a administración.
- **RF-05.** Mientras el programa antiguo no lo confirme, el pedido figura como «enviado», no como aceptado.

### Tercera parte: lo nuevo, fuera del programa

- **RF-06.** El mozo prepara el pedido con una tableta, en el orden de las estanterías.
- **RF-07.** Al terminar, se pide la recogida al transporte y se guarda su número de seguimiento.

### Cuarta parte: apagar el programa

- **RF-08.** Las existencias pasan a llevarse en el sistema nuevo, familia por familia.
- **RF-09.** Mientras dura el cambio, un informe diario dice en qué no coinciden los dos.
- **RF-10.** Si una familia va mal, vuelve al programa antiguo el mismo día.

## Cómo tiene que ser

- **RNF-01.** Consultar las tablas antiguas no puede frenar el almacén.
- **RNF-02.** Con el programa antiguo parado, la web sigue enseñando lo último que supo, y dice de cuándo es.
- **RNF-03.** Los nombres y los códigos antiguos no aparecen en ninguna pantalla nueva.
- **RNF-04.** El día que se apague, no hay que rehacer lo demás.

## Dudas abiertas

- ¿Desde qué año significa cada cosa la `X`?
- Si dos personas venden lo último que queda, una en cada programa, ¿quién manda?
- ¿Cuántos años de pedidos antiguos hay que traer?

## Cómo se comprueba

1. Cambio unas existencias en el programa antiguo: antes de 5 minutos lo veo en la web.
2. Hago un pedido y veo su línea en el fichero. Figura como «enviado».
3. Nadie recoge el fichero en 30 minutos: administración recibe un aviso.
4. Paro el programa antiguo: la web responde, y dice de qué hora son los datos.
5. Paso los tornillos al sistema nuevo y preparo un pedido con tornillos y tuercas: cada existencia se descuenta donde toca.
6. El informe diario señala una diferencia que he puesto a propósito.
