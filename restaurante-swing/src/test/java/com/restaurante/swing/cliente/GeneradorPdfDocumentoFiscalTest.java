package com.restaurante.swing.cliente;

import Modelo.Config;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.ResultadoAnulacionFacturaDto;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GeneradorPdfDocumentoFiscalTest {
    @TempDir Path tempDir;

    @Test
    void facturaPdfIncluyeCabeceraLineasImpuestosYPagosDelSnapshot() throws Exception {
        var factura = factura();
        var archivo = Servicio.GeneradorPdfDocumentoFiscal.generarFactura(factura, config(), tempDir);

        assertThat(archivo).exists();
        try (PDDocument pdf = PDDocument.load(archivo.toFile())) {
            String texto = new PDFTextStripper().getText(pdf);
            assertThat(texto).contains("FACTURA", "FAC-41", "Arepa", "116.00", "CASHEA", "CH-0098", "6 cuotas");
        }
    }

    @Test
    void notaCreditoPdfIdentificaFacturaMotivoYTotalRevertido() throws Exception {
        var nota = new ResultadoAnulacionFacturaDto(41, 4, false, "NC-41", "FAC-41",
                "2026-12-03T12:00:00", "Cobro duplicado", new BigDecimal("116.00"));
        var archivo = Servicio.GeneradorPdfDocumentoFiscal.generarNotaCredito(nota, config(), tempDir);

        assertThat(archivo).exists();
        try (PDDocument pdf = PDDocument.load(archivo.toFile())) {
            String texto = new PDFTextStripper().getText(pdf);
            assertThat(texto).contains("NOTA DE CREDITO", "NC-41", "FAC-41", "Cobro duplicado", "116.00");
        }
    }

    private static Config config() {
        return new Config(1, "J-123", "Restaurante", "555", "Centro", "Gracias", new BigDecimal("100.0000"), new BigDecimal("16.00"));
    }

    private static FacturaFiscalDto factura() {
        var pago = new PagoCobroDto("CASHEA", "VES", new BigDecimal("116.00"),
                new BigDecimal("116.00"), BigDecimal.ZERO.setScale(2), "CH-0098", 6);
        var detalle = new DetalleFacturaFiscalDto("Arepa", 2, new BigDecimal("50.00"), "VES", true,
                false, new BigDecimal("16.00"), new BigDecimal("100.00"), BigDecimal.ZERO.setScale(2),
                new BigDecimal("16.00"), new BigDecimal("116.00"));
        return new FacturaFiscalDto("FAC-41", "CTRL-41", "2026-12-03T12:00:00", "Cliente", "V-1",
                new BigDecimal("100.00"), new BigDecimal("16.00"), new BigDecimal("116.00"),
                new BigDecimal("100.0000"), BigDecimal.ZERO.setScale(2), List.of(pago), List.of(detalle));
    }
}
