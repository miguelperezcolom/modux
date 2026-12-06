package com.ejemplos.ipaas.custom;

import com.ejemplos.ipaas.reservas.application.out.ReservaRepository;
import com.ejemplos.ipaas.reservas.application.out.remote.BloquearHabitacionClient;
import com.ejemplos.ipaas.reservas.application.usecases.confirmarreserva.ConfirmarReservaCommand;
import com.ejemplos.ipaas.reservas.application.usecases.confirmarreserva.ConfirmarReservaResult;
import com.ejemplos.ipaas.reservas.application.usecases.confirmarreserva.ConfirmarReservaSteps;
import com.ejemplos.ipaas.reservas.domain.aggregates.reserva.Reserva;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * The one hook of the example: the reservation is built from the command and the hold the
 * hotel ACL answered with. Everything else (the synchronous call to the ACL, the event that
 * starts the asynchronous part) is generated.
 */
@Component
@RequiredArgsConstructor
public class DefaultConfirmarReservaSteps implements ConfirmarReservaSteps {

    private final ReservaRepository reservaRepository;

    @Override
    public ConfirmarReservaResult guardarReserva(ConfirmarReservaCommand command,
                                                 BloquearHabitacionClient.Response bloquearHabitacion) {
        var reserva = Reserva.of(command.localizador(), command.hotelCodigo(), command.fechaEntrada(),
                command.fechaSalida(), command.nombreCliente(), command.emailCliente(), command.importe(),
                bloquearHabitacion.codigoBloqueo());
        var id = reservaRepository.save(reserva);
        return new ConfirmarReservaResult(String.valueOf(id.value()), command.localizador(), command.nombreCliente(),
                command.emailCliente(), command.importe(), bloquearHabitacion.codigoBloqueo());
    }
}
