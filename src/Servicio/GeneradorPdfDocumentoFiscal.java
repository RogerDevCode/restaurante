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
    private static final Rectangle TICKET_80_MM = new Rectangle(226.77f, 720f);
    private static final Font TITULO = new Font(Font.FontFamily.HELVETICA, 12f, Font.BOLD, BaseColor.BLACK);
    private static final Font NORMAL = new Font(Font.FontFamily.HELVETICA, 8f, Font.NORMAL, BaseColor.BLACK);
    private static final Font NEGRITA = new Font(Font.FontFamily.HELVETICA, 8f, Font.BOLD, BaseColor.BLACK);
    private static final Font PEQUENA = new Font(Font.FontFamily.HELVETICA, 7f, Font.NORMAL, BaseColor.DARK_GRAY);

    private GeneradorPdfDocumentoFiscal() { }

    public static Path generarFactura(FacturaFiscalDto factura, Config empresa, Path directorio) throws IOException {
        Objects.requireNonNull(factura, "factura es obligatoria");
        Objects.requireNonNull(empresa, "configuración de empresa es obligatoria");
        Path archivo = archivo(directorio, "Factura_" + seguro(factura.numeroFactura()) + ".pdf");
        Document documento = nuevoDocumento(archivo);
        try {
            agregarEmpresa(documento, empresa);
            agregarTitulo(documento, "FACTURA");
            agregarCampo(documento, "N° Factura", factura.numeroFactura());
            agregarCampo(documento, "N° Control", texto(factura.numeroControl(), "No asignado"));
            agregarCampo(documento, "Fecha", factura.fechaEmision());
            agregarCampo(documento, "Cliente", factura.clienteNombre());
            agregarCampo(documento, "Cédula/RIF", factura.clienteDocumento());
            documento.add(new Paragraph(" "));

            PdfPTable tabla = tabla(new float[]{43, 15, 21, 21});
            celda(tabla, "Descripción", true); celda(tabla, "Cant.", true);
            celda(tabla, "P. Unit.", true); celda(tabla, "Total Bs.", true);
            for (DetalleFacturaFiscalDto linea : factura.detalles()) {
                celda(tabla, linea.descripcion(), false);
                celda(tabla, Integer.toString(linea.cantidad()), false);
                celda(tabla, linea.monedaBase() + " " + dinero(linea.precioUnitario()), false);
                celda(tabla, dinero(linea.totalBs()), false);
            }
            documento.add(tabla);
            documento.add(new Paragraph(" "));
            agregarCampo(documento, "Subtotal", "Bs " + dinero(factura.subtotalBs()));
            agregarCampo(documento, "IVA", "Bs " + dinero(factura.ivaBs()));
            agregarCampo(documento, "Total", "Bs " + dinero(factura.totalBs()), NEGRITA);
            agregarCampo(documento, "Tasa", "Bs " + factura.tasaCambio().toPlainString() + " / USD");
            agregarCampo(documento, "IGTF percibido", "Bs " + dinero(factura.igtfBs()));
            documento.add(new Paragraph(" "));
            documento.add(new Paragraph("MEDIOS DE PAGO", NEGRITA));
            for (var pago : factura.pagos()) {
                agregarCampo(documento, pago.metodo() + " (" + pago.moneda() + ")",
                        pago.montoAplicado().toPlainString() + " aplicado; recibido "
                                + pago.montoRecibido().toPlainString() + "; cambio " + pago.cambioDevuelto().toPlainString()
                                + (pago.referencia() == null ? "" : "; ref. " + pago.referencia())
                                + ("CASHEA".equals(pago.metodo()) ? "; " + pago.cuotas() + " cuotas" : ""));
            }
            documento.add(new Paragraph("\n" + texto(empresa.getMensaje(), "Gracias por su preferencia"), PEQUENA));
            documento.close();
            return archivo;
        } catch (DocumentException | RuntimeException ex) {
            if (documento.isOpen()) documento.close();
            Files.deleteIfExists(archivo);
            throw new IOException("No se pudo generar el PDF fiscal de la factura " + factura.numeroFactura(), ex);
        }
    }

    public static Path generarNotaCredito(ResultadoAnulacionFacturaDto nota, Config empresa, Path directorio)
            throws IOException {
        Objects.requireNonNull(nota, "nota es obligatoria");
        Objects.requireNonNull(empresa, "configuración de empresa es obligatoria");
        Path archivo = archivo(directorio, "Nota_Credito_" + seguro(nota.numeroNotaCredito()) + ".pdf");
        Document documento = nuevoDocumento(archivo);
        try {
            agregarEmpresa(documento, empresa);
            agregarTitulo(documento, "NOTA DE CREDITO");
            agregarCampo(documento, "N° Nota de Crédito", nota.numeroNotaCredito());
            agregarCampo(documento, "Factura afectada", nota.numeroFactura());
            agregarCampo(documento, "Fecha", nota.fechaEmision());
            agregarCampo(documento, "Motivo", nota.motivo());
            agregarCampo(documento, "Total revertido", "Bs " + dinero(nota.totalRevertidoBs()), NEGRITA);
            documento.add(new Paragraph("\nDocumento generado desde el snapshot fiscal del backend.", PEQUENA));
            documento.close();
            return archivo;
        } catch (DocumentException | RuntimeException ex) {
            if (documento.isOpen()) documento.close();
            Files.deleteIfExists(archivo);
            throw new IOException("No se pudo generar el PDF fiscal de la nota de crédito " + nota.numeroNotaCredito(), ex);
        }
    }

    private static Document nuevoDocumento(Path archivo) throws IOException {
        Document documento = new Document(TICKET_80_MM, 12f, 12f, 12f, 12f);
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
        Paragraph nombre = new Paragraph(texto(empresa.getNombre(), "Restaurante"), TITULO);
        nombre.setAlignment(Paragraph.ALIGN_CENTER);
        documento.add(nombre);
        Paragraph datos = new Paragraph("RIF: " + texto(empresa.getRif(), "") + "\n"
                + texto(empresa.getTelefono(), "") + "\n" + texto(empresa.getDireccion(), ""), PEQUENA);
        datos.setAlignment(Paragraph.ALIGN_CENTER);
        documento.add(datos);
        documento.add(new Paragraph("--------------------------------------------", PEQUENA));
    }

    private static void agregarTitulo(Document documento, String texto) throws DocumentException {
        Paragraph titulo = new Paragraph(texto, TITULO);
        titulo.setAlignment(Paragraph.ALIGN_CENTER);
        documento.add(titulo);
    }

    private static void agregarCampo(Document documento, String etiqueta, String valor) throws DocumentException {
        agregarCampo(documento, etiqueta, valor, NORMAL);
    }

    private static void agregarCampo(Document documento, String etiqueta, String valor, Font font) throws DocumentException {
        documento.add(new Paragraph(etiqueta + ": " + texto(valor, ""), font));
    }

    private static PdfPTable tabla(float[] anchos) throws DocumentException {
        PdfPTable tabla = new PdfPTable(anchos);
        tabla.setWidthPercentage(100f);
        return tabla;
    }

    private static void celda(PdfPTable tabla, String valor, boolean encabezado) {
        com.itextpdf.text.pdf.PdfPCell celda = new com.itextpdf.text.pdf.PdfPCell(new Phrase(valor,
                encabezado ? NEGRITA : NORMAL));
        celda.setPadding(3f);
        if (encabezado) celda.setBackgroundColor(new BaseColor(235, 240, 245));
        tabla.addCell(celda);
    }

    private static String dinero(BigDecimal valor) { return valor.setScale(2).toPlainString(); }
    private static String seguro(String valor) { return valor.replaceAll("[^A-Za-z0-9_-]", "_"); }
    private static String texto(String valor, String defecto) { return valor == null || valor.isBlank() ? defecto : valor.trim(); }
}
