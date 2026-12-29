package com.restaurante.shared.finanzas;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalculadoraDivisionEquitativaTest {

    @Test
    void divideExactamenteAlCentavoConResiduoEnUltimaCuota() {
        var r3 = CalculadoraDivisionEquitativa.calcular(
                new BigDecimal("10.00"), new BigDecimal("400.00"), 3);
        assertThat(r3.personas()).isEqualTo(3);
        assertThat(r3.cuotaUsd()).isEqualByComparingTo("3.33");
        assertThat(r3.ultimaCuotaUsd()).isEqualByComparingTo("3.34");
        assertThat(r3.cuotaUsd().multiply(BigDecimal.valueOf(2)).add(r3.ultimaCuotaUsd()))
                .isEqualByComparingTo("10.00");
        assertThat(r3.cuotaBs().multiply(BigDecimal.valueOf(2)).add(r3.ultimaCuotaBs()))
                .isEqualByComparingTo("400.00");
        assertThat(r3.tieneResiduoUsd()).isTrue();

        var r7 = CalculadoraDivisionEquitativa.calcular(
                new BigDecimal("100.00"), new BigDecimal("4000.00"), 7);
        assertThat(r7.cuotaUsd().multiply(BigDecimal.valueOf(6)).add(r7.ultimaCuotaUsd()))
                .isEqualByComparingTo("100.00");
        assertThat(r7.cuotaBs().multiply(BigDecimal.valueOf(6)).add(r7.ultimaCuotaBs()))
                .isEqualByComparingTo("4000.00");

        var rExacta = CalculadoraDivisionEquitativa.calcular(
                new BigDecimal("20.00"), new BigDecimal("800.00"), 4);
        assertThat(rExacta.cuotaUsd()).isEqualByComparingTo("5.00");
        assertThat(rExacta.ultimaCuotaUsd()).isEqualByComparingTo("5.00");
        assertThat(rExacta.tieneResiduoUsd()).isFalse();
    }

    @Test
    void rechazaRangosInvalidosYCuotasCero() {
        assertThatThrownBy(() -> CalculadoraDivisionEquitativa.calcular(
                new BigDecimal("10.00"), new BigDecimal("400.00"), 1))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> CalculadoraDivisionEquitativa.calcular(
                new BigDecimal("10.00"), new BigDecimal("400.00"), 51))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        // $0.40 = 40 centavos, no se puede dividir entre 50 sin dar cuotas de $0.00
        assertThatThrownBy(() -> CalculadoraDivisionEquitativa.calcular(
                new BigDecimal("0.40"), new BigDecimal("16.00"), 50))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> CalculadoraDivisionEquitativa.calcular(
                BigDecimal.ZERO, BigDecimal.ZERO, 2))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
    }
}
