package com.duoc.rutalimpia.flota.evento;

import java.time.Instant;
import java.util.UUID;

import com.duoc.rutalimpia.flota.model.Camion;
import com.duoc.rutalimpia.flota.model.enums.EstadoCamion;

// mensaje que va a la cola SQS y que lee la Lambda de alertas.
// solo lleva datos del camion, nada de claves ni tokens
public record EventoFlota(
        String id,
        TipoEvento tipo,
        Long camionId,
        String patente,
        String modelo,
        Long conductorId,
        EstadoCamion estadoAnterior,
        EstadoCamion estadoNuevo,
        String fecha) {

    public static EventoFlota estadoCambiado(Camion camion, EstadoCamion anterior) {
        boolean noDisponible = camion.getEstado() == EstadoCamion.MANTENCION
                || camion.getEstado() == EstadoCamion.FUERA_SERVICIO;
        return new EventoFlota(UUID.randomUUID().toString(),
                noDisponible ? TipoEvento.CAMION_NO_DISPONIBLE : TipoEvento.CAMION_ESTADO_CAMBIADO,
                camion.getId(), camion.getPatente(), camion.getModelo(), camion.getConductorId(),
                anterior, camion.getEstado(), Instant.now().toString());
    }
}
