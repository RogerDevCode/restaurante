package com.restaurante.shared.dto;

import java.time.Instant;
import java.util.Map;

/** Ajustes operativos clave-valor visibles para clientes junto con sus marcas de actualización. */
public record ConfiguracionOperativaDto(
        Map<String, String> valores,
        Map<String, Instant> actualizadoEn
) {
    public ConfiguracionOperativaDto {
        valores = valores != null ? Map.copyOf(valores) : Map.of();
        actualizadoEn = actualizadoEn != null ? Map.copyOf(actualizadoEn) : Map.of();
    }
}
