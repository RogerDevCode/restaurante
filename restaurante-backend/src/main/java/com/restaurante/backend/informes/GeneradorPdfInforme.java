package com.restaurante.backend.informes;

import com.itextpdf.text.BaseColor;
import com.itextpdf.text.Document;
import com.itextpdf.text.Element;
import com.itextpdf.text.Font;
import com.itextpdf.text.PageSize;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;
import com.restaurante.shared.dto.SolicitudInformeDto;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Generador PDF de informes con iText 5 (misma librería que cierre y libro de ventas). */
public final class GeneradorPdfInforme {
    private static final Font FONT_TITULO = new Font(Font.FontFamily.HELVETICA, 14, Font.BOLD, BaseColor.BLACK);
    private static final Font FONT_SUBTITULO = new Font(Font.FontFamily.HELVETICA, 9, Font.NORMAL, BaseColor.DARK_GRAY);
    private static final Font FONT_HEADER = new Font(Font.FontFamily.HELVETICA, 8, Font.BOLD, BaseColor.WHITE);
    private static final Font FONT_CELDA = new Font(Font.FontFamily.HELVETICA, 8, Font.NORMAL, BaseColor.BLACK);
    private static final Font FONT_PIE = new Font(Font.FontFamily.HELVETICA, 9, Font.BOLD, BaseColor.BLACK);
    private static final BaseColor COLOR_HEADER = new BaseColor(15, 118, 110);

    private GeneradorPdfInforme() {
    }

    public static byte[] generar(InformeTabla tabla, SolicitudInformeDto solicitud, String usuarioEmisor) {
        boolean apaisado = tabla.encabezados().size() > 6;
        Document documento = new Document(apaisado ? PageSize.A4.rotate() : PageSize.A4, 36, 36, 42, 42);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(documento, salida);
            documento.open();
            documento.add(new Paragraph(tabla.titulo(), FONT_TITULO));
            String emisor = usuarioEmisor == null || usuarioEmisor.isBlank() ? "desconocido" : usuarioEmisor.trim();
            String subtitulo = "Período: " + solicitud.desde() + " al " + solicitud.hasta()
                    + " · Emitido por " + emisor + " el "
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
            documento.add(new Paragraph(subtitulo, FONT_SUBTITULO));
            documento.add(new Paragraph(" ", FONT_CELDA));

            int columnas = Math.max(1, tabla.encabezados().size());
            PdfPTable tablaPdf = new PdfPTable(columnas);
            tablaPdf.setWidthPercentage(100);
            tablaPdf.setHeaderRows(1);
            for (String encabezado : tabla.encabezados()) {
                PdfPCell celda = new PdfPCell(new Phrase(encabezado == null ? "" : encabezado, FONT_HEADER));
                celda.setBackgroundColor(COLOR_HEADER);
                tablaPdf.addCell(celda);
            }
            for (List<String> fila : tabla.filas()) {
                for (int i = 0; i < columnas; i++) {
                    String valor = fila != null && i < fila.size() && fila.get(i) != null ? fila.get(i) : "";
                    tablaPdf.addCell(new Phrase(valor, FONT_CELDA));
                }
            }
            documento.add(tablaPdf);

            for (String lineaPie : tabla.pie()) {
                Paragraph pie = new Paragraph(lineaPie == null ? "" : lineaPie, FONT_PIE);
                pie.setAlignment(Element.ALIGN_LEFT);
                documento.add(pie);
            }
            documento.close();
            return salida.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar el PDF del informe: " + ex.getMessage(), ex);
        }
    }
}
