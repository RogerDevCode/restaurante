package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Desglose de pagos por método dentro de un resumen de ventas. */
public record ResumenMetodoPagoDto(
        String metodo,
        int cantidad,
        BigDecimal totalUsd,
        BigDecimal totalBs
) {
    public ResumenMetodoPagoDto {
        metodo = metodo != null ? metodo.trim() : "";
        totalUsd = (totalUsd != null ? totalUsd : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        totalBs = (totalBs != null ? totalBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
