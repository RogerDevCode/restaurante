package Vista;

import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.concurrent.Callable;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScrollDestacadoPestanasUiTest extends UiTestBase {

    @Test
    void scrollDePestanaPulsaAlEntrarConDesborde() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            Sistema sistema = SistemaUiFixture.crearSistema(this);
            JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
            int idxAcerca = enEdt(() -> tabs.indexOfTab("Acerca de"));
            assertThat(idxAcerca).isGreaterThanOrEqualTo(0);
            enEdt(() -> {
                sistema.setBounds(0, 0, 1024, 640);
                tabs.setSelectedIndex(0);
                sistema.setVisible(true);
                sistema.validate();
            });
            esperarCondicionOfallar(() -> seguro(() -> sistema.isShowing()),
                    Duration.ofSeconds(3), "sistema visible");
            enEdt(() -> sistema.validate());
            JScrollPane scroll = enEdt(() -> buscarScrollEn(tabs.getComponentAt(idxAcerca)));
            assertThat(scroll).as("scroll externo de Acerca de").isNotNull();
            enEdt(() -> { });
            assertThat(enEdt(() -> ScrollDestacado.estado(scroll)))
                    .isEqualTo(ScrollDestacado.Estado.NEUTRO);
            assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isZero();

            enEdt(() -> {
                tabs.setSelectedIndex(idxAcerca);
                sistema.validate();
            });
            esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.hayDesbordeVertical(scroll)),
                    Duration.ofSeconds(3), "desborde de Acerca de");
            esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll)
                            == ScrollDestacado.Estado.PULSANDO),
                    Duration.ofSeconds(1), "pulso al entrar a la pestaña");
            esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll)
                            == ScrollDestacado.Estado.DESTACADO),
                    Duration.ofSeconds(2), "destacado tras el pulso");
            assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll)))
                    .isGreaterThanOrEqualTo(1);
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
        }
    }

    @Test
    void scrollExternoDelSplitCoherenteConDesborde() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            Sistema sistema = SistemaUiFixture.crearSistema(this);
            PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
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
            esperarCondicionOfallar(() -> seguro(() -> split.getBtnCobrar().isShowing()),
                    Duration.ofSeconds(3), "Split visible");
            esperarCondicionOfallar(() -> seguro(() -> tituloSplitEstable(sistema.getJTabbedPane1())),
                    Duration.ofSeconds(6), "título Split restaurado");

            enEdt(() -> {
                sistema.setBounds(0, 0, 1024, 640);
                sistema.validate();
            });
            esperarCondicionOfallar(() -> seguro(() -> split.getBtnCobrar().isShowing()),
                    Duration.ofSeconds(3), "Split visible 1024");
            enEdt(() -> sistema.validate());
            JScrollPane scroll = enEdt(() -> buscarScrollAncestro(split));
            assertThat(scroll).as("scroll externo del Split").isNotNull();
            verificarCoherencia(scroll, "Split 1024x640 150%");

            int anchoPrevio = enEdt(() -> scroll.getViewport().getWidth());
            EscalaTexto.fijarNivelParaPruebas(100);
            enEdt(() -> {
                sistema.setBounds(0, 0, 2732, 768);
                sistema.validate();
            });
            esperarCondicionOfallar(() -> seguro(() -> scroll.getViewport().getWidth() != anchoPrevio),
                    Duration.ofSeconds(3), "viewport ensanchado");
            enEdt(() -> sistema.validate());
            verificarCoherencia(scroll, "Split 2732x768 100%");
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
        }
    }

    private void verificarCoherencia(JScrollPane scroll, String etiqueta) throws Exception {
        esperarCondicionOfallar(() -> seguro(() -> scroll.getViewport().getExtentSize().height > 0),
                Duration.ofSeconds(2), etiqueta + " extent listo");
        enEdt(() -> { });
        esperarCondicionOfallar(() -> seguro(() -> {
            boolean desborda = ScrollDestacado.hayDesbordeVertical(scroll);
            return ScrollDestacado.estado(scroll) == (desborda
                    ? ScrollDestacado.Estado.DESTACADO
                    : ScrollDestacado.Estado.NEUTRO);
        }), Duration.ofSeconds(2), etiqueta + " coherencia estado/desborde");
    }

    private boolean tituloSplitEstable(JTabbedPane tabs) {
        try {
            return enEdt(() -> {
                Component t = buscarTitulo(tabs.getComponentAt(tabs.indexOfTab("Atención Directa (Split)")));
                return t instanceof JLabel lbl && "ATENCIÓN DIRECTA (SPLIT)".equals(lbl.getText());
            });
        } catch (Exception ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Component buscarTitulo(Component raiz) {
        if (raiz instanceof JLabel && "uxTituloEncabezado".equals(raiz.getName())) {
            return raiz;
        }
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component hallado = buscarTitulo(h);
                if (hallado != null) {
                    return hallado;
                }
            }
        }
        return null;
    }

    private static JScrollPane buscarScrollEn(Component c) {
        if (c instanceof JScrollPane sp
                && sp.getVerticalScrollBarPolicy() != JScrollPane.VERTICAL_SCROLLBAR_NEVER) {
            return sp;
        }
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JScrollPane sp = buscarScrollEn(h);
                if (sp != null) {
                    return sp;
                }
            }
        }
        return null;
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

    private boolean seguro(Callable<Boolean> tarea) {
        try {
            return Boolean.TRUE.equals(enEdt(tarea));
        } catch (Exception ex) {
            return false;
        }
    }
}
