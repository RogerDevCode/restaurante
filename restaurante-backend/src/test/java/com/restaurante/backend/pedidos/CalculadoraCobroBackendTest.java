package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalculadoraCobroBackendTest {
    private static BigDecimal d(String valor) { return new BigDecimal(valor); }

    @Test
    void exigeCoberturaExactaEnPagosSoloEnBolivares() {
        var pagos = List.of(new PagoCobroDto("TRANSFERENCIA", "VES", d("400.00"), d("400.00"), d("0.00")));

        assertThatThrownBy(() -> CalculadoraCobroBackend.calcular(d("10.00"), d("400.01"), d("40.0000"), pagos))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void permiteAjusteDeRedondeoConPagoEnUsdYConservaEfectivo() {
        var pagos = List.of(new PagoCobroDto("EFECTIVO_USD", "USD", d("10.00"), d("10.00"), d("0.00")));

        var resultado = CalculadoraCobroBackend.calcular(d("10.00"), d("400.05"), d("40.0000"), pagos);

        assertThat(resultado.aplicadoUsd()).isEqualByComparingTo("10.00");
        assertThat(resultado.efectivoUsd()).isEqualByComparingTo("10.00");
        assertThat(resultado.ajusteCambioBs()).isEqualByComparingTo("0.05");
        assertThat(resultado.metodoResumen()).isEqualTo("EFECTIVO_USD");
    }

    @Test
    void admiteVueltoEnEfectivoSinContarloComoAplicado() {
        var pagos = List.of(new PagoCobroDto("EFECTIVO_USD", "USD", d("12.00"), d("10.00"), d("2.00")));

        var resultado = CalculadoraCobroBackend.calcular(d("10.00"), d("400.00"), d("40.0000"), pagos);

        assertThat(resultado.aplicadoUsd()).isEqualByComparingTo("10.00");
        assertThat(resultado.efectivoUsd()).isEqualByComparingTo("10.00");
    }

    @Test
    void rechazaDesgloseElectronicoQueExcedeLaCuenta() {
        var pagos = List.of(new PagoCobroDto("CASHEA", "VES", d("440.00"), d("440.00"), d("0.00")));

        assertThatThrownBy(() -> CalculadoraCobroBackend.calcular(d("10.00"), d("400.00"), d("40.0000"), pagos))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void conciliaPagosMixtosEnLaTasaCongeladaDelPedido() {
        var pagos = List.of(
                new PagoCobroDto("EFECTIVO_USD", "USD", d("5.00"), d("5.00"), d("0.00")),
                new PagoCobroDto("CASHEA", "VES", d("200.00"), d("200.00"), d("0.00")));

        var resultado = CalculadoraCobroBackend.calcular(d("10.00"), d("400.00"), d("40.0000"), pagos);

        assertThat(resultado.aplicadoUsd()).isEqualByComparingTo("5.00");
        assertThat(resultado.aplicadoVes()).isEqualByComparingTo("200.00");
        assertThat(resultado.efectivoUsd()).isEqualByComparingTo("5.00");
        assertThat(resultado.efectivoBs()).isEqualByComparingTo("0.00");
        assertThat(resultado.metodoResumen()).isEqualTo("MIXTO");
    }

    @Test
    void aceptaCortesiaSoloCompletaConMontoExacto() {
        var pago=new PagoCobroDto("CORTESIA","VES",d("400.00"),d("400.00"),d("0.00"));

        var resultado=CalculadoraCobroBackend.calcular(d("10.00"),d("400.00"),d("40.0000"),List.of(pago));

        assertThat(resultado.aplicadoVes()).isEqualByComparingTo("400.00");
        assertThat(resultado.metodoResumen()).isEqualTo("CORTESIA");
        var parcial=new PagoCobroDto("CORTESIA","VES",d("399.00"),d("399.00"),d("0.00"));
        assertThatThrownBy(()->CalculadoraCobroBackend.calcular(d("10.00"),d("400.00"),d("40.0000"),List.of(parcial)))
                .isInstanceOf(ExcepcionApi.class);
    }
}
