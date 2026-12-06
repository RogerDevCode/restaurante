package com.restaurante.shared.dto;

import java.util.List;

/** Respuesta completa de consulta del Libro de Ventas SENIAT. */
public record LibroVentasDto(
        List<RegistroLibroVentaDto> registros,
        ResumenFiscalVentasDto resumen,
        List<Integer> saltosCorrelativo
) {
    public LibroVentasDto {
        registros = registros != null ? List.copyOf(registros) : List.of();
        saltosCorrelativo = saltosCorrelativo != null ? List.copyOf(saltosCorrelativo) : List.of();
    }
}
