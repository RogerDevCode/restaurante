package com.restaurante.shared.dto;

/** Solicitud para asignar o limpiar el alias corto de grupo de una cuenta abierta. */
public record SolicitudAliasMesaDto(String alias) {
    public SolicitudAliasMesaDto {
        alias = alias == null ? "" : alias.trim();
    }
}
