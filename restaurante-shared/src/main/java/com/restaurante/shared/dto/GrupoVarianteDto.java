package com.restaurante.shared.dto;

import java.util.List;
import java.util.Objects;

/** Grupo de variantes configurable de un plato (N2: solo por plato, sin precio ni stock). */
public record GrupoVarianteDto(
        int id,
        int idPlato,
        String nombre,
        Seleccion seleccion,
        int orden,
        boolean activo,
        List<OpcionVarianteDto> opciones
) {
    public enum Seleccion {
        UNICA, MULTIPLE
    }

    public GrupoVarianteDto {
        nombre = Objects.requireNonNull(nombre, "El nombre del grupo de variantes es obligatorio.").trim();
        seleccion = Objects.requireNonNull(seleccion, "El tipo de selección del grupo de variantes es obligatorio.");
        opciones = opciones == null ? List.of() : List.copyOf(opciones);
    }
}
