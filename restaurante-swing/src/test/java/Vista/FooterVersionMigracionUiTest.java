package Vista;

import infraestructura.MigradorEsquemaJdbc;
import org.junit.jupiter.api.Test;

import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import java.awt.Component;
import java.awt.Container;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FooterVersionMigracionUiTest extends UiTestBase {

    @Test
    void formatearFooterCubreAlDiaDesactualizadaSuperiorYOffline() {
        String prefijo = "App " + com.restaurante.shared.config.VersionSistema.etiquetaCorta() + " · Base de datos · ";
        assertThat(Sistema.formatearFooterVersionMigracion(27, 27))
                .isEqualTo(prefijo + "Migración aplicada: V27 (al día)");
        assertThat(Sistema.formatearFooterVersionMigracion(25, 27))
                .isEqualTo(prefijo + "Migración aplicada: V25 (requiere actualizar a V27)");
        assertThat(Sistema.formatearFooterVersionMigracion(28, 27))
                .isEqualTo(prefijo + "Migración aplicada: V28 (esquema superior a app V27)");
        assertThat(Sistema.formatearFooterVersionMigracion(null, 27))
                .isEqualTo(prefijo + "Migración esperada: V27");
    }

    @Test
    void pantallasDashboardYConfiguracionMuestranFooterDeMigracionSinSolapes() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        int esperada = MigradorEsquemaJdbc.versionEsquemaActual();

        JLabel lblDash = ejecutarEnEdt(sistema::getLblFooterMigracionDashboard);
        JLabel lblConfig = ejecutarEnEdt(sistema::getLblFooterMigracionConfig);
        assertThat(lblDash).isNotNull();
        assertThat(lblConfig).isNotNull();
        assertThat(ejecutarEnEdt(lblDash::getName)).isEqualTo("lblFooterMigracionDashboard");
        assertThat(ejecutarEnEdt(lblConfig::getName)).isEqualTo("lblFooterMigracionConfig");

        enEdt(() -> sistema.actualizarTextoFooterMigracion(esperada));
        assertThat(ejecutarEnEdt(lblDash::getText)).contains("V" + esperada).contains("al día");
        assertThat(ejecutarEnEdt(lblConfig::getText)).contains("V" + esperada).contains("al día");

        enEdt(() -> sistema.actualizarTextoFooterMigracion(esperada - 2));
        assertThat(ejecutarEnEdt(lblDash::getText)).contains("V" + (esperada - 2)).contains("requiere actualizar");
        assertThat(ejecutarEnEdt(lblConfig::getText)).contains("V" + (esperada - 2)).contains("requiere actualizar");

        // Verificar 0 solapes en Dashboard y Datos de la Empresa a 1024x640@150% y 1366x768@100%
        JTabbedPane tabs = ejecutarEnEdt(sistema::getJTabbedPane1);
        int idxDash = -1;
        int idxConfig = -1;
        for (int i = 0; i < tabs.getTabCount(); i++) {
            String t = tabs.getTitleAt(i);
            if ("Dashboard".equals(t)) idxDash = i;
            if ("Datos de la Empresa".equals(t)) idxConfig = i;
        }
        assertThat(idxDash).isGreaterThanOrEqualTo(0);
        assertThat(idxConfig).isGreaterThanOrEqualTo(0);

        int[][] casos = {{1024, 640, 150}, {1366, 768, 100}};
        for (int[] c : casos) {
            EscalaTexto.fijarNivelParaPruebas(c[2]);
            for (int idx : new int[]{idxDash, idxConfig}) {
                final int idxFinal = idx;
                enEdt(() -> {
                    sistema.setBounds(0, 0, c[0], c[1]);
                    tabs.setSelectedIndex(idxFinal);
                    sistema.setVisible(true);
                    sistema.revalidate();
                });
                Thread.sleep(150);
                Component pag = ejecutarEnEdt(() -> tabs.getComponentAt(idxFinal));
                List<DetectorSolapesUi.Hallazgo> hallazgos = ejecutarEnEdt(() -> DetectorSolapesUi.analizar((Container) pag));
                assertThat(hallazgos)
                        .as("Hallazgos en tab %d @%dx%d %d%%", idxFinal, c[0], c[1], c[2])
                        .isEmpty();
            }
        }
    }
}
