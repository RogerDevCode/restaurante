package com.restaurante.shared.dto;

import java.util.List;

/** Indicaciones rápidas de cocina configurables, una por elemento. */
public record IndicacionesCocinaDto(List<String> indicaciones) {
    public IndicacionesCocinaDto {
        indicaciones = indicaciones != null ? List.copyOf(indicaciones) : List.of();
    }
}
