package com.restaurante.shared.dto;

import java.util.Objects;

/** Solicitud para subir el logo de la empresa al servidor backend en Base64. */
public record SolicitudSubirLogoDto(
        String nombreArchivo,
        String contenidoBase64
) {
    public SolicitudSubirLogoDto {
        nombreArchivo = Objects.requireNonNullElse(nombreArchivo, "").trim();
        contenidoBase64 = Objects.requireNonNullElse(contenidoBase64, "").trim();
    }
}
