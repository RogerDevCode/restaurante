package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Línea y cantidad puntual a transferir hacia otra cuenta pendiente. */
public record ItemTransferenciaDto(int idDetalle, int cantidad) {
    public ItemTransferenciaDto {
        if (idDetalle <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del detalle debe ser positivo.");
        }
        if (cantidad <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La cantidad a transferir debe ser mayor que cero.");
        }
    }
}
