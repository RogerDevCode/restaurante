package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Detalle de comprobante o factura anulada para el reporte de auditoría. */
public record TicketAnuladoReporteDto(
        int idPedido,
        String sala,
        int numMesa,
        String tipoPedido,
        String atendidoPor,
        String fechaEmision,
        long fechaAnulacionEpochMs,
        BigDecimal totalUsd,
        BigDecimal totalBs,
        BigDecimal tasaCambio,
        String clienteNombre,
        String clienteDocumento,
        String anuladoPor,
        String motivo,
        String accionAuditoria,
        boolean eraFacturaCobrada
) {
    public TicketAnuladoReporteDto {
        sala = (sala != null && !sala.isBlank()) ? sala.trim() : "General";
        tipoPedido = (tipoPedido != null && !tipoPedido.isBlank()) ? tipoPedido.trim().toUpperCase() : "MESA";
        atendidoPor = (atendidoPor != null && !atendidoPor.isBlank()) ? atendidoPor.trim() : "N/D";
        fechaEmision = fechaEmision != null ? fechaEmision : "—";
        totalUsd = (totalUsd != null ? totalUsd : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        totalBs = (totalBs != null ? totalBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        tasaCambio = (tasaCambio != null ? tasaCambio : BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP);
        clienteNombre = (clienteNombre != null && !clienteNombre.isBlank()) ? clienteNombre.trim() : "Consumidor Final";
        clienteDocumento = (clienteDocumento != null && !clienteDocumento.isBlank()) ? clienteDocumento.trim() : "V-00000000";
        anuladoPor = (anuladoPor != null && !anuladoPor.isBlank()) ? anuladoPor.trim() : "Sistema";
        motivo = (motivo != null && !motivo.isBlank()) ? motivo.trim() : "Sin justificación registrada";
        accionAuditoria = (accionAuditoria != null && !accionAuditoria.isBlank()) ? accionAuditoria.trim() : "ANULACION";
    }
}
