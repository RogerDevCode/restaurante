package com.restaurante.shared.dto;

/** Resultado de la creación remota de un respaldo SQL consistente y firmado. */
public record RespaldoCreadoDto(
        boolean ok,
        String nombreArchivo,
        long tamanoBytes,
        String ruta
) {
}
