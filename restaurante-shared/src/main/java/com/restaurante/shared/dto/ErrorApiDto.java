package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;

import java.time.Instant;
import java.util.LinkedHashMap;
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
        ruta = (ruta == null) ? "" : ruta;
        detalles = sanearDetalles(detalles);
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

    private static Map<String, String> sanearDetalles(Map<String, String> origen) {
        if (origen == null || origen.isEmpty()) {
            return Map.of();
        }
        Map<String, String> limpios = new LinkedHashMap<>();
        origen.forEach((k, v) -> {
            if (k != null && !k.isBlank() && v != null) {
                limpios.put(k, v);
            }
        });
        return Map.copyOf(limpios);
    }
}
