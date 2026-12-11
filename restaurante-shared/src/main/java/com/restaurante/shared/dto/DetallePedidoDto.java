package com.restaurante.shared.dto;

import java.math.BigDecimal;

/** Snapshot inmutable de una línea de pedido, incluido su tratamiento de IVA. */
public record DetallePedidoDto(
        int id,
        Integer idPlato,
        String nombre,
        BigDecimal precio,
        int cantidad,
        String comentario,
        String monedaBase,
        Boolean aplicaIva,
        Boolean precioIncluyeIva,
        BigDecimal ivaPorcentaje,
        boolean precioCongelado,
        String variantes
) {
    public DetallePedidoDto(
            int id, Integer idPlato, String nombre, BigDecimal precio, int cantidad, String comentario,
            String monedaBase, Boolean aplicaIva, Boolean precioIncluyeIva, BigDecimal ivaPorcentaje,
            boolean precioCongelado
    ) {
        this(id, idPlato, nombre, precio, cantidad, comentario, monedaBase, aplicaIva,
                precioIncluyeIva, ivaPorcentaje, precioCongelado, "");
    }

    public DetallePedidoDto {
        variantes = variantes == null ? "" : variantes;
    }
}
