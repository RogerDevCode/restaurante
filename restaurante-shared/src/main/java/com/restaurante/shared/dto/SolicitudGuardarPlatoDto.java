package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;

import java.math.BigDecimal;

/** Solicitud para crear, modificar o recalcular el precio de un plato en catálogo y pedidos abiertos. */
public record SolicitudGuardarPlatoDto(
        String nombre,
        String monedaBase,
        BigDecimal precio,
        String fecha,
        boolean aplicaIva,
        Boolean precioIncluyeIva,
        String idempotencyKey
) {
    public SolicitudGuardarPlatoDto {
        nombre = ReglasCatalogo.validarNombrePlato(nombre);
        monedaBase = CalculadoraMonetariaPedido.validarMoneda(monedaBase);
        precio = ReglasCatalogo.validarPrecioPrimarioPlato(precio);
        fecha = ReglasCatalogo.validarFechaMenu(fecha);
        precioIncluyeIva = ReglasCatalogo.normalizarPrecioIncluyeIva(aplicaIva, precioIncluyeIva);
        idempotencyKey = ReglasCatalogo.normalizarIdempotencyKey(idempotencyKey);
    }
}
