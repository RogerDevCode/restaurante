package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;

import java.math.BigDecimal;

/** Solicitud para actualizar atómicamente la tasa oficial y recalcular pedidos abiertos pendientes. */
public record SolicitudActualizarTasaDto(
        BigDecimal tasaNueva,
        String idempotencyKey
) {
    private static final int MAX_IDEMPOTENCY_KEY = 100;

    public SolicitudActualizarTasaDto {
        tasaNueva = CalculadoraMonetariaPedido.validarTasa(tasaNueva);
        if (idempotencyKey != null) {
            idempotencyKey = idempotencyKey.trim();
            if (idempotencyKey.isEmpty()) {
                idempotencyKey = null;
            } else if (idempotencyKey.length() > MAX_IDEMPOTENCY_KEY) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "La clave de idempotencia no debe exceder 100 caracteres.");
            }
        }
    }
}
