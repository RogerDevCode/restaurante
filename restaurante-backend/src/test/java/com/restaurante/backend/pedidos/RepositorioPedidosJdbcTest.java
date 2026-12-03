package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RepositorioPedidosJdbcTest {
    @Test
    void consideraLaVersionComoPrecondicionYNoComoPayloadIdempotente() {
        var items = List.of(new ItemComandaDto(9, 2, "sin cebolla"));
        var primerEnvio = new SolicitudComandaDto(2, 4, items, 3);
        var reintentoTrasRespuestaPerdida = new SolicitudComandaDto(2, 4, items, 4);

        assertThat(RepositorioPedidosJdbc.hashSolicitud(primerEnvio))
                .isEqualTo(RepositorioPedidosJdbc.hashSolicitud(reintentoTrasRespuestaPerdida));
    }
}
