package Vista;

import Modelo.Config;
import Servicio.GeneradorPdfReportesOperativos;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.swing.cliente.AdaptadorOperacionHttp;
import com.restaurante.swing.cliente.FakeAdaptadorOperacionHttp;
import java.awt.Frame;
import java.awt.Window;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 3.3 (Fase 3 · P1): suite de UI de {@link DialogoInventario} (V23).
 * Cubre los 4 tipos de movimiento (ENTRADA, AJUSTE, SALIDA_COMANDA, REVERSION_ANULACION),
 * bordes de stock (=0, &lt;mínimo, &gt;0, negativo), filtro solo alertas, búsqueda por texto,
 * permisos de gestión, motivo obligatorio en ajuste, cantidad inválida, error HTTP 500
 * y layout dual (920×560, 1024×600 y 1366×711).
 */
class DialogoInventarioUiTest extends UiTestBase {

    @Test
    void autoCargaExistenciasY4TiposDeMovimientoYResumen() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptador(inventarioBase(), movimientosBase());
        DialogoInventario dialogo = crearDialogo(adaptador, true, () -> { });

        esperarCondicionOfallar(() -> filas(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "carga de 4 productos inventariables");
        assertThat(filas(dialogo, "tablaMovimientos")).isEqualTo(4);
        String resumen = ejecutarEnEdt(() -> campo(dialogo, "lblResumen", JLabel.class).getText());
        assertThat(resumen).contains("Productos: 4").contains("Entradas: 52").contains("Vendidos: 30");
        JTable tabla = campo(dialogo, "tablaExistencias", JTable.class);
        String[] encabezados = ejecutarEnEdt(() -> new String[]{
                tabla.getColumnName(3),
                tabla.getColumnName(4),
                tabla.getColumnName(5),
                tabla.getColumnName(6),
                tabla.getColumnName(7)
        });
        assertThat(encabezados).containsExactly("Entradas", "Vendido", "Stock Actual", "Stock Mínimo", "Estado");
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(0, 3))).isEqualTo(35);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(0, 4))).isEqualTo(15);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(0, 5))).isEqualTo(20);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(1, 3))).isEqualTo(12);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(1, 4))).isEqualTo(9);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(1, 5))).isEqualTo(3);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(2, 3))).isEqualTo(4);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(2, 4))).isEqualTo(4);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(3, 3))).isEqualTo(1);
        assertThat(ejecutarEnEdt(() -> tabla.getModel().getValueAt(3, 4))).isEqualTo(2);
        verificarLayoutSinRecortes(dialogo, 920, 560);
        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);
    }

    @Test
    void generarInventarioPdfIncluyeTotalVendidoPorProductoYTotales(@TempDir Path dirSalida) throws Exception {
        Config cfg = new Config();
        cfg.setNombre("Restaurante Prueba");
        Path pdf = new GeneradorPdfReportesOperativos(dirSalida)
                .generarInventario(inventarioBase(), cfg, "admin");
        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            String texto = new PDFTextStripper().getText(doc);
            assertThat(texto).contains("ENTRADAS");
            assertThat(texto).contains("VENDIDAS");
            assertThat(texto).contains("STOCK ACTUAL");
            assertThat(texto).contains("Entradas");
            assertThat(texto).contains("Vendido");
            assertThat(texto).contains("Stock Actual");
            assertThat(texto).contains("Stock Mín.");
            assertThat(texto).contains("Pedir");
            assertThat(texto).contains("Estado");
            assertThat(texto).contains("Coca-Cola 355ml");
            assertThat(texto).contains("52");
            assertThat(texto).contains("30");
            assertThat(texto).contains("TOTALES (4 productos)");
            assertThat(texto).containsPattern("35\\s+15\\s+20\\s+6");
            assertThat(texto).containsPattern("12\\s+9\\s+3\\s+6");
            assertThat(texto).containsPattern("4\\s+4\\s+0\\s+5");
            assertThat(texto).containsPattern("1\\s+2\\s+-1\\s+2");
            assertThat(texto).containsPattern("52\\s+30\\s+22\\s+-");
        }
    }

    @Test
    void filtroSoloAlertasYBusquedaPorTextoFiltranTablaExistencias() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptador(inventarioBase(), movimientosBase());
        DialogoInventario dialogo = crearDialogo(adaptador, true, () -> { });
        esperarCondicionOfallar(() -> filas(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "carga inicial");

        JCheckBox chkSoloAlertas = campo(dialogo, "chkSoloAlertas", JCheckBox.class);
        enEdt((Runnable) chkSoloAlertas::doClick);
        esperarCondicionOfallar(() -> filasVista(dialogo, "tablaExistencias") == 3,
                Duration.ofSeconds(5), "solo alertas muestra cero, bajo mínimo y negativo (excluye OK)");

        enEdt((Runnable) chkSoloAlertas::doClick);
        esperarCondicionOfallar(() -> filasVista(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "desmarcar alertas vuelve a mostrar los 4");

        JTextField txtBuscar = campo(dialogo, "txtBuscar", JTextField.class);
        enEdt(() -> txtBuscar.setText("Cerveza"));
        esperarCondicionOfallar(() -> filasVista(dialogo, "tablaExistencias") == 1,
                Duration.ofSeconds(5), "búsqueda por texto filtra a 1 producto");
    }

    @Test
    void sinPermisoGestionarDeshabilitaOpcionesDeModificacion() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptador(inventarioBase(), movimientosBase());
        DialogoInventario dialogo = crearDialogo(adaptador, false, () -> { });
        esperarCondicionOfallar(() -> filas(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "carga inicial en modo lectura");

        assertThat(ejecutarEnEdt(() -> campo(dialogo, "btnEntrada", JButton.class).isEnabled())).isFalse();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "btnAjuste", JButton.class).isEnabled())).isFalse();
    }

    @Test
    void entradaSinProductoSeleccionadoMuestraAviso() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptador(inventarioBase(), movimientosBase());
        DialogoInventario dialogo = crearDialogo(adaptador, true, () -> { });
        esperarCondicionOfallar(() -> filas(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "carga inicial");

        JTable tabla = campo(dialogo, "tablaExistencias", JTable.class);
        enEdt(tabla::clearSelection);
        SwingUtilities.invokeLater(() -> campo(dialogo, "btnEntrada", JButton.class).doClick());
        responderEmergente("Producto requerido", false, "Aceptar", "OK");

        verify(adaptador, never()).registrarMovimientoInventario(any());
    }

    @Test
    void registrarEntradaExitosoInvocaAdaptadorYCallback() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptador(inventarioBase(), movimientosBase());
        AtomicInteger actualizaciones = new AtomicInteger();
        when(adaptador.registrarMovimientoInventario(any(SolicitudMovimientoInventarioDto.class)))
                .thenReturn(new MovimientoInventarioDto(99, 10, "Coca-Cola 355ml", "ENTRADA",
                        12, 20, 32, null, "Compra proveedor", "admin", "2026-12-18 12:00:00"));
        DialogoInventario dialogo = crearDialogo(adaptador, true, actualizaciones::incrementAndGet);
        esperarCondicionOfallar(() -> filas(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "carga inicial");

        seleccionarFilaPorNombre(dialogo, "Coca-Cola 355ml");
        SwingUtilities.invokeLater(() -> campo(dialogo, "btnEntrada", JButton.class).doClick());
        completarDialogoMovimiento("Registrar Entrada de Inventario", "12", "Compra proveedor", "Aceptar", "OK");

        esperarCondicionOfallar(() -> actualizaciones.get() == 1,
                Duration.ofSeconds(5), "callback de inventario actualizado invocado");
        ArgumentCaptor<SolicitudMovimientoInventarioDto> captor =
                ArgumentCaptor.forClass(SolicitudMovimientoInventarioDto.class);
        verify(adaptador).registrarMovimientoInventario(captor.capture());
        assertThat(captor.getValue().tipo()).isEqualTo("ENTRADA");
        assertThat(captor.getValue().cantidad()).isEqualTo(12);
        assertThat(captor.getValue().motivo()).isEqualTo("Compra proveedor");
    }

    @Test
    void ajusteConMotivoCortoEsRechazadoYNoInvocaAdaptador() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptador(inventarioBase(), movimientosBase());
        DialogoInventario dialogo = crearDialogo(adaptador, true, () -> { });
        esperarCondicionOfallar(() -> filas(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "carga inicial");

        seleccionarFilaPorNombre(dialogo, "Cerveza Polar");
        SwingUtilities.invokeLater(() -> campo(dialogo, "btnAjuste", JButton.class).doClick());
        completarDialogoMovimiento("Registrar Ajuste / Merma", "-2", "ok", "Aceptar", "OK");
        responderEmergente("Datos inválidos", false, "Aceptar", "OK");

        verify(adaptador, never()).registrarMovimientoInventario(any());
    }

    @Test
    void ajusteConCantidadNoEnteraEsRechazado() throws Exception {
        AdaptadorOperacionHttp adaptador = mockAdaptador(inventarioBase(), movimientosBase());
        DialogoInventario dialogo = crearDialogo(adaptador, true, () -> { });
        esperarCondicionOfallar(() -> filas(dialogo, "tablaExistencias") == 4,
                Duration.ofSeconds(5), "carga inicial");

        seleccionarFilaPorNombre(dialogo, "Cerveza Polar");
        SwingUtilities.invokeLater(() -> campo(dialogo, "btnAjuste", JButton.class).doClick());
        completarDialogoMovimiento("Registrar Ajuste / Merma", "dos", "Merma por rotura", "Aceptar", "OK");
        responderEmergente("Cantidad inválida", false, "Aceptar", "OK");

        verify(adaptador, never()).registrarMovimientoInventario(any());
    }

    @Test
    void errorHttp500AlCargarMuestraModalDeError() throws Exception {
        AdaptadorOperacionHttp adaptador = FakeAdaptadorOperacionHttp.conFalloHttp(500);
        crearDialogo(adaptador, true, () -> { });
        String texto = responderEmergenteYLeyenda("Error de inventario", false, "Aceptar", "OK");
        assertThat(texto).contains("Error HTTP 500");
    }

    // ---------- helpers ----------

    private DialogoInventario crearDialogo(AdaptadorOperacionHttp adaptador, boolean puedeGestionar,
            Runnable onActualizado) throws Exception {
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-inventario")));
        return registrar(ejecutarEnEdt(() -> new DialogoInventario(
                propietario, adaptador, "admin", puedeGestionar, onActualizado)));
    }

    private static AdaptadorOperacionHttp mockAdaptador(List<ItemInventarioDto> items,
            List<MovimientoInventarioDto> movs) {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.listarInventario()).thenReturn(items);
        when(adaptador.listarMovimientosInventario(any(), anyInt())).thenReturn(movs);
        return adaptador;
    }

    private static List<ItemInventarioDto> inventarioBase() {
        return List.of(
                new ItemInventarioDto(10, "Coca-Cola 355ml", "Bebidas", 20, 6, false, false, 15, 35),
                new ItemInventarioDto(11, "Cerveza Polar", "Bebidas", 3, 6, true, false, 9, 12),
                new ItemInventarioDto(12, "Agua Mineral", "Bebidas", 0, 5, true, false, 4, 4),
                new ItemInventarioDto(13, "Hielo Bolsa", "Insumos", -1, 2, true, true, 2, 1));
    }

    private static List<MovimientoInventarioDto> movimientosBase() {
        return List.of(
                new MovimientoInventarioDto(1, 10, "Coca-Cola 355ml", "ENTRADA", 20, 0, 20, null, "Carga inicial", "admin", "2026-12-18 09:00:00"),
                new MovimientoInventarioDto(2, 11, "Cerveza Polar", "SALIDA_COMANDA", -3, 6, 3, 50, "Comanda #1", "mesonero1", "2026-12-18 10:00:00"),
                new MovimientoInventarioDto(3, 12, "Agua Mineral", "AJUSTE", -5, 5, 0, null, "Botellas rotas", "admin", "2026-12-18 10:30:00"),
                new MovimientoInventarioDto(4, 13, "Hielo Bolsa", "REVERSION_ANULACION", 1, -2, -1, 51, "Anulación comanda", "admin", "2026-12-18 11:00:00"));
    }

    private void seleccionarFilaPorNombre(DialogoInventario dialogo, String nombre) throws Exception {
        enEdt(() -> {
            JTable tabla = campo(dialogo, "tablaExistencias", JTable.class);
            for (int r = 0; r < tabla.getRowCount(); r++) {
                Object val = tabla.getValueAt(r, 1);
                if (val != null && val.toString().contains(nombre)) {
                    tabla.setRowSelectionInterval(r, r);
                    return;
                }
            }
            throw new AssertionError("No se encontró fila con nombre " + nombre);
        });
    }

    private int filas(DialogoInventario dialogo, String campoTabla) {
        JTable tabla = campo(dialogo, campoTabla, JTable.class);
        try {
            return ejecutarEnEdt(() -> tabla.getModel().getRowCount());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private int filasVista(DialogoInventario dialogo, String campoTabla) {
        JTable tabla = campo(dialogo, campoTabla, JTable.class);
        try {
            return ejecutarEnEdt(tabla::getRowCount);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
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

    private Window ventanaEmergente(String titulo) {
        return Arrays.stream(Window.getWindows())
                .filter(v -> v.isShowing() && titulo.equals(titula(v)))
                .findFirst().orElse(null);
    }

    private static String titula(Window v) {
        if (v instanceof Frame f) return f.getTitle();
        if (v instanceof java.awt.Dialog d) return d.getTitle();
        return null;
    }

    private void completarDialogoMovimiento(String titulo, String cantidad, String motivo,
            String... textosAceptar) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        JButton aceptar = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            List<JTextField> campos = buscarTodos(ventana, c -> c instanceof JTextField).stream()
                    .map(c -> (JTextField) c).filter(JTextField::isVisible).toList();
            assertThat(campos).hasSizeGreaterThanOrEqualTo(2);
            campos.get(0).setText(cantidad);
            campos.get(1).setText(motivo);
            List<AbstractButton> botones = buscarTodos(ventana, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c).filter(AbstractButton::isVisible).toList();
            return (JButton) botones.stream()
                    .filter(b -> Arrays.asList(textosAceptar).contains(b.getText()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Sin botón aceptar en '" + titulo + "' (vistos: "
                            + botones.stream().map(AbstractButton::getText).toList() + ")"));
        });
        enEdt((Runnable) aceptar::doClick);
    }

    private void responderEmergente(String titulo, boolean exacto, String... textosBoton) throws Exception {
        responderEmergenteYLeyenda(titulo, exacto, textosBoton);
    }

    private String responderEmergenteYLeyenda(String titulo, boolean exacto, String... textosBoton) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        StringBuilder leyenda = new StringBuilder();
        JButton boton = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            buscarTodos(ventana, c -> c instanceof JLabel).stream()
                    .map(c -> ((JLabel) c).getText())
                    .filter(t -> t != null && !t.isBlank())
                    .forEach(t -> leyenda.append(t).append('\n'));
            List<AbstractButton> botones = buscarTodos(ventana, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c).filter(AbstractButton::isVisible).toList();
            AbstractButton elegido = botones.stream()
                    .filter(b -> Arrays.asList(textosBoton).contains(b.getText()))
                    .findFirst()
                    .orElseGet(() -> exacto
                            ? org.assertj.core.api.Assertions.fail("Sin botón " + Arrays.toString(textosBoton)
                                    + " en '" + titulo + "' (vistos: " + botones.stream().map(AbstractButton::getText).toList() + ")")
                            : botones.stream().findFirst()
                                    .orElseThrow(() -> new AssertionError("Sin botones en '" + titulo + "'")));
            return (JButton) elegido;
        });
        enEdt((Runnable) boton::doClick);
        return leyenda.toString();
    }
}
