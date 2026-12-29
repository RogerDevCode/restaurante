package com.restaurante.shared;

import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SolicitudComandaDtoTest {

    @Test
    void copiaItemsYNormalizaNotasSinPermitirMutacionExterna() {
        List<ItemComandaDto> items = new ArrayList<>(List.of(new ItemComandaDto(8, 2, "  Sin cebolla  ")));

        SolicitudComandaDto solicitud = new SolicitudComandaDto(3, 4, items);
        items.clear();

        assertThat(solicitud.items()).containsExactly(new ItemComandaDto(8, 2, "Sin cebolla"));
        assertThatThrownBy(() -> solicitud.items().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rechazaSalaMesaItemsYLimitesInvalidosEnLaFrontera() {
        assertThatThrownBy(() -> new SolicitudComandaDto(0, 1, List.of(new ItemComandaDto(1, 1, ""))))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudComandaDto(1, 0, List.of(new ItemComandaDto(1, 1, ""))))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudComandaDto(1, 1, List.of()))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new ItemComandaDto(0, 1, ""))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new ItemComandaDto(1, 1000, ""))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new ItemComandaDto(1, 1, "x".repeat(251)))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void conservaVersionEsperadaParaControlOptimista() {
        SolicitudComandaDto solicitud = new SolicitudComandaDto(1, 3,
                List.of(new ItemComandaDto(8, 1, "")), 4);
        assertThat(solicitud.versionEsperada()).isEqualTo(4);
        assertThatThrownBy(() -> new SolicitudComandaDto(1, 3,
                List.of(new ItemComandaDto(8, 1, "")), -1)).isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void imprimePorDefectoYPermiteDesactivarLaSalidaDeCocinaParaSwing() {
        var items = List.of(new ItemComandaDto(1, 1, ""));
        assertThat(new SolicitudComandaDto(1, 1, items, 0).imprimirComanda()).isTrue();
        assertThat(new SolicitudComandaDto(1, 1, items, 0, false).imprimirComanda()).isFalse();
        assertThat(new SolicitudComandaDto(1, 1, items, 0).imprimirEnCliente()).isFalse();
        assertThat(new SolicitudComandaDto(1, 1, items, 0, true, "MESA", true).imprimirEnCliente()).isTrue();
    }

    @Test
    void admitePedidoRapidoSinSalaNiMesaYRechazaUbicacionIncoherente() {
        var solicitud = new SolicitudComandaDto(0, 0, List.of(new ItemComandaDto(1, 1, "")), 0, true, "rapido");
        assertThat(solicitud.tipoPedido()).isEqualTo("RAPIDO");
        assertThatThrownBy(() -> new SolicitudComandaDto(1, 0,
                List.of(new ItemComandaDto(1, 1, "")), 0, true, "RAPIDO"))
                .isInstanceOf(ExcepcionApi.class);
    }
}
