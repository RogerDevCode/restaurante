package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** Snapshot de ventas, efectivo esperado, pagos y tributos de una jornada. */
public record ArqueoCajaDto(LocalDate fechaJornada,BigDecimal tasaCambio,BigDecimal ventasUsd,BigDecimal ventasBs,
        BigDecimal efectivoEsperadoBs,BigDecimal efectivoEsperadoUsd,BigDecimal igtfUsd,BigDecimal igtfBs,
        List<DetallePagoArqueoDto> pagos) {
    public ArqueoCajaDto {
        if(fechaJornada==null) throw validar("La fecha del arqueo es obligatoria.");
        tasaCambio=positivo(tasaCambio,"La tasa del arqueo debe ser positiva.");
        ventasUsd=dinero(ventasUsd);ventasBs=dinero(ventasBs);efectivoEsperadoBs=dinero(efectivoEsperadoBs);
        efectivoEsperadoUsd=dinero(efectivoEsperadoUsd);igtfUsd=dinero(igtfUsd);igtfBs=dinero(igtfBs);
        pagos=pagos==null?List.of():List.copyOf(pagos);
    }
    private static BigDecimal dinero(BigDecimal v){if(v==null||v.signum()<0||v.scale()>2)throw validar("Los importes del arqueo deben ser no negativos y tener hasta dos decimales.");return v.setScale(2,RoundingMode.UNNECESSARY);}
    private static BigDecimal positivo(BigDecimal v,String m){if(v==null||v.signum()<=0||v.scale()>4)throw validar(m);return v.setScale(4,RoundingMode.UNNECESSARY);}
    private static ExcepcionApi validar(String m){return new ExcepcionApi(CodigoErrorApi.VALIDACION,m);}
}
