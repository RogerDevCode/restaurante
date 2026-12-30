package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Gate global de la anomalia del video app1.mp4, aplicable a todas las
 * pantallas: recorre recursivamente cada JTabbedPane del Sistema (principales
 * y anidados: Empresa, Dashboard, Rendimiento...) y audita cada pagina/JPanel
 * en su estado inicial, SIN desplazar scrolls ni ajustar divisores.
 * Detecta botones habilitados sin rotulo visible, lados de JSplitPane
 * colapsados por debajo del minimo util y acciones ocultas tras un divisor.
 * Complementa a SolapesUiMatrizTest: aquello prueba que nada se pisa;
 * esto prueba que la accion principal se ve y se entiende al primer vistazo.
 */
class AccionableVisibleUiMatrizTest extends UiTestBase {

    @Test
    void todasLasPestanasAccionablesSinScrollNiAjusteDeDivisores() throws Exception {
        int nivelOriginal = EscalaTexto.nivel();
        try {
            Sistema sistema = SistemaUiFixture.crearSistema(this);
            JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
            Set<String> fallos = new LinkedHashSet<>();
            int[][] tamanos = {{1024, 640}, {1366, 768}};
            for (int escala : new int[]{150, 100}) {
                EscalaTexto.fijarNivelParaPruebas(escala);
                for (int[] tam : tamanos) {
                    enEdt(() -> {
                        sistema.setBounds(0, 0, tam[0], tam[1]);
                        sistema.setVisible(true);
                        sistema.revalidate();
                    });
                    Thread.sleep(180);
                    String ctxTam = "@" + tam[0] + "x" + tam[1] + " " + escala + "%";
                    fallos.addAll(formatear(
                            ejecutarEnEdt(() -> DetectorAccionableVisibleUi.analizar(sistema.getContentPane())),
                            "CROMO " + ctxTam));
                    auditarTabPane(sistema, tabs, "", ctxTam, fallos);
                }
            }
            assertThat(String.join("\n", fallos)).isEmpty();
        } finally {
            EscalaTexto.fijarNivelParaPruebas(nivelOriginal);
        }
    }

    private void auditarTabPane(Sistema sistema, JTabbedPane tabPane, String prefijo,
                                 String ctxTam, Set<String> fallos) throws Exception {
        int total = ejecutarEnEdt(tabPane::getTabCount);
        for (int i = 0; i < total; i++) {
            final int idx = i;
            enEdt(() -> {
                tabPane.setSelectedIndex(idx);
                sistema.revalidate();
            });
            Thread.sleep(110);
            String titulo = ejecutarEnEdt(() -> tabPane.getTitleAt(idx));
            Component pagina = ejecutarEnEdt(() -> tabPane.getComponentAt(idx));
            if (pagina instanceof Container cont) {
                restablecerScrolls(cont);
                String ctx = (prefijo.isEmpty() ? titulo : prefijo + "/" + titulo) + " " + ctxTam;
                fallos.addAll(formatear(
                        ejecutarEnEdt(() -> DetectorAccionableVisibleUi.analizar(cont)), ctx));
                List<JTabbedPane> anidados = ejecutarEnEdt(() -> buscarTodos(cont,
                        c -> c instanceof JTabbedPane && c != tabPane).stream()
                        .map(c -> (JTabbedPane) c).toList());
                for (JTabbedPane anidado : anidados) {
                    auditarTabPane(sistema, anidado, titulo, ctxTam, fallos);
                }
            }
        }
    }

    /** Estado inicial de cada scroll (posicion 0): la auditoria no desplaza nada para revelar acciones. */
    private void restablecerScrolls(Container pagina) throws Exception {
        List<JScrollPane> scrolls = ejecutarEnEdt(() -> buscarTodos(pagina,
                c -> c instanceof JScrollPane).stream().map(c -> (JScrollPane) c).toList());
        enEdt(() -> {
            for (JScrollPane sp : scrolls) {
                if (sp.getViewport() != null) {
                    sp.getViewport().setViewPosition(new Point(0, 0));
                }
            }
        });
    }

    private List<String> formatear(List<DetectorAccionableVisibleUi.Hallazgo> hallazgos, String ctx) {
        List<String> out = new ArrayList<>();
        for (var h : hallazgos) {
            out.add(ctx + " -> " + h.tipo() + ": " + h.descripcion());
        }
        return out;
    }
}
