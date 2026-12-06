package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Factura o pedido asociado a un cliente o a las ventas recientes del día. */
public record FacturaClienteDto(
        int id,
        String fecha,
        String sala,
        int numMesa,
        boolean pedidoRapido,
        BigDecimal totalUsd,
        BigDecimal totalBs,
        String usuario,
        String estado,
        String nroFactura,
        String nroControl,
        String monedaFactura
) {
    public FacturaClienteDto {
        fecha = fecha != null ? fecha.trim() : "";
        sala = sala != null ? sala.trim() : "";
        totalUsd = (totalUsd != null ? totalUsd : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        totalBs = (totalBs != null ? totalBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        usuario = usuario != null ? usuario.trim() : "";
        estado = estado != null ? estado.trim() : "";
        nroFactura = nroFactura != null ? nroFactura.trim() : "";
        nroControl = nroControl != null ? nroControl.trim() : "";
        monedaFactura = monedaFactura != null ? monedaFactura.trim() : "USD";
    }
}
