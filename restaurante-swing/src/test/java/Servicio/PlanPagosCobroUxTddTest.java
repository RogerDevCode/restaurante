package Servicio;

import Servicio.PlanPagosCobro.Metodo;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanPagosCobroUxTddTest {

    @Test
    void totalCeroNoSePrecargaComoPagoNiSeMarcaCubierto() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("0.00"), new BigDecimal("0.00"), new BigDecimal("50.00"), true);

        plan.precargarEfectivoUsd();

        assertTrue(plan.lineas().isEmpty());
        assertFalse(plan.cubierto());
    }

    @Test
    void totalCeroNoAceptaCortesiaComoCobertura() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("0.00"), new BigDecimal("0.00"), new BigDecimal("50.00"), true);

        assertThrows(IllegalStateException.class, () -> plan.aplicarCortesia("Motivo válido"));
        assertFalse(plan.cubierto());
    }

    @Test
    void parsearMontoRechazaMasDeDosDecimalesYSeparadorUnicoAmbiguo() {
        assertThrows(NumberFormatException.class, () -> PlanPagosCobro.parsearMonto("10,005"));
        assertThrows(NumberFormatException.class, () -> PlanPagosCobro.parsearMonto("1.234"));
    }

    @Test
    void sobrepagoElectronicoNoSeRecortaNiSeRegistraComoMontoConciliado() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("100.00"), new BigDecimal("3650.00"), new BigDecimal("36.5000"), true);

        PlanPagosCobro.Resultado resultado = plan.aplicar(
                Metodo.TRANSFERENCIA, new BigDecimal("5000.00"));

        assertNull(resultado.linea());
        assertTrue(plan.lineas().isEmpty());
        assertEquals(new BigDecimal("3650.00"), plan.saldo().bs());
    }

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

    @Test
    void pagoCasheaConservaReferenciaYCuotasEnSuLinea() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("100.00"), new BigDecimal("3650.00"), new BigDecimal("36.5000"), true);

        PlanPagosCobro.Linea linea = plan.aplicar(Metodo.CASHEA, new BigDecimal("3650.00"), "CH-0098", 6).linea();

        assertEquals("CH-0098", linea.referencia());
        assertEquals(6, linea.cuotas());
    }

    @Test
    void referenciaSoloAplicaAMediosConConciliacionExterna() {
        PlanPagosCobro plan = new PlanPagosCobro(
                new BigDecimal("100.00"), new BigDecimal("3650.00"), new BigDecimal("36.5000"), true);

        assertThrows(IllegalArgumentException.class,
                () -> plan.aplicar(Metodo.EFECTIVO_USD, new BigDecimal("10.00"), "REF-1", 1));
    }
}
