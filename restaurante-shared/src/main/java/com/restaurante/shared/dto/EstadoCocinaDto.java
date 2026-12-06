package com.restaurante.shared.dto;

import java.util.List;

/** Respuesta del estado completo de la pantalla de cocina (KDS). */
public record EstadoCocinaDto(
        boolean ok,
        boolean habilitada,
        long timestamp,
        int totalActivas,
        List<ComandaCocinaDto> comandas
) {
    public EstadoCocinaDto {
        comandas = comandas != null ? List.copyOf(comandas) : List.of();
    }
}
