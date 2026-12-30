package com.restaurante.shared.dto;

import java.time.Instant;
import java.util.Objects;

/** Estado de disponibilidad del servidor backend para monitoreo y clientes. */
public record RespuestaSaludDto(
        String estado,
        String servicio,
        String version,
        boolean baseDatosDisponible,
        Instant timestamp,
        Integer versionEsquemaBd,
        Integer versionEsquemaEsperada,
        String commitCompilacion
) {
    public RespuestaSaludDto(
            String estado,
            String servicio,
            String version,
            boolean baseDatosDisponible,
            Instant timestamp
    ) {
        this(estado, servicio, version, baseDatosDisponible, timestamp, null, null, null);
    }

    public RespuestaSaludDto(
            String estado,
            String servicio,
            String version,
            boolean baseDatosDisponible,
            Instant timestamp,
            Integer versionEsquemaBd
    ) {
        this(estado, servicio, version, baseDatosDisponible, timestamp, versionEsquemaBd, null, null);
    }

    public RespuestaSaludDto {
        if (estado == null || estado.isBlank()) {
            throw new IllegalArgumentException("estado es obligatorio");
        }
        if (servicio == null || servicio.isBlank()) {
            throw new IllegalArgumentException("servicio es obligatorio");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("version es obligatoria");
        }
        Objects.requireNonNull(timestamp, "timestamp es obligatorio");
    }
}
