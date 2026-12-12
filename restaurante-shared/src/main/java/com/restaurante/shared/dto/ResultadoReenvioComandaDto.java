package com.restaurante.shared.dto;

/**
 * Resultado de reenviar una comanda a cocina: crea una marcha nueva con los ítems
 * preparables de la origen, sin tocar la cuenta ni el stock. Si la misma comanda
 * ya fue reenviada, {@code repetida} es true y no se crea ninguna marcha nueva.
 */
public record ResultadoReenvioComandaDto(
        int idPedido,
        int secuenciaOrigen,
        int secuenciaNueva,
        boolean repetida
) {
}
