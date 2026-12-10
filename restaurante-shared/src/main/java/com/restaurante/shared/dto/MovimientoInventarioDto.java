package com.restaurante.shared.dto;

/** Registro histórico de un movimiento de inventario (entrada, salida por comanda, reversión o ajuste). */
public record MovimientoInventarioDto(
        long id,
        int idPlato,
        String nombrePlato,
        String tipo,
        int cantidadDelta,
        int stockAnterior,
        int stockNuevo,
        Integer referenciaPedidoId,
        String motivo,
        String usuario,
        String creadoEn
) {
}
