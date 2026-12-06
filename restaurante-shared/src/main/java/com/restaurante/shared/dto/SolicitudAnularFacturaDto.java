package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Anulación fiscal asistida: versión optimista, motivo y contra-asiento generados por el backend. */
public record SolicitudAnularFacturaDto(int versionEsperada, String motivo) {
    public SolicitudAnularFacturaDto {
        if (versionEsperada <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                "La versión esperada debe ser positiva para anular la factura.");
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.isBlank() || motivo.length() > 500) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                "El motivo de anulación debe contener entre 1 y 500 caracteres.");
    }
}
