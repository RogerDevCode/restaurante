package Servicio;

import Modelo.CierreCaja;
import Modelo.Config;
import Modelo.FiltroLibroVentas;
import Modelo.FiltroReporteAnulados;
import Modelo.Platos;
import Modelo.RegistroLibroVenta;
import Modelo.ResumenFiscalVentas;
import Modelo.TicketAnuladoReporte;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cobertura directa del bug de alineación CSV en Libro de Ventas y de las filas
 * de totales añadidas en Catálogo PDF, Cierre Z PDF y Anulados PDF/HTML.
 */
class ReportesTotalesYAlignmentTest {

    @Test
    void excelLibroVentasAlineaTotalesEnLas22Columnas(@TempDir Path dir) throws Exception {
        Config cfg = configDemo();
        FiltroLibroVentas filtro = new FiltroLibroVentas(2026, 12, FiltroLibroVentas.TipoPeriodo.MES_COMPLETO);
        RegistroLibroVenta reg = new RegistroLibroVenta(
                1, LocalDate.of(2026, 12, 10), "V-12345678", "Cliente Demo",
                "00000001", "00-000001", "", "", "", "01-REG",
                new BigDecimal("116.00"), new BigDecimal("0.00"), new BigDecimal("100.00"),
                new BigDecimal("16.00"), new BigDecimal("16.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("0.00"), "", new BigDecimal("3.00"));
        ResumenFiscalVentas res = ResumenFiscalVentas.desdeRegistros(List.of(reg));

        Path csv = new GeneradorExcelLibroVentas(dir).generar(List.of(reg), res, filtro, cfg);
        List<String> lineas = Files.readAllLines(csv, StandardCharsets.UTF_8);
        String header = lineas.stream().filter(l -> l.startsWith("N° Operación;")).findFirst().orElseThrow();
        String totales = lineas.stream().filter(l -> l.startsWith("TOTALES DEL PERÍODO;")).findFirst().orElseThrow();

        String[] colsHeader = header.split(";", -1);
        String[] colsTotales = totales.split(";", -1);
        assertThat(colsHeader).hasSize(22);
        assertThat(colsTotales).hasSize(22);
        assertThat(colsHeader[10]).contains("Total Ventas Incl. IVA");
        assertThat(colsTotales[9]).isEmpty(); // Tipo Transacción queda vacío
        assertThat(colsTotales[10]).isEqualTo("116.00");
        assertThat(colsTotales[12]).isEqualTo("100.00");
        assertThat(colsTotales[14]).isEqualTo("16.00");
        assertThat(colsHeader[21]).contains("IGTF 3%");
        assertThat(colsTotales[21]).isEqualTo("3.00");
    }

    @Test
    void catalogoPlatosPdfIncluyeFilaTotalesYEstadoVacio(@TempDir Path dir) throws Exception {
        Config cfg = configDemo();
        Platos p1 = new Platos();
        p1.setId(1);
        p1.setNombre("Pabellón");
        p1.setCategoriaNombre("Platos Fuertes");
        p1.setMonedaBase("USD");
        p1.setPrecioUsd(new BigDecimal("10.00"));
        p1.setPrecioVes(new BigDecimal("500.00"));
        p1.setAplicaIva(true);
        p1.setControlaStock(false);

        Platos p2 = new Platos();
        p2.setId(2);
        p2.setNombre("Cerveza");
        p2.setCategoriaNombre("Bebidas");
        p2.setMonedaBase("USD");
        p2.setPrecioUsd(new BigDecimal("3.00"));
        p2.setPrecioVes(new BigDecimal("150.00"));
        p2.setAplicaIva(false);
        p2.setControlaStock(true);
        p2.setStockActual(24);

        Path pdf = new GeneradorPdfReportesOperativos(dir)
                .generarCatalogoPlatos(List.of(p1, p2), cfg, "Administrador");
        String texto = extraerTexto(pdf);
        assertThat(texto).contains("TOTALES (2 productos)");
        assertThat(texto).contains("$ 13.00");
        assertThat(texto).contains("Bs. 650.00");
        assertThat(texto).contains("1 grav. / 1 ex.");
        assertThat(texto).contains("1 ctrl / 24 uds");

        Path pdfVacio = new GeneradorPdfReportesOperativos(dir)
                .generarCatalogoPlatos(List.of(), cfg, "Administrador");
        assertThat(extraerTexto(pdfVacio)).contains("No hay productos registrados en el catálogo.");
    }

    @Test
    void cierreZPdfIncluyeTotalesEnTodasLasSubTablas(@TempDir Path dir) throws Exception {
        CierreCaja cierre = new CierreCaja();
        cierre.setTipo(CierreCaja.TipoCierre.TOTAL);
        cierre.setFecha("2026-12-19");
        cierre.setUsuarioEmisor("Administrador");
        cierre.setPedidosFinalizados(4);
        cierre.setTotalArticulos(7);
        cierre.setSubtotalUsd(new BigDecimal("50.00"));
        cierre.setSubtotalBs(new BigDecimal("2500.00"));
        cierre.setIvaUsd(new BigDecimal("8.00"));
        cierre.setIvaBs(new BigDecimal("400.00"));
        cierre.setTotalVentasUsd(new BigDecimal("58.00"));
        cierre.setTotalVentasBs(new BigDecimal("2900.00"));
        cierre.setTasaCambioReferencia(new BigDecimal("50.00"));
        cierre.setDesgloseMetodos(List.of(
                new CierreCaja.ResumenMetodoPago("EFECTIVO", 2, new BigDecimal("30.00"), new BigDecimal("1500.00")),
                new CierreCaja.ResumenMetodoPago("PAGO_MOVIL", 2, new BigDecimal("28.00"), new BigDecimal("1400.00"))));
        cierre.setDesgloseSalas(List.of(
                new CierreCaja.ResumenSala("Salón", 3, new BigDecimal("40.00"), new BigDecimal("2000.00")),
                new CierreCaja.ResumenSala("Terraza", 1, new BigDecimal("18.00"), new BigDecimal("900.00"))));
        cierre.setDesgloseUsuarios(List.of(
                new CierreCaja.ResumenUsuario("Ana", 2, new BigDecimal("32.00")),
                new CierreCaja.ResumenUsuario("Luis", 2, new BigDecimal("26.00"))));
        cierre.setTopPlatos(List.of(
                new CierreCaja.PlatoVendido("Hamburguesa", 4, new BigDecimal("36.00"), new BigDecimal("1800.00")),
                new CierreCaja.PlatoVendido("Cerveza", 3, new BigDecimal("22.00"), new BigDecimal("1100.00"))));

        Path pdf = new GeneradorPdfCierre(dir).generar(cierre, configDemo());
        String texto = extraerTexto(pdf);
        assertThat(texto).containsPattern("TOTAL\\s+4\\s+\\$58\\.00\\s+Bs\\.\\s*2900\\.00");
        assertThat(texto).containsPattern("TOTAL\\s+4\\s+\\$58\\.00");
        assertThat(texto).containsPattern("TOTAL\\s+7\\s+\\$58\\.00\\s+Bs\\.\\s*2900\\.00");
    }

    @Test
    void reporteAnuladosPdfYHtmlIncluyenFilaTotales(@TempDir Path dir) throws Exception {
        TicketAnuladoReporte t1 = new TicketAnuladoReporte(
                101, "Salón", 4, "MESA", "Ana", "2026-12-19 10:00:00",
                Timestamp.valueOf("2026-12-19 10:15:00"),
                new BigDecimal("12.50"), new BigDecimal("625.00"), new BigDecimal("50.00"),
                "Cliente A", "V-11111111", "Admin", "Error en comanda", "ANULACION", false);
        TicketAnuladoReporte t2 = new TicketAnuladoReporte(
                102, "Terraza", 2, "MESA", "Luis", "2026-12-19 11:00:00",
                Timestamp.valueOf("2026-12-19 11:20:00"),
                new BigDecimal("27.50"), new BigDecimal("1375.00"), new BigDecimal("50.00"),
                "Cliente B", "V-22222222", "Admin", "Devolución factura", "ANULACION_FISCAL", true);
        FiltroReporteAnulados filtro = FiltroReporteAnulados.paraHoy();
        Config cfg = configDemo();

        Path pdf = new GeneradorPdfReporteAnulados(dir).generar(List.of(t1, t2), filtro, cfg, "Administrador");
        String textoPdf = extraerTexto(pdf);
        assertThat(textoPdf).contains("TOTALES (2 tickets)");
        assertThat(textoPdf).contains("$ 40.00");
        assertThat(textoPdf).contains("Bs. 2000.00");
        assertThat(textoPdf).contains("1F / 1Fac");

        Path html = new GeneradorHtmlReporteAnulados(dir).generar(List.of(t1, t2), filtro, cfg, "Administrador");
        String contenidoHtml = Files.readString(html, StandardCharsets.UTF_8);
        assertThat(contenidoHtml).contains("<tfoot>");
        assertThat(contenidoHtml).contains("TOTALES (2 tickets):");
        assertThat(contenidoHtml).contains("$ 40.00");
        assertThat(contenidoHtml).contains("Bs. 2000.00");
        assertThat(contenidoHtml).contains("1F / 1Fac");
    }

    private static Config configDemo() {
        Config cfg = new Config();
        cfg.setNombre("Restaurante 2026");
        cfg.setRif("J-12345678-9");
        cfg.setDireccion("Av. Principal");
        return cfg;
    }

    private static String extraerTexto(Path pdf) throws Exception {
        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            return new PDFTextStripper().getText(doc);
        }
    }
}
