package com.restaurante.shared.dto;

import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Línea solicitada al editar una cuenta; el precio siempre lo conserva o resuelve el backend. */
public record LineaPedidoSolicitadaDto(
        int idDetalle,
        Integer idPlato,
        int cantidad,
        String comentario,
        java.util.List<Integer> idsOpcionesVariantes,
        Boolean enviarACocina
) {
    public LineaPedidoSolicitadaDto(int idDetalle, Integer idPlato, int cantidad, String comentario) {
        this(idDetalle, idPlato, cantidad, comentario, java.util.List.of(), null);
    }

    public LineaPedidoSolicitadaDto(int idDetalle, Integer idPlato, int cantidad, String comentario, java.util.List<Integer> idsOpcionesVariantes) {
        this(idDetalle, idPlato, cantidad, comentario, idsOpcionesVariantes, null);
    }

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
        idsOpcionesVariantes = idsOpcionesVariantes == null ? java.util.List.of() : java.util.List.copyOf(idsOpcionesVariantes);
        if (idsOpcionesVariantes.stream().anyMatch(id -> id == null || id <= 0)
                || new java.util.HashSet<>(idsOpcionesVariantes).size() != idsOpcionesVariantes.size()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Las opciones de variantes de la línea no son válidas.");
        }
    }
}
