package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Plato solicitado por una mesa; el servidor obtiene precio y fiscalidad del catálogo. */
public record ItemComandaDto(
        int idPlato,
        int cantidad,
        String comentario
) {
    public ItemComandaDto {
        if (idPlato <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El plato de la comanda debe ser válido.");
        }
        if (cantidad < 1 || cantidad > 999) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La cantidad debe estar entre 1 y 999.");
        }
        comentario = comentario == null ? "" : comentario.replaceAll("<[^>]*>", "").trim();
        if (comentario.length() > 250) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La nota de preparación admite hasta 250 caracteres.");
        }
    }
}
