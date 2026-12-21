package com.restaurante.shared.dto;

/** Operación CAS sobre el lease de cobro; valorNuevo null solicita liberación. */
public record SolicitudMutarBloqueoCobroDto(String valorEsperado, String valorNuevo) {
}
