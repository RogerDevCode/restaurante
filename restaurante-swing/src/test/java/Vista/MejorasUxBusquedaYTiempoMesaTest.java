package Vista;

import Controlador.PedidosControlador;
import Modelo.PedidosRepositorio;
import Modelo.Platos;
import Servicio.ServicioMesa;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class MejorasUxBusquedaYTiempoMesaTest extends UiTestBase {

    private static final DateTimeFormatter SQL_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Test
    void construirBadgeTiempoHtmlAplicaSemaforoYEscapaHtml() {
        assertThat(ServicioMesa.construirBadgeTiempoHtml("", 10, 45)).isEmpty();
        assertThat(ServicioMesa.construirBadgeTiempoHtml(null, 10, 45)).isEmpty();

        String normal = ServicioMesa.construirBadgeTiempoHtml("25m", 25, 45);
        assertThat(normal).isEqualTo(" • <b>25m</b>");

        String ambar = ServicioMesa.construirBadgeTiempoHtml("55m", 55, 45);
        assertThat(ambar).contains("#F59E0B").contains("55m");

        String critico = ServicioMesa.construirBadgeTiempoHtml("1h 45m", 105, 45);
        assertThat(critico).contains("#E65100").contains("1h 45m");

        String escapado = ServicioMesa.construirBadgeTiempoHtml("<img onerror=1>", 10, 45);
        assertThat(escapado).contains("&lt;img onerror=1&gt;").doesNotContain("<img");
    }

    @Test
    void panelMesasSwingWorkerCargaDetallesYPreFacturas() throws Exception {
        PedidosControlador ctrl = Mockito.mock(PedidosControlador.class);
        when(ctrl.buscarPedidoPendiente(1, 10)).thenReturn(77);
        when(ctrl.buscarPedidoPendiente(2, 10)).thenReturn(0);
        when(ctrl.consultarMesonerosMesasPendientes(10)).thenReturn(Map.of(1, "Carlos Pérez"));
        String hace30 = LocalDateTime.now().minusMinutes(30).format(SQL_FMT);
        PedidosRepositorio.InfoMesaResumen info1 = new PedidosRepositorio.InfoMesaResumen(
                1, 77, "Carlos Pérez", new BigDecimal("35.50"), new BigDecimal("1420.00"), hace30);
        when(ctrl.consultarDetalleMesasPendientes(10)).thenReturn(Map.of(1, info1));
        when(ctrl.consultarMesasUnidasEnSala(10)).thenReturn(Map.of());
        when(ctrl.consultarMesasPorLimpiarEnSala(10)).thenReturn(Set.of());
        when(ctrl.consultarPreFacturasActivas()).thenReturn(Map.of(77, System.currentTimeMillis() - 60_000L));

        AtomicReference<PanelMesasSwingWorker.DatosMesasSala> resultado = new AtomicReference<>();
        enEdt(() -> new PanelMesasSwingWorker(ctrl, 10, 2, resultado::set, err -> {
            throw new AssertionError(err);
        }).execute());

        esperarCondicionOfallar(() -> resultado.get() != null, Duration.ofSeconds(5),
                "PanelMesasSwingWorker completó");
        assertThat(resultado.get().getDetallesMesas()).containsKey(1);
        assertThat(resultado.get().getDetallesMesas().get(1).totalUsd()).isEqualByComparingTo("35.50");
        assertThat(resultado.get().getPreFacturasActivas()).containsKey(77);
    }

    @Test
    void mapaClasicoMuestraTiempoDeOcupacionTotalYAlertaAmbarEnMesaDemorada() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        String hace20Min = LocalDateTime.now().minusMinutes(20).format(SQL_FMT);
        String hace70Min = LocalDateTime.now().minusMinutes(70).format(SQL_FMT);

        var info1 = new PedidosRepositorio.InfoMesaResumen(
                1, 101, "Ana Torres", new BigDecimal("28.00"), new BigDecimal("1120.00"), hace20Min);
        var info2 = new PedidosRepositorio.InfoMesaResumen(
                2, 102, "Luis Gómez", new BigDecimal("64.50"), new BigDecimal("2580.00"), hace70Min);

        var datos = new PanelMesasSwingWorker.DatosMesasSala(
                Map.of(1, 101, 2, 102, 3, 0),
                Map.of(1, "Ana Torres", 2, "Luis Gómez"),
                Map.of(),
                Set.of(),
                Map.of(1, info1, 2, info2),
                Map.of());

        enEdt(() -> sistema.mostrarPanelMesas(1, "Salón Principal", 3, datos));

        JPanel panelMesas = campo(sistema, "PanelMesas", JPanel.class);
        List<JButton> botones = enEdt(() -> {
            List<JButton> out = new java.util.ArrayList<>();
            recolectarBotones(panelMesas, out);
            return out;
        });

        JButton btnM1 = botones.stream().filter(b -> b.getText() != null && b.getText().contains("MESA 1"))
                .findFirst().orElseThrow();
        JButton btnM2 = botones.stream().filter(b -> b.getText() != null && b.getText().contains("MESA 2"))
                .findFirst().orElseThrow();

        // Mesa 1 (20m): tiempo discreto y total $28.00
        String txt1 = ejecutarEnEdt(btnM1::getText);
        String tip1 = ejecutarEnEdt(btnM1::getToolTipText);
        assertThat(txt1).contains("20m").contains("$28.00").doesNotContain("#F59E0B");
        assertThat(tip1).contains("20m").contains("$28.00");

        // Mesa 2 (70m >= 45m): píldora ámbar #F59E0B, total $64.50 y tooltip con alerta
        String txt2 = ejecutarEnEdt(btnM2::getText);
        String tip2 = ejecutarEnEdt(btnM2::getToolTipText);
        assertThat(txt2).contains("#F59E0B").contains("1h 10m").contains("$64.50");
        assertThat(tip2).contains("1h 10m").contains("Espera alta");
    }

    @Test
    void buscadorClasicoDebounceaYEnterAgregaCoincidenciaUnicaYEscLimpia() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTextField txtBuscar = campo(sistema, "txtBuscarPlato", JTextField.class);
        JTable tblPlatos = sistema.getTblTemPlatos();
        JTable tblCarrito = sistema.getTableMenu();

        enEdt(() -> {
            txtBuscar.setText("");
            dispararKeyReleased(txtBuscar, KeyEvent.VK_ESCAPE, (char) 27);
            tblPlatos.clearSelection();
        });
        esperarCondicionOfallar(() -> filasSeguro(tblPlatos) == 2,
                Duration.ofSeconds(3), "carga inicial de 2 platos en buscador clásico");

        // Escribir "Malta" (sin esperar debounce) y presionar Enter inmediato -> flush + agrega coincidencia única
        enEdt(() -> {
            tblPlatos.clearSelection();
            txtBuscar.setText("Malta");
            dispararKeyReleased(txtBuscar, KeyEvent.VK_A, 'a');
            dispararKeyReleased(txtBuscar, KeyEvent.VK_ENTER, '\n');
        });

        esperarCondicionOfallar(() -> filasSeguro(tblCarrito) == 1,
                Duration.ofSeconds(3), "Enter agregó coincidencia única Malta al carrito clásico");
        assertThat(String.valueOf(ejecutarEnEdt(() -> Tables.valorModelo(tblCarrito, 0, 1)))).contains("Malta");

        // Escribir "Churrasco", esperar debounce y luego ESC limpia y restaura los 2 platos
        enEdt(() -> {
            txtBuscar.setText("Churrasco");
            dispararKeyReleased(txtBuscar, KeyEvent.VK_O, 'o');
        });
        esperarCondicionOfallar(() -> filasSeguro(tblPlatos) == 1,
                Duration.ofSeconds(3), "debounce filtró a 1 plato");

        enEdt(() -> dispararKeyReleased(txtBuscar, KeyEvent.VK_ESCAPE, (char) 27));
        String txtLimpio = ejecutarEnEdt(txtBuscar::getText);
        assertThat(txtLimpio).isEmpty();
        esperarCondicionOfallar(() -> filasSeguro(tblPlatos) == 2,
                Duration.ofSeconds(3), "ESC restauró los 2 platos");
    }

    @Test
    void buscadorSplitHaceFlushInmediatoAlPresionarEnterAntesDelDebounce() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        JTable catalogo = split.getTablaCatalogo();

        List<Platos> platos = List.of(
                plato(1, "Churrasco", "15.00"),
                plato(2, "Malta", "2.50"));
        enEdt(() -> {
            split.refrescarPlatos(platos);
            split.seleccionarMesa(1, "P-1");
        });
        esperarCondicionOfallar(() -> filasSeguro(catalogo) == 2,
                Duration.ofSeconds(5), "catálogo split cargado con 2 platos");

        JTextField txtBuscarSplit = campo(split, "txtBuscarPlato", JTextField.class);
        enEdt(() -> {
            catalogo.clearSelection();
            txtBuscarSplit.setText("Malta");
            dispararKeyReleased(txtBuscarSplit, KeyEvent.VK_A, 'a');
            // Enter inmediato antes de los 150ms: debe filtrar primero y agregar "Malta" (no "Churrasco")
            dispararKeyReleased(txtBuscarSplit, KeyEvent.VK_ENTER, '\n');
        });

        esperarCondicionOfallar(() -> {
            try {
                return ejecutarEnEdt(split::getCantidadItemsEnCarrito) == 1;
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }, Duration.ofSeconds(3), "Enter tras filtro asíncrono en Split agregó Malta");
        JTable tblCarritoSplit = campo(split, "tblCarrito", JTable.class);
        assertThat(String.valueOf(ejecutarEnEdt(() -> Tables.valorModelo(tblCarritoSplit, 0, 1)))).contains("Malta");
    }

    private static Platos plato(int id, String nombre, String precio) {
        Platos p = new Platos(id, nombre, new BigDecimal(precio), LocalDate.now().toString());
        p.setMonedaBase("USD");
        p.setPrecioUsd(new BigDecimal(precio));
        p.setPrecioClasificado(true);
        p.setAplicaIva(true);
        p.setPrecioIncluyeIva(Boolean.TRUE);
        p.setCategoriaVaACocina(true);
        return p;
    }

    private int filasSeguro(JTable tabla) {
        try {
            return ejecutarEnEdt(tabla::getRowCount);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void dispararKeyReleased(JTextField campo, int keyCode, char keyChar) {
        KeyEvent evt = new KeyEvent(campo, KeyEvent.KEY_RELEASED,
                System.currentTimeMillis(), 0, keyCode, keyChar);
        for (KeyListener kl : campo.getKeyListeners()) {
            kl.keyReleased(evt);
        }
    }

    private static void recolectarBotones(java.awt.Container raiz, List<JButton> out) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof JButton b) out.add(b);
            else if (c instanceof java.awt.Container cont) recolectarBotones(cont, out);
        }
    }

    private static <T> T campo(Object target, String nombre, Class<T> tipo) {
        try {
            Field f = target.getClass().getDeclaredField(nombre);
            f.setAccessible(true);
            return tipo.cast(f.get(target));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("No se encontró el campo " + nombre, ex);
        }
    }
}
