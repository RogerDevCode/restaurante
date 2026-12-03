package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.util.List;

/** Resultado transaccional de modificar un plato y propagar su precio a cuentas pendientes. */
public record ResultadoActualizacionPreciosPlatoDto(
        PlatoDto productoActualizado,
        int pedidosRecalculados,
        BigDecimal totalAnteriorVes,
        BigDecimal totalNuevoVes,
        List<Integer> pedidosAfectados,
        int lineasNoEnlazadasOmitidas,
        boolean aplicadaPorIdempotencia
) {
    public ResultadoActualizacionPreciosPlatoDto {
        pedidosAfectados = pedidosAfectados != null ? List.copyOf(pedidosAfectados) : List.of();
    }
}
