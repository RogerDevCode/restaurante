package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Solicitud auditada para cambiar/reasignar el mesonero responsable de una mesa pendiente. */
public record SolicitudReasignarMesoneroDto(
        int idMesoneroDestino,
        int versionEsperada,
        String motivo) {

    public SolicitudReasignarMesoneroDto {
        if (idMesoneroDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El mesonero destino debe ser válido.");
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
