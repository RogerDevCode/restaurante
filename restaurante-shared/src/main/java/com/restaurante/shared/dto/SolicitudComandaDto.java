package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.List;

/** Solicitud para añadir platos de catálogo a la cuenta pendiente de una mesa. */
public record SolicitudComandaDto(
        int idSala,
        int numeroMesa,
        List<ItemComandaDto> items,
        Integer versionEsperada,
        Boolean imprimirComanda,
        String tipoPedido
) {
    public SolicitudComandaDto(int idSala, int numeroMesa, List<ItemComandaDto> items) {
        this(idSala, numeroMesa, items, null, true, "MESA");
    }

    public SolicitudComandaDto(int idSala, int numeroMesa, List<ItemComandaDto> items, Integer versionEsperada) {
        this(idSala, numeroMesa, items, versionEsperada, true, "MESA");
    }

    public SolicitudComandaDto(int idSala, int numeroMesa, List<ItemComandaDto> items, Integer versionEsperada,
            Boolean imprimirComanda) {
        this(idSala, numeroMesa, items, versionEsperada, imprimirComanda, "MESA");
    }

    public SolicitudComandaDto {
        tipoPedido = tipoPedido == null ? "MESA" : tipoPedido.trim().toUpperCase(java.util.Locale.ROOT);
        if ("MESA".equals(tipoPedido) && (idSala <= 0 || numeroMesa <= 0)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa deben ser válidas para un pedido de mesa.");
        }
        if ("RAPIDO".equals(tipoPedido) && (idSala != 0 || numeroMesa != 0)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Un pedido rápido no debe incluir sala ni mesa.");
        }
        if (!"MESA".equals(tipoPedido) && !"RAPIDO".equals(tipoPedido)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El tipo de pedido debe ser MESA o RAPIDO.");
        }
        if (items == null || items.isEmpty() || items.size() > 100) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La comanda debe contener entre 1 y 100 líneas.");
        }
        if (versionEsperada != null && versionEsperada < 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La versión esperada no puede ser negativa.");
        }
        if (imprimirComanda == null) imprimirComanda = true;
        items = List.copyOf(items);
    }
}
