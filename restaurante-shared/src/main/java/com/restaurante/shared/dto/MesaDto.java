package com.restaurante.shared.dto;

/** Representación de una mesa o puesto de barra devuelta por {@code /api/v1/mesas}. */
public record MesaDto(
        int idSala,
        String nombreSala,
        String prefijoSala,
        int numMesa,
        String codigoMesa,
        String tipoSala,
        boolean esBarra,
        boolean ocupada,
        Integer idPedidoPendiente,
        String mesoneroNombre
) {
}
