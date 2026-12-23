package Servicio;

import Servicio.MotorCobroGrillaDirecta.EntradaFila;
import Servicio.MotorCobroGrillaDirecta.EstadoCobro;
import Servicio.MotorCobroGrillaDirecta.ResultadoAtajo;
import Servicio.PlanPagosCobro.Linea;
import Servicio.PlanPagosCobro.Metodo;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pruebas unitarias obligatorias del motor puro {@link MotorCobroGrillaDirecta}
 * cubriendo los 10 criterios de aceptación de la Grilla Directa POS y pagos multimétodo.
 */
class MotorCobroGrillaDirectaTest {

    private static BigDecimal bd(String valor) {
        return new BigDecimal(valor);
    }

    @Test
    void criterio1_pagoExactoSimpleEfectivoUsdConEnterInmediato() {
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("2250.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();

        EstadoCobro estado = motor.evaluar();
        assertTrue(motor.isDefaultPreload());
        assertEquals(Metodo.EFECTIVO_USD, motor.metodoActivo());
        assertTrue(estado.puedeCobrar());
        assertEquals(bd("0.00"), estado.pendienteUsd());
        assertEquals(bd("0.00"), estado.pendienteBs());
        assertEquals(1, estado.lineas().size());
        assertEquals(Metodo.EFECTIVO_USD, estado.lineas().get(0).metodo());
        assertEquals(bd("45.00"), estado.lineas().get(0).aplicado());
        assertEquals(bd("45.00"), estado.lineas().get(0).recibido());
        assertEquals(bd("0.00"), estado.lineas().get(0).vuelto());
    }

    @Test
    void criterio2_cambioDeMetodoEnDefaultPreloadCobra100PorCientoEnPagoMovil() {
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("2250.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();

        ResultadoAtajo atajo = motor.seleccionarPorAtajo(Metodo.PAGO_MOVIL);
        assertTrue(atajo.aplicado());
        assertTrue(atajo.seleccionarTexto());
        assertTrue(motor.isDefaultPreload());
        assertEquals(0L, motor.montoCentsDe(Metodo.EFECTIVO_USD));
        assertEquals(225000L, motor.montoCentsDe(Metodo.PAGO_MOVIL));

        EstadoCobro estado = motor.evaluar();
        assertTrue(estado.puedeCobrar());
        assertEquals(1, estado.lineas().size());
        assertEquals(Metodo.PAGO_MOVIL, estado.lineas().get(0).metodo());
        assertEquals(bd("2250.00"), estado.lineas().get(0).aplicado());
    }

    @Test
    void criterio3_pagoSimpleEfectivoUsdConVueltoCalculaAplicadoRecibidoYVueltoExacto() {
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("2250.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();

        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 5000L); // $50.00
        assertFalse(motor.isDefaultPreload());

        EstadoCobro estado = motor.evaluar();
        assertTrue(estado.puedeCobrar());
        assertEquals(bd("5.00"), estado.vueltoUsd());
        assertEquals(25000L, motor.usdCentsToBsCents(estado.vueltoUsdCents())); // Bs 250.00
        Linea linea = estado.lineas().get(0);
        assertEquals(bd("45.00"), linea.aplicado());
        assertEquals(bd("50.00"), linea.recibido());
        assertEquals(bd("5.00"), linea.vuelto());
    }

    @Test
    void criterio4_pagoMixtoTresMetodosConRestoEnPuntoLiquidaExactamente() {
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("2250.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();

        // $10 Efectivo $ + Bs 500 Efectivo Bs + = Resto en Punto (= Bs 1250)
        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 1000L);
        motor.establecerMontoManual(Metodo.EFECTIVO_BS, 50000L);
        assertTrue(motor.aplicarResto(Metodo.TARJETA));

        assertEquals(125000L, motor.montoCentsDe(Metodo.TARJETA));
        EstadoCobro estado = motor.evaluar();
        assertTrue(estado.puedeCobrar());
        assertEquals(0L, estado.pendienteUsdCents());
        assertEquals(0L, estado.pendienteBsCents());
        assertEquals(3, estado.lineas().size());
    }

    @Test
    void criterio5_pagoMixtoCuatroMetodosConTasaDecimalNoExactaSinResiduoFantasma() {
        // $47.33 * 51.37 = Bs 2431.3421 -> Bs 2431.34
        BigDecimal tasa = bd("51.3700");
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("47.33"), bd("2431.34"), tasa, true);
        motor.inicializarPrecargaPorDefecto();

        // 1. Cashea Bs 700.00 (3 cuotas)
        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 1000L); // $10.00 -> Bs 513.70
        motor.establecerMontoManual(Metodo.CASHEA, 70000L);      // Bs 700.00
        motor.establecerCuotasCashea(3);
        motor.establecerMontoManual(Metodo.EFECTIVO_BS, 50000L); // Bs 500.00
        // 4. = Resto en Pago Móvil -> Bs 717.64 exacto
        assertTrue(motor.aplicarResto(Metodo.PAGO_MOVIL));

        assertEquals(71764L, motor.montoCentsDe(Metodo.PAGO_MOVIL));
        EstadoCobro estado = motor.evaluar();
        assertTrue(estado.puedeCobrar());
        assertEquals(0L, estado.pendienteBsCents());
        assertEquals(0L, estado.pendienteUsdCents());
        assertEquals(243134L, estado.aplicadoBsCents());
        assertEquals(4, estado.lineas().size());
    }

    @Test
    void criterio6_rechazoDeSobrepagoEnMediosNoEfectivoBloqueaCobrar() {
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("2250.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();
        motor.limpiarFila(Metodo.EFECTIVO_USD);

        motor.establecerMontoManual(Metodo.PAGO_MOVIL, 150000L);
        motor.establecerMontoManual(Metodo.TARJETA, 100000L); // Total 2500 > 2250

        EstadoCobro estado = motor.evaluar();
        assertFalse(estado.valido());
        assertFalse(estado.puedeCobrar());
        assertNotNull(estado.errorValidacion());
        assertTrue(estado.errorValidacion().contains("no-efectivo"));
    }

    @Test
    void criterio7_sobrepagoValidoEnPagoMixtoCuandoElExcesoProvieneDeEfectivo() {
        // Punto Bs 1000 + Efectivo $30 sobre $45 a tasa 50 -> aplicado USD $25, vuelto $5 / Bs 250
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("2250.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();
        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 3000L);
        motor.establecerMontoManual(Metodo.TARJETA, 100000L);

        EstadoCobro estado = motor.evaluar();
        assertTrue(estado.valido());
        assertTrue(estado.puedeCobrar());
        assertEquals(bd("5.00"), estado.vueltoUsd());
        assertEquals(25000L, motor.usdCentsToBsCents(estado.vueltoUsdCents()));

        Linea tarjeta = estado.lineas().stream().filter(l -> l.metodo() == Metodo.TARJETA).findFirst().orElseThrow();
        Linea usd = estado.lineas().stream().filter(l -> l.metodo() == Metodo.EFECTIVO_USD).findFirst().orElseThrow();
        assertEquals(bd("1000.00"), tarjeta.aplicado());
        assertEquals(bd("1000.00"), tarjeta.recibido());
        assertEquals(bd("0.00"), tarjeta.vuelto());
        assertEquals(bd("25.00"), usd.aplicado());
        assertEquals(bd("30.00"), usd.recibido());
        assertEquals(bd("5.00"), usd.vuelto());
    }

    @Test
    void criterio8_edicionEnCalienteYLimpiezaRecalculaSaldoSinDejarLineasHuerfanas() {
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("2250.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();

        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 2000L); // $20
        motor.establecerMontoManual(Metodo.PAGO_MOVIL, 125000L); // Bs 1250
        motor.establecerReferencia(Metodo.PAGO_MOVIL, "PM-9911");
        assertTrue(motor.evaluar().puedeCobrar());

        // Editar en caliente Efectivo $ de $20 a $15 -> faltan $5 / Bs 250
        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 1500L);
        EstadoCobro parcial = motor.evaluar();
        assertFalse(parcial.puedeCobrar());
        assertEquals(bd("5.00"), parcial.pendienteUsd());
        assertEquals(bd("250.00"), parcial.pendienteBs());

        // Limpiar Pago Móvil -> quita monto y referencia, no deja líneas huérfanas
        motor.limpiarFila(Metodo.PAGO_MOVIL);
        assertEquals("", motor.referenciaDe(Metodo.PAGO_MOVIL));
        EstadoCobro trasLimpiar = motor.evaluar();
        assertEquals(1, trasLimpiar.lineas().size());
        assertEquals(bd("30.00"), trasLimpiar.pendienteUsd());
        assertEquals(bd("1500.00"), trasLimpiar.pendienteBs());

        // Atajo F5 sobre fila en 0 prellena el saldo pendiente exacto (Bs 1500)
        ResultadoAtajo atajo = motor.seleccionarPorAtajo(Metodo.PAGO_MOVIL);
        assertTrue(atajo.prellenadoConSaldo());
        assertEquals(150000L, motor.montoCentsDe(Metodo.PAGO_MOVIL));
        assertTrue(motor.evaluar().puedeCobrar());
    }

    @Test
    void criterio9_modoSinTasaBloqueaMetodosBsYAtajosF3AF9PermiteSoloUsd() {
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("45.00"), bd("0.00"), bd("1.0000"), false);
        motor.inicializarPrecargaPorDefecto();

        for (Metodo bs : List.of(Metodo.EFECTIVO_BS, Metodo.TARJETA, Metodo.PAGO_MOVIL,
                Metodo.TRANSFERENCIA, Metodo.CASHEA)) {
            ResultadoAtajo res = motor.seleccionarPorAtajo(bs);
            assertFalse(res.aplicado(), "No debe activar método Bs sin tasa: " + bs);
            assertFalse(motor.aplicarResto(bs));
        }
        assertThrows(IllegalStateException.class, () -> motor.aplicarCortesia("Sin tasa"));

        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 5000L);
        EstadoCobro estado = motor.evaluar();
        assertTrue(estado.puedeCobrar());
        assertEquals(bd("5.00"), estado.vueltoUsd());
    }

    @Test
    void criterio10_preservaPayloadExactoBackendCasheaIgtfYCortesia() {
        // 1. Pago combinado Cashea (cuotas + ref) + Efectivo $ (con IGTF 3%) + Pago Móvil (ref)
        MotorCobroGrillaDirecta motor = new MotorCobroGrillaDirecta(
                bd("100.00"), bd("5000.00"), bd("50.0000"), true);
        motor.inicializarPrecargaPorDefecto();

        motor.establecerMontoManual(Metodo.EFECTIVO_USD, 2000L); // $20 -> Bs 1000
        motor.establecerMontoManual(Metodo.CASHEA, 150000L);     // Bs 1500
        motor.establecerReferencia(Metodo.CASHEA, "CH-7788");
        motor.establecerCuotasCashea(6);
        assertTrue(motor.aplicarResto(Metodo.PAGO_MOVIL));       // Bs 2500
        motor.establecerReferencia(Metodo.PAGO_MOVIL, "PM-3344");

        EstadoCobro estado = motor.evaluar();
        assertTrue(estado.puedeCobrar());

        BigDecimal alicuotaIgtf = bd("3.00");
        List<PagoCobroDto> dtos = estado.lineas().stream().map(linea -> {
            BigDecimal igtf = linea.metodo() == Metodo.EFECTIVO_USD
                    ? linea.aplicado().multiply(alicuotaIgtf).divide(bd("100"), 2, RoundingMode.HALF_UP)
                    : bd("0.00");
            return new PagoCobroDto(linea.metodo().codigo(), linea.metodo().moneda(),
                    linea.recibido().add(igtf), linea.aplicado(), linea.vuelto(),
                    linea.referencia(), linea.cuotas());
        }).toList();

        SolicitudCobroDto solicitud = new SolicitudCobroDto(3, "Ana Pérez", "V-12345678", dtos, "");
        assertEquals(3, solicitud.pagos().size());
        PagoCobroDto cashea = solicitud.pagos().stream().filter(p -> "CASHEA".equals(p.metodo())).findFirst().orElseThrow();
        assertEquals("CH-7788", cashea.referencia());
        assertEquals(6, cashea.cuotas());
        assertEquals(bd("1500.00"), cashea.montoAplicado());

        PagoCobroDto usd = solicitud.pagos().stream().filter(p -> "EFECTIVO_USD".equals(p.metodo())).findFirst().orElseThrow();
        assertEquals(bd("20.60"), usd.montoRecibido()); // $20 + 3% IGTF ($0.60)
        assertEquals(bd("20.00"), usd.montoAplicado());

        // 2. Cortesía limpia abonos previos y cumple contrato SolicitudCobroDto
        motor.aplicarCortesia("Autorizado por gerencia");
        EstadoCobro cort = motor.evaluar();
        assertTrue(cort.puedeCobrar());
        assertEquals("Autorizado por gerencia", cort.motivoCortesia());
        assertEquals(1, cort.lineas().size());
        Linea lc = cort.lineas().get(0);
        SolicitudCobroDto solCort = new SolicitudCobroDto(3, "Ana Pérez", "V-12345678",
                List.of(new PagoCobroDto(lc.metodo().codigo(), lc.metodo().moneda(),
                        lc.recibido(), lc.aplicado(), lc.vuelto(), lc.referencia(), lc.cuotas())),
                cort.motivoCortesia());
        assertEquals("Autorizado por gerencia", solCort.motivoCortesia());
    }

    @Test
    void pantallaB_reconciliarFilasSoportaMetodosRepetidosComoDosPagoMovil() {
        List<EntradaFila> filas = List.of(
                new EntradaFila(Metodo.PAGO_MOVIL, 100000L, "PM-1", 1),
                new EntradaFila(Metodo.PAGO_MOVIL, 125000L, "PM-2", 1),
                new EntradaFila(Metodo.EFECTIVO_USD, 1000L, null, 1)
        );
        // Total $55 = Bs 2750 a tasa 50 -> 1000 + 1250 + (10*50=500) = 2750
        EstadoCobro estado = MotorCobroGrillaDirecta.reconciliarFilas(
                5500L, 275000L, 500000L, true, filas, null, false, Metodo.PAGO_MOVIL);

        assertTrue(estado.puedeCobrar());
        assertEquals(3, estado.lineas().size());
        assertEquals(0L, estado.pendienteBsCents());
    }
}
