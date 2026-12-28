package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JViewport;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SolapesUiAcercaDeTest extends UiTestBase {

    @Test
    void acercaDeSinSolapesNiRecortes() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        int[][] tamanos = {{1024, 640}, {1366, 768}, {2732, 768}};
        for (int escala : new int[]{150, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    tabs.setSelectedIndex(tabs.indexOfTab("Acerca de"));
                    sistema.validate();
                });
                Thread.sleep(250);
                // Esperar a que el aviso transitorio restaure el título del encabezado
                esperarCondicionOfallar(() -> tituloEncabezadoEstable(tabs),
                        java.time.Duration.ofSeconds(6), "título Acerca de restaurado");
                Component pagina = enEdt(() -> tabs.getComponentAt(tabs.indexOfTab("Acerca de")));
                JScrollPane scroll = buscarScroll(pagina);
                assertThat(scroll).as("JScrollPane de Acerca de").isNotNull();
                JViewport vp = enEdt(scroll::getViewport);
                int altoViewport = enEdt(vp::getHeight);
                int altoTotal = enEdt(() -> vp.getViewSize().height);
                assertThat(altoViewport).isGreaterThan(0);
                List<DetectorSolapesUi.Hallazgo> acumulados = new ArrayList<>();
                for (int y = 0; y <= Math.max(0, altoTotal - 1); y += Math.max(80, altoViewport / 2)) {
                    final int posY = y;
                    enEdt(() -> {
                        vp.setViewPosition(new Point(0, Math.min(posY, Math.max(0, altoTotal - altoViewport))));
                        sistema.validate();
                    });
                    Thread.sleep(60);
                    acumulados.addAll(enEdt(() -> DetectorSolapesUi.analizar((Container) pagina)));
                    if (y > altoTotal) break;
                }
                assertThat(DetectorSolapesUi.informe(deduplicar(acumulados)))
                        .as("Acerca de %dx%d escala %d%%", tam[0], tam[1], escala)
                        .isEmpty();
            }
        }
    }

    private boolean tituloEncabezadoEstable(JTabbedPane tabs) {
        try {
            return enEdt(() -> {
                Component t = buscarTitulo(tabs.getComponentAt(tabs.indexOfTab("Acerca de")));
                return t instanceof javax.swing.JLabel lbl && "ACERCA DE".equals(lbl.getText());
            });
        } catch (Exception ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Component buscarTitulo(Component raiz) {
        if (raiz instanceof javax.swing.JLabel && "uxTituloEncabezado".equals(raiz.getName())) return raiz;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component hallado = buscarTitulo(h);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private JScrollPane buscarScroll(Component raiz) throws Exception {
        return enEdt(() -> buscarScrollEn(raiz));
    }

    private JScrollPane buscarScrollEn(Component c) {
        if (c instanceof JScrollPane sp
                && sp.getVerticalScrollBarPolicy() != JScrollPane.VERTICAL_SCROLLBAR_NEVER) return sp;
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JScrollPane hallado = buscarScrollEn(h);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private List<DetectorSolapesUi.Hallazgo> deduplicar(List<DetectorSolapesUi.Hallazgo> hallazgos) {
        return hallazgos.stream()
                .distinct()
                .toList();
    }
}
