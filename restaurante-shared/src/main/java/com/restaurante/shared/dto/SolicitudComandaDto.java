package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.List;

/** Solicitud para añadir platos de catálogo a la cuenta pendiente de una mesa. */
public record SolicitudComandaDto(
        int idSala,
        int numeroMesa,
        List<ItemComandaDto> items,
        Integer versionEsperada
) {
    public SolicitudComandaDto(int idSala, int numeroMesa, List<ItemComandaDto> items) {
        this(idSala, numeroMesa, items, null);
    }

    public SolicitudComandaDto {
        if (idSala <= 0 || numeroMesa <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa deben ser válidas.");
        }
        if (items == null || items.isEmpty() || items.size() > 100) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La comanda debe contener entre 1 y 100 líneas.");
        }
        if (versionEsperada != null && versionEsperada < 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada no puede ser negativa.");
        }
        items = List.copyOf(items);
    }
}
