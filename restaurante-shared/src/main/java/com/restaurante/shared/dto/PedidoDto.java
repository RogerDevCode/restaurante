package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** Cuenta de mesa consultada por Swing; version permite rechazar escrituras concurrentes. */
public record PedidoDto(
        int id,
        int idSala,
        int numeroMesa,
        String tipoPedido,
        String estado,
        int version,
        BigDecimal ivaPorcentaje,
        BigDecimal subtotal,
        BigDecimal ivaMonto,
        BigDecimal total,
        BigDecimal tasaCambio,
        BigDecimal subtotalBs,
        BigDecimal ivaBs,
        BigDecimal totalBs,
        String usuario,
        String fecha,
        List<DetallePedidoDto> detalles
) {
    public PedidoDto {
        if (id <= 0 || version <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido requiere identificador y versión positivos.");
        }
        Objects.requireNonNull(ivaPorcentaje, "ivaPorcentaje es obligatorio");
        Objects.requireNonNull(subtotal, "subtotal es obligatorio");
        Objects.requireNonNull(ivaMonto, "ivaMonto es obligatorio");
        Objects.requireNonNull(total, "total es obligatorio");
        Objects.requireNonNull(tasaCambio, "tasaCambio es obligatoria");
        Objects.requireNonNull(subtotalBs, "subtotalBs es obligatorio");
        Objects.requireNonNull(ivaBs, "ivaBs es obligatorio");
        Objects.requireNonNull(totalBs, "totalBs es obligatorio");
        detalles = detalles == null ? List.of() : List.copyOf(detalles);
    }
}
