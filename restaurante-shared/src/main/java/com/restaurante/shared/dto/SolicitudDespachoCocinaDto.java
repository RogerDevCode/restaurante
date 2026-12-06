package com.restaurante.shared.dto;

/** Solicitud de despacho o marcado de ítem/comanda desde la pantalla de cocina (KDS). */
public record SolicitudDespachoCocinaDto(
        String accion,
        int idPedido,
        int idDetalle
) {
    public SolicitudDespachoCocinaDto {
        accion = accion != null ? accion.trim().toUpperCase(java.util.Locale.ROOT) : "";
    }
}
