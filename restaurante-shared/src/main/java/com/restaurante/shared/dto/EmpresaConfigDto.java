package com.restaurante.shared.dto;

import java.math.BigDecimal;

/** Datos de empresa, fiscales y operativos vigentes devueltos por {@code GET /api/v1/empresa}. */
public record EmpresaConfigDto(
        int id,
        String rif,
        String nombre,
        String telefono,
        String direccion,
        String mensaje,
        BigDecimal tasaDolar,
        BigDecimal ivaPorcentaje,
        String logoPath,
        String clienteDefaultNombre,
        String clienteDefaultDocumento,
        int mesesRetencionPedidos,
        boolean imprimirLogoTicket,
        String impresoraTickets,
        String modoSalidaTickets,
        String modoAtencion
) {
}
