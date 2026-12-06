package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Resumen consolidado del Libro de Ventas para Forma 30 IVA e IGTF. */
public record ResumenFiscalVentasDto(
        int totalOperaciones,
        int totalFacturasEmitidas,
        int totalFacturasAnuladas,
        BigDecimal totalVentasExentasBs,
        BigDecimal totalBaseImponibleGeneralBs,
        BigDecimal totalDebitoFiscalGeneralBs,
        BigDecimal totalBaseImponibleReducidaBs,
        BigDecimal totalDebitoFiscalReducidoBs,
        BigDecimal totalBaseImponibleAdicionalBs,
        BigDecimal totalDebitoFiscalAdicionalBs,
        BigDecimal totalVentasConIvaBs,
        BigDecimal totalIvaRetenidoBs,
        BigDecimal totalIgtfPercibidoBs
) {
    public ResumenFiscalVentasDto {
        totalVentasExentasBs = monto(totalVentasExentasBs);
        totalBaseImponibleGeneralBs = monto(totalBaseImponibleGeneralBs);
        totalDebitoFiscalGeneralBs = monto(totalDebitoFiscalGeneralBs);
        totalBaseImponibleReducidaBs = monto(totalBaseImponibleReducidaBs);
        totalDebitoFiscalReducidoBs = monto(totalDebitoFiscalReducidoBs);
        totalBaseImponibleAdicionalBs = monto(totalBaseImponibleAdicionalBs);
        totalDebitoFiscalAdicionalBs = monto(totalDebitoFiscalAdicionalBs);
        totalVentasConIvaBs = monto(totalVentasConIvaBs);
        totalIvaRetenidoBs = monto(totalIvaRetenidoBs);
        totalIgtfPercibidoBs = monto(totalIgtfPercibidoBs);
    }

    private static BigDecimal monto(BigDecimal v) {
        return (v != null ? v : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
