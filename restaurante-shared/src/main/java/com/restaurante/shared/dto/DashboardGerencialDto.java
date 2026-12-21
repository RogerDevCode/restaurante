package com.restaurante.shared.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Estadísticas consolidadas del dashboard gerencial. */
public record DashboardGerencialDto(
        BigDecimal ventasHoyDolares,
        BigDecimal ventasHoyBs,
        BigDecimal cortesiasHoyUsd,
        BigDecimal cortesiasHoyBs,
        int pedidosHoy,
        BigDecimal ventasHistoricasDolares,
        BigDecimal ventasHistoricasBs,
        BigDecimal cortesiasHistoricasUsd,
        BigDecimal cortesiasHistoricasBs,
        int pedidosHistoricos,
        int totalClientes,
        int mesasOcupadasActuales,
        List<ItemEstadisticaDto> topPlatos,
        List<ItemEstadisticaDto> topSalas,
        List<ItemEstadisticaDto> estadisticasMesoneros,
        List<ItemEstadisticaDto> pagosPorMetodoHoy
) {
    public DashboardGerencialDto {
        ventasHoyDolares = (ventasHoyDolares != null ? ventasHoyDolares : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        ventasHoyBs = (ventasHoyBs != null ? ventasHoyBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        cortesiasHoyUsd = (cortesiasHoyUsd != null ? cortesiasHoyUsd : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        cortesiasHoyBs = (cortesiasHoyBs != null ? cortesiasHoyBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        ventasHistoricasDolares = (ventasHistoricasDolares != null ? ventasHistoricasDolares : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        ventasHistoricasBs = (ventasHistoricasBs != null ? ventasHistoricasBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        cortesiasHistoricasUsd = (cortesiasHistoricasUsd != null ? cortesiasHistoricasUsd : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        cortesiasHistoricasBs = (cortesiasHistoricasBs != null ? cortesiasHistoricasBs : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        topPlatos = topPlatos != null ? List.copyOf(topPlatos) : List.of();
        topSalas = topSalas != null ? List.copyOf(topSalas) : List.of();
        estadisticasMesoneros = estadisticasMesoneros != null ? List.copyOf(estadisticasMesoneros) : List.of();
        pagosPorMetodoHoy = pagosPorMetodoHoy != null ? List.copyOf(pagosPorMetodoHoy) : List.of();
    }

    /** Constructor de compatibilidad para clientes y pruebas que aún no requieren el desglose de cortesías. */
    public DashboardGerencialDto(BigDecimal ventasHoyDolares, BigDecimal ventasHoyBs, int pedidosHoy,
                                 BigDecimal ventasHistoricasDolares, BigDecimal ventasHistoricasBs, int pedidosHistoricos,
                                 int totalClientes, int mesasOcupadasActuales, List<ItemEstadisticaDto> topPlatos,
                                 List<ItemEstadisticaDto> topSalas, List<ItemEstadisticaDto> estadisticasMesoneros,
                                 List<ItemEstadisticaDto> pagosPorMetodoHoy) {
        this(ventasHoyDolares, ventasHoyBs, BigDecimal.ZERO, BigDecimal.ZERO, pedidosHoy,
                ventasHistoricasDolares, ventasHistoricasBs, BigDecimal.ZERO, BigDecimal.ZERO, pedidosHistoricos,
                totalClientes, mesasOcupadasActuales, topPlatos, topSalas, estadisticasMesoneros, pagosPorMetodoHoy);
    }
}
