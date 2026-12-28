package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.util.List;

/** Resultado de unir/fusionar una cuenta pendiente (origen) dentro de otra (destino). */
public record ResultadoUnirMesasDto(
        int idPedidoOrigen,
        int idSalaOrigen,
        String nombreSalaOrigen,
        int numeroMesaOrigen,
        int idPedidoDestino,
        int idSalaDestino,
        String nombreSalaDestino,
        int numeroMesaDestino,
        int nuevaVersionDestino,
        int itemsTransferidos,
        BigDecimal nuevoTotalUsd,
        BigDecimal nuevoTotalBs,
        String nombreMesoneroDestino,
        String motivo,
        boolean tieneComandasEnviadas,
        List<String> destinosCocinaAfectados) {

    public ResultadoUnirMesasDto {
        nombreSalaOrigen = nombreSalaOrigen == null ? "" : nombreSalaOrigen.trim();
        nombreSalaDestino = nombreSalaDestino == null ? "" : nombreSalaDestino.trim();
        nuevoTotalUsd = nuevoTotalUsd == null ? BigDecimal.ZERO : nuevoTotalUsd;
        nuevoTotalBs = nuevoTotalBs == null ? BigDecimal.ZERO : nuevoTotalBs;
        nombreMesoneroDestino = nombreMesoneroDestino == null ? "" : nombreMesoneroDestino.trim();
        motivo = motivo == null ? "" : motivo.trim();
        destinosCocinaAfectados = destinosCocinaAfectados == null
                ? List.of()
                : List.copyOf(destinosCocinaAfectados);
    }
}
