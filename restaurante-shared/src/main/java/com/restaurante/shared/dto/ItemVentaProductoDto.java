package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Fila consolidada de ventas por producto para un período dado (solo pedidos FINALIZADO).
 * Cantidades enteras y montos estrictamente normalizados a 2 decimales HALF_UP.
 */
public record ItemVentaProductoDto(
        String nombre,
        String categoriaNombre,
        int cantidad,
        BigDecimal totalUsd,
        BigDecimal totalBs,
        boolean controlaStock
) {
    public ItemVentaProductoDto {
        nombre = (nombre == null || nombre.isBlank()) ? "Sin nombre" : nombre.trim();
        categoriaNombre = (categoriaNombre == null || categoriaNombre.isBlank())
                ? "Sin categoría"
                : categoriaNombre.trim();
        if (cantidad < 0) {
            throw new IllegalArgumentException("cantidad no puede ser negativa");
        }
        totalUsd = normalizarMonto(totalUsd);
        totalBs = normalizarMonto(totalBs);
    }

    private static BigDecimal normalizarMonto(BigDecimal valor) {
        return (valor == null ? BigDecimal.ZERO : valor).setScale(2, RoundingMode.HALF_UP);
    }
}
