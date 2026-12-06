package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Nota de crédito fiscal preparada para impresión local después del contra-asiento. */
public record ResultadoAnulacionFacturaDto(int idPedido, int version, boolean repetida,
        String numeroNotaCredito, String numeroFactura, String fechaEmision, String motivo,
        BigDecimal totalRevertidoBs) {
    public ResultadoAnulacionFacturaDto {
        if (idPedido<=0 || version<=0 || texto(numeroNotaCredito) || texto(numeroFactura) || texto(fechaEmision) || texto(motivo)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"El payload de nota de crédito está incompleto.");
        }
        if (totalRevertidoBs==null || totalRevertidoBs.signum()<0 || totalRevertidoBs.scale()>2) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"El total revertido debe ser no negativo y tener hasta dos decimales.");
        }
        totalRevertidoBs=totalRevertidoBs.setScale(2,RoundingMode.UNNECESSARY);
    }
    private static boolean texto(String valor) { return valor==null || valor.isBlank(); }
}
