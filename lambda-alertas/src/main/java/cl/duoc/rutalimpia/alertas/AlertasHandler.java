package cl.duoc.rutalimpia.alertas;

import java.util.ArrayList;
import java.util.List;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse.BatchItemFailure;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSEvent.SQSMessage;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

// Lee la cola rl-flota-eventos.
// CAMION_NO_DISPONIBLE: el camion paso a MANTENCION o FUERA_SERVICIO, manda una alerta por SNS.
// CAMION_ESTADO_CAMBIADO: cualquier otro cambio de estado, solo queda en el log.
// Si SNS falla, ese mensaje vuelve a la cola (a la tercera va a la DLQ).
// Un mensaje que no es JSON se descarta, porque reintentarlo no lo arregla.
public class AlertasHandler implements RequestHandler<SQSEvent, SQSBatchResponse> {

    private final Notificador notificador;
    private final JsonMapper json = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    // el que usa Lambda: se crea una vez por contenedor y se reutiliza entre invocaciones
    public AlertasHandler() {
        this(new SnsNotificador(System.getenv("ALERTAS_TOPIC_ARN")));
    }

    AlertasHandler(Notificador notificador) {
        this.notificador = notificador;
    }

    @Override
    public SQSBatchResponse handleRequest(SQSEvent lote, Context context) {
        List<BatchItemFailure> fallidos = new ArrayList<>();
        for (SQSMessage mensaje : lote.getRecords()) {
            try {
                procesar(json.readValue(mensaje.getBody(), Evento.class));
            } catch (JacksonException e) {
                log("mensaje %s descartado: no es un evento valido", mensaje.getMessageId());
            } catch (RuntimeException e) {
                log("mensaje %s con error, se reintenta: %s", mensaje.getMessageId(), e.getMessage());
                fallidos.add(BatchItemFailure.builder().withItemIdentifier(mensaje.getMessageId()).build());
            }
        }
        return SQSBatchResponse.builder().withBatchItemFailures(fallidos).build();
    }

    private void procesar(Evento evento) {
        switch (evento.tipo() == null ? "" : evento.tipo()) {
            case "CAMION_NO_DISPONIBLE" -> camionNoDisponible(evento);
            case "CAMION_ESTADO_CAMBIADO" -> log("camion cambio de estado camionId=%d patente=%s %s -> %s evento=%s",
                    evento.camionId(), evento.patente(), evento.estadoAnterior(), evento.estadoNuevo(), evento.id());
            default -> log("evento %s de tipo desconocido '%s', se ignora", evento.id(), evento.tipo());
        }
    }

    private void camionNoDisponible(Evento evento) {
        String conductor = evento.conductorId() == null
                ? "sin conductor asignado"
                : "conductor id " + evento.conductorId();
        // el asunto de SNS no acepta tildes
        notificador.enviar("RutaLimpia: camion " + evento.patente() + " fuera de servicio", """
                El camión %s (%s) pasó de %s a %s.

                Conductor: %s
                Fecha: %s

                Revisa las rutas que tenga asignadas y reasígnalas a otro camión disponible.
                """.formatted(evento.patente(), evento.modelo(), evento.estadoAnterior(), evento.estadoNuevo(),
                conductor, evento.fecha()));
        log("ALERTA enviada camionId=%d patente=%s estado=%s evento=%s",
                evento.camionId(), evento.patente(), evento.estadoNuevo(), evento.id());
    }

    // Lambda manda a CloudWatch todo lo que sale por consola
    private static void log(String formato, Object... datos) {
        System.out.println(formato.formatted(datos));
    }
}
