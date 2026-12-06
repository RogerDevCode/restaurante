package com.restaurante.shared.dto;

import java.util.List;

/** Comanda activa en el tablero de cocina (KDS). */
public record ComandaCocinaDto(
        int idPedido,
        int numMesa,
        String tipoPedido,
        String sala,
        String mesonero,
        long minutos,
        String urgencia,
        boolean despachada,
        List<ItemCocinaDto> items
) {
    public ComandaCocinaDto {
        tipoPedido = tipoPedido != null ? tipoPedido.trim() : "MESA";
        sala = sala != null ? sala.trim() : "Principal";
        mesonero = mesonero != null ? mesonero.trim() : "Caja";
        urgencia = urgencia != null ? urgencia.trim() : "NORMAL";
        items = items != null ? List.copyOf(items) : List.of();
    }
}
