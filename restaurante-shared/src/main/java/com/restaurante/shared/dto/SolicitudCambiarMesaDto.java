package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Solicitud auditada para trasladar una cuenta pendiente a otra mesa libre, con control optimista de versión. */
public record SolicitudCambiarMesaDto(
        int idSalaDestino,
        int numeroMesaDestino,
        int versionEsperada,
        String motivo) {

    public SolicitudCambiarMesaDto {
        if (idSalaDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala destino debe ser válida.");
        }
        if (numeroMesaDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El número de mesa destino debe ser positivo.");
        }
        if (versionEsperada <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada debe ser positiva.");
        }
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.length() > 200) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo no puede superar los 200 caracteres.");
        }
    }
}
