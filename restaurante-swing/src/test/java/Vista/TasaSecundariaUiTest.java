package Vista;

import Controlador.PedidosControlador;
import Modelo.ClienteRepositorioMemoria;
import Modelo.Config;
import Modelo.ConfigClaves;
import Modelo.ConfiguracionRepositorio;
import Modelo.DetallePedido;
import Modelo.Pedidos;
import Servicio.AutorizacionSupervisorContexto;
import Servicio.GeneradorPdfPedido;
import Servicio.GestorBloqueoCobro;
import Servicio.PoliticaAcceso;
import Servicio.ResultadoSalidaTicket;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;
import java.awt.Frame;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas UI de la segunda tasa USD <-> VES oculta:
 * - CRUD completo en DialogoTasaSecundaria (Alt+F12)
 * - Aplicación puntual en DialogoCobroPedido (Ctrl+F12) con testigo visual ● T2,
 *   recálculo exacto de Bs, reseteo automático al siguiente pedido y cero fuga al ticket del cliente.
 */
class TasaSecundariaUiTest extends UiTestBase {

    @TempDir
    Path tempDir;

    @Test
    void dialogoTasaSecundariaEjecutaCrudCompletoSinSolapesA150() throws Exception {
        Map<String, String> kv = new HashMap<>();
        ConfiguracionRepositorio repo = new ConfiguracionRepositorio() {
            @Override public String obtener(String clave, String def) { return kv.getOrDefault(clave, def); }
            @Override public void guardar(String clave, String valor) { kv.put(clave, valor); }
            @Override public Map<String, String> obtenerTodos() { return Map.copyOf(kv); }
            @Override public void guardarVarios(Map<String, String> c) { kv.putAll(c); }
            @Override public boolean existe(String clave) { return kv.containsKey(clave); }
            @Override public void eliminar(String clave) { kv.remove(clave); }
        };

        EscalaTexto.fijarNivelParaPruebas(150);
        Frame owner = registrar(enEdt(() -> new Frame("owner-t2")));
        DialogoTasaSecundaria dlg = registrar(enEdt(() -> {
            DialogoTasaSecundaria d = DialogoTasaSecundaria.crearParaInspeccion(owner, repo, new BigDecimal("40.0000"));
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(250);

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(dlg.getContentPane()))).isEmpty();

        JTextField txt = exigirPorNombre(dlg, JTextField.class, "txtTasaSecundaria");
        JButton btnGuardar = exigirPorNombre(dlg, JButton.class, "btnGuardarTasaSec");
        JButton btnEliminar = exigirPorNombre(dlg, JButton.class, "btnEliminarTasaSec");
        JLabel lblActual = exigirPorNombre(dlg, JLabel.class, "lblTasaSecActual");

        assertThat(enEdt(lblActual::getText)).contains("No configurada");
        assertThat(enEdt(btnEliminar::isEnabled)).isFalse();

        // Crear tasa 52.50
        enEdt(() -> {
            txt.setText("52.50");
            btnGuardar.doClick();
        });
        esperarCondicionOfallar(() -> "52.5000".equals(kv.get(ConfigClaves.TASA_DOLAR_SECUNDARIA))
                        && ejecutarSeguro(() -> lblActual.getText().contains("52.5000")),
                Duration.ofSeconds(3), "tasa secundaria guardada en BD y reflejada en UI");
        assertThat(enEdt(btnEliminar::isEnabled)).isTrue();

        // Actualizar tasa a 55.25
        enEdt(() -> {
            txt.setText("55.25");
            btnGuardar.doClick();
        });
        esperarCondicionOfallar(() -> "55.2500".equals(kv.get(ConfigClaves.TASA_DOLAR_SECUNDARIA))
                        && ejecutarSeguro(() -> lblActual.getText().contains("55.2500")),
                Duration.ofSeconds(3), "tasa secundaria actualizada");

        // Eliminar tasa
        enEdt(() -> btnEliminar.doClick());
        esperarCondicionOfallar(() -> !kv.containsKey(ConfigClaves.TASA_DOLAR_SECUNDARIA)
                        && ejecutarSeguro(() -> lblActual.getText().contains("No configurada")),
                Duration.ofSeconds(3), "tasa secundaria eliminada");

        enEdt(dlg::dispose);
    }

    @Test
    void cobroAplicaTasaSecundariaUnaSolaVezConTestigoT2YReseteaEnSiguientePedido() throws Exception {
        PedidosControlador ctrl = Mockito.mock(PedidosControlador.class);
        when(ctrl.soportaCobroFiscalRemoto()).thenReturn(false);
        when(ctrl.finalizarPedidoConCliente(eq(7), anyString(), anyString(), anyString(),
                any(), any(), eq(new BigDecimal("52.5000")), any()))
                .thenReturn(true);
        when(ctrl.generarPdfPedidoConResultado(7)).thenReturn(ResultadoSalidaTicket.spooler("TEST"));

        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        when(pol.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).thenReturn(true);

        Pedidos ped = new Pedidos(7, 1, 2, "2026-12-30 22:00:00", new BigDecimal("10.00"),
                "Salón", "cajero1", "PENDIENTE", new BigDecimal("40.0000"), new BigDecimal("400.00"));
        ped.setClienteNombre("Cliente Demo");
        ped.setClienteDocumento("V-123");
        ped.setVersionPrecio(1);

        DetallePedido det = new DetallePedido();
        det.setNombre("Pabellón Criollo");
        det.setCantidad(1);
        det.setPrecioDecimal(new BigDecimal("10.00"));
        det.setMonedaBase("USD");
        det.setAplicaIva(false);
        det.setPrecioIncluyeIva(false);
        det.setIvaPorcentaje(BigDecimal.ZERO);

        Config cfg = new Config(1, "J-123", "Restaurante Demo", "555", "Centro", "Gracias",
                new BigDecimal("40.0000"), BigDecimal.ZERO);
        List<Boolean> callbacks = new ArrayList<>();

        Frame owner = registrar(enEdt(() -> new Frame("owner-cobro-t2")));
        DialogoCobroPedido dlg = registrar(enEdt(() -> {
            DialogoCobroPedido d = new DialogoCobroPedido(
                    owner, ctrl, 7, ped, List.of(det), new GestorBloqueoCobro(), 2, "Pedro Cajero",
                    cfg, pol, callbacks::add, new ClienteRepositorioMemoria(), () -> BigDecimal.ZERO);
            d.setProveedorTasaSecundaria(() -> new BigDecimal("52.5000"));
            d.setAutorizadorSupervisor((a, id, u, c, m) -> new AutorizacionSupervisorContexto(1, "Carlos Admin", m, null));
            d.setModal(false);
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(200);

        JLabel testigo = exigirPorNombre(dlg, JLabel.class, "lblTestigoTasaSecundaria");
        JLabel lblTasa = exigirPorNombre(dlg, JLabel.class, "lblCobroTasa");
        assertThat(enEdt(testigo::isVisible)).isFalse();
        assertThat(enEdt(lblTasa::getText)).contains("40.0000");

        // Aplicar tasa secundaria (como tras validar supervisor en Ctrl+F12)
        AutorizacionSupervisorContexto sup = new AutorizacionSupervisorContexto(1, "Carlos Admin", "Tasa especial", null);
        enEdt(() -> dlg.aplicarTasaEnDialogo(new BigDecimal("52.5000"), true, sup));
        Thread.sleep(150);

        assertThat(enEdt(testigo::isVisible)).isTrue();
        assertThat(enEdt(testigo::getText)).contains("T2");
        assertThat(enEdt(lblTasa::getText)).contains("52.5000");
        assertThat(enEdt(() -> exigirPorNombre(dlg, JLabel.class, "lblCobroTotalBs").getText())).contains("525.00");
        assertThat(enEdt(dlg::isTasaSecundariaActiva)).isTrue();

        // Confirmar cobro: debe enviar tasaSecundariaAplicada = 52.5000 y contexto supervisor
        enEdt(() -> exigirPorNombre(dlg, JButton.class, "btnConfirmarCobro").doClick());
        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE),
                Duration.ofSeconds(5), "cobro con tasa secundaria finaliza el pedido");
        verify(ctrl).finalizarPedidoConCliente(eq(7), anyString(), anyString(), anyString(),
                any(), any(), eq(new BigDecimal("52.5000")), eq(sup));

        // Siguiente pedido: vuelve automáticamente a la tasa principal (40.0000) sin testigo T2
        DialogoCobroPedido dlgSiguiente = registrar(enEdt(() -> {
            DialogoCobroPedido d = new DialogoCobroPedido(
                    owner, ctrl, 8, ped, List.of(det), new GestorBloqueoCobro(), 2, "Pedro Cajero",
                    cfg, pol, r -> {}, new ClienteRepositorioMemoria(), () -> BigDecimal.ZERO);
            d.setModal(false);
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(150);
        assertThat(enEdt(() -> exigirPorNombre(dlgSiguiente, JLabel.class, "lblTestigoTasaSecundaria").isVisible())).isFalse();
        assertThat(enEdt(dlgSiguiente::getTasaCambioActiva)).isEqualByComparingTo("40.0000");
        enEdt(dlgSiguiente::dispose);

        // El ticket PDF generado con esa tasa NO imprime ningún testigo "T2" ni "secundaria"
        Pedidos pedFact = new Pedidos(7, 1, 2, "2026-12-30 22:00:00", new BigDecimal("10.00"),
                "Salón", "Pedro Cajero", "FINALIZADO", new BigDecimal("52.5000"), new BigDecimal("525.00"));
        pedFact.setSubtotal(new BigDecimal("10.00"));
        pedFact.setSubtotalBs(new BigDecimal("525.00"));
        pedFact.setIvaPorcentaje(BigDecimal.ZERO);
        pedFact.setIvaMonto(BigDecimal.ZERO);
        pedFact.setIvaBs(BigDecimal.ZERO);
        Path pdf = new GeneradorPdfPedido(tempDir).generar(pedFact, cfg, List.of(det));
        PdfReader reader = new PdfReader(pdf.toAbsolutePath().toString());
        try {
            String txtPdf = PdfTextExtractor.getTextFromPage(reader, 1);
            assertThat(txtPdf).contains("52.5000", "525.00");
            assertThat(txtPdf.toLowerCase()).doesNotContain("secundaria").doesNotContain("t2");
        } finally {
            reader.close();
        }
    }

    private boolean ejecutarSeguro(java.util.function.BooleanSupplier fn) {
        try {
            return enEdt(fn::getAsBoolean);
        } catch (Exception ex) {
            return false;
        }
    }
}
