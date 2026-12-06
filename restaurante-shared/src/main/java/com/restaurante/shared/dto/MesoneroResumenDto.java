package com.restaurante.shared.dto;

/** Resumen de mesonero activo para la PWA de comandas y el servidor unificado. */
public record MesoneroResumenDto(
        int id,
        String cedula,
        String nombre,
        boolean activo
) {
    public MesoneroResumenDto {
        cedula = cedula != null ? cedula.trim() : "";
        nombre = nombre != null ? nombre.trim() : "";
    }
}
