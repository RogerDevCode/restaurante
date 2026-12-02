package com.restaurante.shared.dto;

import java.time.Instant;
import java.util.Objects;

/** Respuesta emitida al iniciar sesión con token Bearer y perfil autorizado. */
public record RespuestaLoginDto(
        String token,
        Instant expiraEn,
        UsuarioSesionDto usuario
) {
    public RespuestaLoginDto {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token es obligatorio");
        }
        Objects.requireNonNull(expiraEn, "expiraEn es obligatorio");
        Objects.requireNonNull(usuario, "usuario es obligatorio");
    }
}
