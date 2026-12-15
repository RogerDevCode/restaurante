package com.restaurante.shared.dto;

/** Categoría visual del menú con conteo actual de platos asociados. */
public record CategoriaDto(
        int id,
        String nombre,
        String color,
        int orden,
        boolean activo,
        int platosAsociados,
        /* Default de destino a cocina para los platos sin override propio.
           Nullable normalizado: un JSON antiguo sin el campo lee TRUE, nunca FALSE. */
        Boolean vaACocina
) {
    public CategoriaDto(int id, String nombre, String color, int orden, boolean activo, int platosAsociados) {
        this(id, nombre, color, orden, activo, platosAsociados, Boolean.TRUE);
    }

    public CategoriaDto {
        vaACocina = vaACocina == null || vaACocina;
    }
}
