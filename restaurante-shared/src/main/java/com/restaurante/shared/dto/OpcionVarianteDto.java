package com.restaurante.shared.dto;

import java.util.Objects;

/** Opción concreta dentro de un grupo de variantes de un plato. */
public record OpcionVarianteDto(
        int id,
        int idGrupo,
        String nombre,
        int orden,
        boolean activo
) {
    public OpcionVarianteDto {
        nombre = Objects.requireNonNull(nombre, "El nombre de la opción de variante es obligatorio.").trim();
    }
}
