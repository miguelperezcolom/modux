# 4. Clases de un gimnasio

Un gimnasio vende bonos y sus socios reservan clases. Hoy se hace por teléfono, y las clases salen con plazas vacías
porque quien no va a ir no avisa.

## Quién lo usa

- **Recepción:** socios, bonos y clases.
- **Monitor:** ve sus clases y pasa lista.
- **Socio:** reserva y cancela desde su cuenta.

## Palabras del negocio

- **Clase:** actividad, monitor, sala, día, hora y plazas.
- **Bono:** 10 clases por 60,00 €, válido 90 días desde que se compra.
- **Reserva:** la plaza de un socio en una clase. Está confirmada, en espera, cancelada, asistida o perdida.
- **Lista de espera:** quienes quieren plaza en una clase llena, por orden de llegada.

## Qué tiene que hacer

- **RF-01.** Recepción programa clases y vende bonos.
- **RF-02.** El socio reserva una plaza. Se le descuenta una clase del bono que caduque antes.
- **RF-03.** Sin bono con clases, o con el bono caducado el día de la clase, no hay reserva.
- **RF-04.** Si la clase está llena, el socio entra en la lista de espera y no se le descuenta nada.
- **RF-05.** Cancelar hasta 12 horas antes devuelve la clase al bono. Después, no.
- **RF-06.** Si queda una plaza libre, pasa al primero de la espera, se le descuenta y se le avisa por correo.
- **RF-07.** El monitor pasa lista. Quien no ha venido pierde la clase.
- **RF-08.** Cada noche se avisa a quien tiene un bono que caduca en 7 días.
- **RF-09.** Recepción ve un panel: ocupación de cada clase, ingresos del mes y bonos vendidos.

## Cómo tiene que ser

- **RNF-01.** Dos personas no pueden quedarse con la última plaza a la vez.
- **RNF-02.** «Hoy» es el día del gimnasio, no el del ordenador de quien mira.

## Dudas abiertas

- Quien está en espera, ¿puede perder la plaza que le toca si no la confirma?
- Si el gimnasio anula una clase, ¿se amplía también la validez del bono?

## Cómo se comprueba

1. Ana compra un bono y reserva: le quedan 9 clases.
2. La clase tiene 1 plaza y Luis también la quiere: queda en espera, con su bono intacto.
3. Ana cancela 24 horas antes: vuelve a tener 10, Luis pasa a confirmado con una menos y recibe un correo.
4. Luis cancela 2 horas antes: no recupera la clase.
5. El panel dice que este mes se han ingresado 120,00 € si se han vendido dos bonos.
