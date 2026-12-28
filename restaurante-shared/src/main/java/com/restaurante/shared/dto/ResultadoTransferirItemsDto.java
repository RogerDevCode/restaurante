package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.util.List;

/** Resultado de transferir ítems seleccionados desde una cuenta pendiente (origen) hacia otra (destino). */
public record ResultadoTransferirItemsDto(
        int idPedidoOrigen,
        int idSalaOrigen,
        String nombreSalaOrigen,
        int numeroMesaOrigen,
        boolean origenCerradoPorVacio,
        int nuevaVersionOrigen,
        BigDecimal nuevoTotalOrigenUsd,
        int idPedidoDestino,
        int idSalaDestino,
        String nombreSalaDestino,
        int numeroMesaDestino,
        int nuevaVersionDestino,
        BigDecimal nuevoTotalDestinoUsd,
        BigDecimal nuevoTotalDestinoBs,
        List<ItemTransferidoResumenDto> itemsTransferidos,
        String nombreMesoneroDestino,
        String motivo,
        boolean tieneComandasEnviadas,
        List<String> destinosCocinaAfectados) {

    public ResultadoTransferirItemsDto {
        nombreSalaOrigen = nombreSalaOrigen == null ? "" : nombreSalaOrigen.trim();
        nombreSalaDestino = nombreSalaDestino == null ? "" : nombreSalaDestino.trim();
        nuevoTotalOrigenUsd = nuevoTotalOrigenUsd == null ? BigDecimal.ZERO : nuevoTotalOrigenUsd;
        nuevoTotalDestinoUsd = nuevoTotalDestinoUsd == null ? BigDecimal.ZERO : nuevoTotalDestinoUsd;
        nuevoTotalDestinoBs = nuevoTotalDestinoBs == null ? BigDecimal.ZERO : nuevoTotalDestinoBs;
        itemsTransferidos = itemsTransferidos == null ? List.of() : List.copyOf(itemsTransferidos);
        nombreMesoneroDestino = nombreMesoneroDestino == null ? "" : nombreMesoneroDestino.trim();
        motivo = motivo == null ? "" : motivo.trim();
        destinosCocinaAfectados = destinosCocinaAfectados == null ? List.of() : List.copyOf(destinosCocinaAfectados);
    }
}
