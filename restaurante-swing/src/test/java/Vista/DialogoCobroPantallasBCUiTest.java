package Vista;

import Controlador.PedidosControlador;
import Modelo.Cliente;
import Modelo.ClienteRepositorioMemoria;
import Modelo.Config;
import Modelo.PagoPedido;
import Modelo.Pedidos;
import Servicio.GestorBloqueoCobro;
import Servicio.PoliticaAcceso;
import Servicio.ResultadoSalidaTicket;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import javax.swing.*;
import java.awt.Frame;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas UI de integración de las pantallas B ({@code MULTIMETODO}) y C ({@code GRILLA_DIRECTA}),
 * el selector rápido A / B / C, el modo sin tasa, los controles A-/A+ y la preservación del payload.
 */
class DialogoCobroPantallasBCUiTest extends UiTestBase {

    private PedidosControlador controlador;
    private final List<Boolean> callbacks = Collections.synchronizedList(new ArrayList<>());
    private final List<String> modosGuardados = Collections.synchronizedList(new ArrayList<>());

    @Test
    void modoPorDefectoEsPantallaBYSelectorRapidoAlternaABCPersistiendo() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(null, true, "45.00", "50.0000", null);

        assertThat(dialogo.getModoCobroActual())
                .isEqualTo(CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnModoCobroC").doClick());
        assertThat(dialogo.getModoCobroActual())
                .isEqualTo(CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnModoCobroA").doClick());
        assertThat(dialogo.getModoCobroActual())
                .isEqualTo(CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnModoCobroB").doClick());
        assertThat(dialogo.getModoCobroActual())
                .isEqualTo(CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO);

        assertThat(modosGuardados).containsExactly("GRILLA_DIRECTA", "CLASICO", "MULTIMETODO");
    }

    @Test
    void pantallaB_combinadoCasheaEfectivoUsdYPagoMovilConSincronizacionUsdBsYResto() throws Exception {
        // Total $45.00 a tasa 50.0000 -> Bs 2250.00
        DialogoCobroPedido dialogo = crearCobro("MULTIMETODO", true, "45.00", "50.0000", "0");
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "fin controlado B"));

        // 1. Escribir $15 en la casilla USD de CASHEA -> sincroniza Bs 750.00, 3 cuotas, ref CH-22
        enEdt(() -> {
            exigirPorNombre(dialogo, JTextField.class, "txtMultiUsd_CASHEA").setText("15");
            exigirPorNombre(dialogo, JSpinner.class, "spnMultiCuotas_CASHEA").setValue(3);
            exigirPorNombre(dialogo, JTextField.class, "txtMultiRef_CASHEA").setText("CH-22");
        });
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtMultiBs_CASHEA").getText()))
                .isEqualTo("750.00");

        // 2. +$10 en Efectivo $
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnMultiUsdMas10_EFECTIVO_USD").doClick());

        // 3. = Resto en Pago Móvil -> debe llenar Bs 1000.00 ($20.00)
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnMultiResto_PAGO_MOVIL").doClick());
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtMultiBs_PAGO_MOVIL").getText()))
                .isEqualTo("1000.00");
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtMultiUsd_PAGO_MOVIL").getText()))
                .isEqualTo("20.00");
        enEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtMultiRef_PAGO_MOVIL").setText("PM-900"));

        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JLabel.class, "lblCobroSaldo").getText()))
                .contains("SALDO CUBIERTO");
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnConfirmarCobro").isEnabled()))
                .isTrue();

        enEdt(() -> SwingUtilities.invokeLater(
                () -> exigirPorNombre(dialogo, JButton.class, "btnConfirmarCobro").doClick()));
        responderEmergente("Fallo de Cobro", "Aceptar", "OK");

        ArgumentCaptor<SolicitudCobroDto> captor = ArgumentCaptor.forClass(SolicitudCobroDto.class);
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), captor.capture());
        assertThat(captor.getValue().pagos()).hasSize(3);
        assertThat(captor.getValue().pagos()).extracting(PagoCobroDto::metodo)
                .containsExactlyInAnyOrder("CASHEA", "PAGO_MOVIL", "EFECTIVO_USD");
        PagoCobroDto cashea = captor.getValue().pagos().stream()
                .filter(p -> "CASHEA".equals(p.metodo())).findFirst().orElseThrow();
        assertThat(cashea.montoAplicado()).isEqualByComparingTo("750.00");
        assertThat(cashea.cuotas()).isEqualTo(3);
        assertThat(cashea.referencia()).isEqualTo("CH-22");
    }

    @Test
    void pantallaC_defaultPreloadAtajoF5YCobrarCobra100PorCientoEnPagoMovil() throws Exception {
        DialogoCobroPedido dialogo = crearCobro("GRILLA_DIRECTA", true, "45.00", "50.0000", null);
        ArgumentCaptor<List<PagoPedido>> captor = ArgumentCaptor.forClass(List.class);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("PAGO_MOVIL"), captor.capture()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7)).thenReturn(ResultadoSalidaTicket.spooler("TEST"));

        // Al abrir en C: Efectivo $ viene precargado con 45.00
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_EFECTIVO_USD").getText()))
                .isEqualTo("45.00");

        // Atajo F5 en isDefaultPreload=true mueve 100% a Pago Móvil y muestra su panel contextual de Referencia
        enEdt(() -> dialogo.getRootPane().getActionMap().get("metodoPAGO_MOVIL")
                .actionPerformed(new ActionEvent(dialogo, 0, "F5")));

        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_EFECTIVO_USD").getText()))
                .isEmpty();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_PAGO_MOVIL").getText()))
                .isEqualTo("2250.00");
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JPanel.class, "pnlGrillaContextual_PAGO_MOVIL").isVisible()))
                .isTrue();

        enEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaRef_PAGO_MOVIL").setText("REF-F5"));
        enEdt(() -> SwingUtilities.invokeLater(
                () -> exigirPorNombre(dialogo, JButton.class, "btnConfirmarCobro").doClick()));
        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5),
                "cobro confirmado por Pago Móvil en Pantalla C");

        assertThat(captor.getValue()).singleElement().satisfies(pago -> {
            assertThat(pago.metodo()).isEqualTo("PAGO_MOVIL");
            assertThat(pago.montoAplicado()).isEqualByComparingTo("2250.00");
            assertThat(pago.referencia()).isEqualTo("REF-F5");
        });
    }

    @Test
    void pantallaC_sobrepagoNoEfectivoBloqueaCobrarYSobrepagoEfectivoMuestraVuelto() throws Exception {
        DialogoCobroPedido dialogo = crearCobro("GRILLA_DIRECTA", true, "45.00", "50.0000", null);

        // Limpiar precarga de Efectivo $ y poner Bs 2500 en Punto (> Bs 2250)
        enEdt(() -> {
            exigirPorNombre(dialogo, JButton.class, "btnGrillaLimpiar_EFECTIVO_USD").doClick();
            exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_TARJETA").setText("2500");
        });
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnConfirmarCobro").isEnabled()))
                .isFalse();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JLabel.class, "lblCobroEstado").getText()))
                .contains("no-efectivo");

        // Corregir Punto a Bs 1000 y Efectivo $ a $30 -> vuelto $5 / Bs 250 y COBRAR habilitado
        enEdt(() -> {
            exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_TARJETA").setText("1000");
            exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_EFECTIVO_USD").setText("30");
        });
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnConfirmarCobro").isEnabled()))
                .isTrue();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JLabel.class, "lblCobroVuelto").getText()))
                .contains("$ 5.00").contains("Bs 250.00");
    }

    @Test
    void pantallaC_sinTasaMuestraBannerRojoYDeshabilitaFilasBs() throws Exception {
        DialogoCobroPedido dialogo = crearCobro("GRILLA_DIRECTA", false, "45.00", "1.0000", null);

        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JLabel.class, "lblCobroBannerSinTasa").isVisible()))
                .isTrue();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_EFECTIVO_USD").isEnabled()))
                .isTrue();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_EFECTIVO_BS").isEnabled()))
                .isFalse();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_TARJETA").isEnabled()))
                .isFalse();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_PAGO_MOVIL").isEnabled()))
                .isFalse();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_TRANSFERENCIA").isEnabled()))
                .isFalse();
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JTextField.class, "txtGrillaMonto_CASHEA").isEnabled()))
                .isFalse();
    }

    @Test
    void pantallasBYCEscalanTextoConBotonesAMenosAMasSinRecortes() throws Exception {
        int original = EscalaTexto.nivel();
        EscalaTexto.fijarNivelParaPruebas(100);
        try {
            DialogoCobroPedido dialogo = crearCobro("MULTIMETODO", true, "100.00", "36.5000", null);
            JButton mas = exigirPorNombre(dialogo, JButton.class, "btnEscalaTextoMas");
            enEdt((Runnable) mas::doClick);
            enEdt((Runnable) mas::doClick);
            // Tope anti-solapes: el segundo A+ no supera el 125 %
            assertThat(EscalaTexto.nivel()).isEqualTo(125);
            verificarLayoutSinRecortes(dialogo, 1366, 711);

            enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnModoCobroC").doClick());
            verificarLayoutSinRecortes(dialogo, 1366, 711);
        } finally {
            EscalaTexto.fijarNivel(original);
        }
    }

    // ---------- helpers ----------

    private DialogoCobroPedido crearCobro(String modoInicial, boolean tasaValida,
            String totalUsdStr, String tasaStr, String alicuotaRemota) throws Exception {
        controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(alicuotaRemota != null);
        if (alicuotaRemota != null) {
            when(controlador.consultarConfiguracionOperativaRemota()).thenReturn(
                    new ConfiguracionOperativaDto(Map.of("fiscal_alicuota_igtf", alicuotaRemota), Map.of()));
        }
        PoliticaAcceso politica = Mockito.mock(PoliticaAcceso.class);
        when(politica.permite(PoliticaAcceso.Accion.APLICAR_CORTESIA)).thenReturn(true);
        GestorBloqueoCobro gestor = new GestorBloqueoCobro();
        callbacks.clear();
        modosGuardados.clear();

        BigDecimal total = new BigDecimal(totalUsdStr);
        BigDecimal tasa = new BigDecimal(tasaStr);
        Pedidos pedido = new Pedidos(7, 1, 2, "2026-12-23 12:00:00", total, "Salón",
                "cajero1", "PENDIENTE",
                tasaValida ? tasa : null,
                tasaValida ? total.multiply(tasa).setScale(2, java.math.RoundingMode.HALF_UP) : null);
        pedido.setClienteNombre("Consumidor Final");
        pedido.setClienteDocumento("V-00000000");
        pedido.setVersionPrecio(3);
        Config config = new Config();
        if (tasaValida) {
            config.setTasaDolar(tasa);
        }
        ClienteRepositorioMemoria clientes = new ClienteRepositorioMemoria()
                .sembrar(new Cliente(0, "V-123", "Ana Pérez", "0414-111", "Caracas"));

        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-bc")));
        return registrar(ejecutarEnEdt(() -> new DialogoCobroPedido(owner, controlador, 7, pedido,
                List.of(), gestor, 99, "cajero1", config, politica, callbacks::add, clientes,
                alicuotaRemota == null ? null : () -> new BigDecimal(alicuotaRemota),
                modoInicial, modosGuardados::add)));
    }

    private void responderEmergente(String titulo, String... textosBoton) throws Exception {
        esperarCondicionOfallar(() -> Arrays.stream(Window.getWindows())
                        .anyMatch(w -> w.isShowing() && titulo.equals(titula(w))),
                Duration.ofSeconds(5), "aparezca '" + titulo + "'");
        JButton boton = ejecutarEnEdt(() -> {
            Window w = Arrays.stream(Window.getWindows())
                    .filter(win -> win.isShowing() && titulo.equals(titula(win)))
                    .findFirst().orElseThrow();
            return buscarTodos(w, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c)
                    .filter(AbstractButton::isVisible)
                    .filter(b -> Arrays.asList(textosBoton).contains(b.getText()))
                    .map(b -> (JButton) b)
                    .findFirst()
                    .orElseThrow();
        });
        enEdt((Runnable) boton::doClick);
    }

    private static String titula(Window w) {
        if (w instanceof Frame f) return f.getTitle();
        if (w instanceof java.awt.Dialog d) return d.getTitle();
        return null;
    }
}
