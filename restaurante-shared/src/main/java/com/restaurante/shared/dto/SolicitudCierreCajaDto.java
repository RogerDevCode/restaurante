package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** Declaración de efectivo para el arqueo; el backend calcula esperados y persiste el Cierre Z. */
public record SolicitudCierreCajaDto(String tipo, LocalDate fechaJornada,
        BigDecimal efectivoDeclaradoBs, BigDecimal efectivoDeclaradoUsd) {
    public SolicitudCierreCajaDto {
        tipo = tipo == null ? "" : tipo.trim().toUpperCase(java.util.Locale.ROOT);
        if (!tipo.equals("PARCIAL") && !tipo.equals("TOTAL")) throw validar("El tipo de cierre debe ser PARCIAL o TOTAL.");
        if (fechaJornada == null) throw validar("La fecha de jornada es obligatoria.");
        efectivoDeclaradoBs = dinero(efectivoDeclaradoBs, "El efectivo declarado en Bs");
        efectivoDeclaradoUsd = dinero(efectivoDeclaradoUsd, "El efectivo declarado en USD");
    }

    private static BigDecimal dinero(BigDecimal valor, String nombre) {
        if (valor == null || valor.signum() < 0 || valor.scale() > 2) throw validar(nombre + " debe ser no negativo y tener hasta dos decimales.");
        return valor.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static ExcepcionApi validar(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
