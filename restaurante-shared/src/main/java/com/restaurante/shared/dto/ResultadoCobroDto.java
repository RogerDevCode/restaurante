package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

/** Resultado durable del cobro; repetida indica que Idempotency-Key ya había sido procesada. */
public record ResultadoCobroDto(int idPedido, int version, boolean repetida, FacturaFiscalDto factura) {
    public ResultadoCobroDto {
        if (idPedido <= 0 || version <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                "El resultado del cobro requiere pedido y versión positivos.");
        if (factura == null) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                "El resultado del cobro debe incluir los datos fiscales para impresión.");
    }
}
