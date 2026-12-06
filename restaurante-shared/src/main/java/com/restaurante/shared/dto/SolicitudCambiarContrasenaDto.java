package com.restaurante.shared.dto;

/** Solicitud validada para cambiar la contraseña de un usuario. */
public record SolicitudCambiarContrasenaDto(
        String nuevaContrasena
) {
    public SolicitudCambiarContrasenaDto {
        if (nuevaContrasena == null || nuevaContrasena.trim().length() < SolicitudCrearUsuarioDto.LONGITUD_MINIMA_CONTRASENA) {
            throw new IllegalArgumentException(
                    "La contraseña debe tener al menos "
                            + SolicitudCrearUsuarioDto.LONGITUD_MINIMA_CONTRASENA + " caracteres.");
        }
    }
}
