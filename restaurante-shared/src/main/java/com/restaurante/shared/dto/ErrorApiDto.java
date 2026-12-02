package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/** Representación estándar de error JSON devuelta por los endpoints de la API. */
public record ErrorApiDto(
        String codigo,
        String mensaje,
        String ruta,
        Instant timestamp,
        Map<String, String> detalles
) {
    public ErrorApiDto {
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("codigo es obligatorio");
        }
        if (mensaje == null || mensaje.isBlank()) {
            throw new IllegalArgumentException("mensaje es obligatorio");
        }
        Objects.requireNonNull(timestamp, "timestamp es obligatorio");
        detalles = detalles == null ? Map.of() : Map.copyOf(detalles);
    }

    public static ErrorApiDto of(
            CodigoErrorApi codigo,
            String mensaje,
            String ruta,
            Instant timestamp,
            Map<String, String> detalles
    ) {
        Objects.requireNonNull(codigo, "codigo es obligatorio");
        return new ErrorApiDto(codigo.name(), mensaje, ruta, timestamp, detalles);
    }
}
