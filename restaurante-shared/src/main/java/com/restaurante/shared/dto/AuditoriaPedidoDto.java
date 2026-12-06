package com.restaurante.shared.dto;

/** Registro de auditoría de modificaciones/anulaciones sobre un pedido. */
public record AuditoriaPedidoDto(
        int id,
        int idPedido,
        String accion,
        String usuario,
        String motivo,
        String detalle,
        String fecha
) {
    public AuditoriaPedidoDto {
        accion = accion != null ? accion.trim() : "";
        usuario = usuario != null ? usuario.trim() : "";
        motivo = motivo != null ? motivo.trim() : "";
        detalle = detalle != null ? detalle.trim() : "";
        fecha = fecha != null ? fecha.trim() : "";
    }
}
