# 8. Red de puntos de recarga

Una empresa gestiona puntos de recarga de coches eléctricos para sí misma y para otras empresas. Los puntos envían datos
sin parar, se cobra al conductor, se paga al dueño de cada punto, y hay averías a cualquier hora. Sustituye a un programa
de hace quince años que seguirá en marcha durante el cambio.

## Quién lo usa

- **Conductor:** busca un punto, recarga y paga, desde el móvil.
- **Dueño de puntos:** otra empresa, con sus empleados. Ve lo suyo y cobra su parte.
- **Operador:** vigila la red las 24 horas.
- **Técnico de campo:** repara.
- **Finanzas:** tarifas, facturas y liquidaciones.
- **Dirección:** mira cómo va todo.

De fuera:

- **Los puntos de recarga**, que envían lecturas y reciben órdenes.
- **Empresa de cobros**.
- **Otras redes de recarga**, con las que hay acuerdo: sus clientes recargan aquí, y al revés.
- **Mercado eléctrico**, que publica el precio de cada hora.
- **Programa antiguo**, con los clientes y los contratos de siempre.

## Palabras del negocio

- **Estación:** un sitio con uno o varios puntos. **Punto:** la máquina, con uno o dos conectores.
- **Lectura:** lo que envía un punto cada 10 segundos: energía, potencia y temperatura.
- **Sesión:** una recarga, de principio a fin. Sus lecturas la forman.
- **Tarifa:** precio por kWh y por minuto de más, según hora, estación y cliente.
- **Liquidación:** lo que se paga cada mes al dueño de los puntos.
- **Incidencia:** algo va mal en un punto. **Intervención:** la visita de un técnico.

## Qué tiene que hacer

### Recargar

- **RF-01.** El conductor ve en un mapa los puntos libres, con su precio de ahora.
- **RF-02.** Reserva un punto durante 15 minutos. Si no llega, queda libre.
- **RF-03.** Empieza a recargar con el móvil o la tarjeta, si tiene una forma de pago válida.
- **RF-04.** Ve cuánta energía lleva y cuánto le va a costar.
- **RF-05.** La sesión acaba cuando la para, cuando el coche está lleno o si hay un fallo.
- **RF-06.** Se cobra al acabar. Si el cobro falla, se reintenta 3 días y después se bloquea la cuenta.
- **RF-07.** Las lecturas de una sesión se resumen en una sola anotación por minuto.

### Tarifas y dinero

- **RF-08.** Finanzas define tarifas por horas, por estación y por cliente, con fecha de inicio y de fin.
- **RF-09.** Pasados 10 minutos desde que acaba la recarga, se cobra cada minuto de más.
- **RF-10.** El conductor recibe su factura en su idioma y su moneda.
- **RF-11.** El día 1 de cada mes se liquida a cada dueño: lo cobrado en sus puntos menos la comisión acordada.
- **RF-12.** El dueño revisa su liquidación y la acepta o la discute. Si la discute, la ve una persona de finanzas.

### Averías

- **RF-13.** Un punto que no envía nada en 5 minutos abre una incidencia. También una temperatura de más de 70 grados,
  que además lo apaga.
- **RF-14.** El operador intenta arreglarla a distancia. Si no puede, asigna a un técnico por zona y disponibilidad.
- **RF-15.** El técnico ve sus intervenciones, sube fotos y dice qué piezas ha usado.
- **RF-16.** Si una incidencia grave lleva 4 horas sin técnico, se avisa a dirección.
- **RF-17.** Un asistente contesta a los conductores con los manuales y las preguntas frecuentes. No puede devolver
  dinero: eso lo propone, y lo aprueba una persona.
- **RF-18.** El asistente del operador propone la causa de una avería a partir de las lecturas y de las averías anteriores.

### Con los de fuera

- **RF-19.** Las otras redes consultan nuestros puntos y mandan sesiones de sus clientes. Cada noche se cruzan cuentas.
- **RF-20.** Cada tarde se carga el precio de la electricidad del día siguiente.
- **RF-21.** Durante el cambio, los clientes y los contratos se traen cada noche del programa antiguo.
- **RF-22.** Cada dueño puede usar nuestras consultas desde sus propios programas.

### Mirar

- **RF-23.** Panel de dirección: energía, ingresos, ocupación y averías, por zona y por mes.
- **RF-24.** Cada dueño entra con su nombre, su logotipo y su dirección web, y activa las opciones que tiene contratadas.

## Cómo tiene que ser

- **RNF-01.** 5.000 puntos enviando a la vez, sin perder lecturas.
- **RNF-02.** Empezar a recargar tarda menos de 3 segundos en 95 de cada 100 casos.
- **RNF-03.** Con los cobros o las facturas caídos, se sigue pudiendo recargar.
- **RNF-04.** Ningún dueño ve datos de otro. Lo comprueba una prueba automática en cada cambio.
- **RNF-05.** Se puede reconstruir qué pasó en una sesión, lectura a lectura, durante 5 años.
- **RNF-06.** Los datos personales se borran si el conductor lo pide, salvo las facturas.
- **RNF-07.** Hay un entorno de pruebas y uno real, y se despliega cada parte por separado.
- **RNF-08.** Quien usa nuestras consultas se entera antes de cualquier cambio que le afecte.
- **RNF-09.** Español, inglés y francés. Euros y francos suizos.

## Fuera de alcance

La aplicación nativa para móviles (sirve la web) y el software de dentro de los puntos.

## Dudas abiertas

- RNF-05 y RNF-06 chocan: ¿qué se borra de una sesión de hace 2 años?
- Si el precio cambia a mitad de una recarga, ¿cuál se cobra?
- ¿Quién paga una sesión de otra red si esa red la discute?
- ¿Puede un dueño poner sus propias tarifas, o solo proponerlas?

## Cómo se comprueba

1. Recargo 20 kWh a 0,45 € y dejo el coche 15 minutos después de acabar, a 0,20 € el minuto de más: 9,00 € más 5 minutos,
   10,00 € en total.
2. Un dueño con 1.000,00 € cobrados y una comisión del 15 % recibe 850,00 €.
3. Reservo y no llego: a los 15 minutos el punto está libre.
4. Un punto calla 5 minutos: hay una incidencia. Llega a 75 grados: además, está apagado.
5. Paro los cobros, recargo y los vuelvo a arrancar: la sesión se cobra una vez.
6. Entro como un dueño y pido la sesión de otro por su dirección: no la veo.
7. Pido al asistente una devolución: la deja propuesta, y no se devuelve nada hasta que alguien la aprueba.
8. Una red de fuera manda dos veces la misma sesión: hay una sola.
9. Quito un dato de una consulta que usa un dueño: el cambio no sale sin que alguien lo acepte.
