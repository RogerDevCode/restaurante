package com.restaurante.backend.informes;

import java.util.List;

/** Tabla genérica de un informe: título, encabezados, filas ya formateadas como texto y pie de totales. */
public record InformeTabla(
        String titulo,
        List<String> encabezados,
        List<List<String>> filas,
        List<String> pie
) {
    public InformeTabla {
        titulo = titulo == null || titulo.isBlank() ? "Informe" : titulo.trim();
        encabezados = encabezados == null ? List.of() : List.copyOf(encabezados);
        filas = filas == null ? List.of() : List.copyOf(filas);
        pie = pie == null ? List.of() : List.copyOf(pie);
    }
}
