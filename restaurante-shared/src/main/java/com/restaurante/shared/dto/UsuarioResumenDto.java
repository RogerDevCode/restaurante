package com.restaurante.shared.dto;

/** Resumen público de usuario del sistema (sin exponer hash de contraseña). */
public record UsuarioResumenDto(
        int id,
        String nombre,
        String correo,
        String rol,
        boolean activo
) {
    public UsuarioResumenDto {
        nombre = nombre != null ? nombre.trim() : "";
        correo = correo != null ? correo.trim() : "";
        rol = rol != null ? rol.trim() : "";
    }
}
