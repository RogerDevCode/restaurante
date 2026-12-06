package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Cierre de caja persistido; arqueo contiene la evidencia inmutable de la jornada. */
public record ResultadoCierreCajaDto(int idCierre,boolean repetida,String tipo,String usuarioEmisor,
        BigDecimal efectivoDeclaradoBs,BigDecimal efectivoDeclaradoUsd,BigDecimal diferenciaBs,
        BigDecimal diferenciaUsd,ArqueoCajaDto arqueo) {
    public ResultadoCierreCajaDto {
        if(idCierre<=0||tipo==null||usuarioEmisor==null||usuarioEmisor.isBlank()||arqueo==null)
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"El resultado del cierre está incompleto.");
        efectivoDeclaradoBs=dinero(efectivoDeclaradoBs);efectivoDeclaradoUsd=dinero(efectivoDeclaradoUsd);
        diferenciaBs=dinero(diferenciaBs);diferenciaUsd=dinero(diferenciaUsd);
    }
    private static BigDecimal dinero(BigDecimal v){if(v==null||v.scale()>2)throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"El resultado del cierre requiere importes a dos decimales.");return v.setScale(2,RoundingMode.UNNECESSARY);}
}
