package com.restaurante.shared.dto;

/** Detalle completo de un mesonero para configuración administrativa. */
public record MesoneroDetalleDto(
        int id,
        String nombreCompleto,
        String cedula,
        String telefono,
        boolean activo
) {
    public MesoneroDetalleDto {
        nombreCompleto = nombreCompleto != null ? nombreCompleto.trim() : "";
        cedula = cedula != null ? cedula.trim() : "";
        telefono = telefono != null ? telefono.trim() : "";
    }
}
