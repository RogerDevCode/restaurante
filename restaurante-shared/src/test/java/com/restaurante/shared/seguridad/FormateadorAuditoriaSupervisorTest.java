package com.restaurante.shared.seguridad;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FormateadorAuditoriaSupervisorTest {

    @Test
    void formateaConYSinPrefijoYDetalle() {
        String simple = FormateadorAuditoriaSupervisor.formatear(
                null, "Carlos Admin", 1, "Cliente se arrepintió", null,
                FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
        assertThat(simple).isEqualTo("[SUPERVISOR: Carlos Admin (#1)] Cliente se arrepintió");

        String completo = FormateadorAuditoriaSupervisor.formatear(
                "CORTESIA: ", "María Gerente", 7, "Cumpleaños cliente", "Mesa P-4",
                FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
        assertThat(completo).isEqualTo("CORTESIA: [SUPERVISOR: María Gerente (#7)] Cumpleaños cliente | Mesa P-4");
    }

    @Test
    void truncaSiempreDentroDelPresupuestoConservandoPrefijoYSupervisor() {
        String nombreLargo = "Administrador General de Operaciones Gastronómicas " + "X".repeat(60);
        String motivoLargo = "Cliente decidió cancelar los platos solicitados por demora " + "M".repeat(180);
        String detalleLargo = "RETIRAR: 2x Parrilla Mixta, 3x Cachapa " + "D".repeat(180);

        String audit255 = FormateadorAuditoriaSupervisor.formatear(
                "CORTESIA: ", nombreLargo, 12, motivoLargo, detalleLargo,
                FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
        assertThat(audit255.length()).isLessThanOrEqualTo(255);
        assertThat(audit255).startsWith("CORTESIA: [SUPERVISOR: ");
        assertThat(audit255).contains("(#12)]");
        assertThat(audit255).endsWith("…");

        String saldos500 = FormateadorAuditoriaSupervisor.formatear(
                "Anulación factura #00001234 (VES): ", nombreLargo, 12, motivoLargo, detalleLargo + "Z".repeat(250),
                FormateadorAuditoriaSupervisor.MAX_SALDOS_MOVIMIENTOS);
        assertThat(saldos500.length()).isLessThanOrEqualTo(500);
        assertThat(saldos500).startsWith("Anulación factura #00001234 (VES): [SUPERVISOR: ");
    }

    @Test
    void truncarManejaNulosYLimitesExtremos() {
        assertThat(FormateadorAuditoriaSupervisor.truncar(null, 255)).isEmpty();
        assertThat(FormateadorAuditoriaSupervisor.truncar("corto", 255)).isEqualTo("corto");
        assertThat(FormateadorAuditoriaSupervisor.truncar("abcdefghij", 5)).isEqualTo("abcd…");
    }
}
