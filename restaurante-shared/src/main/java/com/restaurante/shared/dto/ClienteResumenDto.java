package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Resumen de cliente y su acumulado de facturación. */
public record ClienteResumenDto(
        int id,
        String documento,
        String nombre,
        String telefono,
        String direccion,
        String creadoEn,
        int totalFacturas,
        BigDecimal totalGastadoDolares,
        BigDecimal totalGastadoBs
) {
    public ClienteResumenDto {
        documento = documento != null ? documento.trim() : "";
        nombre = nombre != null ? nombre.trim() : "";
        telefono = telefono != null ? telefono.trim() : "";
        direccion = direccion != null ? direccion.trim() : "";
        creadoEn = creadoEn != null ? creadoEn.trim() : "";
        totalGastadoDolares = (totalGastadoDolares != null ? totalGastadoDolares : BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        totalGastadoBs = (totalGastadoBs != null ? totalGastadoBs : BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
    }
}
