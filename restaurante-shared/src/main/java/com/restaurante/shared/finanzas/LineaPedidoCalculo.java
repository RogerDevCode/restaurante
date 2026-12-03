package com.restaurante.shared.finanzas;

import java.math.BigDecimal;

/** Datos mínimos inmutables de una línea de pedido requeridos para el cálculo monetario. */
public record LineaPedidoCalculo(
        BigDecimal precioBase,
        int cantidad,
        String monedaBase,
        Boolean aplicaIva,
        Boolean precioIncluyeIva,
        BigDecimal ivaPorcentaje
) {
}
