package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Resumen de ventas por rango de fechas para el dashboard. */
public record ResumenVentasDto(
        String fechaDesde,
        String fechaHasta,
        BigDecimal totalUsd,
        BigDecimal totalBs,
        int pedidosFinalizados,
        BigDecimal tasaCambioReferencia,
        List<ResumenMetodoPagoDto> desgloseMetodos
) {
    public ResumenVentasDto {
        fechaDesde = fechaDesde != null ? fechaDesde.trim() : "";
        fechaHasta = fechaHasta != null ? fechaHasta.trim() : "";
        totalUsd = (totalUsd != null ? totalUsd : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        totalBs = (totalBs != null ? totalBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        tasaCambioReferencia = (tasaCambioReferencia != null ? tasaCambioReferencia : BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        desgloseMetodos = desgloseMetodos != null ? List.copyOf(desgloseMetodos) : List.of();
    }
}
