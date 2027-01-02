package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.Platos;
import Modelo.ResultadoPedidoComanda;
import Servicio.PoliticaAcceso;
import java.awt.Frame;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Pruebas TDD de «Venta directa» (sin sala ni mesa, control de envío a cocina por producto y ticket corto):
 * - 5 cervezas (no cocina) + 1 pollo (sí cocina) -> solo pollo lleva enviarCocina=true y se emite cocina solo para pollo
 * - 5 cervezas solamente -> emitirComanda=false (cero envío a cocina)
 * - Checkbox Cocina editable por línea en la tabla del carrito y 0 solapes a 150 %.
 */
class VentaDirectaUiTest extends UiTestBase {

    private static Platos crearPlato(int id, String nombre, String precioUsd, boolean vaACocina) {
        Platos p = new Platos(id, nombre, new BigDecimal(precioUsd), "2026-12-31");
        p.setMonedaBase("USD");
        p.setPrecioUsd(new BigDecimal(precioUsd));
        p.setAplicaIva(false);
        p.setPrecioIncluyeIva(false);
        p.setCategoriaVaACocina(vaACocina);
        return p;
    }

    @Test
    void ventaDirectaCincoCervezasYUnPolloSoloEnviaPolloACocinaYRegistraTipoRapido() throws Exception {
        Platos cerveza = crearPlato(1, "Cerveza Polar", "2.00", false);
        Platos pollo = crearPlato(2, "Pollo Asado", "12.00", true);

        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of(cerveza, pollo));

        AtomicReference<Pedidos> pedidoCapturado = new AtomicReference<>();
        AtomicReference<List<DetallePedido>> detallesCapturados = new AtomicReference<>();
        AtomicReference<Boolean> emitirCapturado = new AtomicReference<>();
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.registrarPedidoCompletoConMarcha(any(), any(), anyBoolean())).thenAnswer(inv -> {
            pedidoCapturado.set(inv.getArgument(0));
            detallesCapturados.set(inv.getArgument(1));
            emitirCapturado.set(inv.getArgument(2));
            return new ResultadoPedidoComanda(91, true, null);
        });

        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        when(pol.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).thenReturn(true);

        AtomicReference<DialogoVentaDirecta.ResultadoRegistroVentaDirecta> callback = new AtomicReference<>();
        EscalaTexto.fijarNivelParaPruebas(150);
        Frame owner = registrar(enEdt(() -> new Frame("owner-vd")));
        DialogoVentaDirecta dlg = registrar(enEdt(() -> {
            DialogoVentaDirecta d = DialogoVentaDirecta.crearParaPrueba(
                    owner, platosCtrl, pedidosCtrl, pol,
                    new BigDecimal("50.0000"), BigDecimal.ZERO, "Caja 1", true, callback::set);
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(250);

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(dlg.getContentPane()))).isEmpty();

        // Agregar 5 cervezas (no cocina) + 1 pollo (sí cocina)
        enEdt(() -> {
            dlg.agregarPlatoAlCarrito(cerveza, 5);
            dlg.agregarPlatoAlCarrito(pollo, 1);
        });
        Thread.sleep(100);

        JLabel resumenCocina = exigirPorNombre(dlg, JLabel.class, "lblResumenCocinaVD");
        JLabel totalUsd = exigirPorNombre(dlg, JLabel.class, "lblTotalUsdVD");
        JLabel totalBs = exigirPorNombre(dlg, JLabel.class, "lblTotalBsVD");
        assertThat(enEdt(resumenCocina::getText)).contains("Pollo Asado").contains("Sin cocina: 5");
        assertThat(enEdt(totalUsd::getText)).contains("22.00");
        assertThat(enEdt(totalBs::getText)).contains("1100.00");

        // Facturar
        enEdt(() -> exigirPorNombre(dlg, JButton.class, "btnFacturarVentaDirecta").doClick());
        esperarCondicionOfallar(() -> callback.get() != null, Duration.ofSeconds(4),
                "Venta directa registrada para cobro");

        assertThat(pedidoCapturado.get().esPedidoRapido()).isTrue();
        assertThat(pedidoCapturado.get().getId_sala()).isEqualTo(0);
        assertThat(pedidoCapturado.get().getNum_mesa()).isEqualTo(0);
        assertThat(emitirCapturado.get()).isTrue();
        assertThat(detallesCapturados.get()).hasSize(2);
        assertThat(detallesCapturados.get().get(0).getNombre()).isEqualTo("Cerveza Polar");
        assertThat(detallesCapturados.get().get(0).getCantidad()).isEqualTo(5);
        assertThat(detallesCapturados.get().get(0).isEnviarCocina()).isFalse();
        assertThat(detallesCapturados.get().get(1).getNombre()).isEqualTo("Pollo Asado");
        assertThat(detallesCapturados.get().get(1).getCantidad()).isEqualTo(1);
        assertThat(detallesCapturados.get().get(1).isEnviarCocina()).isTrue();

        enEdt(dlg::dispose);
    }

    @Test
    void ventaDirectaSoloCincoCervezasNoEnviaNadaACocinaYPermiteToggleManual() throws Exception {
        Platos cerveza = crearPlato(1, "Cerveza Polar", "2.00", false);
        Platos pollo = crearPlato(2, "Pollo Asado", "12.00", true);

        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of(cerveza, pollo));

        AtomicReference<Boolean> emitirCapturado = new AtomicReference<>();
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.registrarPedidoCompletoConMarcha(any(), any(), anyBoolean())).thenAnswer(inv -> {
            emitirCapturado.set(inv.getArgument(2));
            return new ResultadoPedidoComanda(92, true, null);
        });

        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        AtomicReference<DialogoVentaDirecta.ResultadoRegistroVentaDirecta> callback = new AtomicReference<>();

        Frame owner = registrar(enEdt(() -> new Frame("owner-vd2")));
        DialogoVentaDirecta dlg = registrar(enEdt(() -> {
            DialogoVentaDirecta d = DialogoVentaDirecta.crearParaPrueba(
                    owner, platosCtrl, pedidosCtrl, pol,
                    new BigDecimal("40.0000"), BigDecimal.ZERO, "Caja 1", true, callback::set);
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(200);

        enEdt(() -> {
            dlg.agregarPlatoAlCarrito(cerveza, 5);
            dlg.agregarPlatoAlCarrito(pollo, 1);
        });

        // Desmarcar manualmente la casilla Cocina del pollo (ej. ya estaba en vitrina)
        JTable tblCar = exigirPorNombre(dlg, JTable.class, "tblCarritoVentaDirecta");
        enEdt(() -> tblCar.getModel().setValueAt(Boolean.FALSE, 1, 4));
        Thread.sleep(100);

        JLabel resumen = exigirPorNombre(dlg, JLabel.class, "lblResumenCocinaVD");
        assertThat(enEdt(resumen::getText)).contains("NO se enviará comanda a cocina");

        enEdt(() -> exigirPorNombre(dlg, JButton.class, "btnFacturarVentaDirecta").doClick());
        esperarCondicionOfallar(() -> callback.get() != null, Duration.ofSeconds(4),
                "Venta directa sin cocina registrada");

        assertThat(emitirCapturado.get()).isFalse();
        assertThat(callback.get().envioACocina()).isFalse();
        enEdt(dlg::dispose);
    }

    @Test
    void cambioTasaActualizaCatalogoTotalesYTestigoDiscretoEnVentaDirecta() throws Exception {
        Platos cerveza = crearPlato(1, "Cerveza Polar", "2.00", false);
        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of(cerveza));

        AtomicReference<Pedidos> pedidoCapturado = new AtomicReference<>();
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.registrarPedidoCompletoConMarcha(any(), any(), anyBoolean())).thenAnswer(inv -> {
            pedidoCapturado.set(inv.getArgument(0));
            return new ResultadoPedidoComanda(99, true, null);
        });
        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        when(pol.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).thenReturn(true);

        AtomicReference<DialogoVentaDirecta.ResultadoRegistroVentaDirecta> callback = new AtomicReference<>();
        Frame owner = registrar(enEdt(() -> new Frame("owner-vd-tasa")));
        DialogoVentaDirecta dlg = registrar(enEdt(() -> {
            DialogoVentaDirecta d = DialogoVentaDirecta.crearParaPrueba(
                    owner, platosCtrl, pedidosCtrl, pol,
                    new BigDecimal("50.0000"), BigDecimal.ZERO, "Caja 1", true, callback::set);
            d.setVisible(true);
            return d;
        }));
        JTable tblCat = exigirPorNombre(dlg, JTable.class, "tblCatalogoVentaDirecta");
        JLabel lblEst = exigirPorNombre(dlg, JLabel.class, "lblEstadoVentaDirecta");
        boolean cargado = esperarCondicion(() -> tblCat.getRowCount() == 1, Duration.ofSeconds(10));
        assertThat(cargado)
                .as("Catálogo cargado (rows=%d, estado=%s)",
                        ejecutarEnEdt(tblCat::getRowCount), ejecutarEnEdt(lblEst::getText))
                .isTrue();

        JLabel testigo = exigirPorNombre(dlg, JLabel.class, "lblIndicadorDiscretoModoVD");
        JLabel totalBs = exigirPorNombre(dlg, JLabel.class, "lblTotalBsVD");

        assertThat(ejecutarEnEdt(testigo::isVisible)).isFalse();
        assertThat(ejecutarEnEdt(testigo::getText)).isEqualTo("🌿");
        String tipTestigo = ejecutarEnEdt(testigo::getToolTipText);
        assertThat(tipTestigo).isNull();

        enEdt(() -> {
            dlg.agregarPlatoAlCarrito(cerveza, 5);
        });
        assertThat(ejecutarEnEdt(() -> String.valueOf(tblCat.getValueAt(0, 2)))).isEqualTo("Bs. 100.00");
        assertThat(ejecutarEnEdt(totalBs::getText)).isEqualTo("Bs. 500.00");

        // Simula switch Alt+F12 -> T2 (100.0000)
        enEdt(() -> dlg.actualizarTasaYModo(new BigDecimal("100.0000"), true));
        assertThat(ejecutarEnEdt(testigo::isVisible)).isTrue();
        assertThat(ejecutarEnEdt(() -> String.valueOf(tblCat.getValueAt(0, 2)))).isEqualTo("Bs. 200.00");
        assertThat(ejecutarEnEdt(totalBs::getText)).isEqualTo("Bs. 1000.00");

        // Facturar registra la tasa activa (100.0000)
        enEdt(() -> exigirPorNombre(dlg, JButton.class, "btnFacturarVentaDirecta").doClick());
        esperarCondicionOfallar(() -> callback.get() != null, Duration.ofSeconds(4),
                "Venta directa facturada con tasa secundaria");
        assertThat(pedidoCapturado.get().getTasaCambio()).isEqualByComparingTo("100.0000");
        assertThat(pedidoCapturado.get().getTotalBs()).isEqualByComparingTo("1000.00");

        // Volver a T1 oculta el testigo y recalcula Bs.
        enEdt(() -> dlg.actualizarTasaYModo(new BigDecimal("50.0000"), false));
        assertThat(ejecutarEnEdt(testigo::isVisible)).isFalse();
        assertThat(ejecutarEnEdt(() -> String.valueOf(tblCat.getValueAt(0, 2)))).isEqualTo("Bs. 100.00");
        enEdt(dlg::dispose);
    }

    @Test
    void favoritoEnVentaDirectaMuestraIconoVectorialEstrellaSinGlifoUnicode() throws Exception {
        Platos fav = crearPlato(1, "Parrilla Especial", "18.00", true);
        fav.setFavorito(true);
        Platos normal = crearPlato(2, "Agua Mineral", "1.50", false);
        normal.setFavorito(false);
        PlatosControlador platosCtrl = Mockito.mock(PlatosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of(fav, normal));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);

        Frame owner = registrar(enEdt(() -> new Frame("owner-vd-fav")));
        DialogoVentaDirecta dlg = registrar(enEdt(() -> {
            DialogoVentaDirecta d = DialogoVentaDirecta.crearParaPrueba(
                    owner, platosCtrl, pedidosCtrl, pol,
                    new BigDecimal("50.0000"), BigDecimal.ZERO, "Caja 1", true, r -> {});
            d.setVisible(true);
            return d;
        }));
        JTable tblCat = exigirPorNombre(dlg, JTable.class, "tblCatalogoVentaDirecta");
        assertThat(esperarCondicion(() -> tblCat.getRowCount() == 2, Duration.ofSeconds(5))).isTrue();

        JLabel c0 = (JLabel) ejecutarEnEdt(() -> tblCat.getCellRenderer(0, 0)
                .getTableCellRendererComponent(tblCat, tblCat.getValueAt(0, 0), false, false, 0, 0));
        assertThat(c0.getIcon()).as("favorito lleva icono vectorial estrella").isNotNull();
        assertThat(c0.getText()).isEqualTo("Parrilla Especial").doesNotContain("★");

        JLabel c1 = (JLabel) ejecutarEnEdt(() -> tblCat.getCellRenderer(1, 0)
                .getTableCellRendererComponent(tblCat, tblCat.getValueAt(1, 0), false, false, 1, 0));
        assertThat(c1.getIcon()).as("no favorito no lleva estrella").isNull();
        assertThat(c1.getText()).isEqualTo("Agua Mineral");
        enEdt(dlg::dispose);
    }
}
