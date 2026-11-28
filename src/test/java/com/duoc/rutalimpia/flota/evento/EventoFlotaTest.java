package com.duoc.rutalimpia.flota.evento;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.duoc.rutalimpia.flota.model.Camion;
import com.duoc.rutalimpia.flota.model.enums.EstadoCamion;

class EventoFlotaTest {

    @ParameterizedTest
    @CsvSource({
            "MANTENCION, CAMION_NO_DISPONIBLE",
            "FUERA_SERVICIO, CAMION_NO_DISPONIBLE",
            "EN_RUTA, CAMION_ESTADO_CAMBIADO",
            "DISPONIBLE, CAMION_ESTADO_CAMBIADO"
    })
    void elTipoDependeDelEstadoNuevo(EstadoCamion nuevo, TipoEvento esperado) {
        Camion camion = Camion.builder().id(5L).patente("RLZZ99").capacidadParadas(10).estado(nuevo).build();

        EventoFlota evento = EventoFlota.estadoCambiado(camion, EstadoCamion.DISPONIBLE);

        assertThat(evento.tipo()).isEqualTo(esperado);
        assertThat(evento.camionId()).isEqualTo(5L);
        assertThat(evento.estadoAnterior()).isEqualTo(EstadoCamion.DISPONIBLE);
        assertThat(evento.estadoNuevo()).isEqualTo(nuevo);
        assertThat(evento.id()).isNotBlank();
        assertThat(evento.fecha()).isNotBlank();
    }
}
