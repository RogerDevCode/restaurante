package com.restaurante.shared.dto;

import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;

/** Movimiento inmutable enviado a cocina, sin incluir información de cobro. */
public record MovimientoComandaDto(
        String accion,
        long id,
        String nombre,
        int cantidad,
        String comentario,
        Integer idPlato,
        String monedaBase,
        BigDecimal precio,
        Boolean aplicaIva,
        Boolean precioIncluyeIva,
        BigDecimal ivaPorcentaje,
        String variantes
) {
    public MovimientoComandaDto(
            String accion,
            long id,
            String nombre,
            int cantidad,
            String comentario,
            Integer idPlato,
            String monedaBase,
            BigDecimal precio,
            Boolean aplicaIva,
            Boolean precioIncluyeIva,
            BigDecimal ivaPorcentaje
    ) {
        this(accion, id, nombre, cantidad, comentario, idPlato, monedaBase, precio,
                aplicaIva, precioIncluyeIva, ivaPorcentaje, "");
    }

    public MovimientoComandaDto {
        if (!"PREPARAR".equals(accion) && !"RETIRAR".equals(accion)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La acción de comanda debe ser PREPARAR o RETIRAR.");
        }
        if (id <= 0 || nombre == null || nombre.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El movimiento requiere identificador y nombre de plato.");
        }
        CalculadoraMonetariaPedido.validarCantidad(cantidad);
        comentario = comentario == null ? "" : comentario;
        variantes = variantes == null ? "" : variantes;
    }
}
