package com.restaurante.backend.eventos;

import java.time.Instant;
import java.util.Map;

/** Invalidación publicada tras un cambio confirmado; los clientes re-consultan el GET autoritativo. */
public record EventoActualizacion(
        long secuencia,
        String topico,
        Map<String, Object> cargaUtil,
        Instant marcaTemporal
) {
    public EventoActualizacion {
        if (secuencia <= 0) throw new IllegalArgumentException("La secuencia del evento debe ser positiva");
        if (topico == null || topico.isBlank()) throw new IllegalArgumentException("El tópico del evento es obligatorio");
        cargaUtil = cargaUtil == null ? Map.of() : Map.copyOf(cargaUtil);
        marcaTemporal = marcaTemporal == null ? Instant.now() : marcaTemporal;
    }
}
