package com.restaurante.shared.dto;

/** Preferencia de layout de columnas de una tabla Swing por usuario. */
public record PreferenciaTablaDto(
        String tablaClave,
        String layoutJson
) {
    public PreferenciaTablaDto {
        tablaClave = tablaClave != null ? tablaClave.trim() : "";
        layoutJson = layoutJson != null ? layoutJson.trim() : "";
    }
}
