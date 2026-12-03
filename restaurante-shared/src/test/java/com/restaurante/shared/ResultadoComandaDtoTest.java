package com.restaurante.shared;

import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResultadoComandaDtoTest {

    @Test
    void conservaIdentidadDePedidoYMarchaEnElAcuse() {
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 2, 7, 3, 98L, 4, true);

        assertThat(resultado.idPedido()).isEqualTo(41);
        assertThat(resultado.idMarcha()).isEqualTo(98L);
        assertThat(resultado.secuenciaMarcha()).isEqualTo(4);
        assertThat(resultado.repetida()).isTrue();
    }

    @Test
    void rechazaAcuseSinMarchaPersistida() {
        assertThatThrownBy(() -> new ResultadoComandaDto(41, 2, 7, 3, 0L, 4, false))
                .isInstanceOf(ExcepcionApi.class);
    }
}
