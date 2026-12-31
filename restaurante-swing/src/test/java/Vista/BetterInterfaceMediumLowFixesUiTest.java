package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Modelo.Platos;
import Servicio.PoliticaAcceso;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Frame;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class BetterInterfaceMediumLowFixesUiTest extends UiTestBase {

    @Test
    void splitUsaSegoeUiEnBtnAddPlatoYNombreAccesibleEnProgressBar() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);

        enEdt(() -> {
            Component paginaSplit = tabs.getComponentAt(tabs.indexOfTab("Atención Directa (Split)"));
            PanelAtencionMesasSplit split = buscarSplit(paginaSplit);
            assertThat(split).isNotNull();

            JButton btnAdd = buscarBotonPorTexto(split, "Agregar");
            assertThat(btnAdd).isNotNull();
            assertThat(btnAdd.getFont().getName()).isEqualTo("Segoe UI");
            assertThat(btnAdd.getFont().getSize()).isEqualTo(12);

            javax.swing.JProgressBar bar = buscarProgressBar(split);
            assertThat(bar).isNotNull();
            assertThat(bar.getAccessibleContext().getAccessibleName()).isEqualTo("Actualizando mesas");
        });
    }

    @Test
    void ventaDirectaAlineaMontosYTextoLimpioCocina() throws Exception {
        Platos p = new Platos(1, "Cerveza", new BigDecimal("2.00"), "2026-12-31");
        p.setMonedaBase("USD");
        p.setPrecioUsd(new BigDecimal("2.00"));
        p.setAplicaIva(false);
        p.setPrecioIncluyeIva(false);
        p.setCategoriaVaACocina(false);

        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of(p));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        when(pol.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).thenReturn(true);

        Frame owner = registrar(enEdt(() -> new Frame("owner-vd-ml")));
        DialogoVentaDirecta dlg = registrar(enEdt(() -> DialogoVentaDirecta.crearParaPrueba(
                owner, platosCtrl, pedidosCtrl, pol,
                new BigDecimal("50.0000"), BigDecimal.ZERO, "Caja 1", true, r -> {})));

        esperarCondicionOfallar(() -> {
            try {
                return enEdt(() -> ((JTable) buscarPorNombre(dlg, "tblCatalogoVentaDirecta")).getRowCount() == 1);
            } catch (Exception e) {
                return false;
            }
        }, Duration.ofSeconds(5), "catálogo cargado");

        enEdt(() -> {
            JTable tblCat = (JTable) buscarPorNombre(dlg, "tblCatalogoVentaDirecta");
            assertThat(tblCat.getValueAt(0, 3)).isEqualTo("No");

            Component rUsd = tblCat.getCellRenderer(0, 1)
                    .getTableCellRendererComponent(tblCat, "$2.00", false, false, 0, 1);
            assertThat(rUsd).isInstanceOf(JLabel.class);
            assertThat(((JLabel) rUsd).getHorizontalAlignment()).isEqualTo(SwingConstants.RIGHT);
            assertThat(rUsd.getFont().getFamily()).isEqualTo(new Font(Font.MONOSPACED, Font.PLAIN, 12).getFamily());

            JTable tblCar = (JTable) buscarPorNombre(dlg, "tblCarritoVentaDirecta");
            Component rCant = tblCar.getCellRenderer(0, 1)
                    .getTableCellRendererComponent(tblCar, 1, false, false, 0, 1);
            assertThat(((JLabel) rCant).getHorizontalAlignment()).isEqualTo(SwingConstants.CENTER);
        });
    }

    @Test
    void ventaDirectaMuestraErrorAmigableYBotonReintentar() throws Exception {
        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString()))
                .thenThrow(new RuntimeException("SQL boom 123"));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);

        Frame owner = registrar(enEdt(() -> new Frame("owner-vd-err")));
        DialogoVentaDirecta dlg = registrar(enEdt(() -> DialogoVentaDirecta.crearParaPrueba(
                owner, platosCtrl, pedidosCtrl, pol,
                new BigDecimal("50.0000"), BigDecimal.ZERO, "Caja 1", true, r -> {})));

        esperarCondicionOfallar(() -> {
            try {
                return enEdt(() -> buscarPorNombre(dlg, "btnReintentarCatalogoVD").isVisible());
            } catch (Exception e) {
                return false;
            }
        }, Duration.ofSeconds(5), "botón Reintentar visible tras fallo");

        enEdt(() -> {
            JLabel lblEstado = (JLabel) buscarPorNombre(dlg, "lblEstadoVentaDirecta");
            assertThat(lblEstado.getText())
                    .contains("No se pudo cargar el catálogo")
                    .doesNotContain("SQL boom");
        });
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

    private static javax.swing.JProgressBar buscarProgressBar(Component raiz) {
        if (raiz instanceof javax.swing.JProgressBar pb) return pb;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                javax.swing.JProgressBar res = buscarProgressBar(h);
                if (res != null) return res;
            }
        }
        return null;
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
}
