package com.restaurante.shared.dto;

/** Resultado de anexar una mesa libre físicamente a una cuenta abierta. */
public record ResultadoAnexarMesaLibreDto(
        int idPedidoPrincipal,
        int idSalaPrincipal,
        int numMesaPrincipal,
        int idSalaSecundaria,
        int numMesaSecundaria,
        String codigoSecundaria,
        boolean yaEstabaAnexada) {

    public ResultadoAnexarMesaLibreDto {
        codigoSecundaria = codigoSecundaria == null ? "" : codigoSecundaria.trim();
    }
}
