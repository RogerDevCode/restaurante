package com.restaurante.shared.dto;

/**
 * Solicitud para registrar un evento en {@code auditoria_pedidos} desde un cliente remoto
 * (p. ej. reimpresión de factura o comanda).
 */
public record SolicitudRegistrarAuditoriaPedidoDto(
        int idPedido,
        String accion,
        String motivo,
        String usuario
) {
}
