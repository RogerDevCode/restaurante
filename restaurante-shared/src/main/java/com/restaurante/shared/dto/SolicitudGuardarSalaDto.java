package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.ReglasCatalogo;

/** Solicitud para crear o actualizar una sala o barra. */
public record SolicitudGuardarSalaDto(
        String nombre,
        int mesas,
        String tipo
) {
    public SolicitudGuardarSalaDto {
        nombre = ReglasCatalogo.validarNombreSala(nombre);
        mesas = ReglasCatalogo.validarMesasSala(mesas);
        tipo = ReglasCatalogo.normalizarTipoSala(tipo);
    }
}
