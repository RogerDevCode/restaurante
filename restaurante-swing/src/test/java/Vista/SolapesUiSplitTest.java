package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SolapesUiSplitTest extends UiTestBase {

    @Test
    void splitSinSolapesEn1024_1366_max() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        prepararMesaOcupada(sistema, split);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        int[][] tamanos = {{1024, 640}, {1366, 768}, {2732, 768}};
        for (int escala : new int[]{150, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
                    sistema.revalidate();
                });
                Thread.sleep(250);
                esperarCondicionOfallar(() -> tituloSplitEstable(tabs),
                        Duration.ofSeconds(6), "título Split restaurado tras aviso");
                // Botón Cobrar accesible completo tras scroll si no cabe en alto
                enEdt(() -> {
                    JButton cobrar = split.getBtnCobrar();
                    cobrar.scrollRectToVisible(cobrar.getBounds());
                    sistema.revalidate();
                });
                Thread.sleep(120);
                Component pagina = enEdt(() -> tabs.getComponentAt(tabs.indexOfTab("Atención Directa (Split)")));
                List<DetectorSolapesUi.Hallazgo> acumulados = new ArrayList<>();
                JScrollPane scrollExterno = buscarScrollAncestro(split);
                if (scrollExterno != null) {
                    int altoVp = enEdt(() -> scrollExterno.getViewport().getHeight());
                    int altoTotal = enEdt(() -> scrollExterno.getViewport().getViewSize().height);
                    for (int y = 0; y <= Math.max(0, altoTotal - 1); y += Math.max(80, altoVp / 2)) {
                        final int posY = y;
                        enEdt(() -> {
                            scrollExterno.getViewport().setViewPosition(
                                    new Point(0, Math.min(posY, Math.max(0, altoTotal - altoVp))));
                            sistema.revalidate();
                        });
                        Thread.sleep(60);
                        acumulados.addAll(enEdt(() -> DetectorSolapesUi.analizar((Container) pagina)));
                        if (y > altoTotal) break;
                    }
                } else {
                    acumulados.addAll(enEdt(() -> DetectorSolapesUi.analizar((Container) pagina)));
                }
                assertThat(DetectorSolapesUi.informe(acumulados.stream().distinct().toList()))
                        .as("Split %dx%d escala %d%%", tam[0], tam[1], escala)
                        .isEmpty();
                JButton cobrar = enEdt(split::getBtnCobrar);
                assertThat(enEdt(cobrar::isShowing)).as("Cobrar visible").isTrue();
            }
        }
    }

    @Test
    void botonesSalaSinTruncado() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        prepararMesaOcupada(sistema, split);
        List<DetectorSolapesUi.Hallazgo> hallazgos =
                enEdt(() -> DetectorSolapesUi.analizar(sistema.getContentPane()));
        boolean truncSala = hallazgos.stream()
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO
                        && h.a() instanceof JButton b
                        && b.getText() != null && b.getText().contains("Principal"));
        assertThat(truncSala).as("botón de sala sin truncar").isFalse();
    }

    @Test
    void totalesLargosYMesoneroLargoNoSePisan() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        prepararMesaOcupada(sistema, split);
        enEdt(() -> {
            javax.swing.JComboBox<Object> cb = campo(split, "cbMesonero", javax.swing.JComboBox.class);
            Modelo.Mesonero largo = new Modelo.Mesonero();
            largo.setId(99);
            largo.setNombreCompleto("María Alejandra Rodríguez de los Santos");
            cb.addItem(largo);
            cb.setSelectedItem(largo);
            JLabel usd = campo(split, "lblTotalUsd", JLabel.class);
            JLabel bs = campo(split, "lblTotalBs", JLabel.class);
            usd.setText("USD $ 12345.67");
            bs.setText(" | Bs. 11698765.43");
            sistema.getJTabbedPane1().setSelectedIndex(
                    sistema.getJTabbedPane1().indexOfTab("Atención Directa (Split)"));
            sistema.setBounds(0, 0, 1024, 640);
            sistema.setVisible(true);
            sistema.revalidate();
        });
        Thread.sleep(250);
        List<DetectorSolapesUi.Hallazgo> hallazgos =
                enEdt(() -> DetectorSolapesUi.analizar(sistema.getContentPane()));
        assertThat(DetectorSolapesUi.informe(hallazgosEnSplit(split, hallazgos)))
                .as("sin solapes dentro del Split")
                .isEmpty();
    }

    @Test
    void sinPermisoOperarMesasNoDejaHueco() throws Exception {
        // Aproximación: se oculta el botón como hace la política sin OPERAR_MESAS
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        prepararMesaOcupada(sistema, split);
        enEdt(() -> {
            buscarBoton(split, "Operaciones de mesa").setVisible(false);
            sistema.revalidate();
        });
        List<DetectorSolapesUi.Hallazgo> hallazgos =
                enEdt(() -> DetectorSolapesUi.analizar(sistema.getContentPane()));
        assertThat(DetectorSolapesUi.informe(hallazgosEnSplit(split, hallazgos)))
                .as("sin solapes dentro del Split")
                .isEmpty();
    }

    @Test
    void cabeceraMesaEnvuelveSinCorteYActualizaTooltip() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        prepararMesaOcupada(sistema, split);
        JLabel cabecera = campo(split, "lblCabeceraMesa", JLabel.class);
        String tooltip = ejecutarEnEdt(cabecera::getToolTipText);
        String plano = ejecutarEnEdt(() ->
                (String) cabecera.getClientProperty(AjusteTextoUi.PROP_TEXTO_ENVOLVENTE));
        String textoHtml = ejecutarEnEdt(cabecera::getText);
        assertThat(tooltip).isEqualTo(plano);
        assertThat(tooltip).startsWith("MESA:");
        assertThat(textoHtml).startsWith("<html>");
        assertThat(enEdt(() -> cabecera.getClientProperty(
                AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL))).isNull();
    }

    @Test
    void conVeinteMesasYCatalogoLargoComandaYBotonesQuedanVisiblesEnPantalla() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(100);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            JTabbedPane tabs = sistema.getJTabbedPane1();
            tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));

            // Simular sala real con 20 mesas y catálogo con 60 platos (escenario del video de reporte)
            fijarCampo(split, "idSalaSeleccionada", 1);
            fijarCampo(split, "nombreSalaSeleccionada", "SALA PRINCIPAL");
            fijarCampo(split, "cantMesasSalaSeleccionada", 20);
            try {
                java.lang.reflect.Method mostrarMesas = PanelAtencionMesasSplit.class.getDeclaredMethod(
                        "mostrarMesasEnGrilla", java.util.Map.class, java.util.Map.class, java.util.Map.class);
                mostrarMesas.setAccessible(true);
                mostrarMesas.invoke(split, java.util.Collections.emptyMap(),
                        java.util.Collections.emptyMap(), java.util.Collections.emptyMap());
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }

            DefaultTableModel cat = campo(split, "modeloCatalogoPlatos", DefaultTableModel.class);
            cat.setRowCount(0);
            for (int i = 1; i <= 60; i++) {
                cat.addRow(new Object[]{i, "Plato Demo #" + i, "$ 12.00 (Bs. 11400.00)"});
            }
            split.seleccionarMesaParaComanda(1, "P-1", -1);
            sistema.validate();
            sistema.repaint();
        });
        Thread.sleep(300);

        JScrollPane scrollExterno = buscarScrollAncestro(split);
        JTable tblCarrito = campo(split, "tblCarrito", JTable.class);
        JButton btnEnviar = campo(split, "btnEnviarCocina", JButton.class);
        JButton btnCobrar = enEdt(split::getBtnCobrar);

        int prefH = enEdt(() -> split.getPreferredSize().height);
        assertThat(prefH)
                .as("Con 20 mesas, PanelAtencionMesasSplit no debe inflar su alto preferido (antes ~2400px)")
                .isLessThanOrEqualTo(680);

        java.awt.Rectangle visRect = enEdt(() -> scrollExterno.getViewport().getViewRect());
        java.awt.Component vpCarrito = enEdt(tblCarrito::getParent);
        java.awt.Rectangle rectCarrito = enEdt(() -> javax.swing.SwingUtilities.convertRectangle(
                vpCarrito.getParent(), vpCarrito.getBounds(), scrollExterno.getViewport().getView()));
        java.awt.Rectangle rectEnviar = enEdt(() -> javax.swing.SwingUtilities.convertRectangle(
                btnEnviar.getParent(), btnEnviar.getBounds(), scrollExterno.getViewport().getView()));
        java.awt.Rectangle rectCobrar = enEdt(() -> javax.swing.SwingUtilities.convertRectangle(
                btnCobrar.getParent(), btnCobrar.getBounds(), scrollExterno.getViewport().getView()));

        java.awt.Rectangle interCarrito = visRect.intersection(rectCarrito);
        assertThat(interCarrito.height)
                .as("Viewport de ITEMS DEL PEDIDO debe verse en pantalla (visRect=%s, rectCarrito=%s)", visRect, rectCarrito)
                .isGreaterThanOrEqualTo(55);
        assertThat(rectCarrito.x + rectCarrito.width)
                .as("El panel derecho no debe desbordar el ancho del monitor (visRect=%s, rectCarrito=%s)", visRect, rectCarrito)
                .isLessThanOrEqualTo(visRect.x + visRect.width);
        assertThat(visRect.contains(rectEnviar))
                .as("Botón Enviar a Cocina debe verse sin desplazarse por debajo del monitor (visRect=%s, rectEnviar=%s)", visRect, rectEnviar)
                .isTrue();
        assertThat(visRect.contains(rectCobrar))
                .as("Botón Cobrar debe verse sin desplazarse por debajo del monitor (visRect=%s, rectCobrar=%s)", visRect, rectCobrar)
                .isTrue();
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

    private boolean ejecutarEnEdtSeguroB(java.util.concurrent.Callable<Boolean> tarea) {
        try { return Boolean.TRUE.equals(enEdt(tarea)); } catch (Exception ex) { return false; }
    }

    private List<DetectorSolapesUi.Hallazgo> hallazgosEnSplit(
            PanelAtencionMesasSplit split, List<DetectorSolapesUi.Hallazgo> hallazgos) {
        return hallazgos.stream()
                .filter(h -> h.a() == split || (h.a() != null && javax.swing.SwingUtilities.isDescendingFrom(h.a(), split)))
                .toList();
    }


    private boolean tituloSplitEstable(JTabbedPane tabs) {
        try {
            return enEdt(() -> {
                Component t = buscarTitulo(
                        tabs.getComponentAt(tabs.indexOfTab("Atención Directa (Split)")));
                return t instanceof JLabel lbl && "ATENCIÓN DIRECTA (SPLIT)".equals(lbl.getText());
            });
        } catch (Exception ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Component buscarTitulo(Component raiz) {
        if (raiz instanceof JLabel && "uxTituloEncabezado".equals(raiz.getName())) return raiz;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component hallado = buscarTitulo(h);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    // ---------- helpers ----------
    private void prepararMesaOcupada(Sistema sistema, PanelAtencionMesasSplit split) throws Exception {
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            split.refrescarPlatos(null);
            split.seleccionarMesa(1, "M1");
            DefaultTableModel modelo = campo(split, "modeloCarrito", DefaultTableModel.class);
            modelo.addRow(new Object[]{1, "Churrasco", 2, "$ 15.00", "$ 30.00", "", "", Boolean.TRUE});
            modelo.addRow(new Object[]{2, "Malta", 1, "$ 2.50", "$ 2.50", "", "", Boolean.TRUE});
            JTabbedPane tabs = sistema.getJTabbedPane1();
            tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
            sistema.revalidate();
        });
        esperarCondicionOfallar(() -> ejecutarEnEdtSeguroB(() -> split.getBtnCobrar().isShowing()),
                Duration.ofSeconds(3), "Split visible con mesa seleccionada");
        Thread.sleep(200);
    }

    private JScrollPane buscarScrollAncestro(Component c) throws Exception {
        return enEdt(() -> {
            for (Container p = c.getParent(); p != null; p = p.getParent()) {
                if (p instanceof JScrollPane sp) return sp;
            }
            return null;
        });
    }

    private JButton buscarBoton(Container raiz, String inicioTexto) {
        List<JButton> encontrados = new ArrayList<>();
        recolectarBotones(raiz, encontrados);
        return encontrados.stream()
                .filter(b -> b.getText() != null && b.getText().startsWith(inicioTexto))
                .findFirst().orElseThrow(() -> new AssertionError("Sin botón " + inicioTexto));
    }

    private void recolectarBotones(Component c, List<JButton> salida) {
        if (c instanceof JButton b) salida.add(b);
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) recolectarBotones(h, salida);
        }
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
}
