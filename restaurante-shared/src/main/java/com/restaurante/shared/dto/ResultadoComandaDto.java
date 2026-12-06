package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Acuse estable e idempotente de una comanda aceptada por el backend. */
public record ResultadoComandaDto(
        int idPedido,
        int idSala,
        int numeroMesa,
        int itemsRecibidos,
        long idMarcha,
        int secuenciaMarcha,
        int versionPedido,
        boolean repetida,
        ComandaDto comanda
) {
    public ResultadoComandaDto(int idPedido, int idSala, int numeroMesa, int itemsRecibidos,
            long idMarcha, int secuenciaMarcha, boolean repetida) {
        this(idPedido, idSala, numeroMesa, itemsRecibidos, idMarcha, secuenciaMarcha, 1, repetida, null);
    }

    public ResultadoComandaDto(int idPedido, int idSala, int numeroMesa, int itemsRecibidos,
            long idMarcha, int secuenciaMarcha, int versionPedido, boolean repetida) {
        this(idPedido, idSala, numeroMesa, itemsRecibidos, idMarcha, secuenciaMarcha, versionPedido, repetida, null);
    }

    public ResultadoComandaDto {
        boolean mesaValida = (idSala > 0 && numeroMesa > 0) || (idSala == 0 && numeroMesa == 0);
        if (idPedido <= 0 || !mesaValida || itemsRecibidos <= 0
                || idMarcha <= 0 || secuenciaMarcha <= 0 || versionPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El resultado de comanda está incompleto.");
        }
    }
}
