package com.restaurante.swing.cliente;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reintentos Swing: la misma operación conserva su clave; una operación distinta estrena clave. */
class GestorClaveIdempotenciaTest {

    @Test
    void reutilizaLaClaveMientrasLaHuellaNoCambie() {
        GestorClaveIdempotencia gestor = new GestorClaveIdempotencia();

        String primera = gestor.clavePara("cobro:41", "PENDIENTE|3|100.00|EFECTIVO_USD");
        String reintento = gestor.clavePara("cobro:41", "PENDIENTE|3|100.00|EFECTIVO_USD");

        assertThat(reintento).isEqualTo(primera);
    }

    @Test
    void generaClaveNuevaCuandoCambiaLaHuella() {
        GestorClaveIdempotencia gestor = new GestorClaveIdempotencia();

        String primera = gestor.clavePara("cobro:41", "PENDIENTE|3|100.00|EFECTIVO_USD");
        String segunda = gestor.clavePara("cobro:41", "PENDIENTE|3|101.00|EFECTIVO_USD");

        assertThat(segunda).isNotEqualTo(primera);
    }

    @Test
    void aíslaLasClavesDeOperacionesDistintas() {
        GestorClaveIdempotencia gestor = new GestorClaveIdempotencia();

        String cobro = gestor.clavePara("cobro:41", "misma-huella");
        String anulacion = gestor.clavePara("anulacion:41", "misma-huella");

        assertThat(anulacion).isNotEqualTo(cobro);
    }

    @Test
    void olvidarDescartaLaClaveParaPermitirUnaTransaccionNueva() {
        GestorClaveIdempotencia gestor = new GestorClaveIdempotencia();
        String primera = gestor.clavePara("cierre:2026-12-04", "TOTAL|100.00|50.00");

        gestor.olvidar("cierre:2026-12-04");
        String nueva = gestor.clavePara("cierre:2026-12-04", "TOTAL|100.00|50.00");

        assertThat(nueva).isNotEqualTo(primera);
    }

    @Test
    void olvidarUnaHuellaConcretaConservaLasDemas() {
        GestorClaveIdempotencia gestor = new GestorClaveIdempotencia();
        String originalA = gestor.clavePara("cobro:41", "huella-a");
        String originalB = gestor.clavePara("cobro:41", "huella-b");

        gestor.olvidar("cobro:41", "huella-a");

        assertThat(gestor.clavePara("cobro:41", "huella-b")).isEqualTo(originalB);
        assertThat(gestor.clavePara("cobro:41", "huella-a")).isNotEqualTo(originalA);
    }

    @Test
    void rechazaEspaciosOHuellasEnBlanco() {
        GestorClaveIdempotencia gestor = new GestorClaveIdempotencia();

        assertThatThrownBy(() -> gestor.clavePara(" ", "huella"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> gestor.clavePara("cobro:41", ""))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
