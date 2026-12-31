package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Modelo.Platos;
import Modelo.Salas;
import Servicio.PoliticaAcceso;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class AccesibilidadHighFixesUiTest extends UiTestBase {

    @Test
    void splitControlesInteractivosSonFocuseablesYBotonesCantidadTienenNombreAccesible() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);

        enEdt(() -> {
            Component paginaSplit = tabs.getComponentAt(tabs.indexOfTab("Atención Directa (Split)"));
            PanelAtencionMesasSplit split = buscarSplit(paginaSplit);
            assertThat(split).as("PanelAtencionMesasSplit en Sistema").isNotNull();

            Salas sala = new Salas();
            sala.setId(1);
            sala.setNombre("Principal");
            sala.setMesas(2);
            split.actualizarSalas(List.of(sala), Map.of(1, "P"));

            Component btnAtajos = buscarPorNombre(split, "btnAtajosSplit");
            assertThat(btnAtajos).isInstanceOf(JButton.class);
            assertThat(btnAtajos.isFocusable()).as("btnAtajosSplit focusable").isTrue();

            JButton btnAdd = buscarBotonPorTexto(split, "Agregar");
            assertThat(btnAdd).isNotNull();
            assertThat(btnAdd.isFocusable()).as("btnAddPlato focusable").isTrue();

            JButton btnLimpiarBuscar = buscarBotonPorTexto(split, "✖");
            assertThat(btnLimpiarBuscar).isNotNull();
            assertThat(btnLimpiarBuscar.isFocusable()).as("btnLimpiarBuscar focusable").isTrue();

            JCheckBox chkImprimir = buscarCheckPorTexto(split, "Imprimir Comanda");
            assertThat(chkImprimir).isNotNull();
            assertThat(chkImprimir.isFocusable()).as("chkImprimirComanda focusable").isTrue();

            JButton btnTabSala = buscarBotonPorTexto(split, "Principal (P)");
            assertThat(btnTabSala).isNotNull();
            assertThat(btnTabSala.isFocusable()).as("btnTabSala focusable").isTrue();

            JButton btnMenos = buscarBotonPorTooltip(split, "Disminuir cantidad");
            JButton btnMas = buscarBotonPorTooltip(split, "Aumentar cantidad");
            assertThat(btnMenos).isNotNull();
            assertThat(btnMas).isNotNull();
            assertThat(btnMenos.getAccessibleContext().getAccessibleName()).isEqualTo("Disminuir cantidad");
            assertThat(btnMas.getAccessibleContext().getAccessibleName()).isEqualTo("Aumentar cantidad");
        });
    }

    @Test
    void pieLegalAcercaDeCumpleContrasteAaYTieneTooltip() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);

        enEdt(() -> {
            Component pagina = tabs.getComponentAt(tabs.indexOfTab("Acerca de"));
            Component pie = buscarPorNombre(pagina, "lblPieLegalAcercaDe");
            assertThat(pie).isInstanceOf(JLabel.class);
            JLabel lbl = (JLabel) pie;
            assertThat(lbl.getToolTipText()).isEqualTo(lbl.getText());
            assertThat(contrasteWcag(lbl.getForeground(), Color.WHITE))
                    .as("contraste WCAG AA de lblPieLegalAcercaDe")
                    .isGreaterThanOrEqualTo(4.5);
        });
    }

    @Test
    void ventaDirectaResumenCocinaConservaListaCompletaEnTooltip() throws Exception {
        Platos p1 = crearPlato(1, "Pollo a la Brasa Familiar con Papas y Ensalada");
        Platos p2 = crearPlato(2, "Parrilla Especial Mixta para Compartir");

        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of(p1, p2));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        when(pol.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).thenReturn(true);

        Frame owner = registrar(enEdt(() -> new Frame("owner-vd-a11y")));
        DialogoVentaDirecta dlg = registrar(enEdt(() -> DialogoVentaDirecta.crearParaPrueba(
                owner, platosCtrl, pedidosCtrl, pol,
                new BigDecimal("50.0000"), BigDecimal.ZERO, "Caja 1", true, r -> {})));

        enEdt(() -> {
            dlg.agregarPlatoAlCarrito(p1, 1);
            dlg.agregarPlatoAlCarrito(p2, 1);

            JLabel resumen = (JLabel) buscarPorNombre(dlg, "lblResumenCocinaVD");
            assertThat(resumen).isNotNull();
            assertThat(resumen.getText()).contains("…");
            assertThat(resumen.getToolTipText())
                    .contains("Pollo a la Brasa Familiar con Papas y Ensalada")
                    .contains("Parrilla Especial Mixta para Compartir");
        });
    }

    private static Platos crearPlato(int id, String nombre) {
        Platos p = new Platos(id, nombre, new BigDecimal("10.00"), "2026-12-31");
        p.setMonedaBase("USD");
        p.setPrecioUsd(new BigDecimal("10.00"));
        p.setAplicaIva(false);
        p.setPrecioIncluyeIva(false);
        p.setCategoriaVaACocina(true);
        return p;
    }

    private static PanelAtencionMesasSplit buscarSplit(Component raiz) {
        if (raiz instanceof PanelAtencionMesasSplit s) return s;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                PanelAtencionMesasSplit res = buscarSplit(h);
                if (res != null) return res;
            }
        }
        return null;
    }

    private static double contrasteWcag(Color fg, Color bg) {
        double l1 = luminancia(fg);
        double l2 = luminancia(bg);
        double max = Math.max(l1, l2);
        double min = Math.min(l1, l2);
        return (max + 0.05) / (min + 0.05);
    }

    private static double luminancia(Color c) {
        double r = canal(c.getRed());
        double g = canal(c.getGreen());
        double b = canal(c.getBlue());
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double canal(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    private static Component buscarPorNombre(Component raiz, String nombre) {
        if (raiz == null) return null;
        if (nombre.equals(raiz.getName())) return raiz;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component res = buscarPorNombre(h, nombre);
                if (res != null) return res;
            }
        }
        return null;
    }

    private static JButton buscarBotonPorTexto(Component raiz, String texto) {
        if (raiz instanceof JButton b && texto.equals(b.getText())) return b;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JButton res = buscarBotonPorTexto(h, texto);
                if (res != null) return res;
            }
        }
        return null;
    }

    private static JButton buscarBotonPorTooltip(Component raiz, String fragmento) {
        if (raiz instanceof JButton b && b.getToolTipText() != null && b.getToolTipText().contains(fragmento)) return b;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JButton res = buscarBotonPorTooltip(h, fragmento);
                if (res != null) return res;
            }
        }
        return null;
    }

    private static JCheckBox buscarCheckPorTexto(Component raiz, String texto) {
        if (raiz instanceof JCheckBox c && texto.equals(c.getText())) return c;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JCheckBox res = buscarCheckPorTexto(h, texto);
                if (res != null) return res;
            }
        }
        return null;
    }
}
