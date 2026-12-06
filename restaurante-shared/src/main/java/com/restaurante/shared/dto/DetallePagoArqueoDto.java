package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Importe vendido por medio y moneda dentro del snapshot de arqueo. */
public record DetallePagoArqueoDto(String metodo,String moneda,BigDecimal monto) {
    public DetallePagoArqueoDto {
        if(metodo==null||metodo.isBlank()||moneda==null||(!moneda.trim().equalsIgnoreCase("USD")&&!moneda.trim().equalsIgnoreCase("VES"))||monto==null||monto.signum()<0||monto.scale()>2)
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"El desglose del arqueo tiene una línea inválida.");
        metodo=metodo.trim().toUpperCase(java.util.Locale.ROOT);moneda=moneda.trim().toUpperCase(java.util.Locale.ROOT);monto=monto.setScale(2,RoundingMode.UNNECESSARY);
    }
}
