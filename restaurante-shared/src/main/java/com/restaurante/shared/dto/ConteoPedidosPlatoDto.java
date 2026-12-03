package com.restaurante.shared.dto;

/** Conteo de cuentas pendientes abiertas que referencian a un plato del catálogo. */
public record ConteoPedidosPlatoDto(
        int idPlato,
        int pedidosAbiertos
) {
}
