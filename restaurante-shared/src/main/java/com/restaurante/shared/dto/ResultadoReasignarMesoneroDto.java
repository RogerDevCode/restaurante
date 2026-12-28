package com.restaurante.shared.dto;

/** Resultado de reasignar el mesonero responsable de una mesa pendiente. */
public record ResultadoReasignarMesoneroDto(
        int idPedido,
        int idSala,
        String nombreSala,
        int numeroMesa,
        Integer idMesoneroAnterior,
        String nombreMesoneroAnterior,
        int idMesoneroNuevo,
        String nombreMesoneroNuevo,
        int nuevaVersion,
        String motivo) {

    public ResultadoReasignarMesoneroDto {
        nombreSala = nombreSala == null ? "" : nombreSala.trim();
        nombreMesoneroAnterior = nombreMesoneroAnterior == null ? "" : nombreMesoneroAnterior.trim();
        nombreMesoneroNuevo = nombreMesoneroNuevo == null ? "" : nombreMesoneroNuevo.trim();
        motivo = motivo == null ? "" : motivo.trim();
    }
}
