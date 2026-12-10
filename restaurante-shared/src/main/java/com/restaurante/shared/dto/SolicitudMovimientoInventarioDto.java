package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.Locale;

/** Solicitud para registrar una entrada de inventario o ajuste manual de existencia. */
public record SolicitudMovimientoInventarioDto(
        int idPlato,
        String tipo,
        int cantidad,
        String motivo
) {
    public SolicitudMovimientoInventarioDto {
        if (idPlato <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El producto seleccionado es inválido.");
        }
        tipo = tipo == null ? "" : tipo.trim().toUpperCase(Locale.ROOT);
        if (!"ENTRADA".equals(tipo) && !"AJUSTE".equals(tipo)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El tipo de movimiento debe ser ENTRADA o AJUSTE.");
        }
        if ("ENTRADA".equals(tipo) && cantidad <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La cantidad de entrada debe ser mayor a cero.");
        }
        if ("AJUSTE".equals(tipo) && cantidad == 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El ajuste de inventario debe ser distinto de cero.");
        }
        motivo = motivo == null ? "" : motivo.trim();
        if ("AJUSTE".equals(tipo) && motivo.length() < 3) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe indicar un motivo de al menos 3 caracteres para el ajuste.");
        }
        if (motivo.length() > 255) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo admite hasta 255 caracteres.");
        }
    }
}
