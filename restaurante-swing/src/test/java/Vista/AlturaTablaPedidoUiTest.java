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
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Toma de pedido (pestana "Platos"): la tabla donde se agregan los platos al
 * pedido debe ocupar el espacio vertical disponible, no quedar en una sola
 * fila con un hueco vacio debajo.
 */
class AlturaTablaPedidoUiTest extends UiTestBase {

    @Test
    void tablaDelPedidoAprovechaElAltoDisponible() throws Exception {
        Sistema sistema = crearSistema();
        JTable tableMenu = campo(sistema, "tableMenu", JTable.class);

        int altoVisible = ejecutarEnEdt(() -> {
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
            return tableMenu.getVisibleRect().height;
        });

        int altoFila = ejecutarEnEdt(tableMenu::getRowHeight);
        assertThat(altoVisible)
                .as("filas del pedido visibles sin desplazar (alto visible / alto de fila)")
                .isGreaterThanOrEqualTo(6 * altoFila);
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
