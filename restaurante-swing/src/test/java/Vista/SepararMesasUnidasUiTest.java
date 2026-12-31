package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Config;
import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import Modelo.Salas;
import Modelo.Usuario;
import Servicio.PoliticaAcceso;
import Servicio.RolesSistema;
import com.restaurante.shared.dto.MesaUnidaDto;
import com.restaurante.shared.dto.ResultadoDesvincularMesaDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifica que al separar dos mesas unidas físicamente:
 * - la mesa principal activa conserva TODOS los productos de la unión y actualiza su cabecera,
 * - la mesa secundaria queda sin productos, libre y habilitada,
 * - la acción de separar está disponible también desde el menú Operaciones de mesa de la cuenta principal.
 */
class SepararMesasUnidasUiTest extends UiTestBase {

    @Test
    void separarMesasUnidasConservaProductosEnPrincipalYLiberaSecundaria() throws Exception {
        Sistema sistema = mock(Sistema.class);
        when(sistema.getTasaActual()).thenReturn(new BigDecimal("40.00"));
        when(sistema.getNombreUsuarioActual()).thenReturn("Maitre Ana");
        when(sistema.leerOperativasMesasActuales()).thenReturn(Map.of());
        when(sistema.listarMesonerosActivos()).thenReturn(List.of());
        when(sistema.obtenerRepositorioConfiguracion()).thenReturn(mock(Modelo.ConfiguracionRepositorio.class));

        Salas sala = new Salas(1, "Salón Principal", 4);
        SalasControlador salasCtrl = mock(SalasControlador.class);
        when(salasCtrl.listar()).thenReturn(List.of(sala));

        PlatosControlador platosCtrl = mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of());

        DetallePedido prodMesa1 = new DetallePedido();
        prodMesa1.setId(101);
        prodMesa1.setIdPlato(10);
        prodMesa1.setNombre("Pabellón Criollo");
        prodMesa1.setCantidad(1);
        prodMesa1.setPrecioDecimal(new BigDecimal("12.00"));
        prodMesa1.setMonedaBase("USD");
        prodMesa1.setAplicaIva(true);

        DetallePedido prodMesa2 = new DetallePedido();
        prodMesa2.setId(102);
        prodMesa2.setIdPlato(20);
        prodMesa2.setNombre("Churrasco Especial");
        prodMesa2.setCantidad(2);
        prodMesa2.setPrecioDecimal(new BigDecimal("15.00"));
        prodMesa2.setMonedaBase("USD");
        prodMesa2.setAplicaIva(true);

        Pedidos pedidoPrincipal = new Pedidos();
        pedidoPrincipal.setId(11);
        pedidoPrincipal.setId_sala(1);
        pedidoPrincipal.setNum_mesa(2);
        pedidoPrincipal.setEstado("PENDIENTE");
        pedidoPrincipal.setTotalDecimal(new BigDecimal("42.00"));
        pedidoPrincipal.setVersionPrecio(2);

        MesaUnidaDto vinculo = new MesaUnidaDto(1, 1, 11, 1, 2);
        AtomicBoolean desvinculada = new AtomicBoolean(false);

        PedidosControlador pedidosCtrl = mock(PedidosControlador.class);
        when(pedidosCtrl.contarMesasOcupadasPorSala()).thenAnswer(inv -> Map.of(1, desvinculada.get() ? 1 : 2));
        when(pedidosCtrl.consultarDetalleMesasPendientes(1)).thenReturn(Map.of(
                2, new PedidosRepositorio.InfoMesaResumen(2, 11, "Carlos", new BigDecimal("42.00"), new BigDecimal("1680.00"), "2026-12-30 12:00:00")));
        when(pedidosCtrl.consultarMesonerosMesasPendientes(1)).thenReturn(Map.of(2, "Carlos"));
        when(pedidosCtrl.consultarMesasUnidasEnSala(1)).thenAnswer(inv ->
                desvinculada.get() ? Map.of() : Map.of(1, vinculo));
        when(pedidosCtrl.consultarAnexasDePedido(11)).thenAnswer(inv ->
                desvinculada.get() ? List.of() : List.of(vinculo));
        when(pedidosCtrl.consultarMesasPorLimpiarEnSala(1)).thenReturn(Set.of());
        when(pedidosCtrl.consultarPreFacturasActivas()).thenReturn(Map.of());
        when(pedidosCtrl.consultarAliasActivos()).thenReturn(Map.of());
        when(pedidosCtrl.verPedido(11)).thenReturn(pedidoPrincipal);
        when(pedidosCtrl.verPedidoDetalle(11)).thenReturn(List.of(prodMesa1, prodMesa2));
        when(pedidosCtrl.desvincularMesaUnida(1, 1, "Maitre Ana")).thenAnswer(inv -> {
            desvinculada.set(true);
            return new ResultadoDesvincularMesaDto(1, 1, 11, true);
        });

        Usuario admin = new Usuario(1, "Maitre Ana", "ana@rest.local", "", RolesSistema.ADMINISTRADOR);
        PoliticaAcceso politica = new PoliticaAcceso(admin, () -> true, Set.of(PoliticaAcceso.Accion.values()));

        PanelAtencionMesasSplit panel = enEdt(() -> new PanelAtencionMesasSplit(
                sistema, salasCtrl, platosCtrl, pedidosCtrl, politica));
        JFrame frame = registrar(enEdt(() -> {
            JFrame f = new JFrame("test-separar-mesas");
            f.setContentPane(panel);
            f.setSize(1280, 760);
            f.setVisible(true);
            panel.actualizarSalas(List.of(sala), Map.of(1, "S"));
            return f;
        }));
        Thread.sleep(450);

        // Abrir mesa principal (Mesa 2, Pedido #11)
        enEdt(() -> panel.seleccionarMesaParaComanda(2, "S-2", 11));
        Thread.sleep(350);

        // Verificar cabecera inicial incluye mesa anexa S-1 y ambos productos están en el carrito
        JLabel lblCabecera = campo(panel, "lblCabeceraMesa", JLabel.class);
        JTable tblCarrito = campo(panel, "tblCarrito", JTable.class);
        assertThat(enEdt(lblCabecera::getText)).contains("S-2 (+ S-1)");
        assertThat(enEdt(tblCarrito::getRowCount)).isEqualTo(2);

        // Construir menú Operaciones de mesa sobre la principal y verificar que ofrece separar S-1
        JPopupMenu menu = enEdt(() -> {
            try {
                var m = PanelAtencionMesasSplit.class.getDeclaredMethod(
                        "construirMenuOperacionesMesa", int.class, int.class, String.class, int.class);
                m.setAccessible(true);
                return (JPopupMenu) m.invoke(panel, 11, 1, "Salón Principal", 2);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        });
        JMenuItem itemSeparar = enEdt(() -> {
            for (var c : menu.getComponents()) {
                if (c instanceof JMenuItem mi && mi.getText() != null
                        && mi.getText().contains("Separar mesa S-1")) {
                    return mi;
                }
            }
            return null;
        });
        assertThat(itemSeparar).as("El menú de la mesa principal debe ofrecer separar la mesa unida S-1").isNotNull();

        // Ejecutar separación
        enEdt(() -> itemSeparar.doClick());
        Thread.sleep(450);

        verify(pedidosCtrl).desvincularMesaUnida(1, 1, "Maitre Ana");

        // 1. La mesa principal (S-2) sigue activa, su cabecera ya NO muestra "(+ S-1)" y CONSERVA ambos productos
        assertThat(enEdt(lblCabecera::getText)).contains("S-2").doesNotContain("(+ S-1)");
        assertThat(enEdt(tblCarrito::getRowCount)).isEqualTo(2);
        List<String> nombresEnCarrito = enEdt(() -> List.of(
                String.valueOf(tblCarrito.getModel().getValueAt(0, 1)),
                String.valueOf(tblCarrito.getModel().getValueAt(1, 1))));
        assertThat(nombresEnCarrito).containsExactlyInAnyOrder("Pabellón Criollo", "Churrasco Especial");

        // 2. La mesa 1 (S-1) aparece LIBRE en la grilla y al hacerle clic abre comanda vacía habilitada
        JPanel grilla = campo(panel, "panelGrillaMesas", JPanel.class);
        JButton btnMesa1 = enEdt(() -> {
            for (var c : grilla.getComponents()) {
                if (c instanceof JButton b && Integer.valueOf(1).equals(b.getClientProperty("numMesa"))) {
                    return b;
                }
            }
            return null;
        });
        assertThat(btnMesa1).isNotNull();
        assertThat(enEdt(btnMesa1::getText)).contains("LIBRE").doesNotContain("UNIDA");

        enEdt(() -> btnMesa1.doClick());
        Thread.sleep(200);
        assertThat(enEdt(lblCabecera::getText)).contains("S-1").contains("DISPONIBLE");
        assertThat(enEdt(tblCarrito::getRowCount)).isZero();
        assertThat(enEdt(() -> campo(panel, "btnEnviarCocina", JButton.class).isEnabled())).isTrue();
    }

    private static <T> T campo(Object obj, String nombre, Class<T> tipo) {
        try {
            var f = obj.getClass().getDeclaredField(nombre);
            f.setAccessible(true);
            return tipo.cast(f.get(obj));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }
}
