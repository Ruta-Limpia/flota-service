package com.duoc.rutalimpia.flota.evento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.duoc.rutalimpia.flota.model.Camion;
import com.duoc.rutalimpia.flota.model.enums.EstadoCamion;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SqsPublicadorEventosTest {

    private static final String COLA = "https://sqs.us-east-1.amazonaws.com/123456789012/rl-flota-eventos-prod";

    private final SqsClient sqs = mock(SqsClient.class);
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void mandaElEventoComoJsonALaCola() {
        when(sqs.sendMessage(any(SendMessageRequest.class)))
                .thenReturn(SendMessageResponse.builder().messageId("m-1").build());
        SqsPublicadorEventos publicador = nuevoPublicador();

        publicador.publicar(EventoFlota.estadoCambiado(camion(EstadoCamion.MANTENCION), EstadoCamion.DISPONIBLE));
        publicador.close(); // espera a que termine el envio

        ArgumentCaptor<SendMessageRequest> captor = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(captor.capture());
        SendMessageRequest enviado = captor.getValue();
        assertThat(enviado.queueUrl()).isEqualTo(COLA);
        assertThat(enviado.messageAttributes().get("tipo").stringValue()).isEqualTo("CAMION_NO_DISPONIBLE");

        JsonNode cuerpo = jsonMapper.readTree(enviado.messageBody());
        assertThat(cuerpo.get("tipo").asString()).isEqualTo("CAMION_NO_DISPONIBLE");
        assertThat(cuerpo.get("patente").asString()).isEqualTo("RLAB12");
        assertThat(cuerpo.get("estadoAnterior").asString()).isEqualTo("DISPONIBLE");
        assertThat(cuerpo.get("estadoNuevo").asString()).isEqualTo("MANTENCION");
        assertThat(cuerpo.get("conductorId").asLong()).isEqualTo(2L);
    }

    @Test
    void siSqsFallaNoSePropagaElError() {
        when(sqs.sendMessage(any(SendMessageRequest.class)))
                .thenThrow(SdkClientException.create("sin conexion"));
        SqsPublicadorEventos publicador = nuevoPublicador();

        assertThatCode(() -> {
            publicador.publicar(EventoFlota.estadoCambiado(camion(EstadoCamion.FUERA_SERVICIO), EstadoCamion.EN_RUTA));
            publicador.close();
        }).doesNotThrowAnyException();
        verify(sqs).sendMessage(any(SendMessageRequest.class));
    }

    private SqsPublicadorEventos nuevoPublicador() {
        return new SqsPublicadorEventos(sqs, COLA, jsonMapper, Executors.newVirtualThreadPerTaskExecutor());
    }

    private static Camion camion(EstadoCamion estado) {
        return Camion.builder().id(1L).patente("RLAB12").modelo("Hyundai HD78").capacidadParadas(20)
                .conductorId(2L).estado(estado).build();
    }
}
