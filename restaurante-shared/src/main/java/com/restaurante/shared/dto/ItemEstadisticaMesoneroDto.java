package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Métricas de rendimiento consolidadas por mesonero para un período determinado
 * (o histórico total). Los montos {@code totalUsd} y {@code totalBs} reflejan
 * ventas netas (descontando cortesías), manteniendo {@code cortesiasUsd} aparte
 * para visibilidad gerencial.
 */
public record ItemEstadisticaMesoneroDto(
        String nombre,
        boolean esMesoneroAsignado,
        int pedidos,
        int anuladas,
        BigDecimal totalUsd,
        BigDecimal totalBs,
        BigDecimal cortesiasUsd,
        BigDecimal ticketPromedioUsd
) {
    public ItemEstadisticaMesoneroDto {
        nombre = (nombre == null || nombre.isBlank()) ? "Sin Mesonero Asignado" : nombre.trim();
        pedidos = Math.max(0, pedidos);
        anuladas = Math.max(0, anuladas);
        totalUsd = normalizarMonto(totalUsd);
        totalBs = normalizarMonto(totalBs);
        cortesiasUsd = normalizarMonto(cortesiasUsd);
        if (ticketPromedioUsd == null) {
            ticketPromedioUsd = pedidos > 0
                    ? totalUsd.divide(BigDecimal.valueOf(pedidos), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        } else {
            ticketPromedioUsd = normalizarMonto(ticketPromedioUsd);
        }
    }

    /** Constructor de conveniencia que calcula automáticamente {@code ticketPromedioUsd}. */
    public ItemEstadisticaMesoneroDto(
            String nombre,
            boolean esMesoneroAsignado,
            int pedidos,
            int anuladas,
            BigDecimal totalUsd,
            BigDecimal totalBs,
            BigDecimal cortesiasUsd
    ) {
        this(nombre, esMesoneroAsignado, pedidos, anuladas, totalUsd, totalBs, cortesiasUsd, null);
    }

    private static BigDecimal normalizarMonto(BigDecimal monto) {
        if (monto == null || monto.signum() < 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return monto.setScale(2, RoundingMode.HALF_UP);
    }
}
