package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.util.List;

/** Resultado de la actualización transaccional de tasa y recálculo de catálogo y comandas abiertas. */
public record ResultadoTasaCambioDto(
        BigDecimal tasaAnterior,
        BigDecimal tasaNueva,
        int pedidosRecalculados,
        BigDecimal totalAnteriorVes,
        BigDecimal totalNuevoVes,
        List<Integer> pedidosAfectados,
        boolean aplicadaPorIdempotencia
) {
    public ResultadoTasaCambioDto {
        pedidosAfectados = pedidosAfectados != null ? List.copyOf(pedidosAfectados) : List.of();
    }
}
