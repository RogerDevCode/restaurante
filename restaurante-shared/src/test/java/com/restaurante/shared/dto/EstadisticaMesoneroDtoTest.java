package com.restaurante.shared.dto;

import com.restaurante.shared.informes.SanitizadorCsv;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EstadisticaMesoneroDtoTest {

    @Test
    void normalizaNombreMontosYCalculaTicketPromedioConEscala2() {
        ItemEstadisticaMesoneroDto dto = new ItemEstadisticaMesoneroDto(
                "  María López  ", true, 3, 1,
                new BigDecimal("100"), new BigDecimal("4000.126"), new BigDecimal("5.5"));

        assertThat(dto.nombre()).isEqualTo("María López");
        assertThat(dto.esMesoneroAsignado()).isTrue();
        assertThat(dto.pedidos()).isEqualTo(3);
        assertThat(dto.anuladas()).isEqualTo(1);
        assertThat(dto.totalUsd()).isEqualByComparingTo("100.00");
        assertThat(dto.totalUsd().scale()).isEqualTo(2);
        assertThat(dto.totalBs()).isEqualByComparingTo("4000.13");
        assertThat(dto.cortesiasUsd()).isEqualByComparingTo("5.50");
        assertThat(dto.ticketPromedioUsd()).isEqualByComparingTo("33.33");
    }

    @Test
    void manejaCeroPedidosNegativosYNombreVacioSinFallo() {
        ItemEstadisticaMesoneroDto dto = new ItemEstadisticaMesoneroDto(
                "   ", false, -2, -5, new BigDecimal("-10"), null, null);

        assertThat(dto.nombre()).isEqualTo("Sin Mesonero Asignado");
        assertThat(dto.pedidos()).isZero();
        assertThat(dto.anuladas()).isZero();
        assertThat(dto.totalUsd()).isEqualByComparingTo("0.00");
        assertThat(dto.totalBs()).isEqualByComparingTo("0.00");
        assertThat(dto.cortesiasUsd()).isEqualByComparingTo("0.00");
        assertThat(dto.ticketPromedioUsd()).isEqualByComparingTo("0.00");
    }

    @Test
    void calculaRangosDeTodosLosPeriodosIncluyendoBisiestoYHistorico() {
        LocalDate miercoles = LocalDate.of(2026, 3, 4);

        assertThat(PeriodoEstadisticaMesonero.HOY.rango(miercoles))
                .isEqualTo(new PeriodoEstadisticaMesonero.RangoFechas(miercoles, miercoles));
        assertThat(PeriodoEstadisticaMesonero.AYER.rango(miercoles))
                .isEqualTo(new PeriodoEstadisticaMesonero.RangoFechas(LocalDate.of(2026, 3, 3), LocalDate.of(2026, 3, 3)));
        assertThat(PeriodoEstadisticaMesonero.ESTA_SEMANA.rango(miercoles))
                .isEqualTo(new PeriodoEstadisticaMesonero.RangoFechas(LocalDate.of(2026, 3, 2), miercoles));
        assertThat(PeriodoEstadisticaMesonero.ULTIMOS_7_DIAS.rango(miercoles))
                .isEqualTo(new PeriodoEstadisticaMesonero.RangoFechas(LocalDate.of(2026, 2, 26), miercoles));
        assertThat(PeriodoEstadisticaMesonero.ESTE_MES.rango(miercoles))
                .isEqualTo(new PeriodoEstadisticaMesonero.RangoFechas(LocalDate.of(2026, 3, 1), miercoles));
        assertThat(PeriodoEstadisticaMesonero.ULTIMOS_30_DIAS.rango(miercoles))
                .isEqualTo(new PeriodoEstadisticaMesonero.RangoFechas(LocalDate.of(2026, 2, 3), miercoles));
        assertThat(PeriodoEstadisticaMesonero.ESTE_ANO.rango(miercoles))
                .isEqualTo(new PeriodoEstadisticaMesonero.RangoFechas(LocalDate.of(2026, 1, 1), miercoles));

        var hist = PeriodoEstadisticaMesonero.HISTORICO.rango(miercoles);
        assertThat(hist.esHistorico()).isTrue();
        assertThat(hist.desde()).isNull();
        assertThat(hist.hasta()).isNull();

        assertThatThrownBy(() -> new PeriodoEstadisticaMesonero.RangoFechas(miercoles, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PeriodoEstadisticaMesonero.RangoFechas(miercoles, miercoles.minusDays(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sanitizadorCsvNeutralizaFormulasEspaciosPipeYSaltos() {
        assertThat(SanitizadorCsv.escapeCelda("=CMD|' /C calc'!A0")).startsWith("'=");
        assertThat(SanitizadorCsv.escapeCelda("+1+1")).isEqualTo("'+1+1");
        assertThat(SanitizadorCsv.escapeCelda("-2*3")).isEqualTo("'-2*3");
        assertThat(SanitizadorCsv.escapeCelda("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(SanitizadorCsv.escapeCelda("|calc")).isEqualTo("'|calc");
        assertThat(SanitizadorCsv.escapeCelda("\t=oculto")).isEqualTo("'\t=oculto");
        assertThat(SanitizadorCsv.escapeCelda("  =1+1")).isEqualTo("'  =1+1");
        assertThat(SanitizadorCsv.escapeCelda("Ana; \"VIP\"")).isEqualTo("\"Ana; \"\"VIP\"\"\"");
        assertThat(SanitizadorCsv.linea(List.of("Pedro", "10.00"))).isEqualTo("Pedro;10.00");
    }
}
