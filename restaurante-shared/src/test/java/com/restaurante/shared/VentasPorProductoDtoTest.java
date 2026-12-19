package com.restaurante.shared;

import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.PeriodoConsultaVentas;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VentasPorProductoDtoTest {

    @Test
    void calculaRangosDePeriodoCorrectamenteIncluyendoDomingo() {
        LocalDate sabado = LocalDate.of(2026, 12, 19); // sábado
        assertThat(PeriodoConsultaVentas.HOY.rango(sabado))
                .isEqualTo(new PeriodoConsultaVentas.RangoFechas(sabado, sabado));
        assertThat(PeriodoConsultaVentas.ESTA_SEMANA.rango(sabado))
                .isEqualTo(new PeriodoConsultaVentas.RangoFechas(LocalDate.of(2026, 12, 14), sabado));
        assertThat(PeriodoConsultaVentas.ESTE_MES.rango(sabado))
                .isEqualTo(new PeriodoConsultaVentas.RangoFechas(LocalDate.of(2026, 12, 1), sabado));
        assertThat(PeriodoConsultaVentas.ESTE_ANO.rango(sabado))
                .isEqualTo(new PeriodoConsultaVentas.RangoFechas(LocalDate.of(2026, 1, 1), sabado));

        LocalDate domingo = LocalDate.of(2026, 12, 20);
        assertThat(PeriodoConsultaVentas.ESTA_SEMANA.rango(domingo))
                .isEqualTo(new PeriodoConsultaVentas.RangoFechas(LocalDate.of(2026, 12, 14), domingo));
    }

    @Test
    void normalizaMontosADosDecimalesYRechazaCantidadNegativa() {
        var item = new ItemVentaProductoDto(" ", null, 5, new BigDecimal("12.345"), new BigDecimal("617.254"), true);
        assertThat(item.nombre()).isEqualTo("Sin nombre");
        assertThat(item.categoriaNombre()).isEqualTo("Sin categoría");
        assertThat(item.totalUsd()).isEqualByComparingTo("12.35");
        assertThat(item.totalBs()).isEqualByComparingTo("617.25");
        assertThat(item.controlaStock()).isTrue();

        assertThatThrownBy(() -> new ItemVentaProductoDto("Café", "Bebidas", -1, BigDecimal.ZERO, BigDecimal.ZERO, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PeriodoConsultaVentas.RangoFechas(
                LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
