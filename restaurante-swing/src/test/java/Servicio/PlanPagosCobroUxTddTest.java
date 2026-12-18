package Servicio;

import Servicio.PlanPagosCobro.Metodo;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanPagosCobroUxTddTest {

    @Test
    void montoSugeridoConLineaAutomaticaInicialUsaSaldoDisponibleEnMonedaDelMetodo() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("25.50"),
                new BigDecimal("1275.00"),
                new BigDecimal("50.00"),
                true
        );
        plan.precargarEfectivoUsd();

        assertEquals(new BigDecimal("25.50"), plan.montoSugeridoParaMetodo(Metodo.EFECTIVO_USD));
        assertEquals(new BigDecimal("1275.00"), plan.montoSugeridoParaMetodo(Metodo.PAGO_MOVIL));
    }

    @Test
    void montoSugeridoTrasAbonoParcialEnUsdDescuentaDelSaldoEnBs() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("25.50"),
                new BigDecimal("1275.00"),
                new BigDecimal("50.00"),
                true
        );
        plan.precargarEfectivoUsd();
        plan.aplicar(Metodo.EFECTIVO_USD, new BigDecimal("10.00"));

        assertEquals(new BigDecimal("775.00"), plan.montoSugeridoParaMetodo(Metodo.PAGO_MOVIL));
    }

    @Test
    void montoSugeridoSinTasaValidaEsCeroParaBsYMantieneUsd() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("25.50"),
                new BigDecimal("0.00"),
                new BigDecimal("50.00"),
                false
        );
        plan.precargarEfectivoUsd();

        assertEquals(new BigDecimal("0.00"), plan.montoSugeridoParaMetodo(Metodo.PAGO_MOVIL));
        assertEquals(new BigDecimal("25.50"), plan.montoSugeridoParaMetodo(Metodo.EFECTIVO_USD));
    }

    @Test
    void montoSugeridoConCuentaYaCubiertaDevuelveCero() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("25.50"),
                new BigDecimal("1275.00"),
                new BigDecimal("50.00"),
                true
        );
        plan.aplicar(Metodo.EFECTIVO_USD, new BigDecimal("25.50"));

        assertTrue(plan.cubierto());
        assertEquals(new BigDecimal("0.00"), plan.montoSugeridoParaMetodo(Metodo.EFECTIVO_USD));
        assertEquals(new BigDecimal("0.00"), plan.montoSugeridoParaMetodo(Metodo.PAGO_MOVIL));
    }

    @Test
    void montoSugeridoConMetodoNuloLanzaNullPointerException() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("25.50"),
                new BigDecimal("1275.00"),
                new BigDecimal("50.00"),
                true
        );

        assertThrows(NullPointerException.class, () -> plan.montoSugeridoParaMetodo(null));
    }
}
