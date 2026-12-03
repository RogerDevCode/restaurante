package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Representación completa de un plato del menú devuelta por {@code /api/v1/platos}. */
public record PlatoDto(
        int id,
        String nombre,
        String fecha,
        String monedaBase,
        BigDecimal precio,
        BigDecimal precioUsd,
        BigDecimal precioVes,
        boolean aplicaIva,
        Boolean precioIncluyeIva,
        boolean precioClasificado,
        boolean activo,
        LocalDateTime desactivadoEn,
        int idCategoria,
        String categoriaNombre,
        String categoriaColor,
        boolean favorito,
        BigDecimal rankingTotal
) {
}
