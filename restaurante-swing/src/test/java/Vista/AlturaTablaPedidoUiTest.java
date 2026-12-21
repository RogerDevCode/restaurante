package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Toma de pedido (pestaña "Platos") redistribuida en dos columnas: izquierda la
 * comanda de la mesa (tabla del pedido + totales) y derecha el catálogo, con la
 * tabla del pedido aprovechando el alto y sin la columna M.
 */
class AlturaTablaPedidoUiTest extends UiTestBase {

    @Test
    void tomaDePedidoEnDosColumnasConComandaCompleta() throws Exception {
        Sistema sistema = crearSistema();
        JTable tableMenu = campo(sistema, "tableMenu", JTable.class);

        ejecutarEnEdt(() -> {
            sistema.setSize(1366, 711);
            JTabbedPane tabs = sistema.getJTabbedPane1();
            tabs.setSelectedIndex(tabs.indexOfTab("Platos"));
            sistema.setVisible(true);
            sistema.validate();
            javax.swing.table.DefaultTableModel modelo =
                    (javax.swing.table.DefaultTableModel) tableMenu.getModel();
            modelo.setRowCount(0);
            for (int i = 0; i < 12; i++) {
                modelo.addRow(new Object[]{String.valueOf(i + 1), "Plato " + (i + 1), 1, "10.00", "10.00", ""});
            }
            sistema.validate();
            return null;
        });
        for (int i = 0; i < 5; i++) {
            SwingUtilities.invokeAndWait(() -> { });
        }

        Object[] m = ejecutarEnEdt(() -> {
            JPanel j23 = campo(sistema, "jPanel23", JPanel.class);
            JSplitPane division = null;
            for (java.awt.Component c : j23.getComponents()) {
                if (c instanceof JSplitPane split) {
                    division = split;
                }
            }
            JPanel comanda = (JPanel) division.getLeftComponent();
            JPanel catalogo = (JPanel) division.getRightComponent();
            JScrollPane carrito = campo(sistema, "jScrollPane11", JScrollPane.class);
            JTable tablaPlatosDia = campo(sistema, "tblTemPlatos", JTable.class);
            JButton btnGenerar = campo(sistema, "btnGenerarPedido", JButton.class);
            JLabel total = campo(sistema, "totalMenu", JLabel.class);
            JButton btnQuitar = campo(sistema, "btnEliminarTempPlato", JButton.class);
            javax.swing.JTextField buscar = campo(sistema, "txtBuscarPlato", javax.swing.JTextField.class);
            boolean sinColumnaMoneda = java.util.stream.IntStream
                    .range(0, tableMenu.getColumnModel().getColumnCount())
                    .mapToObj(i -> tableMenu.getColumnModel().getColumn(i).getIdentifier())
                    .noneMatch(Tables.ID_COLUMNA_MONEDA::equals);
            return new Object[]{
                division.getOrientation(),
                comanda.getWidth(), catalogo.getWidth(),
                SwingUtilities.isDescendingFrom(carrito, comanda),
                SwingUtilities.isDescendingFrom(btnGenerar, comanda),
                SwingUtilities.isDescendingFrom(total, comanda),
                SwingUtilities.isDescendingFrom(btnQuitar, comanda),
                SwingUtilities.isDescendingFrom(tablaPlatosDia, catalogo),
                SwingUtilities.isDescendingFrom(buscar, catalogo),
                carrito.getVisibleRect().height,
                tableMenu.getRowHeight(),
                sinColumnaMoneda
            };
        });

        assertThat(m[0]).as("división horizontal").isEqualTo(JSplitPane.HORIZONTAL_SPLIT);
        int anchoComanda = (int) m[1];
        int anchoCatalogo = (int) m[2];
        assertThat(anchoComanda)
                .as("la comanda ocupa ~45% del ancho")
                .isBetween((int) (anchoCatalogo * 0.70), (int) (anchoCatalogo * 1.05));
        assertThat(m[3]).as("tabla del pedido en la comanda").isEqualTo(true);
        assertThat(m[4]).as("botón generar en la comanda").isEqualTo(true);
        assertThat(m[5]).as("total a pagar en la comanda").isEqualTo(true);
        assertThat(m[6]).as("botón quitar en la comanda").isEqualTo(true);
        assertThat(m[7]).as("Platos del Día en el catálogo").isEqualTo(true);
        assertThat(m[8]).as("buscador en el catálogo").isEqualTo(true);
        int altoVisible = (int) m[9];
        int altoFila = (int) m[10];
        assertThat(altoFila).as("rowHeight de 28 a 32").isBetween(28, 32);
        assertThat(altoVisible)
                .as("filas del pedido visibles sin desplazar")
                .isGreaterThanOrEqualTo(6 * altoFila);
        assertThat(m[11]).as("sin columna M en la tabla del pedido").isEqualTo(true);
    }

    private <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            return tipo.cast(campo.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombreCampo + " en " + contenedor.getClass().getSimpleName(), e);
        }
    }

    private Sistema crearSistema() throws Exception {
        Usuario usuario = new Usuario(1, "Usuario Test", "test", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(usuario);
        SalasRepositorioMemoria salasRepo = new SalasRepositorioMemoria()
                .sembrar(new Salas(1, "Principal", 4));
        PlatosRepositorioMemoria platosRepo = new PlatosRepositorioMemoria()
                .sembrar(new Platos(1, "Plato", new BigDecimal("10.00"), LocalDate.now().toString()));
        SalasControlador salasCtrl = new SalasControlador(new SalasServicio(salasRepo, rbac));
        PlatosControlador platosCtrl = new PlatosControlador(new PlatosServicio(platosRepo, rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.soportaCobroFiscalRemoto()).thenReturn(false);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());
        return registrar(ejecutarEnEdt(() -> new Sistema(usuario, salasCtrl, platosCtrl, pedidosCtrl)));
    }
}
