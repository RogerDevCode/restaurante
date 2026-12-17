package com.restaurante.shared.dto;

/** Ítem individual mostrado en la pantalla de cocina (KDS). */
public record ItemCocinaDto(
        int id,
        String nombre,
        int cantidad,
        String comentario,
        String variantes,
        boolean listo
) {
    public ItemCocinaDto {
        nombre = nombre != null ? nombre.trim() : "";
        comentario = comentario != null ? comentario : "";
        variantes = variantes != null ? variantes.trim() : "";
    }

    public ItemCocinaDto(int id, String nombre, int cantidad, String comentario, boolean listo) {
        this(id, nombre, cantidad, comentario, "", listo);
    }
}
