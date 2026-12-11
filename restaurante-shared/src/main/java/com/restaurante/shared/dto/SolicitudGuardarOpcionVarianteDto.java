package com.restaurante.shared.dto;

/** Alta/edición de una opción dentro de un grupo de variantes. Id nulo o cero en alta. */
public record SolicitudGuardarOpcionVarianteDto(
        Integer id,
        int idGrupo,
        String nombre,
        int orden,
        boolean activo
) {
}
