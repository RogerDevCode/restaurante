package com.restaurante.shared;

import com.restaurante.shared.dto.SolicitudAnularFugaDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SolicitudAnularFugaDtoTest {
    @Test
    void exigeVersionPositivaYMotivoAcotadoYNormalizaEspacios() {
        assertThat(new SolicitudAnularFugaDto(4, "  cliente se retiró  ").motivo()).isEqualTo("cliente se retiró");
        assertThatThrownBy(() -> new SolicitudAnularFugaDto(0, "motivo")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudAnularFugaDto(4, " ")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudAnularFugaDto(4, "x".repeat(256))).isInstanceOf(ExcepcionApi.class);
    }
}
