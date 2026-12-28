package com.restaurante.shared.dto;

/** Resumen legible de un ítem transferido entre mesas (para auditoría y ticket de aviso a cocina/barra). */
public record ItemTransferidoResumenDto(
        String nombre,
        int cantidad,
        String variantes,
        String comentario) {
    public ItemTransferidoResumenDto {
        nombre = nombre == null ? "" : nombre.trim();
        variantes = variantes == null ? "" : variantes.trim();
        comentario = comentario == null ? "" : comentario.trim();
    }
}
