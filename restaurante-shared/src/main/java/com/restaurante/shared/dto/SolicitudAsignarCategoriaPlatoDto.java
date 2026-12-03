package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.ReglasCatalogo;

/** Solicitud para asignar o quitar la categoría de un plato por nombre normalizado. */
public record SolicitudAsignarCategoriaPlatoDto(
        String nombrePlato,
        Integer idCategoria
) {
    public SolicitudAsignarCategoriaPlatoDto {
        nombrePlato = ReglasCatalogo.validarNombrePlato(nombrePlato);
        if (idCategoria != null && idCategoria <= 0) {
            idCategoria = null;
        }
    }
}
