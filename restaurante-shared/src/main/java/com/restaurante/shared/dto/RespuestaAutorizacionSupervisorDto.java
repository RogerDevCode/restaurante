package com.restaurante.shared.dto;

import java.time.Instant;

/** Respuesta con token firmado HMAC-SHA256 de un solo uso para una acción supervisada. */
public record RespuestaAutorizacionSupervisorDto(
        String tokenSupervisor,
        Instant expiraEn,
        int supervisorId,
        String supervisorNombre,
        String accion,
        int recursoId
) { }
