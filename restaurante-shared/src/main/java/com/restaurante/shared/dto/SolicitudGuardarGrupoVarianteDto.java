package com.restaurante.shared.dto;

/** Alta/edición de un grupo de variantes de un plato. Id nulo o cero en alta. */
public record SolicitudGuardarGrupoVarianteDto(
        Integer id,
        int idPlato,
        String nombre,
        GrupoVarianteDto.Seleccion seleccion,
        int orden,
        boolean activo
) {
}
