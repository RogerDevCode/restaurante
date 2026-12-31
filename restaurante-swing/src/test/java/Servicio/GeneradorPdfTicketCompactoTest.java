package Servicio;

import Modelo.Config;
import Modelo.DetallePedido;
import Modelo.Pedidos;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica el ticket de factura en mínima expresión para ventas directas (RAPIDO)
 * y la compactación del ticket normal (MESA) y del snapshot fiscal 80mm.
 */
class GeneradorPdfTicketCompactoTest {

    @TempDir
    Path tempDir;

    @Test
    void ventaDirectaGeneraTicketMinimaExpresionSinMesaNiSalaNiFirma() throws Exception {
        Pedidos pedido = new Pedidos();
        pedido.setId(77);
        pedido.setTipoPedido("RAPIDO");
        pedido.setId_sala(0);
        pedido.setNum_mesa(0);
        pedido.setSala("Principal");
        pedido.setFecha("2026-12-30 14:20:00");
        pedido.setUsuario("cajero1");
        pedido.setClienteNombre("Consumidor Final");
        pedido.setClienteDocumento("V-00000000");
        pedido.setMetodoPago("EFECTIVO_USD");
        pedido.setTasaCambio(new BigDecimal("40.0000"));
        pedido.setSubtotal(new BigDecimal("3.50"));
        pedido.setIvaPorcentaje(BigDecimal.ZERO);
        pedido.setIvaMonto(BigDecimal.ZERO);
        pedido.setTotalDecimal(new BigDecimal("3.50"));
        pedido.setSubtotalBs(new BigDecimal("140.00"));
        pedido.setIvaBs(BigDecimal.ZERO);
        pedido.setTotalBs(new BigDecimal("140.00"));

        DetallePedido det = new DetallePedido();
        det.setNombre("Café con Leche");
        det.setCantidad(1);
        det.setPrecioDecimal(new BigDecimal("3.50"));
        det.setMonedaBase("USD");
        det.setAplicaIva(false);
        det.setPrecioIncluyeIva(false);
        det.setIvaPorcentaje(BigDecimal.ZERO);

        Config cfg = new Config(1, "J-12345678-9", "Café Express", "0414-5550000", "Av. Bolívar #10", "¡Gracias por preferirnos!");
        cfg.setTasaDolar(new BigDecimal("40.0000"));

        Path pdf = new GeneradorPdfPedido(tempDir).generar(pedido, cfg, List.of(det));
        PdfReader reader = new PdfReader(pdf.toAbsolutePath().toString());
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            float alto = reader.getPageSize(1).getHeight();
            assertThat(alto).as("El ticket de venta directa debe ser muy corto (<= 240pt)").isLessThanOrEqualTo(240f);

            String texto = PdfTextExtractor.getTextFromPage(reader, 1);
            assertThat(texto).contains("Café Express", "J-12345678-9", "#00000077", "1 x Café con Leche",
                    "$3.50", "140.00", "EFECTIVO_USD");
            assertThat(texto)
                    .doesNotContain("Sala:")
                    .doesNotContain("Mesa:")
                    .doesNotContain("N° Mesa")
                    .doesNotContain("Modalidad:")
                    .doesNotContain("Atendido:")
                    .doesNotContain("Firma")
                    .doesNotContain("Tasa")
                    .doesNotContain("Dirección:")
                    .doesNotContain("Teléfono:")
                    .doesNotContain("Consumidor Final");
        } finally {
            reader.close();
        }
    }

    @Test
    void ventaNormalMesaGeneraTicketCompactoSinBloqueDeFirmaYConservandoCamposFiscales() throws Exception {
        Pedidos pedido = new Pedidos();
        pedido.setId(88);
        pedido.setTipoPedido("MESA");
        pedido.setId_sala(1);
        pedido.setNum_mesa(4);
        pedido.setSala("Salón");
        pedido.setFecha("2026-12-30 14:25:00");
        pedido.setUsuario("cajero1");
        pedido.setClienteNombre("Ana Pérez");
        pedido.setClienteDocumento("V-12345678");
        pedido.setMetodoPago("PAGO_MOVIL");
        pedido.setTasaCambio(new BigDecimal("40.0000"));
        pedido.setSubtotal(new BigDecimal("10.00"));
        pedido.setIvaPorcentaje(new BigDecimal("16.00"));
        pedido.setIvaMonto(new BigDecimal("1.60"));
        pedido.setTotalDecimal(new BigDecimal("11.60"));
        pedido.setSubtotalBs(new BigDecimal("400.00"));
        pedido.setIvaBs(new BigDecimal("64.00"));
        pedido.setTotalBs(new BigDecimal("464.00"));

        DetallePedido det = new DetallePedido();
        det.setNombre("Pabellón Criollo");
        det.setCantidad(1);
        det.setPrecioDecimal(new BigDecimal("10.00"));
        det.setMonedaBase("USD");
        det.setAplicaIva(true);
        det.setPrecioIncluyeIva(false);
        det.setIvaPorcentaje(new BigDecimal("16.00"));

        Config cfg = new Config(1, "J-12345678-9", "Restaurante Demo", "0414-5550000", "Centro", "Gracias");
        cfg.setTasaDolar(new BigDecimal("40.0000"));

        Path pdf = new GeneradorPdfPedido(tempDir).generar(pedido, cfg, List.of(det));
        PdfReader reader = new PdfReader(pdf.toAbsolutePath().toString());
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            float alto = reader.getPageSize(1).getHeight();
            assertThat(alto).as("El ticket normal debe ser compacto (<= 340pt para 1 ítem)").isLessThanOrEqualTo(340f);

            String texto = PdfTextExtractor.getTextFromPage(reader, 1);
            assertThat(texto).contains("Restaurante Demo", "N° Pedido: 88", "Sala: Salón", "Mesa: 4",
                    "Base Imponible:", "IVA (16.00%):", "Total USD: $11.60", "TOTAL A PAGAR (Bs.): Bs. 464.00",
                    "PAGO_MOVIL");
            assertThat(texto).doesNotContain("Firma").doesNotContain("Tasa");
        } finally {
            reader.close();
        }
    }

    @Test
    void documentoFiscalRemotoUsaAltoDinamicoCompactoYOmiteIgtfCero() throws Exception {
        var pago = new PagoCobroDto("PAGO_MOVIL", "VES", new BigDecimal("464.00"),
                new BigDecimal("464.00"), BigDecimal.ZERO.setScale(2), "PM-99", 0);
        var detalle = new DetalleFacturaFiscalDto("Pabellón", 1, new BigDecimal("400.00"), "VES", true,
                false, new BigDecimal("16.00"), new BigDecimal("400.00"), BigDecimal.ZERO.setScale(2),
                new BigDecimal("64.00"), new BigDecimal("464.00"));
        var factura = new FacturaFiscalDto("FAC-88", "CTRL-88", "2026-12-30T14:25:00", "Ana Pérez", "V-12345678",
                new BigDecimal("400.00"), new BigDecimal("64.00"), new BigDecimal("464.00"),
                new BigDecimal("40.0000"), BigDecimal.ZERO.setScale(2), List.of(pago), List.of(detalle));
        Config cfg = new Config(1, "J-123", "Restaurante Demo", "555", "Centro", "Gracias",
                new BigDecimal("40.0000"), new BigDecimal("16.00"));

        Path pdf = GeneradorPdfDocumentoFiscal.generarFactura(factura, cfg, tempDir);
        PdfReader reader = new PdfReader(pdf.toAbsolutePath().toString());
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(reader.getPageSize(1).getHeight())
                    .as("La factura fiscal remota no debe usar 720pt fijos para 1 ítem")
                    .isLessThanOrEqualTo(380f);
            String texto = PdfTextExtractor.getTextFromPage(reader, 1);
            assertThat(texto).contains("FACTURA", "FAC-88", "Pabellón", "464.00", "PM-99");
            assertThat(texto).doesNotContain("IGTF percibido").doesNotContain("Tasa");
        } finally {
            reader.close();
        }
    }

    @Test
    void documentoFiscalRemotoVentaDirectaGeneraTicketCortoSinMesaNiDireccionNiControl() throws Exception {
        var pago = new PagoCobroDto("EFECTIVO_USD", "USD", new BigDecimal("10.00"),
                new BigDecimal("10.00"), BigDecimal.ZERO.setScale(2), null, 0);
        var detalle = new DetalleFacturaFiscalDto("Cerveza Polar", 5, new BigDecimal("2.00"), "USD", false,
                false, BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), new BigDecimal("400.00"),
                BigDecimal.ZERO.setScale(2), new BigDecimal("400.00"));
        var factura = new FacturaFiscalDto("FAC-99", null, "2026-12-31T17:00:00", "Consumidor Final", "V-00000000",
                new BigDecimal("400.00"), BigDecimal.ZERO.setScale(2), new BigDecimal("400.00"),
                new BigDecimal("40.0000"), BigDecimal.ZERO.setScale(2), List.of(pago), List.of(detalle));
        Config cfg = new Config(1, "J-12345678-9", "Bar Express", "0414-5550000", "Av. Bolívar #10", "¡Gracias!");
        cfg.setTasaDolar(new BigDecimal("40.0000"));

        Path pdf = GeneradorPdfDocumentoFiscal.generarFactura(factura, cfg, tempDir, true);
        PdfReader reader = new PdfReader(pdf.toAbsolutePath().toString());
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(reader.getPageSize(1).getHeight())
                    .as("La factura fiscal remota de venta directa debe ser un ticket corto (<= 220pt)")
                    .isLessThanOrEqualTo(220f);
            String texto = PdfTextExtractor.getTextFromPage(reader, 1);
            assertThat(texto).contains("Bar Express", "J-12345678-9", "FAC-99", "5 x Cerveza Polar",
                    "400.00", "EFECTIVO_USD");
            assertThat(texto)
                    .doesNotContain("Control")
                    .doesNotContain("0414-5550000")
                    .doesNotContain("Av. Bolívar")
                    .doesNotContain("Consumidor Final")
                    .doesNotContain("MEDIOS DE PAGO")
                    .doesNotContain("Tasa")
                    .doesNotContain("Gracias");
        } finally {
            reader.close();
        }
    }

    @Test
    void comandaDeUnItemCabeEnUnaSolaPaginaSinDesbordarPie() throws Exception {
        DetallePedido det = new DetallePedido();
        det.setNombre("1/2 POLLO");
        det.setCantidad(1);
        Modelo.ComandaMarcha marcha = new Modelo.ComandaMarcha(
                0, 2, 1, Modelo.ComandaMarcha.Tipo.AJUSTE,
                List.of(Modelo.MovimientoComanda.desde(Modelo.MovimientoComanda.Accion.RETIRAR, det, 1)));
        Path pdf = ServicioComandaCocina.generarDocumentoComanda(marcha, "SALA PRINCIPAL", 1, null);
        try {
            PdfReader reader = new PdfReader(pdf.toAbsolutePath().toString());
            try {
                assertThat(reader.getNumberOfPages())
                        .as("La comanda de 1 ítem debe caber completa en 1 sola página sin desbordar *** ENVIADO A COCINA ***")
                        .isEqualTo(1);
            } finally {
                reader.close();
            }
        } finally {
            java.nio.file.Files.deleteIfExists(pdf);
        }
    }
}
