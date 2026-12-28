package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.FontMetrics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.nimbus.NimbusLookAndFeel;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SolapesUiVisiblesRealUiTest extends UiTestBase {

    @Test
    void subtituloEncabezadoCompletoEnTodasLasPestanas() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            Sistema sistema = SistemaUiFixture.crearSistema(this);
            JTabbedPane tabs = ejecutarEnEdt(sistema::getJTabbedPane1);
            int[][] tamanos = {{1024, 640}, {1366, 768}};
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    sistema.validate();
                });
                esperarCondicionOfallar(() -> seguro(() -> sistema.isShowing()
                                && sistema.getJTabbedPane1().getWidth() > 0),
                        Duration.ofSeconds(3), "sistema visible " + tam[0] + "x" + tam[1]);
                for (int i = 0; i < ejecutarEnEdt(tabs::getTabCount); i++) {
                    int idx = i;
                    enEdt(() -> {
                        tabs.setSelectedIndex(idx);
                        sistema.validate();
                    });
                    JLabel desc = esperarDescripcionEncabezado(tabs, idx);
                    boolean cabe = enEdt(() -> {
                        FontMetrics fm = desc.getFontMetrics(desc.getFont());
                        Insets in = desc.getInsets();
                        int necesario = fm.stringWidth(desc.getText())
                                + (in == null ? 0 : in.left + in.right);
                        return desc.getWidth() >= necesario;
                    });
                    assertThat(cabe).as("subtítulo completo tab '%s' %dx%d: width=%d pref=%d texto=%s",
                            enEdt(() -> tabs.getTitleAt(idx)), tam[0], tam[1],
                            ejecutarEnEdt(desc::getWidth), enEdt(() -> desc.getPreferredSize().width),
                            ejecutarEnEdt(desc::getText)).isTrue();
                }
            }
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    @Test
    void usuarioBarraEstadoCompletoEn1024() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            Sistema sistema = SistemaUiFixture.crearSistema(this);
            JLabel usuario = campo(sistema, "lblEstadoUsuario", JLabel.class);
            int[][] tamanos = {{1024, 640}, {1366, 768}};
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    usuario.setText("👤 Administrador (Administrador)");
                    sistema.notificarEstadoBd(true);
                    sistema.validate();
                });
                esperarCondicionOfallar(() -> seguro(() -> sistema.isShowing()
                                && usuario.getWidth() > 0),
                        Duration.ofSeconds(3), "barra estado visible " + tam[0] + "x" + tam[1]);
                boolean completo = esperarCondicion(() -> seguro(() -> {
                    int necesario = AjusteTextoUi.anchoNecesarioEtiqueta(usuario);
                    return usuario.getWidth() >= necesario;
                }), Duration.ofSeconds(2));
                assertThat(completo).as("usuario completo %dx%d: width=%d necesario=%d texto=%s",
                        tam[0], tam[1],
                        ejecutarEnEdt(usuario::getWidth),
                        enEdt(() -> AjusteTextoUi.anchoNecesarioEtiqueta(usuario)),
                        ejecutarEnEdt(usuario::getText)).isTrue();
            }
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    @Test
    void comboModoAtencionMuestraCadaNombreCompleto() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            Sistema sistema = SistemaUiFixture.crearSistema(this);
            JComboBox<String> combo = campo(sistema, "cbModoAtencionGlobal", JComboBox.class);
            String[] nombres = nombresModos();
            assertThat(nombres).hasSize(4);
            int[][] tamanos = {{1024, 640}, {1366, 768}};
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    sistema.notificarEstadoBd(true);
                    sistema.validate();
                });
                esperarCondicionOfallar(() -> seguro(() -> sistema.isShowing()
                                && combo.getWidth() > 0),
                        Duration.ofSeconds(3), "combo modo visible " + tam[0] + "x" + tam[1]);
                boolean todosCaben = esperarCondicion(() -> seguro(() -> {
                    FontMetrics fm = combo.getFontMetrics(combo.getFont());
                    Insets in = combo.getInsets();
                    int maxTexto = 0;
                    for (String nombre : nombres) {
                        maxTexto = Math.max(maxTexto, fm.stringWidth(nombre));
                    }
                    int necesario = maxTexto + (in == null ? 0 : in.left + in.right) + 30;
                    return combo.getWidth() >= necesario;
                }), Duration.ofSeconds(2));
                int maxTexto = enEdt(() -> {
                    FontMetrics fm = combo.getFontMetrics(combo.getFont());
                    int max = 0;
                    for (String nombre : nombres) {
                        max = Math.max(max, fm.stringWidth(nombre));
                    }
                    return max;
                });
                assertThat(todosCaben).as("combo modo completo %dx%d: width=%d necesario~%d",
                        tam[0], tam[1], ejecutarEnEdt(combo::getWidth), maxTexto + 60).isTrue();
                boolean sinSolapeCabecera = enEdt(() -> {
                    JPanel modo = campo(sistema, "panelConmutadorModoGlobal", JPanel.class);
                    JLabel titulo = sistema.getLabelTituloRestaurante();
                    JLabel banner = campo(sistema, "lblBannerTasa", JLabel.class);
                    return !(modo.getBounds().intersects(banner.getBounds())
                            && modo.getBounds().intersection(banner.getBounds()).width > 2)
                            && !(titulo.getBounds().intersects(modo.getBounds())
                            && titulo.getBounds().intersection(modo.getBounds()).width > 2);
                });
                assertThat(sinSolapeCabecera).as("sin solapes en cabecera %dx%d", tam[0], tam[1])
                        .isTrue();
            }
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    @Test
    void cabeceraMesaSplitEnvuelveSinCorte() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            Sistema sistema = SistemaUiFixture.crearSistema(this);
            PanelAtencionMesasSplit split = ejecutarEnEdt(sistema::getPanelSplitScreen);
            JTabbedPane tabs = ejecutarEnEdt(sistema::getJTabbedPane1);
            enEdt(() -> {
                sistema.setBounds(0, 0, 1024, 640);
                sistema.setVisible(true);
                tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
                sistema.validate();
            });
            JLabel cabecera = campo(split, "lblCabeceraMesa", JLabel.class);
            esperarCondicionOfallar(() -> seguro(() -> cabecera.isShowing()
                            && cabecera.getWidth() > 0 && cabecera.getHeight() > 0),
                    Duration.ofSeconds(3), "cabecera Split visible");
            verificarCabeceraEnvuelta(split, cabecera, "sin mesa");

            enEdt(() -> {
                sistema.setBounds(0, 0, 1366, 768);
                sistema.validate();
                split.refrescarPlatos(null);
                split.seleccionarMesa(1, "M1");
                DefaultTableModel modelo = campo(split, "modeloCarrito", DefaultTableModel.class);
                modelo.addRow(new Object[]{1, "Churrasco", 2, "$ 15.00", "$ 30.00", "", "", Boolean.TRUE});
                sistema.validate();
            });
            enEdt(() -> {
                sistema.setBounds(0, 0, 1024, 640);
                sistema.validate();
                split.revalidate();
            });
            esperarCondicionOfallar(() -> seguro(() -> {
                Object plano = cabecera.getClientProperty(AjusteTextoUi.PROP_TEXTO_ENVOLVENTE);
                return plano instanceof String s && s.contains("M1");
            }), Duration.ofSeconds(3), "cabecera Split con mesa M1");
            verificarCabeceraEnvuelta(split, cabecera, "mesa M1");
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    // ---------- helpers ----------

    private void verificarCabeceraEnvuelta(PanelAtencionMesasSplit split, JLabel cabecera, String caso)
            throws Exception {
        boolean ok = esperarCondicion(() -> seguro(() -> {
            Object planoObj = cabecera.getClientProperty(AjusteTextoUi.PROP_TEXTO_ENVOLVENTE);
            if (!(planoObj instanceof String plano) || !plano.startsWith("MESA:")) return false;
            if (cabecera.getText() == null || !cabecera.getText().startsWith("<html>")) return false;
            if (!plano.equals(cabecera.getToolTipText())) return false;
            if (cabecera.getClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL) != null) return false;
            if (cabecera.getHeight() < cabecera.getPreferredSize().height - 1) return false;
            List<DetectorSolapesUi.Hallazgo> hallazgos = DetectorSolapesUi.analizar(split).stream()
                    .filter(h -> h.a() == cabecera
                            && (h.tipo() == DetectorSolapesUi.Tipo.RECORTE_VERTICAL
                            || h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO))
                    .toList();
            return hallazgos.isEmpty();
        }), Duration.ofSeconds(2));
        assertThat(ok).as("cabecera Split envuelta sin corte (%s): texto=%s tip=%s height=%d prefH=%d",
                caso, ejecutarEnEdt(cabecera::getText), ejecutarEnEdt(cabecera::getToolTipText),
                ejecutarEnEdt(cabecera::getHeight), enEdt(() -> cabecera.getPreferredSize().height)).isTrue();
    }

    private JLabel esperarDescripcionEncabezado(JTabbedPane tabs, int idx) throws Exception {
        JLabel[] ref = new JLabel[1];
        esperarCondicionOfallar(() -> seguro(() -> {
            Component pagina = tabs.getComponentAt(idx);
            JLabel desc = buscarEtiqueta(pagina, "uxDescEncabezado");
            if (desc == null || !desc.isShowing() || desc.getWidth() <= 0
                    || desc.getText() == null || !desc.getText().startsWith("—")) {
                return false;
            }
            ref[0] = desc;
            return true;
        }), Duration.ofSeconds(6), "subtítulo estable tab " + idx);
        return ref[0];
    }

    private JLabel buscarEtiqueta(Component raiz, String nombre) {
        if (raiz instanceof JLabel lbl && nombre.equals(lbl.getName())) return lbl;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JLabel hallado = buscarEtiqueta(h, nombre);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private String[] nombresModos() {
        try {
            Field f = Sistema.class.getDeclaredField("NOMBRES_MODOS_ATENCION");
            f.setAccessible(true);
            return (String[]) f.get(null);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Sin NOMBRES_MODOS_ATENCION", ex);
        }
    }

    private String activarNimbus() throws Exception {
        String previo = enEdt(() -> UIManager.getLookAndFeel() != null
                ? UIManager.getLookAndFeel().getClass().getName() : null);
        enEdt(() -> {
            try {
                UIManager.setLookAndFeel(new NimbusLookAndFeel());
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        return previo;
    }

    private void restaurarLaf(String lafPrevio) throws Exception {
        if (lafPrevio != null) {
            enEdt(() -> {
                try {
                    UIManager.setLookAndFeel(lafPrevio);
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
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

    private boolean seguro(Callable<Boolean> tarea) {
        try {
            return Boolean.TRUE.equals(enEdt(tarea));
        } catch (Exception ex) {
            return false;
        }
    }
}
