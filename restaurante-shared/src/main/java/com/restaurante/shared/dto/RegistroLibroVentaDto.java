package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Renglón reglamentario del Libro de Ventas Fiscal SENIAT (22 columnas). */
public record RegistroLibroVentaDto(
        int numOperacion,
        String fechaOperacion,
        String clienteDocumento,
        String clienteNombre,
        String nroFactura,
        String nroControl,
        String nroNotaDebito,
        String nroNotaCredito,
        String facturaAfectada,
        String tipoTransaccion,
        BigDecimal totalVentasBs,
        BigDecimal ventasExentasBs,
        BigDecimal baseImponibleBs,
        BigDecimal alicuotaPorcentaje,
        BigDecimal ivaBs,
        BigDecimal baseImponibleReducidaBs,
        BigDecimal alicuotaReducidaPorcentaje,
        BigDecimal ivaReducidoBs,
        BigDecimal baseImponibleAdicionalBs,
        BigDecimal alicuotaAdicionalPorcentaje,
        BigDecimal ivaAdicionalBs,
        BigDecimal ivaRetenidoBs,
        String nroComprobanteRetencion,
        BigDecimal igtfPercibidoBs
) {
    public RegistroLibroVentaDto {
        fechaOperacion = fechaOperacion != null ? fechaOperacion.trim() : "";
        clienteDocumento = normalizarTexto(clienteDocumento, "V-00000000");
        clienteNombre = normalizarTexto(clienteNombre, "Consumidor Final");
        nroFactura = normalizarTexto(nroFactura, "00000000");
        nroControl = normalizarTexto(nroControl, "");
        nroNotaDebito = normalizarTexto(nroNotaDebito, "");
        nroNotaCredito = normalizarTexto(nroNotaCredito, "");
        facturaAfectada = normalizarTexto(facturaAfectada, "");
        tipoTransaccion = normalizarTexto(tipoTransaccion, "01-REG");
        nroComprobanteRetencion = normalizarTexto(nroComprobanteRetencion, "");
        totalVentasBs = monto(totalVentasBs);
        ventasExentasBs = monto(ventasExentasBs);
        baseImponibleBs = monto(baseImponibleBs);
        alicuotaPorcentaje = monto(alicuotaPorcentaje != null ? alicuotaPorcentaje : new BigDecimal("16.00"));
        ivaBs = monto(ivaBs);
        baseImponibleReducidaBs = monto(baseImponibleReducidaBs);
        alicuotaReducidaPorcentaje = monto(alicuotaReducidaPorcentaje);
        ivaReducidoBs = monto(ivaReducidoBs);
        baseImponibleAdicionalBs = monto(baseImponibleAdicionalBs);
        alicuotaAdicionalPorcentaje = monto(alicuotaAdicionalPorcentaje);
        ivaAdicionalBs = monto(ivaAdicionalBs);
        ivaRetenidoBs = monto(ivaRetenidoBs);
        igtfPercibidoBs = monto(igtfPercibidoBs);
    }

    private static String normalizarTexto(String v, String defecto) {
        return (v != null && !v.isBlank()) ? v.trim() : defecto;
    }

    private static BigDecimal monto(BigDecimal v) {
        return (v != null ? v : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
