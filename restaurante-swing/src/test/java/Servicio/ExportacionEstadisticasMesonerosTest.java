package Servicio;

import Modelo.Config;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExportacionEstadisticasMesonerosTest {

    @TempDir
    Path tempDir;

    @Test
    void generarPdfContieneEncabezadosDatosYTotalesConPeriodo() throws Exception {
        Config cfg = new Config();
        cfg.setNombre("Restaurante Prueba");
        cfg.setRif("J-12345678-9");

        List<ItemEstadisticaMesoneroDto> items = List.of(
                new ItemEstadisticaMesoneroDto("Carlos Ruiz", true, 5, 1,
                        new BigDecimal("150.00"), new BigDecimal("6000.00"),
                        new BigDecimal("10.00"), null),
                new ItemEstadisticaMesoneroDto("Sin asignar", false, 2, 0,
                        new BigDecimal("40.00"), new BigDecimal("1600.00"),
                        BigDecimal.ZERO, null)
        );

        GeneradorPdfReportesOperativos gen = new GeneradorPdfReportesOperativos(tempDir);
        Path pdf = gen.generarEstadisticasMesoneros(
                items,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 29),
                "Este mes",
                cfg,
                "admin");

        assertThat(pdf).exists().isRegularFile();
        assertThat(Files.size(pdf)).isGreaterThan(500L);

        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            String texto = new PDFTextStripper().getText(doc);
            assertThat(texto).contains("ESTADÍSTICAS DE ATENCIÓN POR MESONERO");
            assertThat(texto).contains("Este mes");
            assertThat(texto).contains("2026-12-01 al 2026-12-29");
            assertThat(texto).contains("Carlos Ruiz");
            assertThat(texto).contains("Sin asignar");
            assertThat(texto).contains("$ 150.00");
            assertThat(texto).contains("Bs. 6000.00");
            assertThat(texto).contains("$ 30.00"); // ticket prom de Carlos
            assertThat(texto).contains("$ 10.00"); // cortesias
            assertThat(texto).contains("TOTALES");
            assertThat(texto).contains("$ 190.00");
            assertThat(texto).contains("Bs. 7600.00");
        }
    }

    @Test
    void generarPdfHistoricoYListaVaciaNoFalla() throws Exception {
        GeneradorPdfReportesOperativos gen = new GeneradorPdfReportesOperativos(tempDir);
        Path pdf = gen.generarEstadisticasMesoneros(
                List.of(), null, null, "Histórico total", null, "gerente");

        assertThat(pdf).exists();
        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            String texto = new PDFTextStripper().getText(doc);
            assertThat(texto).contains("Histórico total");
            assertThat(texto).contains("No se registraron pedidos");
        }
    }

    @Test
    void generarCsvIncluyeBomSeparadorPuntoYComaTotalesYNeutralizaFormulas() throws Exception {
        List<ItemEstadisticaMesoneroDto> items = List.of(
                new ItemEstadisticaMesoneroDto("=CMD|' /C calc'!A0", true, 3, 1,
                        new BigDecimal("90.00"), new BigDecimal("3600.00"),
                        new BigDecimal("5.00"), null),
                new ItemEstadisticaMesoneroDto("|calc", true, 1, 0,
                        new BigDecimal("20.00"), new BigDecimal("800.00"),
                        BigDecimal.ZERO, null),
                new ItemEstadisticaMesoneroDto("  +1+1", true, 2, 0,
                        new BigDecimal("40.00"), new BigDecimal("1600.00"),
                        BigDecimal.ZERO, null)
        );

        GeneradorCsvEstadisticasMesoneros gen = new GeneradorCsvEstadisticasMesoneros(tempDir);
        Path csv = gen.generar(
                items,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 29),
                "Este mes");

        assertThat(csv).exists();
        byte[] bytes = Files.readAllBytes(csv);
        // UTF-8 BOM: EF BB BF
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);

        String contenido = new String(bytes, StandardCharsets.UTF_8);
        assertThat(contenido).contains("Mesonero;Facturas;Anuladas;Ventas USD;Ventas Bs.;Ticket Prom. USD;Cortesias USD");
        assertThat(contenido).contains("'=CMD|' /C calc'!A0;3;1;90.00;3600.00;30.00;5.00");
        assertThat(contenido).contains("'|calc;1;0;20.00;800.00;20.00;0.00");
        assertThat(contenido).contains("'+1+1;2;0;40.00;1600.00;20.00;0.00");
        assertThat(contenido).contains("TOTALES (3 registros);6;1;150.00;6000.00;25.00;5.00");

        assertThat(GeneradorCsvEstadisticasMesoneros.nombreSugerido(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 29)))
                .isEqualTo("estadisticas-mesoneros-2026-12-01-2026-12-29.csv");
        assertThat(GeneradorCsvEstadisticasMesoneros.nombreSugerido(null, null))
                .isEqualTo("estadisticas-mesoneros-historico.csv");
    }
}
