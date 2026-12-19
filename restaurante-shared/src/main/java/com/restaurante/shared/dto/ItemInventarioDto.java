package com.restaurante.shared.dto;

/** Resumen de existencia actual para un producto inventariable ({@code controla_stock = 1}). */
public record ItemInventarioDto(
        int idPlato,
        String nombre,
        String categoriaNombre,
        int stockActual,
        int stockMinimo,
        boolean bajoMinimo,
        boolean negativo,
        int totalVendido,
        int totalEntradas
) {
    public ItemInventarioDto(
            int idPlato,
            String nombre,
            String categoriaNombre,
            int stockActual,
            int stockMinimo,
            boolean bajoMinimo,
            boolean negativo) {
        this(idPlato, nombre, categoriaNombre, stockActual, stockMinimo, bajoMinimo, negativo, 0, 0);
    }

    public ItemInventarioDto(
            int idPlato,
            String nombre,
            String categoriaNombre,
            int stockActual,
            int stockMinimo,
            boolean bajoMinimo,
            boolean negativo,
            int totalVendido) {
        this(idPlato, nombre, categoriaNombre, stockActual, stockMinimo, bajoMinimo, negativo, totalVendido, 0);
    }
}
