package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Solicitud para dividir una cuenta pendiente separando ítems seleccionados hacia una
 * cuenta independiente (idSalaDestino/numeroMesaDestino nulos) o hacia una mesa libre.
 */
public record SolicitudDividirCuentaDto(
        int versionEsperada,
        List<ItemTransferenciaDto> items,
        Integer idSalaDestino,
        Integer numeroMesaDestino,
        String motivo) {

    public SolicitudDividirCuentaDto {
        if (versionEsperada <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada debe ser positiva.");
        }
        if (items == null || items.isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe seleccionar al menos un ítem para separar.");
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
        boolean tieneSala = idSalaDestino != null;
        boolean tieneMesa = numeroMesaDestino != null;
        if (tieneSala != tieneMesa) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Debe especificar tanto sala como número de mesa destino, o dejar ambos vacíos para cuenta independiente.");
        }
        if (tieneSala && (idSalaDestino <= 0 || numeroMesaDestino <= 0)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa destino deben ser positivas.");
        }
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.length() > 200) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo no puede superar los 200 caracteres.");
        }
    }

    public boolean esDestinoMesaLibre() {
        return idSalaDestino != null && numeroMesaDestino != null;
    }
}
