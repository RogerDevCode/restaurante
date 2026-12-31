package com.restaurante.shared.dto;

/**
 * Solicitud para conmutar el switch global de tasa de cambio entre Tasa 1 (principal) y Tasa 2 (secundaria).
 */
public record SolicitudCambiarModoTasaDto(boolean activarTasaSecundaria) {
}
