package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Solicitud para reasignar platos y desactivar atómicamente una categoría origen. */
public record SolicitudReasignarCategoriaDto(int idDestino) {
    public SolicitudReasignarCategoriaDto {
        if (idDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Selecciona una categoría destino válida.");
        }
    }
}
