package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.ReglasCatalogo;

/** Solicitud para registrar o modificar una categoría del menú. */
public record SolicitudGuardarCategoriaDto(
        String nombre,
        String color,
        int orden,
        boolean activo,
        /* Default de destino a cocina. Nullable a propósito: un JSON antiguo sin el campo
           normaliza a TRUE (nunca al false de un primitivo ausente). */
        Boolean vaACocina
) {
    public SolicitudGuardarCategoriaDto(String nombre, String color, int orden, boolean activo) {
        this(nombre, color, orden, activo, Boolean.TRUE);
    }

    public SolicitudGuardarCategoriaDto {
        nombre = ReglasCatalogo.validarNombreCategoria(nombre);
        color = ReglasCatalogo.validarColorCategoria(color);
        vaACocina = vaACocina == null || vaACocina;
    }
}
