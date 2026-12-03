package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.ReglasCatalogo;

/** Solicitud para marcar o desmarcar un plato como favorito por su nombre normalizado. */
public record SolicitudFavoritoDto(
        String nombrePlato,
        boolean favorito
) {
    public SolicitudFavoritoDto {
        nombrePlato = ReglasCatalogo.validarNombrePlato(nombrePlato);
    }
}
