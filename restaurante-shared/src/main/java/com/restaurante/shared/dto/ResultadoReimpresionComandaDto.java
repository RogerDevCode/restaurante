package com.restaurante.shared.dto;

/** Resultado de reimprimir una comanda ya enviada a cocina (sin cambios en cuenta ni stock). */
public record ResultadoReimpresionComandaDto(
        int idPedido,
        int secuencia,
        boolean reimpresa
) {
}
