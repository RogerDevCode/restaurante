package com.restaurante.shared.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Snapshot de una comanda enviada a cocina, con sus movimientos. */
public record ComandaEnviadaDto(
        int numeroMarcha,
        String tipo,
        LocalDateTime creadoEn,
        List<MovimientoComandaDto> movimientos
) {
    public ComandaEnviadaDto {
        movimientos = movimientos == null ? List.of() : List.copyOf(movimientos);
    }
}
