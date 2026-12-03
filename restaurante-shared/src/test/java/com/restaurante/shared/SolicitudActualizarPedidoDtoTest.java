package com.restaurante.shared;

import com.restaurante.shared.dto.LineaPedidoSolicitadaDto;
import com.restaurante.shared.dto.SolicitudActualizarPedidoDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SolicitudActualizarPedidoDtoTest {

    @Test
    void requiereVersionEsperadaYConservaLineasInmutables() {
        SolicitudActualizarPedidoDto solicitud = new SolicitudActualizarPedidoDto(3,
                List.of(new LineaPedidoSolicitadaDto(17, null, 2, "Sin sal")));

        assertThat(solicitud.versionEsperada()).isEqualTo(3);
        assertThat(solicitud.lineas().getFirst().comentario()).isEqualTo("Sin sal");
        assertThatThrownBy(() -> solicitud.lineas().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rechazaVersionCeroYLineasSinIdentidadOCantidadValida() {
        assertThatThrownBy(() -> new SolicitudActualizarPedidoDto(0,
                List.of(new LineaPedidoSolicitadaDto(17, null, 1, ""))))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new LineaPedidoSolicitadaDto(0, null, 1, ""))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new LineaPedidoSolicitadaDto(0, 8, 0, ""))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new LineaPedidoSolicitadaDto(17, 8, 1, ""))
                .isInstanceOf(ExcepcionApi.class);
    }
}
