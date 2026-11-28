package cl.duoc.rutalimpia.alertas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse.BatchItemFailure;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSEvent.SQSMessage;

class AlertasHandlerTest {

    private final List<String[]> enviados = new ArrayList<>();
    private final AlertasHandler handler = new AlertasHandler((asunto, mensaje) -> enviados.add(
            new String[] { asunto, mensaje }));

    @Test
    void camionEnMantencionMandaUnaAlerta() {
        SQSBatchResponse respuesta = handler.handleRequest(lote(noDisponible("m-1", "MANTENCION", 2)), null);

        assertEquals(1, enviados.size());
        assertEquals("RutaLimpia: camion RLAB12 fuera de servicio", enviados.get(0)[0]);
        assertTrue(enviados.get(0)[1].contains("RLAB12"));
        assertTrue(enviados.get(0)[1].contains("DISPONIBLE a MANTENCION"));
        assertTrue(enviados.get(0)[1].contains("conductor id 2"));
        assertTrue(respuesta.getBatchItemFailures().isEmpty());
    }

    @Test
    void camionSinConductorLoIndicaEnElMensaje() {
        handler.handleRequest(lote(noDisponible("m-1", "FUERA_SERVICIO", null)), null);

        assertTrue(enviados.get(0)[1].contains("sin conductor asignado"));
    }

    @Test
    void otroCambioDeEstadoNoAvisa() {
        SQSBatchResponse respuesta = handler.handleRequest(lote(mensaje("m-1", """
                {"id":"e-1","tipo":"CAMION_ESTADO_CAMBIADO","camionId":1,"patente":"RLAB12",
                 "estadoAnterior":"DISPONIBLE","estadoNuevo":"EN_RUTA"}""")), null);

        assertTrue(enviados.isEmpty());
        assertTrue(respuesta.getBatchItemFailures().isEmpty());
    }

    @Test
    void tipoDesconocidoSeIgnora() {
        SQSBatchResponse respuesta = handler.handleRequest(lote(mensaje("m-1", "{\"id\":\"e-1\",\"tipo\":\"OTRO\"}")), null);

        assertTrue(enviados.isEmpty());
        assertTrue(respuesta.getBatchItemFailures().isEmpty());
    }

    @Test
    void unMensajeQueNoEsJsonSeDescartaSinReintentar() {
        SQSBatchResponse respuesta = handler.handleRequest(lote(mensaje("m-1", "esto no es json")), null);

        assertTrue(respuesta.getBatchItemFailures().isEmpty());
        assertTrue(enviados.isEmpty());
    }

    @Test
    void siSnsFallaSoloEseMensajeVuelveALaCola() {
        AlertasHandler conError = new AlertasHandler((asunto, mensaje) -> {
            throw new IllegalStateException("SNS no responde");
        });

        SQSBatchResponse respuesta = conError.handleRequest(lote(
                mensaje("m-1", "{\"id\":\"e-1\",\"tipo\":\"CAMION_ESTADO_CAMBIADO\",\"camionId\":1}"),
                noDisponible("m-2", "MANTENCION", 2)), null);

        assertEquals(List.of("m-2"), respuesta.getBatchItemFailures().stream()
                .map(BatchItemFailure::getItemIdentifier).toList());
    }

    private static SQSMessage noDisponible(String idMensaje, String estado, Integer conductor) {
        return mensaje(idMensaje, """
                {"id":"e-%s","tipo":"CAMION_NO_DISPONIBLE","camionId":1,"patente":"RLAB12","modelo":"Hyundai HD78",
                 "conductorId":%s,"estadoAnterior":"DISPONIBLE","estadoNuevo":"%s","fecha":"2026-11-28T15:00:00Z"}"""
                .formatted(idMensaje, conductor, estado));
    }

    private static SQSMessage mensaje(String id, String cuerpo) {
        SQSMessage mensaje = new SQSMessage();
        mensaje.setMessageId(id);
        mensaje.setBody(cuerpo);
        return mensaje;
    }

    private static SQSEvent lote(SQSMessage... mensajes) {
        SQSEvent lote = new SQSEvent();
        lote.setRecords(List.of(mensajes));
        return lote;
    }
}
