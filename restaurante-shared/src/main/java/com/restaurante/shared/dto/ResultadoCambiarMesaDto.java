package com.restaurante.shared.dto;

import java.util.List;

/** Resultado de trasladar una cuenta pendiente a otra mesa libre, incluyendo metadatos para aviso a cocina/barra. */
public record ResultadoCambiarMesaDto(
        int idPedido,
        int idSalaOrigen,
        String nombreSalaOrigen,
        int numeroMesaOrigen,
        int idSalaDestino,
        String nombreSalaDestino,
        int numeroMesaDestino,
        int nuevaVersion,
        String nombreMesonero,
        String motivo,
        boolean tieneComandasEnviadas,
        List<String> destinosCocinaAfectados) {

    public ResultadoCambiarMesaDto {
        nombreSalaOrigen = nombreSalaOrigen == null ? "" : nombreSalaOrigen.trim();
        nombreSalaDestino = nombreSalaDestino == null ? "" : nombreSalaDestino.trim();
        nombreMesonero = nombreMesonero == null ? "" : nombreMesonero.trim();
        motivo = motivo == null ? "" : motivo.trim();
        destinosCocinaAfectados = destinosCocinaAfectados == null
                ? List.of()
                : List.copyOf(destinosCocinaAfectados);
    }
}
