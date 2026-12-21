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
import java.awt.Point;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Toma de pedido (pestana "Platos"): la tabla donde se agregan los platos al
 * pedido debe aprovechar el alto disponible, tener scroll, terminar a la misma
 * altura que "Platos del Dia" y a la derecha donde termina el comentario, sin
 * empujar el bloque del footer (Mesonero / Total / Realizar Pedido) fuera.
 */
class AlturaTablaPedidoUiTest extends UiTestBase {

    @Test
    void tablaDelPedidoAprovechaElAltoDisponible() throws Exception {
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
        // Asentar los ajustes diferidos (invokeLater + revalidate) del layout desde fuera del EDT.
        for (int i = 0; i < 5; i++) {
            SwingUtilities.invokeAndWait(() -> { });
        }
        Object[] m = ejecutarEnEdt(() -> {
            JScrollPane s11 = campo(sistema, "jScrollPane11", JScrollPane.class);
            JScrollPane s12 = campo(sistema, "jScrollPane12", JScrollPane.class);
            JPanel j24 = campo(sistema, "jPanel24", JPanel.class);
            JButton btnGenerar = campo(sistema, "btnGenerarPedido", JButton.class);
            JPanel j23 = campo(sistema, "jPanel23", JPanel.class);
            Point p11 = SwingUtilities.convertPoint(s11, 0, 0, j23);
            Point p12 = SwingUtilities.convertPoint(s12, 0, 0, j23);
            Point p24 = SwingUtilities.convertPoint(j24, 0, 0, j23);
            Point pb = SwingUtilities.convertPoint(btnGenerar, 0, 0, j23);
            return new Object[]{
                tableMenu.getVisibleRect().height, tableMenu.getRowHeight(),
                p11.x + s11.getWidth(), p12.x + s12.getWidth(),
                p11.y + s11.getHeight(), p24.y + j24.getHeight(),
                pb.y + btnGenerar.getHeight(), j23.getHeight()
            };
        });
        int altoVisible = (int) m[0];
        int altoFila = (int) m[1];
        int bordeDerechoCarrito = (int) m[2];
        int bordeDerechoComentario = (int) m[3];
        int bordeInferiorCarrito = (int) m[4];
        int bordeInferiorPlatosDia = (int) m[5];
        int bordeInferiorFooter = (int) m[6];
        int altoPagina = (int) m[7];

        assertThat(altoVisible)
                .as("filas del pedido visibles sin desplazar")
                .isGreaterThanOrEqualTo(4 * altoFila);
        assertThat(bordeDerechoCarrito)
                .as("borde derecho de la tabla = borde derecho del comentario")
                .isEqualTo(bordeDerechoComentario);
        assertThat(bordeInferiorCarrito)
                .as("bottom de la tabla = bottom de Platos del Dia")
                .isEqualTo(bordeInferiorPlatosDia);
        assertThat(bordeInferiorFooter)
                .as("el footer queda dentro de la pagina (no recortado)")
                .isLessThanOrEqualTo(altoPagina);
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
