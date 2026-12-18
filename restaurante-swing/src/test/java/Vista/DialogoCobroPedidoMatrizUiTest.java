package Vista;

import Controlador.PedidosControlador;
import Modelo.Cliente;
import Modelo.ClienteRepositorioMemoria;
import Modelo.Config;
import Modelo.PagoPedido;
import Modelo.Pedidos;
import Servicio.GestorBloqueoCobro;
import Servicio.PlanPagosCobro;
import Servicio.PoliticaAcceso;
import Servicio.ResultadoSalidaTicket;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import java.awt.Frame;
import java.awt.Window;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 2.2 (RT-03): matriz conductual del diálogo de cobro contra el código real.
 * Los 7 métodos son los de <code>PlanPagosCobro.Metodo</code> (no existe Zelle ni crédito).
 * La composición monetaria fina se prueba en <code>PlanPagosCobro</code>; aquí se prueba el
 * estado del diálogo: precarga, selección con monto, tasa inválida, F10/billetes, mixto,
 * vuelto, cortesía, búsqueda de cliente, confirmación monolito/remota y centinela de bloqueo.
 */
class DialogoCobroPedidoMatrizUiTest extends UiTestBase {

    private PedidosControlador controlador;
    private PoliticaAcceso politica;
    private GestorBloqueoCobro gestor;
    private final List<Boolean> callbacks = Collections.synchronizedList(new ArrayList<>());

    @Test
    void precargaEfectivoUsdCubreElTotalYHabilitaConfirmar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);

        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblSaldo", JLabel.class).getText()))
                .contains("SALDO CUBIERTO");
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "btnConfirmarCobro", JButton.class).isEnabled())).isTrue();
        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.lineas()).hasSize(1);
        assertThat(plan.lineas().get(0).metodo().name()).isEqualTo("EFECTIVO_USD");
        assertThat(plan.lineas().get(0).aplicado().compareTo(bd("100.00"))).isZero();
    }

    @Test
    void tasaInvalidaSoloDejaEfectivoUsdDisponible() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, false);

        assertThat(habilitado(dialogo, "btnCobroEfectivoUsd")).isTrue();
        assertThat(habilitado(dialogo, "btnCobroEfectivoBs")).isFalse();
        assertThat(habilitado(dialogo, "btnCobroTarjeta")).isFalse();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblTotalBs", JLabel.class).getText()))
                .isEqualTo("Sin equivalente en Bs");
    }

    @Test
    void tarjetaConMontoAplicaLineaYMontoInvalidoSeRechaza() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // TARJETA es método en Bs: 1460 Bs equivalen a $40 a la tasa 36,50 del fixture.
        enEdt(() -> txtMonto.setText("1460.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick());
        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.lineas()).hasSize(1);
        assertThat(plan.lineas().get(0).metodo().name()).isEqualTo("TARJETA");
        assertThat(plan.saldo().usd().compareTo(bd("60.00"))).isZero();

        enEdt(() -> txtMonto.setText("abc"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblEstado", JLabel.class).getText()))
                .contains("Monto inválido");
        assertThat(plan.lineas()).hasSize(1);
        assertThat(plan.saldo().usd().compareTo(bd("60.00"))).isZero();
    }

    @Test
    void montoConEscalaMayorA2SeRedondeaEnInputPeroSeRechazaEnDominioMonetario() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        enEdt(() -> txtMonto.setText("10.999"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());

        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.lineas()).hasSize(1);
        assertThat(plan.lineas().get(0).aplicado().compareTo(bd("11.00"))).isZero();

        // En el límite monetario de dominio/persistencia, scale > 2 debe rechazarse explícitamente.
        assertThatThrownBy(() -> new PagoPedido("PAGO_MOVIL", "VES", bd("10.999")))
                .isInstanceOf(Modelo.ErrorAplicacionException.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarMontoCalculado(bd("10.999")))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void metodosEfectivoBsTransferenciaYCasheaAplicanEnBolivares() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // Total Bs = 3650.00 ($100 * 36.50): 1000 EFECTIVO_BS + 1000 TRANSFERENCIA + 1650 CASHEA = 3650.00
        enEdt(() -> txtMonto.setText("1000.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoBs").doClick());
        enEdt(() -> txtMonto.setText("1000.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTransferencia").doClick());
        enEdt(() -> txtMonto.setText("1650.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCashea").doClick());

        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.lineas()).extracting(l -> l.metodo().name())
                .containsExactly("EFECTIVO_BS", "TRANSFERENCIA", "CASHEA");
        assertThat(plan.saldo().usd().compareTo(BigDecimal.ZERO.setScale(2))).isZero();
    }

    @Test
    void billetesFijosYChipExactoAbonanUsdHastaCubrir() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnBilleteFijo50").doClick());
        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.saldo().usd().compareTo(bd("50.00"))).isZero();

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnChipExactoUsd").doClick());
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.lineas().stream().map(PlanPagosCobro.Linea::aplicado)
                .reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(bd("100.00"))).isZero();
    }

    @Test
    void botonSaldoF10PreRellenaElMontoPendiente() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnPrellenarSaldo").doClick());

        assertThat(ejecutarEnEdt(() -> campo(dialogo, "txtMonto", JTextField.class).getText()))
                .isEqualTo("100.00");
    }

    @Test
    void pagoMixtoDosMetodosSumaLaCabeceraExacta() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // Mixto: TARJETA Bs 1460 (= $40) + EFECTIVO_USD $60 -> saldo en USD en cero.
        enEdt(() -> txtMonto.setText("1460.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick());
        enEdt(() -> txtMonto.setText("60.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());

        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.saldo().usd().compareTo(BigDecimal.ZERO.setScale(2))).isZero();
        assertThat(plan.lineas()).hasSize(2);
    }

    @Test
    void sobrepagoEnEfectivoGeneraVueltoUsd() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        enEdt(() -> txtMonto.setText("150.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());

        assertThat(plan(dialogo).vueltoUsd().compareTo(bd("50.00"))).isZero();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblVueltoValor", JLabel.class).getText()))
                .contains("50.00");
    }

    @Test
    void cortesiaSinPermisoEsDenegadaYSinEfecto() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(false, true);
        quitarPrecarga(dialogo);

        SwingUtilities.invokeLater(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCortesia").doClick());
        responderEmergente("Acceso Denegado", false, "Aceptar", "OK");

        assertThat(plan(dialogo).motivoCortesia()).isNull();
        assertThat(plan(dialogo).lineas()).isEmpty();
    }

    @Test
    void cortesiaConPermisoYMotivoAplicaElTotal() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);

        SwingUtilities.invokeLater(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCortesia").doClick());
        responderInput("Cortesía de la Casa", "Cliente frecuente");
        // El cierre del input y aplicarCortesiaConPermiso reanudan en frames distintos del bucle modal: esperar por condición.
        esperarCondicionOfallar(() -> "Cliente frecuente".equals(plan(dialogo).motivoCortesia()),
                Duration.ofSeconds(5), "la cortesía aplicada registra el motivo");

        assertThat(plan(dialogo).motivoCortesia()).isEqualTo("Cliente frecuente");
        assertThat(plan(dialogo).cubierto()).isTrue();
    }

    @Test
    void busquedaClientePorDocumentoCargaNombreYConsumidorFinalRestablece() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        JTextField txtDoc = campo(dialogo, "txtClienteDoc", JTextField.class);
        JTextField txtNombre = campo(dialogo, "txtClienteNombre", JTextField.class);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCambiarCliente").doClick());
        enEdt(() -> txtDoc.setText("V-123"));
        enEdt(txtDoc::postActionEvent);
        esperarCondicionOfallar(() -> "Ana Pérez".equals(textoActual(txtNombre)),
                Duration.ofSeconds(5), "la búsqueda por C.I./RIF carga el nombre");

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroClienteDefecto").doClick());
        esperarCondicionOfallar(() -> "V-00000000".equals(textoActual(txtDoc)),
                Duration.ofSeconds(5), "Consumidor Final restablece el documento");
    }

    @Test
    void confirmarMonolitoExitoInvocaCallbackConPagosExactos() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        ArgumentCaptor<List<PagoPedido>> captorPagos = ArgumentCaptor.forClass(List.class);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("EFECTIVO_USD"), captorPagos.capture()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7)).thenReturn(ResultadoSalidaTicket.spooler("TEST"));

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5),
                "callback de finalizado=true tras cobrar");

        assertThat(captorPagos.getValue()).hasSize(1);
        assertThat(captorPagos.getValue().get(0).metodo()).isEqualTo("EFECTIVO_USD");
        assertThat(captorPagos.getValue().get(0).montoAplicado().compareTo(bd("100.00"))).isZero();
    }

    @Test
    void confirmarMonolitoQueRetornaFalsoMuestraErrorAlCobrar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("EFECTIVO_USD"), any()))
                .thenReturn(false);

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        responderEmergente("Error al Cobrar", false, "Aceptar", "OK");

        assertThat(callbacks).doesNotContain(Boolean.TRUE);
    }

    @Test
    void confirmarRemotoConFalloNoMarcaCallback() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(true);
        when(controlador.consultarConfiguracionOperativaRemota())
                .thenReturn(new ConfiguracionOperativaDto(Map.of("fiscal_alicuota_igtf", "3"), Map.of()));
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "backend caído (fake)"));

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        responderEmergente("Fallo de Cobro", false, "Aceptar", "OK");

        verify(controlador).consultarConfiguracionOperativaRemota();
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), any());
        assertThat(callbacks).doesNotContain(Boolean.TRUE);
    }

    @Test
    void confirmarRemotoExitoConFalloImpresionLocalInvocaCallback(@TempDir Path tempDir) throws Exception {
        Path bloqueador = tempDir.resolve("no-es-directorio");
        Files.writeString(bloqueador, "x");
        DialogoCobroPedido dialogo = crearCobro(true, true);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(true);
        when(controlador.consultarConfiguracionOperativaRemota())
                .thenReturn(new ConfiguracionOperativaDto(Map.of("fiscal_alicuota_igtf", "0"), Map.of()));
        FacturaFiscalDto factura = new FacturaFiscalDto(
                "F-00000007", "CTRL-007", "2026-12-18 11:00:00",
                "Consumidor Final", "V-00000000",
                bd("3155.17"), bd("494.83"), bd("3650.00"), bd("36.5000"), bd("0.00"),
                List.of(new PagoCobroDto("EFECTIVO_USD", "USD", bd("100.00"), bd("100.00"), bd("0.00"))),
                List.of(new DetalleFacturaFiscalDto("Plato prueba", 1, bd("100.00"), "USD",
                        true, false, bd("16.00"), bd("3155.17"), bd("0.00"), bd("494.83"), bd("3650.00"))));
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenReturn(new ResultadoCobroDto(7, 4, false, factura));

        String previo = System.getProperty("PDF_FACTURAS_DIR");
        System.setProperty("PDF_FACTURAS_DIR", bloqueador.toString());
        try {
            enEdt(() -> SwingUtilities.invokeLater(
                    () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
            String mensaje = responderEmergenteYLeyenda("Cobro confirmado", false, "Aceptar", "OK");
            assertThat(mensaje).contains("F-00000007").contains("falló la impresión local");
        } finally {
            if (previo == null) {
                System.clearProperty("PDF_FACTURAS_DIR");
            } else {
                System.setProperty("PDF_FACTURAS_DIR", previo);
            }
        }

        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5),
                "callback de finalizado=true tras cobro remoto con error de impresión local");
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), any());
    }

    @Test
    void layoutDualSinRecortes1024Y1366() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);
    }

    @Test
    void centinelaColisionEntreCajerosYLiberacion() {
        GestorBloqueoCobro gestorLocal = new GestorBloqueoCobro();
        assertThat(gestorLocal.adquirir(7, 99, "Ana").adquirido()).isTrue();
        GestorBloqueoCobro.ResultadoBloqueo choque = gestorLocal.adquirir(7, 100, "Luis");
        assertThat(choque.adquirido()).isFalse();
        assertThat(choque.usuarioOcupante()).isEqualTo("Ana");
        assertThat(gestorLocal.adquirir(7, 99, "Ana").adquirido()).isTrue();
        gestorLocal.liberar(7, 99);
        assertThat(gestorLocal.adquirir(7, 100, "Luis").adquirido()).isTrue();
        gestorLocal.liberar(7, 100);
    }

    // ---------- infraestructura del test ----------

    private DialogoCobroPedido crearCobro(boolean permisoCortesia, boolean tasaValida) throws Exception {
        controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(false);
        politica = Mockito.mock(PoliticaAcceso.class);
        when(politica.permite(PoliticaAcceso.Accion.APLICAR_CORTESIA)).thenReturn(permisoCortesia);
        gestor = new GestorBloqueoCobro();
        callbacks.clear();

        Pedidos pedido = new Pedidos(7, 1, 2, "2026-12-18 10:15:00", bd("100.00"), "Salón",
                "cajero1", "PENDIENTE",
                tasaValida ? bd("36.5000") : null, tasaValida ? bd("3650.00") : null);
        pedido.setVersionPrecio(3);
        Config config = new Config();
        if (tasaValida) {
            config.setTasaDolar(bd("36.5000"));
        }
        ClienteRepositorioMemoria clientes = new ClienteRepositorioMemoria()
                .sembrar(new Cliente(0, "V-123", "Ana Pérez", "0414-111", "Caracas"));

        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-cobro")));
        return registrar(ejecutarEnEdt(() -> new DialogoCobroPedido(propietario, controlador, 7, pedido,
                List.of(), gestor, 99, "cajero1", config, politica, callbacks::add, clientes)));
    }

    private void quitarPrecarga(DialogoCobroPedido dialogo) throws Exception {
        enEdt(() -> {
            PlanPagosCobro plan = plan(dialogo);
            if (!plan.lineas().isEmpty()) {
                plan.quitar(0);
            }
            refrescar(dialogo);
        });
    }

    private PlanPagosCobro plan(DialogoCobroPedido dialogo) {
        return campo(dialogo, "plan", PlanPagosCobro.class);
    }

    private void refrescar(DialogoCobroPedido dialogo) {
        try {
            Method refrescar = DialogoCobroPedido.class.getDeclaredMethod("refrescar");
            refrescar.setAccessible(true);
            refrescar.invoke(dialogo);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("No se pudo refrescar el diálogo de cobro", e);
        }
    }

    private String textoActual(JTextField campoTexto) {
        try {
            return ejecutarEnEdt(campoTexto::getText);
        } catch (Exception e) {
            throw new AssertionError("No se pudo leer el campo de texto en el EDT", e);
        }
    }

    private boolean habilitado(DialogoCobroPedido dialogo, String nombreBoton) throws Exception {
        return ejecutarEnEdt(() -> exigirPorNombre(dialogo, JButton.class, nombreBoton).isEnabled());
    }

    @SuppressWarnings("unchecked")
    private <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            return tipo.cast(campo.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombreCampo + " en " + contenedor.getClass().getSimpleName(), e);
        }
    }

    private static BigDecimal bd(String valor) {
        return new BigDecimal(valor);
    }

    private Window ventanaEmergente(String titulo) {
        return Arrays.stream(Window.getWindows())
                .filter(ventana -> ventana.isShowing() && titulo.equals(titula(ventana)))
                .findFirst().orElse(null);
    }

    private static String titula(Window ventana) {
        if (ventana instanceof Frame frame) {
            return frame.getTitle();
        }
        if (ventana instanceof java.awt.Dialog dialogo) {
            return dialogo.getTitle();
        }
        return null;
    }

    private void responderEmergente(String titulo, boolean soloTextosExactos, String... textosBoton) throws Exception {
        responderEmergenteYLeyenda(titulo, soloTextosExactos, textosBoton);
    }

    private String responderEmergenteYLeyenda(String titulo, boolean soloTextosExactos, String... textosBoton) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        StringBuilder leyenda = new StringBuilder();
        JButton boton = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            buscarTodos(ventana, c -> c instanceof JLabel).stream()
                    .map(c -> ((JLabel) c).getText())
                    .filter(t -> t != null && !t.isBlank())
                    .forEach(t -> leyenda.append(t).append('\n'));
            List<AbstractButton> botones = buscarTodos(ventana,
                    c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c)
                    .filter(AbstractButton::isVisible)
                    .toList();
            AbstractButton elegido = botones.stream()
                    .filter(b -> Arrays.asList(textosBoton).contains(b.getText()))
                    .findFirst()
                    .orElseGet(() -> soloTextosExactos
                            ? org.assertj.core.api.Assertions.fail("Sin botón " + Arrays.toString(textosBoton)
                                    + " en '" + titulo + "' (vistos: " + botones.stream().map(AbstractButton::getText).toList() + ")")
                            : botones.stream().findFirst()
                                    .orElseThrow(() -> new AssertionError("Sin botones visibles en '" + titulo + "'")));
            return (JButton) elegido;
        });
        enEdt((Runnable) boton::doClick);
        return leyenda.toString();
    }

    private void responderInput(String titulo, String texto) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el input '" + titulo + "'");
        JButton aceptar = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            JTextField campoTexto = buscarTodos(ventana, c -> c instanceof JTextField).stream()
                    .map(c -> (JTextField) c).filter(JTextField::isVisible).findFirst()
                    .orElseThrow(() -> new AssertionError("Sin campo de texto en '" + titulo + "'"));
            campoTexto.setText(texto);
            List<AbstractButton> botones = buscarTodos(ventana, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c)
                    .filter(AbstractButton::isVisible)
                    .toList();
            return botones.stream()
                    .filter(b -> "Aceptar".equals(b.getText()) || "OK".equals(b.getText()) || "Confirmar".equals(b.getText()))
                    .map(b -> (JButton) b)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Sin botón aceptar en '" + titulo + "' (vistos: "
                            + botones.stream().map(AbstractButton::getText).toList() + ")"));
        });
        enEdt((Runnable) aceptar::doClick);
    }

    @Test
    void sanidadMetodoCortesiaExisteEnElPlanReal() {
        assertThat(PlanPagosCobro.Metodo.valueOf("CORTESIA")).isNotNull();
        assertThat(PlanPagosCobro.Metodo.values()).hasSize(7);
    }
}
