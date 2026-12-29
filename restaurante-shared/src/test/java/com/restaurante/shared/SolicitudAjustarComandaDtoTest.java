package com.restaurante.shared;

import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SolicitudAjustarComandaDtoTest {
    @Test
    void requiereVersionMotivoYEstadoNoVacio() {
        assertThatThrownBy(() -> new SolicitudAjustarComandaDto(0, "anulación", List.of(new ItemComandaDto(9, 1, "")), true))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudAjustarComandaDto(4, " ", List.of(new ItemComandaDto(9, 1, "")), true))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudAjustarComandaDto(4, "anulación", List.of(), true))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void normalizaMotivoYCongelaLineas() {
        var item = new ItemComandaDto(9, 1, "sin cebolla");
        var solicitud = new SolicitudAjustarComandaDto(4, "  anulación parcial  ", List.of(item), null);

        assertThat(solicitud.motivo()).isEqualTo("anulación parcial");
        assertThat(solicitud.items()).containsExactly(item);
        assertThat(solicitud.imprimirComanda()).isTrue();
        assertThat(solicitud.imprimirEnCliente()).isFalse();
        assertThat(new SolicitudAjustarComandaDto(4, "ajuste", List.of(item), true, true).imprimirEnCliente()).isTrue();
        assertThatThrownBy(() -> solicitud.items().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
