package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Ítem agregado de estadística para el dashboard gerencial. */
public record ItemEstadisticaDto(
        String nombre,
        int cantidad,
        BigDecimal totalDolares,
        BigDecimal totalBs
) {
    public ItemEstadisticaDto {
        nombre = nombre != null ? nombre.trim() : "";
        totalDolares = (totalDolares != null ? totalDolares : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        totalBs = (totalBs != null ? totalBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
