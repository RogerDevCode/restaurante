package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.List;

/** Una marcha inmutable de cocina con su secuencia e incrementos exactos. */
public record ComandaDto(long id, int idPedido, int secuencia, String tipo, List<MovimientoComandaDto> movimientos) {
    public ComandaDto {
        if (id <= 0 || idPedido <= 0 || secuencia <= 0
                || !("INICIAL".equals(tipo) || "INCREMENTO".equals(tipo) || "AJUSTE".equals(tipo) || "BASE_LEGADA".equals(tipo))) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La marcha de cocina requiere identidad, secuencia y tipo válidos.");
        }
        movimientos = movimientos == null ? List.of() : List.copyOf(movimientos);
    }
}
