package com.duoc.rutalimpia.flota.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import com.duoc.rutalimpia.flota.evento.EventoFlota;
import com.duoc.rutalimpia.flota.evento.TipoEvento;
import com.duoc.rutalimpia.flota.mapper.CamionMapper;
import com.duoc.rutalimpia.flota.model.Camion;
import com.duoc.rutalimpia.flota.model.enums.EstadoCamion;
import com.duoc.rutalimpia.flota.repository.CamionRepository;

class CamionServiceImplEventosTest {

    private final CamionRepository repository = mock(CamionRepository.class);
    private final ApplicationEventPublisher eventos = mock(ApplicationEventPublisher.class);
    private final CamionServiceImpl service = new CamionServiceImpl(repository, new CamionMapper(), eventos);

    private Camion camionEnEstado(EstadoCamion estado) {
        Camion camion = Camion.builder().id(1L).patente("RLAB12").modelo("Hyundai HD78").capacidadParadas(20)
                .conductorId(2L).estado(estado).build();
        when(repository.findById(1L)).thenReturn(Optional.of(camion));
        when(repository.save(any(Camion.class))).thenAnswer(i -> i.getArgument(0));
        return camion;
    }

    @Test
    void pasarAMantencionPublicaCamionNoDisponible() {
        camionEnEstado(EstadoCamion.DISPONIBLE);

        service.cambiarEstado(1L, EstadoCamion.MANTENCION);

        ArgumentCaptor<EventoFlota> captor = ArgumentCaptor.forClass(EventoFlota.class);
        verify(eventos).publishEvent(captor.capture());
        assertThat(captor.getValue().tipo()).isEqualTo(TipoEvento.CAMION_NO_DISPONIBLE);
        assertThat(captor.getValue().estadoAnterior()).isEqualTo(EstadoCamion.DISPONIBLE);
        assertThat(captor.getValue().estadoNuevo()).isEqualTo(EstadoCamion.MANTENCION);
    }

    @Test
    void pasarAEnRutaPublicaSoloElCambioDeEstado() {
        camionEnEstado(EstadoCamion.DISPONIBLE);

        service.cambiarEstado(1L, EstadoCamion.EN_RUTA);

        ArgumentCaptor<EventoFlota> captor = ArgumentCaptor.forClass(EventoFlota.class);
        verify(eventos).publishEvent(captor.capture());
        assertThat(captor.getValue().tipo()).isEqualTo(TipoEvento.CAMION_ESTADO_CAMBIADO);
    }

    @Test
    void siElEstadoNoCambiaNoPublicaNada() {
        camionEnEstado(EstadoCamion.DISPONIBLE);

        service.cambiarEstado(1L, EstadoCamion.DISPONIBLE);

        verify(eventos, never()).publishEvent(any(Object.class));
    }
}
