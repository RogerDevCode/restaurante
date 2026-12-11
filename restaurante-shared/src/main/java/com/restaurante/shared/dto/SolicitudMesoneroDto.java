package com.restaurante.shared.dto;

/** Solicitud de registro o modificación de un mesonero. */
public record SolicitudMesoneroDto(
        String nombreCompleto,
        String cedula,
        String telefono,
        boolean activo
) {
    public SolicitudMesoneroDto {
        nombreCompleto = nombreCompleto != null ? nombreCompleto.trim() : "";
        cedula = cedula != null ? cedula.trim() : "";
        telefono = telefono != null ? telefono.trim() : "";
    }
}
