package com.restaurante.shared.dto;

/** Versión optimista de la cuenta abierta en una mesa; cero representa mesa libre. */
public record VersionPedidoMesaDto(int version) {
    public VersionPedidoMesaDto {
        if (version < 0) throw new IllegalArgumentException("La versión no puede ser negativa.");
    }
}
