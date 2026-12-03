package com.restaurante.shared.dto;

/** Sala o barra física del restaurante devuelta por {@code /api/v1/salas}. */
public record SalaDto(
        int id,
        String nombre,
        int mesas,
        String tipo
) {
}
