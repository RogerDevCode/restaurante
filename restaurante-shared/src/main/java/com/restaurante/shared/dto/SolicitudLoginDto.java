package com.restaurante.shared.dto;

/** Solicitud de inicio de sesión para caja Swing, tablet o futuro cliente web. */
public record SolicitudLoginDto(
        String identificador,
        String clave,
        String caja
) {
    public static final int MAX_LONGITUD_IDENTIFICADOR = 150;
    public static final int MAX_LONGITUD_CLAVE = 256;
    public static final int MAX_LONGITUD_CAJA = 64;

    public SolicitudLoginDto {
        if (identificador == null || identificador.isBlank()) {
            throw new IllegalArgumentException("identificador es obligatorio");
        }
        if (clave == null || clave.isEmpty()) {
            throw new IllegalArgumentException("clave es obligatorio");
        }
        if (clave.length() > MAX_LONGITUD_CLAVE) {
            throw new IllegalArgumentException("clave excede la longitud máxima permitida");
        }
        identificador = identificador.trim();
        if (identificador.length() > MAX_LONGITUD_IDENTIFICADOR) {
            throw new IllegalArgumentException("identificador excede la longitud máxima permitida");
        }
        caja = (caja == null || caja.isBlank()) ? "" : caja.trim();
        if (caja.length() > MAX_LONGITUD_CAJA) {
            throw new IllegalArgumentException("caja excede la longitud máxima permitida");
        }
    }
}
