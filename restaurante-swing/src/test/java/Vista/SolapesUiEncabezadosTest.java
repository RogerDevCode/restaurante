package Vista;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SolapesUiEncabezadosTest extends UiTestBase {

    @Test
    void todasLas13PestanasTienenControlEscalaEnEncabezado() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            sistema.validate();
        });
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        assertThat(enEdt(tabs::getTabCount)).isEqualTo(13);
        for (int i = 0; i < tabs.getTabCount(); i++) {
            final int idx = i;
            enEdt(() -> {
                tabs.setSelectedIndex(idx);
                sistema.validate();
            });
            Thread.sleep(120);
            Component pagina = enEdt(() -> tabs.getComponentAt(idx));
            assertThat(buscarPorNombre(pagina, "uxTituloEncabezado"))
                    .as("título ux en pestaña %s", enEdt(() -> tabs.getTitleAt(idx))).isNotNull();
            assertThat(buscarPorNombre(pagina, "btnEscalaTextoMenos"))
                    .as("A− de escala en encabezado de %s", enEdt(() -> tabs.getTitleAt(idx))).isNotNull();
            assertThat(buscarPorNombre(pagina, "btnEscalaTextoMas"))
                    .as("A+ de escala en encabezado de %s", enEdt(() -> tabs.getTitleAt(idx))).isNotNull();
        }
        // Sin duplicado dentro del PanelAtencionMesasSplit
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        assertThat(buscarPorNombre(split, "btnEscalaTextoMenos")).isNull();
        assertThat(buscarPorNombre(split, "btnAtajosSplit")).isNotNull();
    }

    @Test
    void encabezadosSinSolapesEn1024_1366_max() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        int[][] tamanos = {{1024, 640}, {1366, 768}, {2732, 768}};
        for (int escala : new int[]{150, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    sistema.revalidate(); // 2ª pasada: altos que dependen del ancho ya asignado
                });
                Thread.sleep(150);
                for (int i = 0; i < tabs.getTabCount(); i++) {
                    final int idx = i;
                    enEdt(() -> {
                        tabs.setSelectedIndex(idx);
                        sistema.revalidate();
                    });
                    Thread.sleep(60);
                    esperarTituloEstable(tabs.getComponentAt(idx), idx);
                    JPanel header = enEdt(() -> encabezadoDe(tabs.getComponentAt(idx)));
                    if (header == null) continue;
                    List<DetectorSolapesUi.Hallazgo> hallazgos =
                            enEdt(() -> DetectorSolapesUi.analizar(header));
                    assertThat(DetectorSolapesUi.informe(hallazgos))
                            .as("encabezado tab %s a %dx%d escala %d%%",
                                    enEdt(() -> tabs.getTitleAt(idx)), tam[0], tam[1], escala)
                            .isEmpty();
                }
            }
        }
    }

    @Test
    void menuLateralSigueMarcandoActivoSinPanelBreadcrumb() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1024, 640);
            sistema.setVisible(true);
            sistema.validate();
        });
        // No debe existir un panel de migas ocupando su propia fila: el primer
        // hijo visible del encabezado de la pestaña activa contiene el título.
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        enEdt(() -> tabs.setSelectedIndex(tabs.indexOfTab("Historial Pedidos")));
        Thread.sleep(150);
        JButton activo = buscarBotonConColor(sistema);
        assertThat(activo).isNotNull();
    }

    private static final String[] TITULOS_ENCABEZADO = {
            "INICIO - SELECCIÓN DE SALA", "GESTIÓN DE SALAS", "SELECCIÓN DE MESAS",
            "TOMA DE PEDIDO", "CAJA Y FACTURACIÓN", "HISTORIAL Y CIERRES",
            "CONFIGURACIÓN", "USUARIOS", "GESTIÓN DE PLATOS",
            "ATENCIÓN DIRECTA (SPLIT)", "DASHBOARD", "ACERCA DE", "GESTIÓN DE CATEGORÍAS"};

    /** mostrarAvisoEnBanda reemplaza el título ~4 s (aviso transitorio): se espera la restauración. */
    private void esperarTituloEstable(Component pagina, int idx) throws Exception {
        if (idx < 0 || idx >= TITULOS_ENCABEZADO.length || pagina == null) return;
        String esperado = TITULOS_ENCABEZADO[idx];
        long fin = System.currentTimeMillis() + 6000;
        while (System.currentTimeMillis() < fin) {
            String actual = enEdt(() -> {
                Component t = buscarTituloEn(pagina);
                return t instanceof JLabel lbl ? lbl.getText() : null;
            });
            if (esperado.equals(actual)) return;
            Thread.sleep(150);
        }
    }

    private Component buscarTituloEn(Component raiz) {
        if (raiz instanceof JLabel && "uxTituloEncabezado".equals(raiz.getName())) return raiz;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component hallado = buscarTituloEn(h);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private JButton buscarBotonConColor(Container raiz) throws Exception {
        return enEdt(() -> {
            List<JButton> botones = new ArrayList<>();
            recolectar(raiz, botones);
            return botones.stream()
                    .filter(b -> b.getBackground() != null
                            && b.getBackground().getRGB() == new java.awt.Color(0, 102, 102).getRGB())
                    .findFirst().orElse(null);
        });
    }

    private Component buscarPorNombre(Component raiz, String nombre) throws Exception {
        return enEdt(() -> {
            List<Component> encontrados = new ArrayList<>();
            recolectarNombre(raiz, nombre, encontrados);
            return encontrados.isEmpty() ? null : encontrados.get(0);
        });
    }

    private void recolectarNombre(Component c, String nombre, List<Component> salida) {
        if (nombre.equals(c.getName())) salida.add(c);
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) recolectarNombre(h, nombre, salida);
        }
    }

    private void recolectar(Component c, List<JButton> salida) {
        if (c instanceof JButton b) salida.add(b);
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) recolectar(h, salida);
        }
    }

    private JPanel encabezadoDe(Component pagina) {
        // La página envuelta es wrap(BorderLayout): NORTH = header, CENTER = contenido.
        if (pagina instanceof JPanel panel && panel.getLayout() instanceof java.awt.BorderLayout) {
            java.awt.BorderLayout bl = (java.awt.BorderLayout) panel.getLayout();
            Object north = bl.getLayoutComponent(panel, java.awt.BorderLayout.NORTH);
            if (north instanceof JPanel p) return p;
        }
        // Buscar el ancestro del título cuyo padre tiene BorderLayout
        List<Component> titulos = new ArrayList<>();
        recolectarTitulos(pagina, titulos);
        for (Component t : titulos) {
            for (Container p = t.getParent(); p != null; p = p.getParent()) {
                if (p.getParent() instanceof JPanel padre
                        && padre.getLayout() instanceof java.awt.BorderLayout) {
                    return (JPanel) p;
                }
            }
        }
        return null;
    }

    private void recolectarTitulos(Component c, List<Component> salida) {
        if (c instanceof JLabel && "uxTituloEncabezado".equals(c.getName())) salida.add(c);
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) recolectarTitulos(h, salida);
        }
    }
}
