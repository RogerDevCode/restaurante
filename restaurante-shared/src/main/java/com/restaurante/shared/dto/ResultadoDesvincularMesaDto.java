package com.restaurante.shared.dto;

/** Resultado de liberar manualmente una mesa secundaria unida físicamente a otra cuenta. */
public record ResultadoDesvincularMesaDto(
        int idSalaSecundaria,
        int numMesaSecundaria,
        int idPedidoPrincipal,
        boolean estabaVinculada) {
}
