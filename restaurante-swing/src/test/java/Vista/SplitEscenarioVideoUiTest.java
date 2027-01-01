package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regresión del escenario del video app2.mp4: Atención Directa (Split) con sala
 * de 20 mesas y catálogo de 60 platos debe mostrar mapa + catálogo/comanda en el
 * primer vistazo, sin scroll horizontal global ni área vacía hasta mover barras.
 */
class SplitEscenarioVideoUiTest extends UiTestBase {

    @Test
    void sinScrollHorizontalNiVacioInicialEnEscenarioDelVideo() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        prepararEscenario(sistema, split);
        try {
            for (int[] tam : new int[][]{{1024, 640}, {1366, 768}}) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    JTabbedPane tabs = sistema.getJTabbedPane1();
                    tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
                    sistema.validate();
                    sistema.repaint();
                });
                esperarSplitVisible(sistema, split);

                JScrollPane scroll = buscarScrollAncestro(split);
                assertThat(enEdt(() -> scroll.getHorizontalScrollBarPolicy()))
                        .as("Split no debe permitir scroll horizontal global a %dx%d", tam[0], tam[1])
                        .isEqualTo(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
                assertThat(enEdt(() -> scroll.getHorizontalScrollBar().isVisible()))
                        .as("barra horizontal global visible a %dx%d", tam[0], tam[1])
                        .isFalse();
                assertThat(enEdt(() -> scroll.getViewport().getViewSize().width))
                        .as("ancho del contenido no debe superar el viewport a %dx%d", tam[0], tam[1])
                        .isLessThanOrEqualTo(enEdt(() -> scroll.getViewport().getExtentSize().width) + 1);
                assertThat(enEdt(() -> scroll.getViewport().getViewPosition().x))
                        .as("viewport debe estar en x=0 a %dx%d", tam[0], tam[1])
                        .isZero();

                JScrollPane scrollMesas = campo(split, "scrollMesas", JScrollPane.class);
                JScrollPane scrollCatalogo = scrollDe(campo(split, "tblCatalogoPlatos", JTable.class));
                JScrollPane scrollCarrito = scrollDe(campo(split, "tblCarrito", JTable.class));
                Rectangle vista = enEdt(() -> scroll.getViewport().getViewRect());

                assertThat(areaVisible(scroll, scrollMesas, vista))
                        .as("mapa de mesas visible al entrar a %dx%d (vista=%s, rect=%s)", tam[0], tam[1], vista, rectEnVista(scroll, scrollMesas))
                        .isTrue();
                assertThat(areaVisible(scroll, scrollCatalogo, vista))
                        .as("catálogo visible al entrar a %dx%d (vista=%s, rect=%s)", tam[0], tam[1], vista, rectEnVista(scroll, scrollCatalogo))
                        .isTrue();
                assertThat(areaVisible(scroll, scrollCarrito, vista))
                        .as("comanda visible al entrar a %dx%d (vista=%s, rect=%s)", tam[0], tam[1], vista, rectEnVista(scroll, scrollCarrito))
                        .isTrue();

                JSplitPane principal = buscarSplitHorizontal(split);
                int divider = enEdt(principal::getDividerLocation);
                int ancho = enEdt(principal::getWidth);
                assertThat(divider)
                        .as("divisor horizontal válido a %dx%d", tam[0], tam[1])
                        .isGreaterThanOrEqualTo(250)
                        .isLessThanOrEqualTo(ancho - 300);
                assertThat(enEdt(() -> principal.getLeftComponent().getWidth()))
                        .as("lado izquierdo del Split no colapsado")
                        .isGreaterThan(200);
                assertThat(enEdt(() -> principal.getRightComponent().getWidth()))
                        .as("lado derecho del Split no colapsado")
                        .isGreaterThan(250);
            }
        } finally {
            enEdtIgnore(() -> {
                Sistema sistemaDisposable = sistema;
                sistemaDisposable.dispose();
            });
        }
    }

    @Test
    void tarjetasMesaNoRecortanTextoVerticalEn100Ni150() throws Exception {
        String capturaDir = System.getProperty("split.captura.dir");
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        try {
            int[][] casos = {{1366, 768, 100}, {1366, 768, 150}, {1024, 640, 150}};
            for (int[] caso : casos) {
                int w = caso[0], h = caso[1], escala = caso[2];
                EscalaTexto.fijarNivelParaPruebas(escala);
                prepararEscenario(sistema, split);
                enEdt(() -> {
                    sistema.setBounds(0, 0, w, h);
                    sistema.validate();
                    sistema.repaint();
                });
                esperarSplitVisible(sistema, split);

                javax.swing.JPanel grilla = campo(split, "panelGrillaMesas", javax.swing.JPanel.class);
                assertThat(enEdt(grilla::getComponentCount)).isEqualTo(20);
                for (int i = 0; i < 20; i++) {
                    final int idx = i;
                    int[] alturas = enEdt(() -> {
                        JButton b = (JButton) grilla.getComponent(idx);
                        int natural = b.getUI().getPreferredSize(b).height;
                        return new int[]{b.getHeight(), b.getPreferredSize().height, natural};
                    });
                    assertThat(alturas[1])
                            .as("preferredHeight tarjeta %d a %dx%d %d%% >= natural %d", idx + 1, w, h, escala, alturas[2])
                            .isGreaterThanOrEqualTo(alturas[2]);
                    assertThat(alturas[0])
                            .as("height real tarjeta %d a %dx%d %d%% >= natural %d", idx + 1, w, h, escala, alturas[2])
                            .isGreaterThanOrEqualTo(alturas[2]);
                }

                if (capturaDir != null && !capturaDir.isBlank()) {
                    java.nio.file.Path outDir = java.nio.file.Path.of(capturaDir);
                    java.nio.file.Files.createDirectories(outDir);
                    java.awt.image.BufferedImage img = enEdt(() -> {
                        java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(
                                sistema.getWidth(), sistema.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                        java.awt.Graphics2D g2 = bi.createGraphics();
                        sistema.paintAll(g2);
                        g2.dispose();
                        return bi;
                    });
                    javax.imageio.ImageIO.write(img, "png",
                            outDir.resolve("split_" + w + "x" + h + "_" + escala + ".png").toFile());
                }
            }
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            enEdtIgnore(sistema::dispose);
        }
    }

    @Test
    void conservaLayoutAlCambiarTamanoYVolverAlSplit() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        prepararEscenario(sistema, split);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
            sistema.validate();
        });
        esperarSplitVisible(sistema, split);

        enEdt(() -> {
            sistema.setBounds(0, 0, 1024, 640);
            sistema.validate();
            sistema.repaint();
        });
        esperarSplitVisible(sistema, split);
        JScrollPane scroll = buscarScrollAncestro(split);
        JSplitPane principal = buscarSplitHorizontal(split);
        assertThat(enEdt(() -> scroll.getViewport().getViewSize().width))
                .isLessThanOrEqualTo(enEdt(() -> scroll.getViewport().getExtentSize().width) + 1);
        assertThat(enEdt(() -> principal.getDividerLocation())).isGreaterThanOrEqualTo(250);
        assertThat(enEdt(() -> principal.getRightComponent().getWidth())).isGreaterThan(250);

        enEdt(() -> {
            tabs.setSelectedIndex(tabs.indexOfTab("Salas"));
            tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
            sistema.validate();
            sistema.repaint();
        });
        esperarSplitVisible(sistema, split);
        assertThat(enEdt(() -> scroll.getViewport().getViewPosition().x)).isZero();
        assertThat(enEdt(() -> scroll.getViewport().getViewSize().width))
                .isLessThanOrEqualTo(enEdt(() -> scroll.getViewport().getExtentSize().width) + 1);
        assertThat(areaVisible(scroll, campo(split, "scrollMesas", JScrollPane.class),
                enEdt(() -> scroll.getViewport().getViewRect())))
                .as("mapa visible al volver al Split")
                .isTrue();
    }

    private boolean areaVisible(JScrollPane outer, Component componente, Rectangle vista) throws Exception {
        Rectangle r = rectEnVista(outer, componente);
        if (r == null) return false;
        Rectangle inter = vista.intersection(r);
        return inter.width > 0 && inter.height > 0;
    }

    private static JScrollPane scrollDe(Component componente) {
        for (Container p = componente.getParent(); p != null; p = p.getParent()) {
            if (p instanceof JScrollPane sp) {
                return sp;
            }
        }
        throw new AssertionError("Sin JScrollPane ancestro");
    }

    private Rectangle rectEnVista(JScrollPane outer, Component componente) throws Exception {
        return enEdt(() -> {
            if (componente == null || !componente.isShowing()) {
                return null;
            }
            return SwingUtilities.convertRectangle(
                    componente.getParent(), componente.getBounds(), outer.getViewport().getView());
        });
    }

    private JSplitPane buscarSplitHorizontal(Container raiz) {
        List<Component> splits = buscarTodos(raiz, c -> c instanceof JSplitPane sp
                && sp.getOrientation() == JSplitPane.HORIZONTAL_SPLIT);
        assertThat(splits).as("JSplitPane horizontal del Split").isNotEmpty();
        return (JSplitPane) splits.get(0);
    }

    private void esperarSplitVisible(Sistema sistema, PanelAtencionMesasSplit split) throws Exception {
        esperarCondicionOfallar(() -> {
            try {
                return enEdt(() -> split.isShowing() && split.getWidth() > 100 && split.getHeight() > 100
                        && buscarScrollAncestro(split).getViewport().getExtentSize().width > 100
                        && buscarSplitHorizontal(split).getDividerLocation() > 0);
            } catch (Exception ex) {
                return false;
            }
        }, Duration.ofSeconds(5), "Split visible y con layout inicial");
        Thread.sleep(150);
    }

    private void prepararEscenario(Sistema sistema, PanelAtencionMesasSplit split) throws Exception {
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            fijarCampo(split, "idSalaSeleccionada", 1);
            fijarCampo(split, "nombreSalaSeleccionada", "SALA PRINCIPAL");
            fijarCampo(split, "cantMesasSalaSeleccionada", 20);
            try {
                Method mostrarMesas = PanelAtencionMesasSplit.class.getDeclaredMethod(
                        "mostrarMesasEnGrilla", java.util.Map.class, java.util.Map.class, java.util.Map.class);
                mostrarMesas.setAccessible(true);
                mostrarMesas.invoke(split, Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap());
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
            DefaultTableModel cat = campo(split, "modeloCatalogoPlatos", DefaultTableModel.class);
            cat.setRowCount(0);
            for (int i = 1; i <= 60; i++) {
                cat.addRow(new Object[]{i, "Plato Demo #" + i, "$ 12.00 (Bs. 11400.00)"});
            }
            split.seleccionarMesaParaComanda(1, "P-1", -1);
            JTabbedPane tabs = sistema.getJTabbedPane1();
            tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
            sistema.validate();
            sistema.repaint();
        });
        esperarSplitVisible(sistema, split);
    }

    private JScrollPane buscarScrollAncestro(Component c) throws Exception {
        return enEdt(() -> {
            for (Container p = c.getParent(); p != null; p = p.getParent()) {
                if (p instanceof JScrollPane sp) {
                    return sp;
                }
            }
            return null;
        });
    }

    private static <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field f = contenedor.getClass().getDeclaredField(nombreCampo);
            f.setAccessible(true);
            return tipo.cast(f.get(contenedor));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Sin campo " + nombreCampo, ex);
        }
    }

    private static void fijarCampo(Object contenedor, String nombreCampo, Object valor) {
        try {
            Field f = contenedor.getClass().getDeclaredField(nombreCampo);
            f.setAccessible(true);
            f.set(contenedor, valor);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Sin campo " + nombreCampo, ex);
        }
    }

    private static void enEdtIgnore(ThrowingRunnable tarea) {
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    tarea.run();
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
