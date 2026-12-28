package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.util.List;

/** Resultado de dividir una cuenta pendiente en una nueva cuenta independiente o en otra mesa libre. */
public record ResultadoDividirCuentaDto(
        int idPedidoOrigen,
        int idSalaOrigen,
        String nombreSalaOrigen,
        int numeroMesaOrigen,
        int nuevaVersionOrigen,
        BigDecimal nuevoTotalOrigenUsd,
        int idPedidoNuevo,
        String tipoPedidoNuevo,
        Integer idSalaDestino,
        String nombreSalaDestino,
        Integer numeroMesaDestino,
        BigDecimal totalNuevoUsd,
        BigDecimal totalNuevoBs,
        List<ItemTransferidoResumenDto> itemsSeparados,
        String motivo) {

    public ResultadoDividirCuentaDto {
        nombreSalaOrigen = nombreSalaOrigen == null ? "" : nombreSalaOrigen.trim();
        nuevoTotalOrigenUsd = nuevoTotalOrigenUsd == null ? BigDecimal.ZERO : nuevoTotalOrigenUsd;
        tipoPedidoNuevo = tipoPedidoNuevo == null ? "RAPIDO" : tipoPedidoNuevo.trim();
        nombreSalaDestino = nombreSalaDestino == null ? "" : nombreSalaDestino.trim();
        totalNuevoUsd = totalNuevoUsd == null ? BigDecimal.ZERO : totalNuevoUsd;
        totalNuevoBs = totalNuevoBs == null ? BigDecimal.ZERO : totalNuevoBs;
        itemsSeparados = itemsSeparados == null ? List.of() : List.copyOf(itemsSeparados);
        motivo = motivo == null ? "" : motivo.trim();
    }
}
