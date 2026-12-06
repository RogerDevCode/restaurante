package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Solicitud auditada para liberar una cuenta pendiente por fuga, con control optimista de versión. */
public record SolicitudAnularFugaDto(int versionEsperada, String motivo) {
    public SolicitudAnularFugaDto {
        if (versionEsperada <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada debe ser positiva.");
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.isBlank() || motivo.length() > 255) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo debe contener entre 1 y 255 caracteres.");
        }
    }
}
