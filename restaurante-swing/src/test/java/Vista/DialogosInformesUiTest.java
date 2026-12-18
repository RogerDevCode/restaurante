package Vista;

import Modelo.Config;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.RegistroLibroVentaDto;
import com.restaurante.shared.dto.ResumenFiscalVentasDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.swing.cliente.AdaptadorOperacionHttp;
import java.awt.Frame;
import java.awt.Window;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JProgressBar;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 2.4: Libro de Ventas y Reporte de Anulados contra el adaptador HTTP simulado
 * (sin BD): auto-carga inicial, cambios de filtro con recarga, vacío, error modal
 * y layout dual. Los botones de exportación abren chooser/impresión nativos y se
 * cubren por E2E; aquí se prueba el estado de controles y la llegada de datos.
 */
class DialogosInformesUiTest extends UiTestBase {

    // ---------------- Libro de Ventas ----------------

    @Test
    void libroAutoCargaPoblaTablaYKpisYLayoutDual() throws Exception {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.consultarLibroVentas(anyInt(), anyInt(), anyString()))
                .thenReturn(new LibroVentasDto(List.of(registroLibro(1), registroLibro(2)), resumenLibro(), List.of()));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-libro")));
        DialogoLibroVentas dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoLibroVentas(propietario, new Config(), "cajero1", adaptador)));

        esperarCondicionOfallar(() -> filas(dialogo, "tablaLibro") == 2, Duration.ofSeconds(5),
                "la auto-carga puebla 2 renglones");
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblKpiOperaciones", JLabel.class).getText()))
                .contains("2 (Anuladas: 0)");
        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);
    }

    @Test
    void libroCambioDeMesRecargaConParametroNuevo() throws Exception {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.consultarLibroVentas(anyInt(), anyInt(), anyString()))
                .thenReturn(new LibroVentasDto(List.of(registroLibro(1), registroLibro(2)), resumenLibro(), List.of()));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-libro")));
        DialogoLibroVentas dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoLibroVentas(propietario, new Config(), "cajero1", adaptador)));
        esperarCondicionOfallar(() -> filas(dialogo, "tablaLibro") == 2, Duration.ofSeconds(5), "carga inicial");

        when(adaptador.consultarLibroVentas(anyInt(), anyInt(), anyString()))
                .thenReturn(new LibroVentasDto(List.of(), null, List.of()));
        @SuppressWarnings("unchecked")
        JComboBox<String> cbMes = campo(dialogo, "cbMes", JComboBox.class);
        enEdt(() -> cbMes.setSelectedIndex((cbMes.getSelectedIndex() + 1) % cbMes.getItemCount()));
        esperarCondicionOfallar(() -> filas(dialogo, "tablaLibro") == 0 && invocaciones(adaptador) >= 2,
                Duration.ofSeconds(5), "la recarga por cambio de mes deja la tabla vacía");
    }

    @Test
    void libroVacioNoRompeYQuincenaRecarga() throws Exception {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.consultarLibroVentas(anyInt(), anyInt(), anyString()))
                .thenReturn(new LibroVentasDto(List.of(), null, List.of()));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-libro")));
        DialogoLibroVentas dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoLibroVentas(propietario, new Config(), "cajero1", adaptador)));
        esperarCondicionOfallar(() -> invocaciones(adaptador) >= 1
                        && !campo(dialogo, "progressBar", JProgressBar.class).isVisible(),
                Duration.ofSeconds(5), "carga vacía completada");
        assertThat(filas(dialogo, "tablaLibro")).isZero();

        JRadioButton rbQuincena1 = campo(dialogo, "rbQuincena1", JRadioButton.class);
        enEdt((Runnable) rbQuincena1::doClick);
        esperarCondicionOfallar(() -> invocaciones(adaptador) >= 2, Duration.ofSeconds(5),
                "el radio de quincena 1 dispara una nueva consulta");

        JRadioButton rbQuincena2 = campo(dialogo, "rbQuincena2", JRadioButton.class);
        enEdt((Runnable) rbQuincena2::doClick);
        esperarCondicionOfallar(() -> invocaciones(adaptador) >= 3, Duration.ofSeconds(5),
                "el radio de quincena 2 dispara una nueva consulta");
    }

    @Test
    void libroBotonEsteMesRestablecePeriodoActualYRecarga() throws Exception {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.consultarLibroVentas(anyInt(), anyInt(), anyString()))
                .thenReturn(new LibroVentasDto(List.of(registroLibro(1)), resumenLibro(), List.of()));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-libro-mes")));
        DialogoLibroVentas dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoLibroVentas(propietario, new Config(), "cajero1", adaptador)));
        esperarCondicionOfallar(() -> invocaciones(adaptador) >= 1, Duration.ofSeconds(5), "carga inicial");

        @SuppressWarnings("unchecked")
        JComboBox<String> cbMes = campo(dialogo, "cbMes", JComboBox.class);
        JRadioButton rbQuincena1 = campo(dialogo, "rbQuincena1", JRadioButton.class);
        enEdt(() -> {
            cbMes.setSelectedIndex(0);
            rbQuincena1.setSelected(true);
        });
        int previas = invocaciones(adaptador);

        enEdt(() -> exigirBotonPorTexto(dialogo, "Este Mes").doClick());
        esperarCondicionOfallar(() -> invocaciones(adaptador) > previas, Duration.ofSeconds(5),
                "el botón Este Mes dispara consulta del mes actual");

        java.time.LocalDate hoy = java.time.LocalDate.now();
        assertThat(ejecutarEnEdt(cbMes::getSelectedIndex)).isEqualTo(hoy.getMonthValue() - 1);
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "rbMesCompleto", JRadioButton.class).isSelected())).isTrue();
    }

    @Test
    void libroConError500MuestraDialogoFiscal() throws Exception {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.consultarLibroVentas(anyInt(), anyInt(), anyString()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "backend caído (fake)"));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-libro")));
        registrar(ejecutarEnEdt(() -> new DialogoLibroVentas(propietario, new Config(), "cajero1", adaptador)));

        responderEmergente("Error Fiscal", false, "Aceptar", "OK");
    }

    // ---------------- Reporte de Anulados ----------------

    @Test
    void anuladosAutoCargaHoyPoblaTablaYKpis() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptadorAnulados(
                List.of(ticketAnulado(5, true), ticketAnulado(6, false)));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-anulados")));
        DialogoReporteAnulados dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoReporteAnulados(propietario, null, new Config(), "cajero1", adaptador)));

        esperarCondicionOfallar(() -> filas(dialogo, "tblResultados") == 2, Duration.ofSeconds(5),
                "la auto-carga de hoy puebla 2 tickets");
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblKpiTotalTickets", JLabel.class).getText()))
                .isEqualTo("2 tickets");
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblKpiDesglose", JLabel.class).getText()))
                .isEqualTo("1 Fugas / 1 Facturas");
        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);
    }

    @Test
    void anuladosBotonesRapidosMesHistoricoYLimpiarRecargan() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptadorAnulados(List.of(ticketAnulado(5, true)));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-anulados-rapidos")));
        DialogoReporteAnulados dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoReporteAnulados(propietario, null, new Config(), "cajero1", adaptador)));
        esperarCondicionOfallar(() -> filas(dialogo, "tblResultados") == 1, Duration.ofSeconds(5), "carga inicial");

        int base = invocaciones(adaptador);
        enEdt(() -> exigirBotonPorTexto(dialogo, "Mes Actual").doClick());
        esperarCondicionOfallar(() -> invocaciones(adaptador) > base, Duration.ofSeconds(5), "Mes Actual recarga");

        int trasMes = invocaciones(adaptador);
        enEdt(() -> exigirBotonPorTexto(dialogo, "Histórico Completo").doClick());
        esperarCondicionOfallar(() -> invocaciones(adaptador) > trasMes, Duration.ofSeconds(5), "Histórico recarga");
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "txtFechaDesde", JTextField.class).getText())).isEmpty();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "txtFechaHasta", JTextField.class).getText())).isEmpty();

        int trasHist = invocaciones(adaptador);
        enEdt(() -> campo(dialogo, "txtBuscarTexto", JTextField.class).setText("mesa"));
        enEdt(() -> exigirBotonPorTexto(dialogo, "🔄 Limpiar").doClick());
        esperarCondicionOfallar(() -> invocaciones(adaptador) > trasHist, Duration.ofSeconds(5), "Limpiar recarga");
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "txtBuscarTexto", JTextField.class).getText())).isEmpty();
    }

    @Test
    void anuladosFiltroPorMesaRecargaConElParametro() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptadorAnulados(List.of(ticketAnulado(5, true)));
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-anulados")));
        DialogoReporteAnulados dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoReporteAnulados(propietario, null, new Config(), "cajero1", adaptador)));
        esperarCondicionOfallar(() -> filas(dialogo, "tblResultados") == 1, Duration.ofSeconds(5), "carga inicial");

        JTextField txtMesa = campo(dialogo, "txtMesa", JTextField.class);
        enEdt(() -> txtMesa.setText("2"));
        enEdt(txtMesa::postActionEvent);
        esperarCondicionOfallar(() -> invocaciones(adaptador) >= 3, Duration.ofSeconds(5),
                "ENTER en mesa dispara la consulta con filtro");

        ArgumentCaptor<Integer> captorMesa = ArgumentCaptor.forClass(Integer.class);
        verify(adaptador, times(2)).consultarTicketsAnulados(any(), any(), captorMesa.capture(), any(), any(), any());
        assertThat(captorMesa.getAllValues()).contains(2);
    }

    @Test
    void anuladosVacioYError500Modal() throws Exception {
        AdaptadorOperacionHttp adaptadorVacio = mockAdaptadorAnulados(List.of());
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-anulados")));
        DialogoReporteAnulados dialogo = registrar(ejecutarEnEdt(
                () -> new DialogoReporteAnulados(propietario, null, new Config(), "cajero1", adaptadorVacio)));
        esperarCondicionOfallar(() -> invocaciones(adaptadorVacio) >= 2 && filas(dialogo, "tblResultados") == 0,
                Duration.ofSeconds(5), "carga vacía completada con tabla en 0");

        AdaptadorOperacionHttp adaptadorError = mockAdaptadorAnulados(List.of());
        when(adaptadorError.consultarTicketsAnulados(any(), any(), any(), any(), any(), any()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "backend caído (fake)"));
        Frame propietario2 = registrar(ejecutarEnEdt(() -> new Frame("owner-anulados-2")));
        registrar(ejecutarEnEdt(() -> new DialogoReporteAnulados(propietario2, null, new Config(), "cajero1", adaptadorError)));

        responderEmergente("Error de Consulta", false, "Aceptar", "OK");
    }

    // ---------------- fixtures y helpers ----------------

    private static AdaptadorOperacionHttp mockAdaptadorAnulados(List<TicketAnuladoReporteDto> tickets) {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.listarUsuariosAnulados()).thenReturn(List.of("cajero1", "admin"));
        when(adaptador.consultarTicketsAnulados(any(), any(), any(), any(), any(), any()))
                .thenReturn(tickets);
        return adaptador;
    }

    private static BigDecimal bd(String valor) {
        return new BigDecimal(valor);
    }

    private static RegistroLibroVentaDto registroLibro(int numOperacion) {
        return new RegistroLibroVentaDto(numOperacion, "2026-12-01", "V-123", "Ana Pérez",
                "00000123", "CTRL-1", "", "", "", "01-REG",
                bd("3650.00"), bd("0.00"), bd("3155.17"), bd("16.00"), bd("494.83"),
                bd("0.00"), bd("0.00"), bd("0.00"), bd("0.00"), bd("0.00"), bd("0.00"),
                bd("0.00"), "", bd("0.00"));
    }

    private static ResumenFiscalVentasDto resumenLibro() {
        return new ResumenFiscalVentasDto(2, 2, 0, bd("0.00"), bd("3155.17"), bd("494.83"),
                bd("0.00"), bd("0.00"), bd("0.00"), bd("0.00"), bd("3650.00"), bd("0.00"), bd("0.00"));
    }

    private static TicketAnuladoReporteDto ticketAnulado(int idPedido, boolean eraFacturaCobrada) {
        return new TicketAnuladoReporteDto(idPedido, "Salón", 2, "MESA", "cajero1",
                "2026-12-18 10:00:00", java.time.Instant.parse("2026-12-18T10:15:00Z").toEpochMilli(),
                bd("23.20"), bd("846.80"), bd("36.5000"), "Ana Pérez", "V-123",
                "admin", "Error de mesa", "ANULACION_FACTURA", eraFacturaCobrada);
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

    private int filas(Object dialogo, String campoTabla) {
        JTable tabla = campo(dialogo, campoTabla, JTable.class);
        try {
            return ejecutarEnEdt(() -> tabla.getModel().getRowCount());
        } catch (Exception e) {
            throw new AssertionError("No se pudo leer el modelo de " + campoTabla, e);
        }
    }

    private static int invocaciones(Object mock) {
        return Mockito.mockingDetails(mock).getInvocations().size();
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
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        JButton boton = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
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
    }
}
