package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Solicitud auditada para transferir ítems seleccionados de una cuenta pendiente a otra. */
public record SolicitudTransferirItemsDto(
        int idPedidoDestino,
        int versionEsperadaOrigen,
        int versionEsperadaDestino,
        List<ItemTransferenciaDto> items,
        String motivo) {

    public SolicitudTransferirItemsDto {
        if (idPedidoDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido destino debe ser válido.");
        }
        if (versionEsperadaOrigen <= 0 || versionEsperadaDestino <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Las versiones esperadas deben ser positivas.");
        }
        if (items == null || items.isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe seleccionar al menos un ítem para transferir.");
        }
        Set<Integer> idsVistos = new HashSet<>();
        for (ItemTransferenciaDto item : items) {
            if (item == null) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La lista de ítems contiene un elemento nulo.");
            }
            if (!idsVistos.add(item.idDetalle())) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "El detalle #" + item.idDetalle() + " está repetido en la solicitud.");
            }
        }
        items = List.copyOf(items);
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.length() > 200) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo no puede superar los 200 caracteres.");
        }
    }
}
