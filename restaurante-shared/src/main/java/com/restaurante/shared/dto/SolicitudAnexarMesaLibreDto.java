package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Solicitud para anexar una mesa libre físicamente a una cuenta abierta (grupos grandes). */
public record SolicitudAnexarMesaLibreDto(
        int idSalaSecundaria,
        int numMesaSecundaria,
        String motivo) {

    public SolicitudAnexarMesaLibreDto {
        if (idSalaSecundaria <= 0 || numMesaSecundaria <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa a anexar deben ser válidas.");
        }
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.length() > 200) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo no puede superar los 200 caracteres.");
        }
    }
}
