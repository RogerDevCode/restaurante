package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Pedidos;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Paso 3.4 (Fase 3 · P1): suite de UI de la pestaña Historial de Pedidos en {@link Sistema}.
 * Cubre estados PENDIENTE/FINALIZADO/ANULADO, filtros combinados (texto + mesa) y botón Limpiar,
 * habilitación de Reimprimir/Comanda según selección, control de permiso CONSULTAR_HISTORIAL
 * y layout dual sin recortes a 1024×600 y 1366×711 (toolbar con scroll honesto).
 */
class HistorialPedidosUiTest extends UiTestBase {

    @Test
    void filtrosCombinadosEstadoTextoYMesaYLimpiarRestauranTodo() throws Exception {
        Sistema sistema = crearSistema("Administrador");
        poblarHistorial(sistema);

        JTable tabla = campo(sistema, "TablePedidos", JTable.class);
        assertThat(ejecutarEnEdt(tabla::getRowCount)).isEqualTo(3);

        JTextField txtBuscar = campo(sistema, "txtBuscarHistorial", JTextField.class);
        JTextField txtMesa = campo(sistema, "txtFiltroMesa", JTextField.class);
        JButton btnLimpiar = campo(sistema, "btnLimpiarFiltrosHistorial", JButton.class);

        enEdt(() -> {
            txtBuscar.setText("Ana");
            invocar(sistema, "aplicarFiltroHistorial");
        });
        assertThat(ejecutarEnEdt(tabla::getRowCount)).isEqualTo(1);

        enEdt(() -> {
            txtBuscar.setText("");
            txtMesa.setText("2");
            invocar(sistema, "aplicarFiltroHistorial");
        });
        assertThat(ejecutarEnEdt(tabla::getRowCount)).isEqualTo(1);

        enEdt((Runnable) btnLimpiar::doClick);
        assertThat(ejecutarEnEdt(tabla::getRowCount)).isEqualTo(3);
        assertThat(ejecutarEnEdt(() -> txtBuscar.getText())).isEmpty();
        assertThat(ejecutarEnEdt(() -> txtMesa.getText())).isEmpty();
    }

    @Test
    void seleccionHabilitaReimprimirSoloParaFinalizadoYLayoutDual() throws Exception {
        Sistema sistema = crearSistema("Administrador");
        poblarHistorial(sistema);

        JTable tabla = campo(sistema, "TablePedidos", JTable.class);
        JButton btnReimprimir = campo(sistema, "btnReimprimirHistorial", JButton.class);
        JButton btnComanda = campo(sistema, "btnReimprimirComandaHistorial", JButton.class);

        // Fila 0: PENDIENTE -> Reimprimir factura deshabilitado, Comanda habilitado
        enEdt(() -> tabla.setRowSelectionInterval(0, 0));
        assertThat(ejecutarEnEdt(btnReimprimir::isEnabled)).isFalse();
        assertThat(ejecutarEnEdt(btnComanda::isEnabled)).isTrue();

        // Fila 1: FINALIZADO -> ambos habilitados
        enEdt(() -> tabla.setRowSelectionInterval(1, 1));
        assertThat(ejecutarEnEdt(btnReimprimir::isEnabled)).isTrue();
        assertThat(ejecutarEnEdt(btnComanda::isEnabled)).isTrue();

        // Fila 2: ANULADO -> Reimprimir factura deshabilitado
        enEdt(() -> tabla.setRowSelectionInterval(2, 2));
        assertThat(ejecutarEnEdt(btnReimprimir::isEnabled)).isFalse();

        // Verifica que el panel del historial conserva ancho suficiente para scroll horizontal a 1024x600 y 1366x711
        javax.swing.JPanel pnlHistorial = campo(sistema, "jPanel6", javax.swing.JPanel.class);
        enEdt(() -> {
            sistema.setSize(1024, 600);
            sistema.validate();
            pnlHistorial.setSize(1024, 480);
            invocar(sistema, "ajustarScrollHistorial");
        });
        assertThat(ejecutarEnEdt(() -> pnlHistorial.getPreferredSize().width)).isGreaterThanOrEqualTo(1620);
        enEdt(() -> {
            sistema.setSize(1366, 711);
            sistema.validate();
            pnlHistorial.setSize(1366, 580);
            invocar(sistema, "ajustarScrollHistorial");
        });
        assertThat(ejecutarEnEdt(() -> pnlHistorial.getPreferredSize().width)).isGreaterThanOrEqualTo(1620);
        assertThat(ejecutarEnEdt(() -> btnComanda.getX() + btnComanda.getWidth()))
                .isLessThanOrEqualTo(ejecutarEnEdt(() -> pnlHistorial.getPreferredSize().width));
    }

    @Test
    void historialExhibeColumnaMetodoConAnchoVisible() throws Exception {
        Sistema sistema = crearSistema("Administrador");
        invocar(sistema, "configurarTablaHistorialProporcional");
        JTable tabla = campo(sistema, "TablePedidos", JTable.class);

        // Vista sin la columna Id (oculta al construir): 7 visibles, Método al final.
        assertThat(ejecutarEnEdt(() -> tabla.getColumnModel().getColumnCount())).isEqualTo(7);
        assertThat(ejecutarEnEdt(() -> tabla.getColumnModel().getColumn(6).getHeaderValue()))
                .isEqualTo("Método de Pago");
        // La cortesía se lee en esa columna: debe tener piso/preferido para no nacer oculta.
        assertThat(ejecutarEnEdt(() -> tabla.getColumnModel().getColumn(6).getMinWidth()))
                .isGreaterThanOrEqualTo(120);
        assertThat(ejecutarEnEdt(() -> tabla.getColumnModel().getColumn(6).getPreferredWidth()))
                .isGreaterThanOrEqualTo(135);
        assertThat(ejecutarEnEdt(() -> tabla.getColumnModel().getColumn(5).getHeaderValue()))
                .isEqualTo("Estado");
        // Redimensionables por el usuario: sin AUTO_RESIZE el arrastre del encabezado manda.
        assertThat(ejecutarEnEdt(tabla::getAutoResizeMode))
                .isEqualTo(JTable.AUTO_RESIZE_OFF);
    }

    @Test
    void permisoConsultarHistorialDenegadoParaCocinero() {
        PoliticaAcceso cocinero = new PoliticaAcceso(new Usuario(5, "Chef", "chef", "x", "Cocinero"));
        PoliticaAcceso admin = new PoliticaAcceso(new Usuario(1, "Admin", "admin", "x", "Administrador"));
        assertThat(cocinero.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)).isFalse();
        assertThat(admin.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)).isTrue();
    }

    @Test
    void pagosInlineIndicanQueLaCapturaSeHaceEnDialogoDeCobro() throws Exception {
        Sistema sistema = crearSistema("Administrador");

        assertThat(ejecutarEnEdt(() -> campo(sistema, "btnAgregarPagoFac", JButton.class).isEnabled())).isFalse();
        assertThat(ejecutarEnEdt(() -> campo(sistema, "btnQuitarPagoFac", JButton.class).isEnabled())).isFalse();
        assertThat(ejecutarEnEdt(() -> campo(sistema, "lblAlertaPagosFac", javax.swing.JLabel.class).getText()))
                .contains("diálogo de cobro");
    }

    @Test
    void f12ActivaFinalizarPorTituloDePestana() throws Exception {
        Sistema sistema = crearSistema("Administrador");
        AtomicInteger clics = new AtomicInteger();
        JButton finalizar = campo(sistema, "btnFinalizar", JButton.class);

        enEdt(() -> {
            sistema.getJTabbedPane1().setSelectedIndex(
                    sistema.getJTabbedPane1().indexOfTab("Finalizar Pedido"));
            finalizar.setEnabled(true);
            for (java.awt.event.ActionListener listener : finalizar.getActionListeners()) {
                finalizar.removeActionListener(listener);
            }
            finalizar.addActionListener(e -> clics.incrementAndGet());
            sistema.getRootPane().getActionMap().get("ux.cobrar")
                    .actionPerformed(new java.awt.event.ActionEvent(sistema, 0, "F12"));
        });

        assertThat(clics.get()).isEqualTo(1);
    }

    // ---------- helpers ----------

    private Sistema crearSistema(String rol) throws Exception {
        Usuario usuario = new Usuario(1, "Usuario Test", "test", "x", rol);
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

    private void poblarHistorial(Sistema sistema) throws Exception {
        JTable tabla = campo(sistema, "TablePedidos", JTable.class);
        DefaultTableModel modelo = (DefaultTableModel) tabla.getModel();
        String hoy = LocalDate.now().toString();
        enEdt(() -> {
            modelo.setRowCount(0);
            modelo.addRow(fila(101, "Principal", "Ana Pérez", 1, hoy + " 10:00", "$ 20.00", "PENDIENTE", ""));
            modelo.addRow(fila(102, "Principal", "Luis Gómez", 2, hoy + " 11:00", "$ 35.00", "FINALIZADO", "EFECTIVO_USD"));
            modelo.addRow(fila(103, "Terraza", "María Ruiz", 3, hoy + " 12:00", "$ 15.00", "ANULADO", ""));
        });
    }

    private static Object[] fila(int id, String sala, String atendido, int mesa, String fecha,
            String total, String estado, String metodo) {
        return new Object[]{id, sala, atendido, mesa, fecha, total, estado, metodo};
    }

    private void invocar(Object target, String metodo) {
        try {
            Method m = target.getClass().getDeclaredMethod(metodo);
            m.setAccessible(true);
            m.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("No se pudo invocar " + metodo, e);
        }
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
}
