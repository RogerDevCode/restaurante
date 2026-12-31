package Vista;

import Controlador.PedidosControlador;
import Modelo.ClienteRepositorioMemoria;
import Modelo.Config;
import Modelo.ConfigClaves;
import Modelo.ConfiguracionRepositorio;
import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.ResultadoActualizacionPrecios;
import Servicio.GeneradorPdfPedido;
import Servicio.GestorBloqueoCobro;
import Servicio.PoliticaAcceso;
import Servicio.ServicioSwitchTasaSecundariaLocal;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.TasaSecundariaDto;
import java.awt.Frame;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Pruebas UI y de servicio del switch global oculto Tasa 1 <-> Tasa 2 (Alt+F12):
 * - CRUD de T2 + conmutación T1 -> T2 -> T1 sin solapes a 150 %
 * - Retorno automático a Tasa 1 al cambiar de día
 * - Retiro de Ctrl+F12 en DialogoCobroPedido y cero menciones a T2 en tickets PDF.
 */
class TasaSecundariaUiTest extends UiTestBase {

    @TempDir
    Path tempDir;

    private static ConfiguracionRepositorio repoMemoria(Map<String, String> kv) {
        return new ConfiguracionRepositorio() {
            @Override public String obtener(String clave, String def) { return kv.getOrDefault(clave, def); }
            @Override public void guardar(String clave, String valor) { kv.put(clave, valor); }
            @Override public Map<String, String> obtenerTodos() { return Map.copyOf(kv); }
            @Override public void guardarVarios(Map<String, String> c) { kv.putAll(c); }
            @Override public boolean existe(String clave) { return kv.containsKey(clave); }
            @Override public void eliminar(String clave) { kv.remove(clave); }
        };
    }

    @Test
    void dialogoTasaSecundariaEjecutaCrudYSwitchGlobalT1T2SinSolapesA150() throws Exception {
        Map<String, String> kv = new HashMap<>();
        kv.put(ConfigClaves.TASA_DOLAR, "40.0000");
        ConfiguracionRepositorio repo = repoMemoria(kv);
        Clock reloj = Clock.fixed(LocalDate.of(2026, 12, 31).atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        List<BigDecimal> tasasRecalculadas = new ArrayList<>();
        ServicioSwitchTasaSecundariaLocal srv = new ServicioSwitchTasaSecundariaLocal(
                repo,
                (nuevaTasa, actor) -> {
                    tasasRecalculadas.add(nuevaTasa);
                    kv.put(ConfigClaves.TASA_DOLAR, nuevaTasa.toPlainString());
                    return new ResultadoActualizacionPrecios(null, 3, BigDecimal.ZERO, BigDecimal.ZERO, List.of(1, 2, 3), 0);
                },
                reloj);

        AtomicReference<TasaSecundariaDto> ultimoCallback = new AtomicReference<>();
        EscalaTexto.fijarNivelParaPruebas(150);
        Frame owner = registrar(enEdt(() -> new Frame("owner-switch-t2")));
        DialogoTasaSecundaria dlg = registrar(enEdt(() -> {
            DialogoTasaSecundaria d = DialogoTasaSecundaria.crearParaPrueba(
                    owner, srv, new BigDecimal("40.0000"), "Admin", null, ultimoCallback::set);
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(250);

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(dlg.getContentPane()))).isEmpty();

        JTextField txt = exigirPorNombre(dlg, JTextField.class, "txtTasaSecundaria");
        JButton btnGuardar = exigirPorNombre(dlg, JButton.class, "btnGuardarTasaSec");
        JButton btnEliminar = exigirPorNombre(dlg, JButton.class, "btnEliminarTasaSec");
        JButton btnSwitch = exigirPorNombre(dlg, JButton.class, "btnSwitchModoTasa");
        JLabel lblActual = exigirPorNombre(dlg, JLabel.class, "lblTasaSecActual");
        JLabel lblModo = exigirPorNombre(dlg, JLabel.class, "lblModoActivoTasa");

        assertThat(enEdt(lblActual::getText)).contains("No configurada");
        assertThat(enEdt(lblModo::getText)).contains("Tasa 1");
        assertThat(enEdt(btnEliminar::isEnabled)).isFalse();
        assertThat(enEdt(btnSwitch::isEnabled)).isFalse();

        // 1. Guardar Tasa 2 = 52.50
        enEdt(() -> {
            txt.setText("52.50");
            btnGuardar.doClick();
        });
        esperarCondicionOfallar(() -> "52.5000".equals(kv.get(ConfigClaves.TASA_DOLAR_SECUNDARIA))
                        && ejecutarSeguro(() -> btnSwitch.isEnabled()),
                Duration.ofSeconds(3), "Tasa 2 guardada y switch habilitado");
        assertThat(enEdt(btnEliminar::isEnabled)).isTrue();

        // 2. Activar switch global T1 -> T2
        enEdt(() -> dlg.ejecutarConmutacionAsync(true));
        esperarCondicionOfallar(() -> CatalogoConfiguracionOperativa.MODO_TASA_SECUNDARIA.equals(kv.get(ConfigClaves.TASA_DOLAR_MODO_ACTIVO))
                        && ultimoCallback.get() != null && ultimoCallback.get().tasaSecundariaActiva(),
                Duration.ofSeconds(3), "Switch activado a Tasa 2");
        assertThat(kv.get(ConfigClaves.TASA_DOLAR)).isEqualTo("52.5000");
        assertThat(kv.get(ConfigClaves.TASA_DOLAR_PRINCIPAL_RESPALDO)).isEqualTo("40.0000");
        assertThat(kv.get(ConfigClaves.TASA_DOLAR_T2_FECHA)).isEqualTo("2026-12-31");
        assertThat(enEdt(lblModo::getText)).contains("T2");
        assertThat(enEdt(btnEliminar::isEnabled)).isFalse(); // bloqueado mientras T2 está activa
        assertThat(ultimoCallback.get().pedidosRecalculados()).isEqualTo(3);

        // 3. Actualizar T2 = 55.25 mientras T2 está activa -> recalcula automáticamente
        enEdt(() -> {
            txt.setText("55.25");
            btnGuardar.doClick();
        });
        esperarCondicionOfallar(() -> "55.2500".equals(kv.get(ConfigClaves.TASA_DOLAR))
                        && ejecutarSeguro(() -> lblActual.getText().contains("55.2500")),
                Duration.ofSeconds(3), "Tasa 2 actualizada mientras estaba activa");

        // 4. Volver switch global T2 -> T1
        enEdt(() -> dlg.ejecutarConmutacionAsync(false));
        esperarCondicionOfallar(() -> CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL.equals(kv.get(ConfigClaves.TASA_DOLAR_MODO_ACTIVO))
                        && "40.0000".equals(kv.get(ConfigClaves.TASA_DOLAR))
                        && ejecutarSeguro(btnEliminar::isEnabled),
                Duration.ofSeconds(3), "Switch restaurado a Tasa 1");
        assertThat(kv).doesNotContainKey(ConfigClaves.TASA_DOLAR_T2_FECHA);
        assertThat(enEdt(btnEliminar::isEnabled)).isTrue();
        assertThat(tasasRecalculadas).containsExactly(
                new BigDecimal("52.5000"), new BigDecimal("55.2500"), new BigDecimal("40.0000"));

        // 5. Eliminar T2 ahora que está en T1
        enEdt(() -> btnEliminar.doClick());
        esperarCondicionOfallar(() -> !kv.containsKey(ConfigClaves.TASA_DOLAR_SECUNDARIA)
                        && ejecutarSeguro(() -> lblActual.getText().contains("No configurada")),
                Duration.ofSeconds(3), "Tasa 2 eliminada");

        enEdt(dlg::dispose);
    }

    @Test
    void servicioLocalRevierteAutomaticamenteATasa1AlCambiarDeDia() {
        Map<String, String> kv = new HashMap<>();
        kv.put(ConfigClaves.TASA_DOLAR, "40.0000");
        ConfiguracionRepositorio repo = repoMemoria(kv);

        Clock dia1 = Clock.fixed(LocalDate.of(2026, 12, 31).atTime(15, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        ServicioSwitchTasaSecundariaLocal srvDia1 = new ServicioSwitchTasaSecundariaLocal(
                repo,
                (t, a) -> {
                    kv.put(ConfigClaves.TASA_DOLAR, t.toPlainString());
                    return new ResultadoActualizacionPrecios(null, 2, BigDecimal.ZERO, BigDecimal.ZERO, List.of(1, 2), 0);
                },
                dia1);

        srvDia1.guardarTasaSecundaria(new BigDecimal("60.00"), "Admin", null);
        TasaSecundariaDto enT2 = srvDia1.cambiarModoTasa(true, "Admin", null);
        assertThat(enT2.tasaSecundariaActiva()).isTrue();
        assertThat(kv.get(ConfigClaves.TASA_DOLAR)).isEqualTo("60.0000");

        // Al día siguiente (2027-01-01): al consultar vuelve automáticamente a Tasa 1 (40.0000)
        Clock dia2 = Clock.fixed(LocalDate.of(2027, 1, 1).atTime(8, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        ServicioSwitchTasaSecundariaLocal srvDia2 = new ServicioSwitchTasaSecundariaLocal(
                repo,
                (t, a) -> {
                    kv.put(ConfigClaves.TASA_DOLAR, t.toPlainString());
                    return new ResultadoActualizacionPrecios(null, 0, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), 0);
                },
                dia2);

        TasaSecundariaDto estadoDia2 = srvDia2.consultarEstado(null);
        assertThat(estadoDia2.tasaSecundariaActiva()).isFalse();
        assertThat(estadoDia2.tasaVigente()).isEqualByComparingTo("40.0000");
        assertThat(estadoDia2.tasa()).isEqualByComparingTo("60.0000"); // valor T2 conservado para volver a activarlo
        assertThat(kv.get(ConfigClaves.TASA_DOLAR)).isEqualTo("40.0000");
        assertThat(kv.get(ConfigClaves.TASA_DOLAR_MODO_ACTIVO)).isEqualTo(CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL);
        assertThat(kv).doesNotContainKey(ConfigClaves.TASA_DOLAR_T2_FECHA);
    }

    @Test
    void dialogoCobroNoTieneAtajoCtrlF12YTicketConTasa2NoImprimeT2() throws Exception {
        PedidosControlador ctrl = Mockito.mock(PedidosControlador.class);
        when(ctrl.soportaCobroFiscalRemoto()).thenReturn(false);

        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        when(pol.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).thenReturn(true);

        Pedidos ped = new Pedidos(7, 1, 2, "2026-12-31 12:00:00", new BigDecimal("10.00"),
                "Salón", "cajero1", "PENDIENTE", new BigDecimal("52.5000"), new BigDecimal("525.00"));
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
                new BigDecimal("52.5000"), BigDecimal.ZERO);

        Frame owner = registrar(enEdt(() -> new Frame("owner-cobro-global")));
        DialogoCobroPedido dlg = registrar(enEdt(() -> {
            DialogoCobroPedido d = new DialogoCobroPedido(
                    owner, ctrl, 7, ped, List.of(det), new GestorBloqueoCobro(), 2, "Pedro Cajero",
                    cfg, pol, r -> {}, new ClienteRepositorioMemoria(), () -> BigDecimal.ZERO);
            d.setModal(false);
            d.setVisible(true);
            return d;
        }));
        Thread.sleep(150);

        // Ctrl+F12 fue retirado: el switch global lo reemplaza; además tasa y testigo permanecen ocultos (Opción C)
        Object bindingCtrlF12 = enEdt(() -> dlg.getRootPane()
                .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_F12, InputEvent.CTRL_DOWN_MASK)));
        assertThat(bindingCtrlF12).isNull();
        assertThat(enEdt(() -> exigirPorNombre(dlg, JLabel.class, "lblCobroTasa").isVisible())).isFalse();
        assertThat(enEdt(() -> exigirPorNombre(dlg, JLabel.class, "lblTestigoTasaSecundaria").isVisible())).isFalse();
        assertThat(enEdt(dlg::getTasaCambioActiva)).isEqualByComparingTo("52.5000");
        enEdt(dlg::dispose);

        // El ticket PDF generado con la tasa vigente (T2) NO imprime tasa de cambio ni "T2" ni "secundaria"
        Pedidos pedFact = new Pedidos(7, 1, 2, "2026-12-31 12:00:00", new BigDecimal("10.00"),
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
            assertThat(txtPdf).contains("525.00");
            assertThat(txtPdf.toLowerCase())
                    .doesNotContain("tasa")
                    .doesNotContain("52.5000")
                    .doesNotContain("secundaria")
                    .doesNotContain("t2");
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
