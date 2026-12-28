package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Solicitud auditada para fusionar una cuenta pendiente (origen) dentro de otra cuenta pendiente (destino). */
public record SolicitudUnirMesasDto(
        int idPedidoDestino,
        int versionEsperadaOrigen,
        int versionEsperadaDestino,
        String motivo,
        boolean mantenerMesaOrigenOcupada) {

    public SolicitudUnirMesasDto(
            int idPedidoDestino,
            int versionEsperadaOrigen,
            int versionEsperadaDestino,
            String motivo) {
        this(idPedidoDestino, versionEsperadaOrigen, versionEsperadaDestino, motivo, false);
    }

    public SolicitudUnirMesasDto {
        if (idPedidoDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido destino debe ser válido.");
        }
        if (versionEsperadaOrigen <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada del pedido origen debe ser positiva.");
        }
        if (versionEsperadaDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada del pedido destino debe ser positiva.");
        }
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.length() > 200) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo no puede superar los 200 caracteres.");
        }
    }
}
