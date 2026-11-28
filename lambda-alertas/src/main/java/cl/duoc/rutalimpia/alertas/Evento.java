package cl.duoc.rutalimpia.alertas;

// lo mismo que manda flota-service (EventoFlota), leido desde el JSON del mensaje
public record Evento(
        String id,
        String tipo,
        Long camionId,
        String patente,
        String modelo,
        Long conductorId,
        String estadoAnterior,
        String estadoNuevo,
        String fecha) {
}
