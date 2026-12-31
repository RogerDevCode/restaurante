package Servicio;

import Modelo.Config;
import com.itextpdf.text.BaseColor;
import com.itextpdf.text.Document;
import com.itextpdf.text.DocumentException;
import com.itextpdf.text.Font;
import com.itextpdf.text.PageSize;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.Rectangle;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.ResultadoAnulacionFacturaDto;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/** Renderiza el snapshot fiscal recibido por HTTP en un documento local, sin acceso JDBC. */
public final class GeneradorPdfDocumentoFiscal {
    private static final float ANCHO_80_MM = 226.77f;
    private static final Font TITULO = new Font(Font.FontFamily.HELVETICA, 10f, Font.BOLD, BaseColor.BLACK);
    private static final Font NORMAL = new Font(Font.FontFamily.HELVETICA, 7.2f, Font.NORMAL, BaseColor.BLACK);
    private static final Font NEGRITA = new Font(Font.FontFamily.HELVETICA, 7.2f, Font.BOLD, BaseColor.BLACK);
    private static final Font PEQUENA = new Font(Font.FontFamily.HELVETICA, 6.5f, Font.NORMAL, BaseColor.DARK_GRAY);

    private GeneradorPdfDocumentoFiscal() { }

    public static Path generarFactura(FacturaFiscalDto factura, Config empresa, Path directorio) throws IOException {
        return generarFactura(factura, empresa, directorio, false);
    }

    public static Path generarFactura(FacturaFiscalDto factura, Config empresa, Path directorio,
            boolean ventaDirecta) throws IOException {
        Objects.requireNonNull(factura, "factura es obligatoria");
        Objects.requireNonNull(empresa, "configuración de empresa es obligatoria");
        if (ventaDirecta) {
            return generarFacturaDirectaCorta(factura, empresa, directorio);
        }
        Path archivo = archivo(directorio, "Factura_" + seguro(factura.numeroFactura()) + ".pdf");
        boolean tieneIgtf = factura.igtfBs() != null && factura.igtfBs().signum() > 0;
        float alto = Math.max(250f, 215f
                + (factura.detalles().size() * 18f)
                + (factura.pagos().size() * 14f)
                + (tieneIgtf ? 12f : 0f));
        Document documento = nuevoDocumento(archivo, alto);
        try {
            agregarEmpresa(documento, empresa);
            agregarTitulo(documento, "FACTURA");
            agregarCampo(documento, "N° Factura", factura.numeroFactura()
                    + "  |  Control: " + texto(factura.numeroControl(), "N/A"));
            agregarCampo(documento, "Fecha", factura.fechaEmision());
            agregarCampo(documento, "Cliente", factura.clienteNombre() + " (" + texto(factura.clienteDocumento(), "") + ")");

            PdfPTable tabla = tabla(new float[]{43, 13, 22, 22});
            tabla.setSpacingBefore(3f);
            celda(tabla, "Descripción", true); celda(tabla, "Cant.", true);
            celda(tabla, "P. Unit.", true); celda(tabla, "Total Bs.", true);
            for (DetalleFacturaFiscalDto linea : factura.detalles()) {
                celda(tabla, linea.descripcion(), false);
                celda(tabla, Integer.toString(linea.cantidad()), false);
                celda(tabla, linea.monedaBase() + " " + dinero(linea.precioUnitario()), false);
                celda(tabla, dinero(linea.totalBs()), false);
            }
            documento.add(tabla);
            Paragraph sepTot = new Paragraph(8f, "Subtotal: Bs " + dinero(factura.subtotalBs())
                    + "  |  IVA: Bs " + dinero(factura.ivaBs()), NORMAL);
            sepTot.setSpacingBefore(3f);
            documento.add(sepTot);
            agregarCampo(documento, "Total", "Bs " + dinero(factura.totalBs()), NEGRITA);
            if (tieneIgtf) {
                agregarCampo(documento, "IGTF percibido", "Bs " + dinero(factura.igtfBs()));
            }
            Paragraph pMedios = new Paragraph(8.5f, "MEDIOS DE PAGO", NEGRITA);
            pMedios.setSpacingBefore(2f);
            documento.add(pMedios);
            for (var pago : factura.pagos()) {
                agregarCampo(documento, pago.metodo() + " (" + pago.moneda() + ")",
                        pago.montoAplicado().toPlainString()
                                + (pago.cambioDevuelto() != null && pago.cambioDevuelto().signum() > 0
                                        ? " (rec. " + pago.montoRecibido().toPlainString()
                                                + ", vto. " + pago.cambioDevuelto().toPlainString() + ")"
                                        : "")
                                + (pago.referencia() == null ? "" : " · ref. " + pago.referencia())
                                + ("CASHEA".equals(pago.metodo()) ? " · " + pago.cuotas() + " cuotas" : ""));
            }
            String msg = texto(empresa.getMensaje(), "Gracias por su preferencia");
            if (!msg.isBlank()) {
                Paragraph pMsg = new Paragraph(8f, msg, PEQUENA);
                pMsg.setAlignment(Paragraph.ALIGN_CENTER);
                pMsg.setSpacingBefore(2f);
                documento.add(pMsg);
            }
            documento.close();
            return archivo;
        } catch (DocumentException | RuntimeException ex) {
            if (documento.isOpen()) documento.close();
            Files.deleteIfExists(archivo);
            throw new IOException("No se pudo generar el PDF fiscal de la factura " + factura.numeroFactura(), ex);
        }
    }

    private static Path generarFacturaDirectaCorta(FacturaFiscalDto factura, Config empresa, Path directorio)
            throws IOException {
        Path archivo = archivo(directorio, "Factura_" + seguro(factura.numeroFactura()) + ".pdf");
        boolean tieneIva = factura.ivaBs() != null && factura.ivaBs().signum() > 0;
        boolean tieneIgtf = factura.igtfBs() != null && factura.igtfBs().signum() > 0;
        boolean cliGenerico = esConsumidorFinalGenerico(factura.clienteNombre(), factura.clienteDocumento());
        float alto = Math.max(150f, 118f
                + (factura.detalles().size() * 14f)
                + (tieneIva ? 11f : 0f)
                + (tieneIgtf ? 10f : 0f)
                + (!cliGenerico ? 11f : 0f)
                + (factura.pagos().size() > 1 ? (factura.pagos().size() - 1) * 9f : 0f));
        Document documento = nuevoDocumento(archivo, alto);
        try {
            Paragraph nombre = new Paragraph(10f, texto(empresa.getNombre(), "Restaurante"), TITULO);
            nombre.setAlignment(Paragraph.ALIGN_CENTER);
            documento.add(nombre);

            String rif = texto(empresa.getRif(), "");
            if (!rif.isEmpty()) {
                Paragraph pRif = new Paragraph(7.5f, "RIF: " + rif, PEQUENA);
                pRif.setAlignment(Paragraph.ALIGN_CENTER);
                documento.add(pRif);
            }

            Paragraph pNum = new Paragraph(8.5f,
                    "FACTURA " + factura.numeroFactura() + "  ·  " + texto(factura.fechaEmision(), ""),
                    NEGRITA);
            pNum.setAlignment(Paragraph.ALIGN_CENTER);
            pNum.setSpacingBefore(1f);
            documento.add(pNum);

            if (!cliGenerico) {
                Paragraph pCli = new Paragraph(7.5f,
                        "Cliente: " + texto(factura.clienteNombre(), "")
                                + (texto(factura.clienteDocumento(), "").isEmpty()
                                        ? "" : " (" + texto(factura.clienteDocumento(), "") + ")"),
                        PEQUENA);
                pCli.setAlignment(Paragraph.ALIGN_CENTER);
                documento.add(pCli);
            }

            Paragraph sep1 = new Paragraph(6.5f, "--------------------------------------------", PEQUENA);
            sep1.setAlignment(Paragraph.ALIGN_CENTER);
            documento.add(sep1);

            PdfPTable tabla = tabla(new float[]{68, 32});
            celdaCompacta(tabla, "Cant. x Producto", true, com.itextpdf.text.Element.ALIGN_LEFT, true);
            celdaCompacta(tabla, "Total Bs.", true, com.itextpdf.text.Element.ALIGN_RIGHT, true);
            for (DetalleFacturaFiscalDto linea : factura.detalles()) {
                celdaCompacta(tabla, linea.cantidad() + " x " + linea.descripcion(),
                        false, com.itextpdf.text.Element.ALIGN_LEFT, false);
                celdaCompacta(tabla, dinero(linea.totalBs()),
                        false, com.itextpdf.text.Element.ALIGN_RIGHT, false);
            }
            documento.add(tabla);

            Paragraph sep2 = new Paragraph(6.5f, "--------------------------------------------", PEQUENA);
            sep2.setAlignment(Paragraph.ALIGN_CENTER);
            documento.add(sep2);

            if (tieneIva) {
                Paragraph pSub = new Paragraph(7.5f,
                        "Base: Bs " + dinero(factura.subtotalBs()) + "  ·  IVA: Bs " + dinero(factura.ivaBs()),
                        PEQUENA);
                pSub.setAlignment(Paragraph.ALIGN_CENTER);
                documento.add(pSub);
            }

            Paragraph pTot = new Paragraph(9.5f, "TOTAL: Bs " + dinero(factura.totalBs()), NEGRITA);
            pTot.setAlignment(Paragraph.ALIGN_CENTER);
            pTot.setSpacingBefore(1f);
            documento.add(pTot);

            if (tieneIgtf) {
                Paragraph pIgtf = new Paragraph(7.5f, "IGTF: Bs " + dinero(factura.igtfBs()), PEQUENA);
                pIgtf.setAlignment(Paragraph.ALIGN_CENTER);
                documento.add(pIgtf);
            }

            String resumenPagos = factura.pagos().stream()
                    .map(p -> p.metodo() + " " + dinero(p.montoAplicado()) + " " + p.moneda())
                    .collect(java.util.stream.Collectors.joining(" + "));
            Paragraph pPago = new Paragraph(7.5f, "Pago: " + resumenPagos, PEQUENA);
            pPago.setAlignment(Paragraph.ALIGN_CENTER);
            documento.add(pPago);

            documento.close();
            return archivo;
        } catch (DocumentException | RuntimeException ex) {
            if (documento.isOpen()) documento.close();
            Files.deleteIfExists(archivo);
            throw new IOException("No se pudo generar el ticket corto de la factura " + factura.numeroFactura(), ex);
        }
    }

    private static boolean esConsumidorFinalGenerico(String nombre, String doc) {
        String n = nombre == null ? "" : nombre.trim();
        String d = doc == null ? "" : doc.trim();
        boolean nomGen = n.isEmpty() || "Consumidor Final".equalsIgnoreCase(n);
        boolean docGen = d.isEmpty() || "V-00000000".equalsIgnoreCase(d) || "00000000".equals(d);
        return nomGen && docGen;
    }

    private static void celdaCompacta(PdfPTable tabla, String valor, boolean encabezado,
            int alineacion, boolean bordeInferior) {
        com.itextpdf.text.pdf.PdfPCell celda = new com.itextpdf.text.pdf.PdfPCell(
                new Phrase(valor, encabezado ? NEGRITA : NORMAL));
        celda.setHorizontalAlignment(alineacion);
        celda.setBorder(bordeInferior ? Rectangle.BOTTOM : Rectangle.NO_BORDER);
        if (bordeInferior) celda.setBorderWidth(0.4f);
        celda.setPaddingTop(1f);
        celda.setPaddingBottom(1f);
        celda.setPaddingLeft(1f);
        celda.setPaddingRight(1f);
        tabla.addCell(celda);
    }

    public static Path generarNotaCredito(ResultadoAnulacionFacturaDto nota, Config empresa, Path directorio)
            throws IOException {
        Objects.requireNonNull(nota, "nota es obligatoria");
        Objects.requireNonNull(empresa, "configuración de empresa es obligatoria");
        Path archivo = archivo(directorio, "Nota_Credito_" + seguro(nota.numeroNotaCredito()) + ".pdf");
        Document documento = nuevoDocumento(archivo, 230f);
        try {
            agregarEmpresa(documento, empresa);
            agregarTitulo(documento, "NOTA DE CREDITO");
            agregarCampo(documento, "N° Nota de Crédito", nota.numeroNotaCredito());
            agregarCampo(documento, "Factura afectada", nota.numeroFactura());
            agregarCampo(documento, "Fecha", nota.fechaEmision());
            agregarCampo(documento, "Motivo", nota.motivo());
            agregarCampo(documento, "Total revertido", "Bs " + dinero(nota.totalRevertidoBs()), NEGRITA);
            Paragraph pPie = new Paragraph(8f, "Documento generado desde el snapshot fiscal del backend.", PEQUENA);
            pPie.setSpacingBefore(3f);
            documento.add(pPie);
            documento.close();
            return archivo;
        } catch (DocumentException | RuntimeException ex) {
            if (documento.isOpen()) documento.close();
            Files.deleteIfExists(archivo);
            throw new IOException("No se pudo generar el PDF fiscal de la nota de crédito " + nota.numeroNotaCredito(), ex);
        }
    }

    private static Document nuevoDocumento(Path archivo, float alto) throws IOException {
        Document documento = new Document(new Rectangle(ANCHO_80_MM, alto), 8f, 8f, 6f, 6f);
        try {
            PdfWriter.getInstance(documento, Files.newOutputStream(archivo));
            documento.open();
            return documento;
        } catch (DocumentException | RuntimeException ex) {
            throw new IOException("No se pudo abrir el documento PDF fiscal.", ex);
        }
    }

    private static Path archivo(Path directorio, String nombre) throws IOException {
        Objects.requireNonNull(directorio, "directorio es obligatorio");
        Files.createDirectories(directorio);
        return directorio.resolve(nombre);
    }

    private static void agregarEmpresa(Document documento, Config empresa) throws DocumentException {
        Paragraph nombre = new Paragraph(11f, texto(empresa.getNombre(), "Restaurante"), TITULO);
        nombre.setAlignment(Paragraph.ALIGN_CENTER);
        documento.add(nombre);
        StringBuilder sb = new StringBuilder();
        String rif = texto(empresa.getRif(), "");
        String tel = texto(empresa.getTelefono(), "");
        String dir = texto(empresa.getDireccion(), "");
        if (!rif.isEmpty()) sb.append("RIF: ").append(rif);
        if (!tel.isEmpty()) {
            if (!sb.isEmpty()) sb.append(" | ");
            sb.append(tel);
        }
        if (!dir.isEmpty()) {
            if (!sb.isEmpty()) sb.append("\n");
            sb.append(dir);
        }
        if (!sb.isEmpty()) {
            Paragraph datos = new Paragraph(7.8f, sb.toString(), PEQUENA);
            datos.setAlignment(Paragraph.ALIGN_CENTER);
            documento.add(datos);
        }
        Paragraph sep = new Paragraph(7f, "--------------------------------------------", PEQUENA);
        sep.setAlignment(Paragraph.ALIGN_CENTER);
        documento.add(sep);
    }

    private static void agregarTitulo(Document documento, String texto) throws DocumentException {
        Paragraph titulo = new Paragraph(11f, texto, TITULO);
        titulo.setAlignment(Paragraph.ALIGN_CENTER);
        documento.add(titulo);
    }

    private static void agregarCampo(Document documento, String etiqueta, String valor) throws DocumentException {
        agregarCampo(documento, etiqueta, valor, NORMAL);
    }

    private static void agregarCampo(Document documento, String etiqueta, String valor, Font font) throws DocumentException {
        documento.add(new Paragraph(8.8f, etiqueta + ": " + texto(valor, ""), font));
    }

    private static PdfPTable tabla(float[] anchos) throws DocumentException {
        PdfPTable tabla = new PdfPTable(anchos);
        tabla.setWidthPercentage(100f);
        return tabla;
    }

    private static void celda(PdfPTable tabla, String valor, boolean encabezado) {
        com.itextpdf.text.pdf.PdfPCell celda = new com.itextpdf.text.pdf.PdfPCell(new Phrase(valor,
                encabezado ? NEGRITA : NORMAL));
        celda.setPadding(2f);
        if (encabezado) celda.setBackgroundColor(new BaseColor(235, 240, 245));
        tabla.addCell(celda);
    }

    private static String dinero(BigDecimal valor) { return valor.setScale(2).toPlainString(); }
    private static String seguro(String valor) { return valor.replaceAll("[^A-Za-z0-9_-]", "_"); }
    private static String texto(String valor, String defecto) { return valor == null || valor.isBlank() ? defecto : valor.trim(); }
}
