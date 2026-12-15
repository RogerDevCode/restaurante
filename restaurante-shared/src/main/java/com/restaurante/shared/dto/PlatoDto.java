package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Representación completa de un plato o producto del menú devuelta por {@code /api/v1/platos}. */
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
        BigDecimal rankingTotal,
        boolean controlaStock,
        int stockActual,
        int stockMinimo,
        /* Destino a cocina: null = hereda categoriaVaACocina; TRUE/FALSE = override del plato. */
        Boolean enviarCocina,
        /* Va a cocina de la categoría del plato (TRUE si no tiene categoría o si el JSON es
           de un cliente/servidor antiguo sin el campo: nunca FALSE por ausencia). */
        Boolean categoriaVaACocina
) {
    public PlatoDto {
        categoriaVaACocina = categoriaVaACocina == null || categoriaVaACocina;
    }
    public PlatoDto(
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
        this(id, nombre, fecha, monedaBase, precio, precioUsd, precioVes, aplicaIva, precioIncluyeIva,
                precioClasificado, activo, desactivadoEn, idCategoria, categoriaNombre, categoriaColor,
                favorito, rankingTotal, false, 0, 0, null, true);
    }

    public PlatoDto(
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
            BigDecimal rankingTotal,
            boolean controlaStock,
            int stockActual,
            int stockMinimo
    ) {
        this(id, nombre, fecha, monedaBase, precio, precioUsd, precioVes, aplicaIva, precioIncluyeIva,
                precioClasificado, activo, desactivadoEn, idCategoria, categoriaNombre, categoriaColor,
                favorito, rankingTotal, controlaStock, stockActual, stockMinimo, null, true);
    }
}
