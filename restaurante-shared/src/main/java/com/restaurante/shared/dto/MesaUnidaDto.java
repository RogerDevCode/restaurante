package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Vínculo físico entre una mesa secundaria ocupada y la cuenta principal a la que está unida. */
public record MesaUnidaDto(
        int idSalaSecundaria,
        int numMesaSecundaria,
        int idPedidoPrincipal,
        int idSalaPrincipal,
        int numMesaPrincipal) {

    public MesaUnidaDto {
        if (idSalaSecundaria <= 0 || numMesaSecundaria <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La mesa secundaria debe ser válida.");
        }
        if (idPedidoPrincipal <= 0 || idSalaPrincipal <= 0 || numMesaPrincipal <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La cuenta y mesa principal deben ser válidas.");
        }
    }
}
