package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Estado actual de la tasa de cambio oficial USD/VES, indicador de Tasa 2 activa y conteo de pedidos abiertos. */
public record EstadoTasaCambioDto(
        BigDecimal tasaDolar,
        Instant actualizadoEn,
        boolean desactualizada,
        int pedidosAbiertosAfectados,
        boolean tasaSecundariaActiva
) {
    public EstadoTasaCambioDto(
            BigDecimal tasaDolar,
            Instant actualizadoEn,
            boolean desactualizada,
            int pedidosAbiertosAfectados) {
        this(tasaDolar, actualizadoEn, desactualizada, pedidosAbiertosAfectados, false);
    }
}
