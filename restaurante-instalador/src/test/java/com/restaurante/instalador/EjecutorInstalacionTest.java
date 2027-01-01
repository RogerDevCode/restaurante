package com.restaurante.instalador;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EjecutorInstalacionTest {

    @Test
    void planNuevaProduccionSinDatosNoIncluyeRespaldoPrevio() {
        List<String> codigos = PlanInstalacion.construirEtapas(
                EscenarioInstalacion.NUEVA, ModoInstalacion.PRODUCCION, false, false)
                .stream().map(EtapaInstalacion::codigo).toList();

        assertThat(codigos).doesNotContain("RESPALDO_BD", "SEED_DEMO");
        assertThat(codigos).contains("CARPETA", "EXTRAER", "LICENCIA_ENV", "ESQUEMA_BD", "DATOS_RESTAURANTE", "ACCESO_INFORME");
    }

    @Test
    void planReiniciarBdExistenteEnProduccionYDemoRespaldaAntesDeBorrar() {
        for (ModoInstalacion modo : ModoInstalacion.values()) {
            List<String> codigos = PlanInstalacion.construirEtapas(
                    EscenarioInstalacion.NUEVA, modo, true, false)
                    .stream().map(EtapaInstalacion::codigo).toList();

            int idxRespaldo = codigos.indexOf("RESPALDO_BD");
            int idxEsquema = codigos.indexOf("ESQUEMA_BD");
            assertThat(idxRespaldo).isGreaterThanOrEqualTo(0);
            assertThat(idxEsquema).isGreaterThan(idxRespaldo);
        }
    }

    @Test
    void planActualizarNoIncluyeSeedDemoYRespaldaAntesDeReemplazar() {
        List<String> codigos = PlanInstalacion.construirEtapas(
                EscenarioInstalacion.ACTUALIZAR, ModoInstalacion.PRODUCCION, false, true)
                .stream().map(EtapaInstalacion::codigo).toList();

        assertThat(codigos).doesNotContain("SEED_DEMO", "LICENCIA_ENV");
        assertThat(codigos.indexOf("CERRAR_APP")).isEqualTo(0);
        assertThat(codigos.indexOf("RESPALDO_BD")).isLessThan(codigos.indexOf("ACTUALIZAR_BINARIOS"));
        assertThat(codigos.indexOf("ACTUALIZAR_BINARIOS")).isLessThan(codigos.indexOf("MIGRAR_BD"));
    }

    @Test
    void siFallaRespaldoSeDetieneInmediatamenteYNoTocaEsquemaNiBinarios() {
        List<String> ejecutadas = new ArrayList<>();
        List<EtapaInstalacion> etapas = PlanInstalacion.construirEtapas(
                EscenarioInstalacion.NUEVA, ModoInstalacion.PRODUCCION, true, false);

        ResultadoEjecucion res = EjecutorInstalacion.ejecutar(etapas, etapa -> {
            ejecutadas.add(etapa.codigo());
            if ("RESPALDO_BD".equals(etapa.codigo())) {
                throw new IllegalStateException("No se pudo crear el respaldo SQL (espacio insuficiente).");
            }
            return "Completado";
        }, (i, total, etapa, estado, detalle) -> {});

        assertThat(res.exito()).isFalse();
        assertThat(res.codigoEtapaFallida()).isEqualTo("RESPALDO_BD");
        assertThat(res.mensajeFinal()).contains("espacio insuficiente");
        assertThat(ejecutadas).contains("RESPALDO_BD");
        assertThat(ejecutadas).doesNotContain("ESQUEMA_BD", "EXTRAER", "LICENCIA_ENV");
    }

    @Test
    void ejecucionCompletaReportaProgresoOrdenadoYExito() {
        List<EtapaInstalacion> etapas = PlanInstalacion.construirEtapas(
                EscenarioInstalacion.NUEVA, ModoInstalacion.DEMO, false, false);
        List<EstadoEtapa> estadosFinales = new ArrayList<>();

        ResultadoEjecucion res = EjecutorInstalacion.ejecutar(etapas, etapa -> "OK",
                (i, total, etapa, estado, detalle) -> {
                    if (estado == EstadoEtapa.LISTO) {
                        estadosFinales.add(estado);
                    }
                });

        assertThat(res.exito()).isTrue();
        assertThat(estadosFinales).hasSize(etapas.size());
        assertThat(res.etapasCompletadas()).isEqualTo(etapas.size());
    }
}
