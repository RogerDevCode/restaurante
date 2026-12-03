package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.List;

/** Actualización optimista de una cuenta abierta identificada por su versión actual. */
public record SolicitudActualizarPedidoDto(int versionEsperada, List<LineaPedidoSolicitadaDto> lineas) {
    public SolicitudActualizarPedidoDto {
        if (versionEsperada <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada del pedido debe ser positiva.");
        }
        if (lineas == null || lineas.isEmpty() || lineas.size() > 100) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido debe contener entre 1 y 100 líneas.");
        }
        lineas = List.copyOf(lineas);
    }
}
