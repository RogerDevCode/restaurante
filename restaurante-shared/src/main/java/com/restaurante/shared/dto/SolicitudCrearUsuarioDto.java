package com.restaurante.shared.dto;

import com.restaurante.shared.seguridad.CatalogoRolesPermisos;

/** Solicitud validada para registrar un nuevo usuario en el backend. */
public record SolicitudCrearUsuarioDto(
        String nombre,
        String correo,
        String pass,
        String rol
) {
    public static final int LONGITUD_MINIMA_CONTRASENA = 8;

    public SolicitudCrearUsuarioDto {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El nombre del usuario es obligatorio.");
        }
        if (correo == null || correo.isBlank()) {
            throw new IllegalArgumentException("El correo del usuario es obligatorio.");
        }
        if (pass == null || pass.trim().length() < LONGITUD_MINIMA_CONTRASENA) {
            throw new IllegalArgumentException(
                    "La contraseña debe tener al menos " + LONGITUD_MINIMA_CONTRASENA + " caracteres.");
        }
        if (!CatalogoRolesPermisos.esRolReconocido(rol)) {
            throw new IllegalArgumentException("Rol de usuario no reconocido.");
        }
        nombre = nombre.trim();
        correo = correo.trim().toLowerCase(java.util.Locale.ROOT);
        rol = rol.trim();
    }
}
