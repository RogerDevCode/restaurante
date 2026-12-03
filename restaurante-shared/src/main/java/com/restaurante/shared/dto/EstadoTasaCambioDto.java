package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Estado actual de la tasa de cambio oficial USD/VES y conteo estimado de pedidos abiertos afectados. */
public record EstadoTasaCambioDto(
        BigDecimal tasaDolar,
        Instant actualizadoEn,
        boolean desactualizada,
        int pedidosAbiertosAfectados
) {
}
