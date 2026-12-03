package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.ReglasCatalogo;

/** Solicitud para registrar o modificar una categoría del menú. */
public record SolicitudGuardarCategoriaDto(
        String nombre,
        String color,
        int orden,
        boolean activo
) {
    public SolicitudGuardarCategoriaDto {
        nombre = ReglasCatalogo.validarNombreCategoria(nombre);
        color = ReglasCatalogo.validarColorCategoria(color);
    }
}
