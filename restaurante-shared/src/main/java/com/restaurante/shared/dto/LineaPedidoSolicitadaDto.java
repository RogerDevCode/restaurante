package com.restaurante.shared.dto;

import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Línea solicitada al editar una cuenta; el precio siempre lo conserva o resuelve el backend. */
public record LineaPedidoSolicitadaDto(
        int idDetalle,
        Integer idPlato,
        int cantidad,
        String comentario
) {
    public LineaPedidoSolicitadaDto {
        if (idDetalle < 0 || (idDetalle == 0 && (idPlato == null || idPlato <= 0))
                || (idDetalle > 0 && idPlato != null)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La línea debe identificar un detalle existente o un plato nuevo.");
        }
        CalculadoraMonetariaPedido.validarCantidad(cantidad);
        comentario = comentario == null ? "" : comentario.replaceAll("<[^>]*>", "").trim();
        if (comentario.length() > 250) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La nota de preparación admite hasta 250 caracteres.");
        }
    }
}
