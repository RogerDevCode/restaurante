package Vista;

import Modelo.Config;
import Servicio.GeneradorPdfReportesOperativos;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.PeriodoConsultaVentas;
import com.restaurante.swing.cliente.AdaptadorOperacionHttp;
import java.awt.Frame;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DialogoVentasPorProductoUiTest extends UiTestBase {

    @Test
    void restauraAnchosPersistidosConDaoInyectado() throws Exception {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.listarVentasPorProducto(any(LocalDate.class), any(LocalDate.class), anyBoolean()))
                .thenReturn(ventasBase());
        // 6 columnas: peso dominante en la primera (0.60) y reparto minimo en el resto.
        String json = "{\"v\":1,\"w\":[0.60,0.08,0.08,0.08,0.08,0.08]}";
        Modelo.PreferenciasTablaDao dao = new Modelo.PreferenciasTablaDao(
                clave -> "ventas_por_producto".equals(clave) ? java.util.Optional.of(json) : java.util.Optional.empty(),
                (clave, valor) -> { });

        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-vpp-persistencia")));
        DialogoVentasPorProducto dlg = registrar(ejecutarEnEdt(
                () -> new DialogoVentasPorProducto(owner, adaptador, "Administrador", 7, dao)));
        JTable tabla = campo(dlg, "tabla", JTable.class);

        esperarCondicionOfallar(() -> {
            try {
                int p0 = ejecutarEnEdt(() -> tabla.getColumnModel().getColumn(0).getPreferredWidth());
                int p1 = ejecutarEnEdt(() -> tabla.getColumnModel().getColumn(1).getPreferredWidth());
                return p0 > p1 * 2;
            } catch (Exception ex) {
                return false;
            }
        }, Duration.ofSeconds(5), "los anchos persistidos se aplican sobre la tabla del dialogo");
    }

    @Test
    void comboBoxPeriodosFiltroStockTotalesYLayoutSinRecortes() throws Exception {
        AdaptadorOperacionHttp adaptador = Mockito.mock(AdaptadorOperacionHttp.class);
        when(adaptador.listarVentasPorProducto(any(LocalDate.class), any(LocalDate.class), anyBoolean()))
                .thenReturn(ventasBase());

        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-vpp")));
        DialogoVentasPorProducto dlg = registrar(ejecutarEnEdt(
                () -> new DialogoVentasPorProducto(owner, adaptador, "Administrador")));

        esperarCondicionOfallar(() -> filas(dlg) == 3, Duration.ofSeconds(5), "carga inicial de 3 productos");

        JComboBox<PeriodoConsultaVentas> cmb = campo(dlg, "cmbPeriodo", JComboBox.class);
        List<String> opciones = ejecutarEnEdt(() -> {
            List<String> out = new ArrayList<>();
            for (int i = 0; i < cmb.getItemCount(); i++) out.add(cmb.getItemAt(i).etiqueta());
            return out;
        });
        assertThat(opciones).containsExactly("Hoy", "Esta semana", "Este mes", "Este año", "Personalizado");

        String totalPie = ejecutarEnEdt(() -> campo(dlg, "lblTotalPie", JLabel.class).getText());
        assertThat(totalPie).contains("3 productos").contains("28 unidades").contains("$ 100.00").contains("Bs. 5000.00");

        // Filtro local por texto recalcula totales visibles
        JTextField txtBuscar = campo(dlg, "txtBuscar", JTextField.class);
        enEdt(() -> txtBuscar.setText("Cerveza"));
        esperarCondicionOfallar(() -> filasVista(dlg) == 1, Duration.ofSeconds(5), "filtro por texto");
        assertThat(ejecutarEnEdt(() -> campo(dlg, "lblTotalPie", JLabel.class).getText()))
                .contains("1 productos").contains("12 unidades").contains("$ 36.00").contains("36.00%");
        enEdt(() -> txtBuscar.setText(""));

        // Cambiar período a Este año + marcar Solo con control de stock
        LocalDate hoy = LocalDate.now();
        enEdt(() -> cmb.setSelectedItem(PeriodoConsultaVentas.ESTE_ANO));
        JCheckBox chkSoloStock = campo(dlg, "chkSoloStock", JCheckBox.class);
        enEdt((Runnable) chkSoloStock::doClick);

        esperarCondicionOfallar(() -> {
            try {
                verify(adaptador, atLeastOnce()).listarVentasPorProducto(hoy.withDayOfYear(1), hoy, true);
                return true;
            } catch (AssertionError e) {
                return false;
            }
        }, Duration.ofSeconds(5), "consulta HTTP para Este año con soloControlStock=true");

        verificarLayoutSinRecortes(dlg, 920, 560);
        verificarLayoutSinRecortes(dlg, 1024, 600);
        verificarLayoutSinRecortes(dlg, 1366, 711);
    }

    @Test
    void exportaPdfYCsvConCantidadesMontosYTotales(@TempDir Path dir) throws Exception {
        Config cfg = new Config();
        cfg.setNombre("Restaurante 2026");
        LocalDate desde = LocalDate.of(2026, 12, 1);
        LocalDate hasta = LocalDate.of(2026, 12, 19);
        GeneradorPdfReportesOperativos gen = new GeneradorPdfReportesOperativos(dir);

        Path pdf = gen.generarVentasPorProducto(ventasBase(), "Este mes", desde, hasta, false, cfg, "Administrador");
        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            String txt = new PDFTextStripper().getText(doc);
            assertThat(txt).contains("VENTAS CONSOLIDADAS POR PRODUCTO");
            assertThat(txt).contains("Este mes");
            assertThat(txt).contains("TOTALES (3 productos)");
            assertThat(txt).contains("28");
            assertThat(txt).contains("$ 100.00");
            assertThat(txt).contains("Bs. 5000.00");
        }

        Path csv = gen.generarVentasPorProductoCsv(ventasBase(), "Este mes", desde, hasta, false);
        String contenido = Files.readString(csv, StandardCharsets.UTF_8);
        assertThat(contenido).contains("Producto;Categoría;Cantidad;Total USD;Total Bs.;% USD;Controla Stock");
        assertThat(contenido).contains("TOTALES (3 productos);;28;100.00;5000.00;100.00;");
    }

    private static List<ItemVentaProductoDto> ventasBase() {
        return List.of(
                new ItemVentaProductoDto("Pabellón Criollo", "Platos Fuertes", 6, new BigDecimal("50.00"), new BigDecimal("2500.00"), false),
                new ItemVentaProductoDto("Cerveza", "Bebidas", 12, new BigDecimal("36.00"), new BigDecimal("1800.00"), true),
                new ItemVentaProductoDto("Quesillo", "Postres", 10, new BigDecimal("14.00"), new BigDecimal("700.00"), true));
    }

    private int filas(DialogoVentasPorProducto dlg) {
        try {
            return ejecutarEnEdt(() -> campo(dlg, "tabla", JTable.class).getModel().getRowCount());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private int filasVista(DialogoVentasPorProducto dlg) {
        try {
            return ejecutarEnEdt(() -> campo(dlg, "tabla", JTable.class).getRowCount());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T campo(Object contenedor, String nombre, Class<T> tipo) {
        try {
            Field f = contenedor.getClass().getDeclaredField(nombre);
            f.setAccessible(true);
            return tipo.cast(f.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombre, e);
        }
    }
}
