package com.restaurante.shared.finanzas;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalculadoraMonetariaPedidoTest {

    @Test
    void calculaLineaUsdYVesConYSinIvaIncluidoManteniendoIdentidades() {
        var lineaUsdMasIva = CalculadoraMonetariaPedido.calcularLinea(
                new BigDecimal("10.00"), 2, "USD", true, false,
                new BigDecimal("16.00"), new BigDecimal("50.0000"));
        assertThat(lineaUsdMasIva.baseImponibleFuente()).isEqualByComparingTo("20.00");
        assertThat(lineaUsdMasIva.ivaFuente()).isEqualByComparingTo("3.20");
        assertThat(lineaUsdMasIva.totalFuente()).isEqualByComparingTo("23.20");
        assertThat(lineaUsdMasIva.totalVes()).isEqualByComparingTo("1160.00");

        var lineaVesIvaIncluido = CalculadoraMonetariaPedido.calcularLinea(
                new BigDecimal("116.00"), 1, "VES", true, true,
                new BigDecimal("16.00"), new BigDecimal("40.0000"));
        assertThat(lineaVesIvaIncluido.baseImponibleVes()).isEqualByComparingTo("100.00");
        assertThat(lineaVesIvaIncluido.ivaVes()).isEqualByComparingTo("16.00");
        assertThat(lineaVesIvaIncluido.totalVes()).isEqualByComparingTo("116.00");
        assertThat(lineaVesIvaIncluido.totalUsdReferencia()).isEqualByComparingTo("2.90");
    }

    @Test
    void validaLimitesDeTasaIvaCantidadYPrecios() {
        assertThat(CalculadoraMonetariaPedido.validarTasa(new BigDecimal("99999999.9999")))
                .isEqualByComparingTo("99999999.9999");
        assertThat(CalculadoraMonetariaPedido.validarTasa(new BigDecimal("40.5")))
                .isEqualByComparingTo("40.5000");
        assertThat(CalculadoraMonetariaPedido.validarIva(new BigDecimal("0")))
                .isEqualByComparingTo("0.00");
        assertThat(CalculadoraMonetariaPedido.validarIva(new BigDecimal("100.00")))
                .isEqualByComparingTo("100.00");

        var limiteCantidad = CalculadoraMonetariaPedido.calcularLinea(
                new BigDecimal("1.00"), CalculadoraMonetariaPedido.CANTIDAD_MAXIMA_POR_PLATO,
                "USD", false, false, BigDecimal.ZERO, new BigDecimal("40.0000"));
        assertThat(limiteCantidad.exentoFuente()).isEqualByComparingTo("999.00");
        assertThat(limiteCantidad.totalVes()).isEqualByComparingTo("39960.00");
    }

    @Test
    void rechazaEntradasInvalidasConErrorValidacion() {
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarTasa(null))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarTasa(BigDecimal.ZERO))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarTasa(new BigDecimal("40.12345")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarTasa(new BigDecimal("123456789.0000")))
                .isInstanceOf(ExcepcionApi.class);

        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarIva(new BigDecimal("-0.01")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarIva(new BigDecimal("100.01")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarIva(new BigDecimal("16.123")))
                .isInstanceOf(ExcepcionApi.class);

        assertThatThrownBy(() -> CalculadoraMonetariaPedido.calcularLinea(
                new BigDecimal("10.00"), 1, "USD", false, true, BigDecimal.ZERO, BigDecimal.TEN))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.calcularLinea(
                new BigDecimal("10.00"), CalculadoraMonetariaPedido.CANTIDAD_MAXIMA_POR_PLATO + 1,
                "USD", false, false, BigDecimal.ZERO, BigDecimal.TEN))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.calcularPedido(List.of(), BigDecimal.TEN))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void calculaPedidoMixtoYRecalculaContraparteCatalogo() {
        var pedido = CalculadoraMonetariaPedido.calcularPedido(List.of(
                new LineaPedidoCalculo(new BigDecimal("10.00"), 2, "USD", false, false, BigDecimal.ZERO),
                new LineaPedidoCalculo(new BigDecimal("200.00"), 1, "VES", true, false, new BigDecimal("16.00"))
        ), new BigDecimal("40.0000"));

        assertThat(pedido.exentoVes()).isEqualByComparingTo("800.00");
        assertThat(pedido.baseImponibleVes()).isEqualByComparingTo("200.00");
        assertThat(pedido.ivaVes()).isEqualByComparingTo("32.00");
        assertThat(pedido.totalVes()).isEqualByComparingTo("1032.00");
        assertThat(pedido.subtotalUsd().add(pedido.ivaUsd())).isEqualByComparingTo(pedido.totalUsd());

        var refUsd = CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "USD", new BigDecimal("12.50"), BigDecimal.ZERO, new BigDecimal("42.3456"));
        assertThat(refUsd.precioUsd()).isEqualByComparingTo("12.50");
        assertThat(refUsd.precioVes()).isEqualByComparingTo("529.32");
        assertThat(refUsd.precioReferencia()).isEqualByComparingTo("12.50");

        var refVes = CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "VES", BigDecimal.ZERO, new BigDecimal("500.00"), new BigDecimal("40.0000"));
        assertThat(refVes.precioUsd()).isEqualByComparingTo("12.50");
        assertThat(refVes.precioVes()).isEqualByComparingTo("500.00");
        assertThat(refVes.precioReferencia()).isEqualByComparingTo("500.00");

        assertThat(CalculadoraMonetariaPedido.validarIva(new BigDecimal("16.000")))
                .isEqualByComparingTo("16.00");
    }

    @Test
    void rechazaEscalasPreciosCantidadesNulosYOverflowEnCatalogo() {
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarPrecio(new BigDecimal("10.123")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarPrecio(BigDecimal.ZERO))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarPrecio(new BigDecimal("-1.00")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarCantidad(0))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarMoneda(null))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarMoneda("EUR"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.calcularLinea(
                new BigDecimal("10.00"), 1, "USD", null, false, BigDecimal.ZERO, BigDecimal.TEN))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.calcularLinea(
                new BigDecimal("10.00"), 1, "USD", true, null, new BigDecimal("16.00"), BigDecimal.TEN))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.calcularPedido(
                java.util.Collections.singletonList(null), BigDecimal.TEN))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "USD", new BigDecimal("999999999999.00"), BigDecimal.ZERO, new BigDecimal("100.0000")))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                null, BigDecimal.TEN, BigDecimal.ZERO, new BigDecimal("40.0000")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "EUR", BigDecimal.TEN, BigDecimal.ZERO, new BigDecimal("40.0000")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "USD", new BigDecimal("-1.00"), BigDecimal.ZERO, new BigDecimal("40.0000")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "USD", new BigDecimal("10.123"), BigDecimal.ZERO, new BigDecimal("40.0000")))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "VES", BigDecimal.ZERO, new BigDecimal("-0.01"), new BigDecimal("40.0000")))
                .isInstanceOf(ExcepcionApi.class);
        var ceroCatalogo = CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                "USD", BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("40.0000"));
        assertThat(ceroCatalogo.precioUsd()).isEqualByComparingTo("0.00");
        assertThat(ceroCatalogo.precioVes()).isEqualByComparingTo("0.00");
    }
}
