package Vista;

import Controlador.PedidosControlador;
import Modelo.Config;
import Modelo.Pedidos;
import Servicio.PoliticaAcceso;
import com.restaurante.shared.dto.ResultadoAnulacionFacturaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.awt.Frame;
import java.awt.Window;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 2.1 (Fase 2 · P0): suite del diálogo de anulación asistida.
 * Cubre los tipos ② cuenta pendiente (fuga) y ③ factura cobrada con sus permisos,
 * motivo obligatorio, confirmación Sí/No, re-anulación bloqueada, búsqueda
 * inválida/no encontrada/error, error de negocio y la rama remota vía SwingWorker.
 * El tipo ① (ítem/comanda) no pasa por este diálogo: se cubre en el Split (Fase 3).
 * Los <code>JOptionPane</code> modales se responden buscando su ventana real por título.
 */
class DialogoAnulacionAsistidaUiTest extends UiTestBase {

    private PedidosControlador controlador;
    private PoliticaAcceso politica;

    @Test
    void finalizadoConPermisoMuestraDetalleTotalesYHabilitaContraAsiento() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(5, "FINALIZADO"), true, false, 5);

        assertThat(textoDe(dialogo, "lblValorEstado")).startsWith("FINALIZADO");
        assertThat(textoDe(dialogo, "lblValorTotales")).isEqualTo("$ 23.20 (Bs. 846.80)");
        assertThat(textoDe(dialogo, "lblValorCliente")).isEqualTo("Ana Pérez (V-123)");
        assertThat(textoDe(dialogo, "lblValorUbicacion")).isEqualTo("Salón — Mesa 2");
        assertThat(textoDe(dialogo, "lblEstadoBusqueda")).isEqualTo("✓ Documento listo para anular");
        assertThat(textoBoton(dialogo)).isEqualTo("Confirmar Anulación y Revertir Caja");
        assertThat(confirmarHabilitado(dialogo)).isTrue();
        assertThat(dialogo.getPedidoAfectado().getId()).isEqualTo(5);
        // Esperar más de 180ms (debounce) confirma que idInicial no dispara doble consulta.
        new java.util.concurrent.CountDownLatch(1).await(260, java.util.concurrent.TimeUnit.MILLISECONDS);
        verify(controlador, times(1)).verPedido(5);
    }

    @Test
    void pendienteConPermisoHabilitaAnularCuentaSinTocarCaja() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(7, "PENDIENTE"), false, true, 7);

        assertThat(textoDe(dialogo, "lblValorEstado")).startsWith("PENDIENTE");
        assertThat(textoDe(dialogo, "lblEstadoBusqueda")).isEqualTo("✓ Cuenta de mesa lista para anular");
        assertThat(textoBoton(dialogo)).isEqualTo("Anular Cuenta Pendiente (Fuga / No pagó)");
        assertThat(confirmarHabilitado(dialogo)).isTrue();
    }

    @Test
    void finalizadoSinPermisoQuedaBloqueadoConCandado() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(5, "FINALIZADO"), false, true, 5);

        assertThat(confirmarHabilitado(dialogo)).isFalse();
        assertThat(textoDe(dialogo, "lblEstadoBusqueda")).isEqualTo("🔒 Requiere permiso de Administrador");
    }

    @Test
    void pendienteSinPermisoQuedaBloqueadoConCandado() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(7, "PENDIENTE"), true, false, 7);

        assertThat(confirmarHabilitado(dialogo)).isFalse();
        assertThat(textoDe(dialogo, "lblEstadoBusqueda")).isEqualTo("🔒 Requiere permiso para cancelar cuenta");
    }

    @Test
    void yaAnuladoBloqueaReAnulacion() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(9, "ANULADO"), true, true, 9);

        assertThat(textoDe(dialogo, "lblValorEstado")).startsWith("ANULADO");
        assertThat(textoBoton(dialogo)).isEqualTo("Documento Ya Anulado");
        assertThat(confirmarHabilitado(dialogo)).isFalse();
        assertThat(textoDe(dialogo, "lblEstadoBusqueda")).isEqualTo("⚠️ Ya se encuentra anulado");
    }

    @Test
    void busquedaConNumeroInvalidoMarcaErrorYDeshabilita() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(null, true, true, null);
        JTextField txtId = campo(dialogo, "txtIdDocumento");

        enEdt(() -> txtId.setText("abc"));
        enEdt(() -> exigirBotonPorTexto(dialogo, "Buscar").doClick());

        esperarCondicionOfallar(() -> "❌ Número no válido".equals(textoEtiquetaDirecta(dialogo, "lblEstadoBusqueda")),
                Duration.ofSeconds(5), "número inválido señalado");
        assertThat(confirmarHabilitado(dialogo)).isFalse();
        assertThat(dialogo.getPedidoAfectado()).isNull();
    }

    @Test
    void busquedaDeDocumentoInexistenteLoInforma() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(null, true, true, 999);

        assertThat(textoDe(dialogo, "lblEstadoBusqueda")).isEqualTo("❌ No existe documento #999");
        assertThat(textoDe(dialogo, "lblValorEstado")).isEqualTo("No encontrado");
        assertThat(confirmarHabilitado(dialogo)).isFalse();
    }

    @Test
    void errorDeConsultaQuedaSeñaladoSinHabilitar() throws Exception {
        controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.verPedido(anyInt())).thenThrow(new RuntimeException("BD caída (fake)"));
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(false);
        politica = Mockito.mock(PoliticaAcceso.class);
        DialogoAnulacionAsistida dialogo = crearDialogoConMocks(3);

        assertThat(textoDe(dialogo, "lblEstadoBusqueda")).isEqualTo("❌ Error al consultar");
        assertThat(confirmarHabilitado(dialogo)).isFalse();
        assertThat(dialogo.getPedidoAfectado()).isNull();
    }

    @Test
    void motivoVacioEsRechazadoSinInvocarLaAnulacion() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(7, "PENDIENTE"), true, true, 7);
        JTextField txtMotivo = texto(dialogo, "txtMotivo");
        enEdt(() -> txtMotivo.setText("  "));

        clickConfirmar(dialogo);
        responderEmergente("Motivo Requerido", false, "Aceptar", "OK");

        verify(controlador, never()).anularPedido(anyInt(), anyString(), anyString());
        assertThat(dialogo.isAnulacionExitosa()).isFalse();
    }

    @Test
    void confirmarPendienteSi_AnulaConMotivoYUsuarioYMarcaExito() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(7, "PENDIENTE"), true, true, 7);
        when(controlador.anularPedido(eq(7), eq("Cliente se retiró"), eq("cajero1"))).thenReturn(true);
        enEdt(() -> texto(dialogo, "txtMotivo").setText("Cliente se retiró"));

        clickConfirmar(dialogo);
        responderEmergente("Confirmar Anulación #7", true, "Sí", "Si", "Yes");
        responderEmergente("Anulación Exitosa", false, "Aceptar", "OK");

        verify(controlador).anularPedido(7, "Cliente se retiró", "cajero1");
        assertThat(dialogo.isAnulacionExitosa()).isTrue();
    }

    @Test
    void confirmarFinalizadoNo_CancelaSinEfectos() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(5, "FINALIZADO"), true, true, 5);
        enEdt(() -> texto(dialogo, "txtMotivo").setText("Error de mesa"));

        clickConfirmar(dialogo);
        responderEmergente("Confirmar Anulación #5", true, "No");

        verify(controlador, never()).anularFacturaCobradaConDevolucion(anyInt(), anyString(), anyString());
        assertThat(dialogo.isAnulacionExitosa()).isFalse();
        assertThat(confirmarHabilitado(dialogo)).isTrue();
    }

    @Test
    void anulacionQueRetornaFalsoMuestraErrorYNoMarcaExito() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(7, "PENDIENTE"), true, true, 7);
        when(controlador.anularPedido(eq(7), eq("Plato devuelto"), eq("cajero1"))).thenReturn(false);
        enEdt(() -> texto(dialogo, "txtMotivo").setText("Plato devuelto"));

        clickConfirmar(dialogo);
        responderEmergente("Confirmar Anulación #7", true, "Sí", "Si", "Yes");
        responderEmergente("Error", false, "Aceptar", "OK");

        verify(controlador).anularPedido(7, "Plato devuelto", "cajero1");
        assertThat(dialogo.isAnulacionExitosa()).isFalse();
    }

    @Test
    void confirmarFinalizadoSi_RevierteCajaYMarcaExito() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(5, "FINALIZADO"), true, true, 5);
        when(controlador.anularFacturaCobradaConDevolucion(eq(5), eq("Cobro duplicado"), eq("cajero1")))
                .thenReturn(true);
        enEdt(() -> texto(dialogo, "txtMotivo").setText("Cobro duplicado"));

        clickConfirmar(dialogo);
        responderEmergente("Confirmar Anulación #5", true, "Sí", "Si", "Yes");
        responderEmergente("Anulación Exitosa", false, "Aceptar", "OK");

        verify(controlador).anularFacturaCobradaConDevolucion(5, "Cobro duplicado", "cajero1");
        assertThat(dialogo.isAnulacionExitosa()).isTrue();
    }

    @Test
    void finalizadoRemotoConExitoYFalloImpresionLocalMarcaExito(@TempDir Path tempDir) throws Exception {
        Path bloqueador = tempDir.resolve("no-es-directorio");
        Files.writeString(bloqueador, "x");
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(5, "FINALIZADO"), true, true, 5);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(true);
        ResultadoAnulacionFacturaDto resultado = new ResultadoAnulacionFacturaDto(
                5, 4, false, "NC-00000001", "F-00000005", "2026-12-18 11:00:00",
                "Nota de crédito por error", new BigDecimal("846.80"));
        when(controlador.anularFacturaFiscalRemota(eq(5), eq(3), anyString(), eq("Nota de crédito por error")))
                .thenReturn(resultado);
        enEdt(() -> texto(dialogo, "txtMotivo").setText("Nota de crédito por error"));

        String previo = System.getProperty("PDF_FACTURAS_DIR");
        System.setProperty("PDF_FACTURAS_DIR", bloqueador.toString());
        try {
            clickConfirmar(dialogo);
            responderEmergente("Confirmar Anulación #5", true, "Sí", "Si", "Yes");
            String mensaje = responderEmergenteYLeyenda("Anulación Exitosa", false, "Aceptar", "OK");
            assertThat(mensaje).contains("NC-00000001").contains("falló la impresión local");
        } finally {
            if (previo == null) {
                System.clearProperty("PDF_FACTURAS_DIR");
            } else {
                System.setProperty("PDF_FACTURAS_DIR", previo);
            }
        }

        verify(controlador).anularFacturaFiscalRemota(eq(5), eq(3), anyString(), eq("Nota de crédito por error"));
        assertThat(dialogo.isAnulacionExitosa()).isTrue();
    }

    @Test
    void finalizadoRemotoConErrorEnWorkerMuestraErrorDeTransaccion() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(5, "FINALIZADO"), true, true, 5);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(true);
        when(controlador.anularFacturaFiscalRemota(eq(5), anyInt(), anyString(), eq("Nota de crédito por error")))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "backend caído (fake)"));
        enEdt(() -> texto(dialogo, "txtMotivo").setText("Nota de crédito por error"));

        clickConfirmar(dialogo);
        responderEmergente("Confirmar Anulación #5", true, "Sí", "Si", "Yes");
        responderEmergente("Error en Transacción", false, "Aceptar", "OK");

        assertThat(dialogo.isAnulacionExitosa()).isFalse();
    }

    @Test
    void layoutDualSinRecortes1024Y1366() throws Exception {
        DialogoAnulacionAsistida dialogo = crearDialogo(pedido(5, "FINALIZADO"), true, true, 5);
        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);
    }

    // ---------- infraestructura del test ----------

    private DialogoAnulacionAsistida crearDialogo(Pedidos pedido, boolean permiteFinalizada,
            boolean permitePendiente, Integer idInicial) throws Exception {
        controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.verPedido(anyInt())).thenReturn(pedido);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(false);
        politica = Mockito.mock(PoliticaAcceso.class);
        when(politica.permite(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA)).thenReturn(permiteFinalizada);
        when(politica.permite(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE)).thenReturn(permitePendiente);
        return crearDialogoConMocks(idInicial);
    }

    private DialogoAnulacionAsistida crearDialogoConMocks(Integer idInicial) throws Exception {
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-anulacion")));
        DialogoAnulacionAsistida dialogo = registrar(ejecutarEnEdt(() -> new DialogoAnulacionAsistida(
                propietario, controlador, politica, "cajero1", idInicial, new Config())));
        if (idInicial != null && idInicial > 0) {
            esperarCondicionOfallar(() -> {
                String estado = textoEtiquetaDirecta(dialogo, "lblEstadoBusqueda");
                return estado != null && !estado.isBlank() && !estado.startsWith("Consultando");
            }, Duration.ofSeconds(5), "carga asíncrona del documento #" + idInicial);
        }
        return dialogo;
    }

    private String textoEtiquetaDirecta(DialogoAnulacionAsistida dialogo, String campoEtiqueta) {
        try {
            JLabel etiqueta = campo(dialogo, campoEtiqueta);
            return etiqueta.getText();
        } catch (Exception e) {
            throw new AssertionError("Sin etiqueta " + campoEtiqueta, e);
        }
    }

    private static Pedidos pedido(int id, String estado) {
        Pedidos pedido = new Pedidos(id, 1, 2, "2026-12-18 10:15:00", new BigDecimal("23.20"),
                "Salón", "cajero1", estado, new BigDecimal("36.5000"), new BigDecimal("846.80"));
        pedido.setClienteDocumento("V-123");
        pedido.setClienteNombre("Ana Pérez");
        pedido.setVersionPrecio(3);
        return pedido;
    }

    @SuppressWarnings("unchecked")
    private <T> T campo(Object contenedor, String nombreCampo) throws Exception {
        Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
        campo.setAccessible(true);
        return (T) campo.get(contenedor);
    }

    private JTextField texto(DialogoAnulacionAsistida dialogo, String campoTexto) {
        try {
            return campo(dialogo, campoTexto);
        } catch (Exception e) {
            throw new AssertionError("Sin campo de texto " + campoTexto + " en el diálogo", e);
        }
    }

    private String textoDe(DialogoAnulacionAsistida dialogo, String campoEtiqueta) throws Exception {
        JLabel etiqueta = campo(dialogo, campoEtiqueta);
        return ejecutarEnEdt(etiqueta::getText);
    }

    private JButton confirmar(DialogoAnulacionAsistida dialogo) throws Exception {
        return campo(dialogo, "btnConfirmarAnular");
    }

    private boolean confirmarHabilitado(DialogoAnulacionAsistida dialogo) throws Exception {
        JButton boton = confirmar(dialogo);
        return ejecutarEnEdt(boton::isEnabled);
    }

    private String textoBoton(DialogoAnulacionAsistida dialogo) throws Exception {
        return ejecutarEnEdt(() -> confirmar(dialogo).getText());
    }

    private void clickConfirmar(DialogoAnulacionAsistida dialogo) throws Exception {
        JButton boton = confirmar(dialogo);
        SwingUtilities.invokeLater(boton::doClick);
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

    /** Responde un JOptionPane modal real buscando su ventana por título y su botón por texto. */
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
}
