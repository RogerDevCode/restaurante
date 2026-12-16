package com.restaurante.shared.dto;

/** Solicitud de registro o modificación de un mesonero. */
public record SolicitudMesoneroDto(
        String nombreCompleto,
        String cedula,
        String telefono,
        boolean activo,
        String pin
) {
    public SolicitudMesoneroDto(String nombreCompleto, String cedula, String telefono, boolean activo) {
        this(nombreCompleto, cedula, telefono, activo, null);
    }

    public SolicitudMesoneroDto {
        nombreCompleto = nombreCompleto != null ? nombreCompleto.trim() : "";
        cedula = cedula != null ? cedula.trim() : "";
        telefono = telefono != null ? telefono.trim() : "";
        pin = pin != null ? pin.trim() : "";
    }
}
