package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.DetallePedido;
import Modelo.Salas;
import Servicio.AutorizacionSupervisorContexto;
import Servicio.PoliticaAcceso;
import java.awt.Frame;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas TDD de «Limpiar mesa (comensales retirados antes de servir)»:
 * - Diálogo sin solapes a 150 %, muestra productos, devolución al stock y check cocina
 * - Opción presente en menú Operaciones de mesa de Split
 * - Ejecución con autorización de supervisor/admin anula pedido pendiente con prefijo LIMPIEZA_MESA
 *   (disparando REVERSION_ANULACION al stock) y libera la mesa en Split.
 */
class LimpiarMesaUiTest extends UiTestBase {

    @Test
    void dialogoLimpiarMesaMuestraProductosSinSolapesA150YConfirmaResultado() throws Exception {
        DetallePedido d1 = new DetallePedido();
        d1.setNombre("Parrilla Mixta");
        d1.setCantidad(2);
        d1.setComentario("Término medio");
        DetallePedido d2 = new DetallePedido();
        d2.setNombre("Limonada");
        d2.setCantidad(1);

        EscalaTexto.fijarNivelParaPruebas(150);
        Frame owner = registrar(enEdt(() -> new Frame("owner-limpiar")));
        DialogoLimpiarMesa dlg = registrar(enEdt(() -> {
            DialogoLimpiarMesa d = DialogoLimpiarMesa.crearParaInspeccion(
                    owner, 88, "S-4", "Salón", List.of(d1, d2));
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(200);

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(dlg.getContentPane()))).isEmpty();

        JTextArea resumen = exigirPorNombre(dlg, JTextArea.class, "txtResumenLimpiarMesa");
        JTextField motivo = exigirPorNombre(dlg, JTextField.class, "txtMotivoLimpiarMesa");
        JCheckBox chkCocina = exigirPorNombre(dlg, JCheckBox.class, "chkAvisarCocinaLimpiarMesa");
        JButton btnConfirmar = exigirPorNombre(dlg, JButton.class, "btnConfirmarLimpiarMesa");

        assertThat(enEdt(() -> resumen.getText())).contains("2 × Parrilla Mixta").contains("1 × Limonada");
        assertThat(enEdt(() -> motivo.getText())).contains("antes de servir");
        assertThat(enEdt(chkCocina::isSelected)).isTrue();
        assertThat(enEdt(chkCocina::isEnabled)).isTrue();

        enEdt(() -> {
            motivo.setText("Se retiraron por espera");
            btnConfirmar.doClick();
        });
        Thread.sleep(100);

        DialogoLimpiarMesa.Resultado res = dlg.getResultado();
        assertThat(res).isNotNull();
        assertThat(res.motivo()).isEqualTo("Se retiraron por espera");
        assertThat(res.avisarCocina()).isTrue();
    }

    @Test
    void splitIncluyeLimpiarMesaYEjecutaAnulacionConSupervisorYDevolucionStock() throws Exception {
        Sistema sistema = Mockito.mock(Sistema.class);
        when(sistema.getTasaActual()).thenReturn(new BigDecimal("40.0000"));
        when(sistema.getNombreUsuarioActual()).thenReturn("Pedro Cajero");
        AutorizacionSupervisorContexto sup = new AutorizacionSupervisorContexto(1, "Carlos Admin", "Retiro sin servir", null);
        when(sistema.resolverAutorizacionConSupervisor(
                eq(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE), eq(55), anyString(), anyString()))
                .thenReturn(Optional.of(sup));

        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        AtomicBoolean anulado = new AtomicBoolean(false);
        when(pedidosCtrl.anularPedido(eq(55), argThat(m -> m != null && m.startsWith("LIMPIEZA_MESA:")),
                eq("Pedro Cajero"), eq(sup))).thenAnswer(inv -> {
            anulado.set(true);
            return true;
        });

        SalasControlador salasCtrl = Mockito.mock(SalasControlador.class);
        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of());
        PoliticaAcceso politica = Mockito.mock(PoliticaAcceso.class);
        when(politica.permite(PoliticaAcceso.Accion.OPERAR_MESAS)).thenReturn(true);

        Modelo.ConfiguracionRepositorio cfgRepo = Mockito.mock(Modelo.ConfiguracionRepositorio.class);
        when(cfgRepo.obtener(anyString(), any())).thenAnswer(i -> i.getArgument(1));
        PanelAtencionMesasSplit panel = enEdt(() -> {
            PanelAtencionMesasSplit p = new PanelAtencionMesasSplit(
                    sistema, salasCtrl, platosCtrl, pedidosCtrl, politica, cfgRepo);
            Salas s = new Salas();
            s.setId(1);
            s.setNombre("Salón");
            s.setMesas(5);
            p.actualizarSalas(List.of(s), Map.of(1, "S"));
            return p;
        });

        JPopupMenu menu = enEdt(() -> panel.construirMenuOperacionesMesa(55, 1, "Salón", 4));
        assertThat(menu).isNotNull();
        boolean tieneLimpiar = false;
        for (int i = 0; i < menu.getComponentCount(); i++) {
            if (menu.getComponent(i) instanceof JMenuItem item
                    && item.getText() != null && item.getText().contains("Limpiar mesa")) {
                tieneLimpiar = true;
                break;
            }
        }
        assertThat(tieneLimpiar).isTrue();

        // Ejecutar limpieza confirmada (sin imprimir a impresora real: avisarCocina=false)
        enEdt(() -> panel.ejecutarLimpiezaMesaConfirmada(
                55, "S-4", "Salón", 4, "Luis", List.of(),
                new DialogoLimpiarMesa.Resultado("Comensales se retiraron antes de servir", false)));

        esperarCondicionOfallar(anulado::get, Duration.ofSeconds(4),
                "Limpiar mesa debe anular el pedido con prefijo LIMPIEZA_MESA y supervisor");

        verify(pedidosCtrl).anularPedido(eq(55),
                eq("LIMPIEZA_MESA: Comensales se retiraron antes de servir"),
                eq("Pedro Cajero"), eq(sup));
        verify(sistema).mostrarAvisoEnBanda(argThat(msg -> msg != null && msg.contains("stock")));
    }

    @Test
    void cajeroSinOperarMesasVeLimpiarMesaYAdminEntraDirectoSinTokenSupervisor() throws Exception {
        Sistema sistema = Mockito.mock(Sistema.class);
        when(sistema.getTasaActual()).thenReturn(new BigDecimal("40.0000"));
        when(sistema.getNombreUsuarioActual()).thenReturn("Admin");
        when(sistema.resolverAutorizacionConSupervisor(
                eq(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE), eq(66), anyString(), anyString()))
                .thenReturn(Optional.of(AutorizacionSupervisorContexto.directa("Retiro sin servir")));

        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        AtomicBoolean anuladoDirecto = new AtomicBoolean(false);
        when(pedidosCtrl.anularPedido(eq(66), eq("LIMPIEZA_MESA: Cliente se retiró"), eq("Admin")))
                .thenAnswer(inv -> {
                    anuladoDirecto.set(true);
                    return true;
                });

        SalasControlador salasCtrl = Mockito.mock(SalasControlador.class);
        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of());
        PoliticaAcceso polCajero = Mockito.mock(PoliticaAcceso.class);
        when(polCajero.permite(PoliticaAcceso.Accion.OPERAR_MESAS)).thenReturn(false);
        when(polCajero.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).thenReturn(true);

        Modelo.ConfiguracionRepositorio cfgRepo = Mockito.mock(Modelo.ConfiguracionRepositorio.class);
        when(cfgRepo.obtener(anyString(), any())).thenAnswer(i -> i.getArgument(1));
        PanelAtencionMesasSplit panel = enEdt(() -> new PanelAtencionMesasSplit(
                sistema, salasCtrl, platosCtrl, pedidosCtrl, polCajero, cfgRepo));

        JPopupMenu menu = enEdt(() -> panel.construirMenuOperacionesMesa(66, 1, "Salón", 2));
        assertThat(menu).isNotNull();
        assertThat(menu.getComponentCount()).isEqualTo(1);
        assertThat(((JMenuItem) menu.getComponent(0)).getText()).contains("Limpiar mesa");

        enEdt(() -> panel.ejecutarLimpiezaMesaConfirmada(
                66, "S-2", "Salón", 2, null, List.of(),
                new DialogoLimpiarMesa.Resultado("Cliente se retiró", false)));
        esperarCondicionOfallar(anuladoDirecto::get, Duration.ofSeconds(4),
                "Admin autorizado directo anula sin requerir token de otro supervisor");
        verify(pedidosCtrl).anularPedido(eq(66), eq("LIMPIEZA_MESA: Cliente se retiró"), eq("Admin"));
    }
}
