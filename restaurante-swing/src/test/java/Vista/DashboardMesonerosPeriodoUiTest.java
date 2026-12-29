package Vista;

import Modelo.ClienteRepositorioMemoria;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.dto.PeriodoEstadisticaMesonero;
import org.junit.jupiter.api.Test;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import java.awt.Component;
import java.awt.Container;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardMesonerosPeriodoUiTest extends UiTestBase {

    @Test
    void cambioDePeriodoActualizaTablaKpisOrdenNumericoEscapeHtmlYRangoInvalido() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);

        CopyOnWriteArrayList<LocalDate[]> llamadas = new CopyOnWriteArrayList<>();
        ClienteRepositorioMemoria repo = new ClienteRepositorioMemoria()
                .conEstadisticasMesoneros((desde, hasta) -> {
                    llamadas.add(new LocalDate[]{desde, hasta});
                    if (desde == null && hasta == null) {
                        return List.of(
                                new ItemEstadisticaMesoneroDto("Sin asignar", false, 10, 0,
                                        new BigDecimal("250.00"), new BigDecimal("10000.00"), BigDecimal.ZERO, null),
                                new ItemEstadisticaMesoneroDto("Ana & <Luis>", true, 4, 1,
                                        new BigDecimal("100.00"), new BigDecimal("4000.00"), new BigDecimal("12.50"), null),
                                new ItemEstadisticaMesoneroDto("Beto", true, 1, 0,
                                        new BigDecimal("25.00"), new BigDecimal("1000.00"), BigDecimal.ZERO, null)
                        );
                    }
                    return List.of(
                            new ItemEstadisticaMesoneroDto("Beto", true, 1, 0,
                                    new BigDecimal("25.00"), new BigDecimal("1000.00"), BigDecimal.ZERO, null),
                            new ItemEstadisticaMesoneroDto("Ana & <Luis>", true, 4, 1,
                                    new BigDecimal("100.00"), new BigDecimal("4000.00"), new BigDecimal("12.50"), null)
                    );
                });

        enEdt(() -> {
            sistema.fijarClienteRepositorioParaPruebas(repo);
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            JTabbedPane tabs = sistema.getJTabbedPane1();
            for (int i = 0; i < tabs.getTabCount(); i++) {
                if ("Dashboard".equals(tabs.getTitleAt(i))) {
                    tabs.setSelectedIndex(i);
                    break;
                }
            }
            sistema.getTabDashboardInterno().setSelectedIndex(2); // Rendimiento
            sistema.getTabLeftDashboard().setSelectedIndex(1); // Mesoneros
            sistema.revalidate();
        });

        esperarHasta(() -> enEdt(() -> sistema.getTableMesonerosDashboard().getRowCount() == 2), 4000);

        // 1. Verificar período por defecto (ESTE_MES) y rango exacto
        LocalDate hoy = LocalDate.now();
        assertThat(llamadas).isNotEmpty();
        LocalDate[] primera = llamadas.get(llamadas.size() - 1);
        assertThat(primera[0]).isEqualTo(hoy.withDayOfMonth(1));
        assertThat(primera[1]).isEqualTo(hoy);

        // 2. Verificar 6 columnas tipadas y ordenamiento numérico en Ventas ($) (100.00 > 25.00)
        JTable tabla = enEdt(sistema::getTableMesonerosDashboard);
        assertThat(enEdt(tabla::getColumnCount)).isEqualTo(6);
        enEdt(() -> tabla.getRowSorter().setSortKeys(List.of(new RowSorter.SortKey(3, SortOrder.DESCENDING))));
        assertThat(enEdt(() -> tabla.getValueAt(0, 0))).isEqualTo("Ana & <Luis>");
        assertThat(enEdt(() -> tabla.getValueAt(0, 3))).isEqualTo(new BigDecimal("100.00"));
        assertThat(enEdt(() -> tabla.getValueAt(1, 0))).isEqualTo("Beto");
        assertThat(enEdt(() -> tabla.getValueAt(1, 3))).isEqualTo(new BigDecimal("25.00"));

        // 3. Verificar escape HTML en KPI destacado + cortesías visibles
        String htmlDestacado = enEdt(() -> sistema.getLblTopMesoneroDestacado().getText());
        assertThat(htmlDestacado).contains("Ana &amp; &lt;Luis&gt;");
        String htmlVentas = enEdt(() -> sistema.getLblMesonerosTotalUsd().getText());
        assertThat(htmlVentas).contains("$ 125.00").contains("Cortesías: $ 12.50");

        // 4. Cambiar a HOY -> invoca con [hoy, hoy]
        int llamadasAntesHoy = llamadas.size();
        enEdt(() -> sistema.getComboPeriodoMesoneros().setSelectedItem(PeriodoEstadisticaMesonero.HOY));
        esperarHasta(() -> llamadas.size() > llamadasAntesHoy, 4000);
        LocalDate[] rangoHoy = llamadas.get(llamadas.size() - 1);
        assertThat(rangoHoy[0]).isEqualTo(hoy);
        assertThat(rangoHoy[1]).isEqualTo(hoy);

        // 5. Cambiar a HISTORICO -> invoca con [null, null] y prioriza mesonero asignado sobre "Sin asignar"
        int llamadasAntesHist = llamadas.size();
        enEdt(() -> sistema.getComboPeriodoMesoneros().setSelectedItem(PeriodoEstadisticaMesonero.HISTORICO));
        esperarHasta(() -> llamadas.size() > llamadasAntesHist
                && enEdt(() -> sistema.getTableMesonerosDashboard().getRowCount() == 3), 4000);
        LocalDate[] rangoHist = llamadas.get(llamadas.size() - 1);
        assertThat(rangoHist[0]).isNull();
        assertThat(rangoHist[1]).isNull();
        assertThat(enEdt(() -> sistema.getLblTopMesoneroDestacado().getText())).contains("Ana &amp; &lt;Luis&gt;");

        // 6. Rango PERSONALIZADO inválido (desde > hasta) NO dispara consulta y avisa en etiqueta
        int llamadasAntesInvalido = llamadas.size();
        enEdt(() -> {
            JComboBox<PeriodoEstadisticaMesonero> combo = sistema.getComboPeriodoMesoneros();
            combo.setSelectedItem(PeriodoEstadisticaMesonero.PERSONALIZADO);
            JSpinner spDesde = sistema.getSpinnerDesdeMesoneros();
            JSpinner spHasta = sistema.getSpinnerHastaMesoneros();
            spDesde.setValue(Date.from(LocalDate.of(2026, 12, 20).atStartOfDay(ZoneId.systemDefault()).toInstant()));
            spHasta.setValue(Date.from(LocalDate.of(2026, 12, 10).atStartOfDay(ZoneId.systemDefault()).toInstant()));
            sistema.getBtnVerMesoneros().doClick();
        });
        Thread.sleep(250);
        assertThat(llamadas).hasSize(llamadasAntesInvalido);
        JLabel lblPeriodo = enEdt(sistema::getLblPeriodoMesonerosActivo);
        assertThat(enEdt(lblPeriodo::getText)).contains("Rango inválido");

        // 7. Rango PERSONALIZADO válido sí dispara consulta con las fechas elegidas
        enEdt(() -> {
            sistema.getSpinnerDesdeMesoneros().setValue(
                    Date.from(LocalDate.of(2026, 12, 1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
            sistema.getSpinnerHastaMesoneros().setValue(
                    Date.from(LocalDate.of(2026, 12, 15).atStartOfDay(ZoneId.systemDefault()).toInstant()));
            sistema.getBtnVerMesoneros().doClick();
        });
        esperarHasta(() -> llamadas.size() > llamadasAntesInvalido, 4000);
        LocalDate[] rangoPers = llamadas.get(llamadas.size() - 1);
        assertThat(rangoPers[0]).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(rangoPers[1]).isEqualTo(LocalDate.of(2026, 12, 15));
    }

    @Test
    void panelMesonerosSinSolapesEn1024A150Y1366A100() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        ClienteRepositorioMemoria repo = new ClienteRepositorioMemoria()
                .conEstadisticasMesoneros((desde, hasta) -> List.of(
                        new ItemEstadisticaMesoneroDto("Carlos Ruiz", true, 6, 1,
                                new BigDecimal("180.00"), new BigDecimal("7200.00"),
                                new BigDecimal("15.00"), null)));

        enEdt(() -> {
            sistema.fijarClienteRepositorioParaPruebas(repo);
            JTabbedPane tabs = sistema.getJTabbedPane1();
            for (int i = 0; i < tabs.getTabCount(); i++) {
                if ("Dashboard".equals(tabs.getTitleAt(i))) {
                    tabs.setSelectedIndex(i);
                    break;
                }
            }
            sistema.getTabDashboardInterno().setSelectedIndex(2);
            sistema.getTabLeftDashboard().setSelectedIndex(1);
        });

        int[][] casos = {{1024, 640, 150}, {1366, 768, 100}};
        for (int[] c : casos) {
            EscalaTexto.fijarNivelParaPruebas(c[2]);
            enEdt(() -> {
                sistema.setBounds(0, 0, c[0], c[1]);
                sistema.setVisible(true);
                sistema.revalidate();
            });
            Thread.sleep(150);
            Component pnl = enEdt(() -> sistema.getTabLeftDashboard().getComponentAt(1));
            List<DetectorSolapesUi.Hallazgo> hallazgos = enEdt(() -> DetectorSolapesUi.analizar((Container) pnl));
            assertThat(hallazgos)
                    .as("Hallazgos en %dx%d @%d%%", c[0], c[1], c[2])
                    .isEmpty();
        }
    }

    private void esperarHasta(Check condicion, long timeoutMs) throws Exception {
        long fin = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < fin) {
            if (condicion.ok()) return;
            Thread.sleep(50);
        }
        assertThat(condicion.ok()).as("Condición esperada en %d ms", timeoutMs).isTrue();
    }

    @FunctionalInterface
    private interface Check {
        boolean ok() throws Exception;
    }
}
