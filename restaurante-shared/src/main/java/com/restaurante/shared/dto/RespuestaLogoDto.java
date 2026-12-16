package com.restaurante.shared.dto;

/** Respuesta con la ruta del logo en el servidor y, opcionalmente, su contenido en Base64. */
public record RespuestaLogoDto(
        String logoPath,
        String contenidoBase64
) {
}
