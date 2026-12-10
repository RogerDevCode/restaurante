package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;

import java.math.BigDecimal;

/** Solicitud para crear, modificar o recalcular el precio de un plato o producto inventariable. */
public record SolicitudGuardarPlatoDto(
        String nombre,
        String monedaBase,
        BigDecimal precio,
        String fecha,
        boolean aplicaIva,
        Boolean precioIncluyeIva,
        String idempotencyKey,
        boolean controlaStock,
        int stockActual,
        int stockMinimo
) {
    public SolicitudGuardarPlatoDto(
            String nombre,
            String monedaBase,
            BigDecimal precio,
            String fecha,
            boolean aplicaIva,
            Boolean precioIncluyeIva,
            String idempotencyKey
    ) {
        this(nombre, monedaBase, precio, fecha, aplicaIva, precioIncluyeIva, idempotencyKey, false, 0, 0);
    }

    public SolicitudGuardarPlatoDto {
        nombre = ReglasCatalogo.validarNombrePlato(nombre);
        monedaBase = CalculadoraMonetariaPedido.validarMoneda(monedaBase);
        precio = ReglasCatalogo.validarPrecioPrimarioPlato(precio);
        fecha = ReglasCatalogo.validarFechaMenu(fecha);
        precioIncluyeIva = ReglasCatalogo.normalizarPrecioIncluyeIva(aplicaIva, precioIncluyeIva);
        idempotencyKey = ReglasCatalogo.normalizarIdempotencyKey(idempotencyKey);
        if (stockMinimo < 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El stock mínimo no puede ser negativo.");
        }
        if (!controlaStock) {
            stockActual = 0;
            stockMinimo = 0;
        }
    }
}
