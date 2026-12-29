package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.List;

/** Estado completo solicitado al ajustar líneas de una cuenta pendiente. */
public record SolicitudAjustarComandaDto(
        int versionEsperada,
        String motivo,
        List<ItemComandaDto> items,
        Boolean imprimirComanda,
        Boolean imprimirEnCliente
) {
    public SolicitudAjustarComandaDto(int versionEsperada, String motivo, List<ItemComandaDto> items,
            Boolean imprimirComanda) {
        this(versionEsperada, motivo, items, imprimirComanda, false);
    }

    public SolicitudAjustarComandaDto {
        if (versionEsperada <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada debe ser positiva.");
        }
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.isBlank() || motivo.length() > 255) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo debe contener entre 1 y 255 caracteres.");
        }
        if (items == null || items.isEmpty() || items.size() > 100) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El ajuste debe conservar entre 1 y 100 líneas.");
        }
        if (imprimirComanda == null) imprimirComanda = true;
        if (imprimirEnCliente == null) imprimirEnCliente = false;
        items = List.copyOf(items);
    }
}
