package com.restaurante.shared.dto;

/** Categoría visual del menú con conteo actual de platos asociados. */
public record CategoriaDto(
        int id,
        String nombre,
        String color,
        int orden,
        boolean activo,
        int platosAsociados
) {
}
