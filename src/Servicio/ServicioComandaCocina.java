package Servicio;

import Modelo.DetallePedido;
import Modelo.ComandaMarcha;
import Modelo.MovimientoComanda;
import com.itextpdf.text.*;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Servicio encargado de componer e imprimir de forma directa y silenciosa
 * la comanda de cocina en la tickera de 80 mm del restaurante.
 * No incluye precios ni información monetaria/fiscal; resalta cantidades,
 * nombres de platos y notas especiales de preparación.
 */
public final class ServicioComandaCocina {

    private static final Logger LOGGER = Logger.getLogger(ServicioComandaCocina.class.getName());
    private static final float ANCHO_80MM = 226.77f; // 80 mm en puntos tipográficos
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private ServicioComandaCocina() {
    }

    /**
     * Genera el documento PDF de la comanda de cocina optimizado para tickera térmica de 80 mm.
     */
    public static Path generarDocumentoComanda(
            int idPedido,
            String nombreSala,
            int numMesa,
            String nombreMesonero,
            List<DetallePedido> detalles,
            boolean esActualizacion) throws IOException {

        if (detalles == null || detalles.isEmpty()) {
            throw new IllegalArgumentException("No hay detalles de pedido para generar la comanda de cocina.");
        }
        List<MovimientoComanda> movimientos = detalles.stream()
                .map(det -> MovimientoComanda.desde(MovimientoComanda.Accion.PREPARAR, det, det.getCantidad()))
                .toList();
        ComandaMarcha.Tipo tipo = esActualizacion ? ComandaMarcha.Tipo.INCREMENTO : ComandaMarcha.Tipo.INICIAL;
        return generarDocumentoComanda(new ComandaMarcha(0, idPedido, esActualizacion ? 2 : 1, tipo, movimientos),
                nombreSala, numMesa, nombreMesonero);
    }

    /** Genera un ticket fiel a una marcha persistida, incluyendo las acciones de ajuste. */
    public static Path generarDocumentoComanda(
            ComandaMarcha marcha, String nombreSala, int numMesa, String nombreMesonero) throws IOException {
        return generarDocumentoComanda(marcha, nombreSala, numMesa, nombreMesonero, List.of(), null);
    }

    /** Genera un ticket fiel a una marcha persistida, incluyendo mesas anexas y alias de grupo opcionales. */
    public static Path generarDocumentoComanda(
            ComandaMarcha marcha, String nombreSala, int numMesa, String nombreMesonero,
            List<String> codigosAnexas, String aliasGrupo) throws IOException {

        if (marcha == null || marcha.movimientos().isEmpty() || marcha.tipo() == ComandaMarcha.Tipo.BASE_LEGADA) {
            throw new IllegalArgumentException("No hay detalles de pedido para generar la comanda de cocina.");
        }

        Path dirSalida = Paths.get("tickets", "comandas");
        Files.createDirectories(dirSalida);

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path archivoPdf = dirSalida.resolve("comanda-" + marcha.idPedido() + "_m" + marcha.secuencia() + "_" + timestamp + ".pdf");

        // Calcular altura estimada del ticket
        int totalLineas = marcha.movimientos().size();
        int totalComentarios = 0;
        int totalVariantes = 0;
        int totalPreparar = 0;
        int totalRetirar = 0;
        for (MovimientoComanda d : marcha.movimientos()) {
            if (d.accion() == MovimientoComanda.Accion.PREPARAR) totalPreparar += d.cantidad();
            else totalRetirar += d.cantidad();
            if (d.comentario() != null && !d.comentario().trim().isEmpty()) {
                totalComentarios++;
            }
            if (!d.variantesImprimibles().isBlank()) {
                totalVariantes++;
            }
        }

        float alto = 155f + (totalLineas * 18f) + (totalComentarios * 14f) + (totalVariantes * 14f);
        alto = Math.max(alto, 190f);

        Rectangle tamanoTicket = new Rectangle(ANCHO_80MM, alto);
        Document doc = new Document(tamanoTicket, 8f, 8f, 10f, 12f);

        try (OutputStream os = Files.newOutputStream(archivoPdf)) {
            PdfWriter.getInstance(doc, os);
            doc.open();

            Font fTitulo = new Font(Font.FontFamily.HELVETICA, 12, Font.BOLD);
            Font fSubtitulo = new Font(Font.FontFamily.HELVETICA, 10, Font.BOLD);
            Font fEncabezadoMesa = new Font(Font.FontFamily.HELVETICA, 13, Font.BOLD);
            Font fTexto = new Font(Font.FontFamily.HELVETICA, 8, Font.NORMAL);
            Font fTextoBold = new Font(Font.FontFamily.HELVETICA, 8, Font.BOLD);
            Font fItemCant = new Font(Font.FontFamily.HELVETICA, 8, Font.BOLD);
            Font fItemDesc = new Font(Font.FontFamily.HELVETICA, 9, Font.BOLD);
            Font fNota = new Font(Font.FontFamily.HELVETICA, 8, Font.BOLD | Font.ITALIC);

            // 1. Título principal
            String titulo = switch (marcha.tipo()) {
                case INICIAL -> "=== COMANDA DE COCINA ===";
                case INCREMENTO -> "=== COMANDA PARCIAL ===";
                case AJUSTE -> "=== AJUSTE DE COMANDA ===";
                case BASE_LEGADA -> throw new IllegalArgumentException("Una marcha de respaldo no se imprime.");
            };
            Paragraph pTit = new Paragraph(titulo, fTitulo);
            pTit.setAlignment(Element.ALIGN_CENTER);
            doc.add(pTit);

            // 2. Identificación destacada de la Mesa y Sala
            String mesaTexto;
            if (numMesa <= 0) {
                mesaTexto = "PEDIDO RÁPIDO / PARA LLEVAR";
            } else {
                String baseMesa = ServicioMesa.formatearMesaConAnexas(String.valueOf(numMesa), codigosAnexas, false);
                mesaTexto = "MESA: " + baseMesa + (nombreSala != null && !nombreSala.isBlank() ? " (" + nombreSala.toUpperCase() + ")" : "");
            }
            Paragraph pMesa = new Paragraph(mesaTexto, fEncabezadoMesa);
            pMesa.setAlignment(Element.ALIGN_CENTER);
            pMesa.setSpacingBefore(3f);
            pMesa.setSpacingAfter(4f);
            doc.add(pMesa);

            if (aliasGrupo != null && !aliasGrupo.isBlank()) {
                String aliasSeguro = com.restaurante.shared.catalogo.AliasMesaSanitizador.transliterarEscPos(aliasGrupo);
                if (!aliasSeguro.isEmpty()) {
                    Paragraph pAlias = new Paragraph("Grupo: " + aliasSeguro, fSubtitulo);
                    pAlias.setAlignment(Element.ALIGN_CENTER);
                    pAlias.setSpacingAfter(2f);
                    doc.add(pAlias);
                }
            }

            // 3. Metadatos del pedido (ID, fecha/hora, mesonero)
            doc.add(new Paragraph("Pedido: #" + marcha.idPedido() + "    Marcha: #" + marcha.secuencia()
                    + "    Hora: " + LocalDateTime.now().format(FORMATO_FECHA), fTexto));
            String mesoneroTexto = (nombreMesonero != null && !nombreMesonero.isBlank()) ? nombreMesonero : "N/D";
            doc.add(new Paragraph("Mesonero/Atiende: " + mesoneroTexto, fTextoBold));

            // Separador (solo el de cierre, antes de los totales)
            Paragraph sep = new Paragraph("----------------------------------------------------------------", fTexto);
            sep.setSpacingBefore(2f);
            sep.setSpacingAfter(2f);

            // 4. Cabecera de ítems
            // Reservar ancho suficiente para "PREPARAR [cantidad]" sin salir del papel de 80 mm.
            PdfPTable tablaItems = new PdfPTable(new float[]{75f, 135f});
            tablaItems.setWidthPercentage(100);

            PdfPCell cCantTit = new PdfPCell(new Phrase("ACCIÓN / CANT.", fTextoBold));
            cCantTit.setBorder(Rectangle.NO_BORDER);
            cCantTit.setHorizontalAlignment(Element.ALIGN_CENTER);
            tablaItems.addCell(cCantTit);

            PdfPCell cDescTit = new PdfPCell(new Phrase("DESCRIPCIÓN / PLATO", fTextoBold));
            cDescTit.setBorder(Rectangle.NO_BORDER);
            tablaItems.addCell(cDescTit);

            // 5. Filas de platos y notas
            for (MovimientoComanda det : marcha.movimientos()) {
                String accion = det.accion() == MovimientoComanda.Accion.PREPARAR ? "PREPARAR" : "RETIRAR";
                PdfPCell cCant = new PdfPCell(new Phrase(accion + " [" + det.cantidad() + "]", fItemCant));
                cCant.setBorder(Rectangle.NO_BORDER);
                cCant.setHorizontalAlignment(Element.ALIGN_CENTER);
                cCant.setPaddingTop(1f);
                tablaItems.addCell(cCant);

                PdfPCell cDesc = new PdfPCell(new Phrase(det.nombre(), fItemDesc));
                cDesc.setBorder(Rectangle.NO_BORDER);
                cDesc.setPaddingTop(1f);
                tablaItems.addCell(cDesc);

                String variantesImp = det.variantesImprimibles();
                if (!variantesImp.isBlank()) {
                    PdfPCell cEspacioVar = new PdfPCell(new Phrase(""));
                    cEspacioVar.setBorder(Rectangle.NO_BORDER);
                    tablaItems.addCell(cEspacioVar);

                    PdfPCell cVariantes = new PdfPCell(new Phrase("(" + variantesImp + ")", fTextoBold));
                    cVariantes.setBorder(Rectangle.NO_BORDER);
                    tablaItems.addCell(cVariantes);
                }

                // Si tiene comentario de preparación, agregar fila con nota indentada
                if (det.comentario() != null && !det.comentario().trim().isEmpty()) {
                    PdfPCell cEspacio = new PdfPCell(new Phrase(""));
                    cEspacio.setBorder(Rectangle.NO_BORDER);
                    tablaItems.addCell(cEspacio);

                    PdfPCell cNota = new PdfPCell(new Phrase(">> NOTA: " + det.comentario().trim(), fNota));
                    cNota.setBorder(Rectangle.NO_BORDER);
                    cNota.setPaddingBottom(1f);
                    tablaItems.addCell(cNota);
                }
            }

            doc.add(tablaItems);

            // Separador de cierre
            doc.add(sep);

            // 6. Resumen de cantidades y pie
            Paragraph pTotales = new Paragraph("Preparar: " + totalPreparar + "   Retirar: " + totalRetirar, fSubtitulo);
            pTotales.setAlignment(Element.ALIGN_RIGHT);
            doc.add(pTotales);

            Paragraph pPie = new Paragraph("*** ENVIADO A COCINA ***", fTextoBold);
            pPie.setAlignment(Element.ALIGN_CENTER);
            pPie.setSpacingBefore(6f);
            doc.add(pPie);

            doc.close();
        } catch (DocumentException ex) {
            throw new IOException("Error generando PDF de comanda de cocina: " + ex.getMessage(), ex);
        }

        return archivoPdf;
    }

    /**
     * Despacha la impresión de la comanda de cocina en un hilo en segundo plano (asíncrono)
     * para no bloquear la interfaz gráfica ni retrasar la atención de la mesa.
     */
    public static void imprimirAsync(
            int idPedido,
            String nombreSala,
            int numMesa,
            String nombreMesonero,
            List<DetallePedido> detalles,
            boolean esActualizacion) {

        List<MovimientoComanda> movimientos = detalles == null ? List.of() : detalles.stream()
                .map(det -> MovimientoComanda.desde(MovimientoComanda.Accion.PREPARAR, det, det.getCantidad()))
                .toList();
        ComandaMarcha.Tipo tipo = esActualizacion ? ComandaMarcha.Tipo.INCREMENTO : ComandaMarcha.Tipo.INICIAL;
        imprimirAsync(new ComandaMarcha(0, idPedido, esActualizacion ? 2 : 1, tipo, movimientos),
                nombreSala, numMesa, nombreMesonero);
    }

    public static void imprimirAsync(ComandaMarcha marcha, String nombreSala, int numMesa, String nombreMesonero) {
        if (marcha == null || marcha.movimientos().isEmpty()) return;
        final boolean sesionRemota = infraestructura.impresion.SpoolerCocinaTcp.isSesionRemota();
        Thread.ofVirtual().name("Hilo-Impresion-Comanda-Cocina").start(() -> {
            boolean impresa = false;
            try {
                if (sesionRemota) {
                    try {
                        infraestructura.impresion.ColaComandasRemotasPendientes.registrar(
                                marcha, nombreSala, numMesa, nombreMesonero);
                    } catch (RuntimeException ex) {
                        LOGGER.log(Level.WARNING, "No se pudo registrar la comanda remota pendiente del pedido #"
                                + marcha.idPedido() + ": " + ex.getMessage(), ex);
                    }
                }
                // 1. Intentar despacho mediante Spooler Bidireccional TCP RAW (Puerto 9100)
                infraestructura.impresion.SpoolerCocinaTcp.ResultadoDespacho res =
                        infraestructura.impresion.SpoolerCocinaTcp.despacharComanda(marcha, nombreSala, numMesa, nombreMesonero);

                if (res.modo() == infraestructura.impresion.SpoolerCocinaTcp.ModoResultado.NO_CONFIGURADA) {
                    // 2. Si no hay IP de cocina configurada, usar el flujo tradicional de driver de sistema
                    Path archivoComanda = generarDocumentoComanda(marcha, nombreSala, numMesa, nombreMesonero);
                    boolean exito = ServicioImpresionTicket.procesarSalida(archivoComanda);
                    impresa = exito;
                    if (exito) {
                        LOGGER.info(() -> "Comanda de cocina para pedido #" + marcha.idPedido()
                                + ", marcha #" + marcha.secuencia() + " impresa exitosamente en tickera local.");
                    } else {
                        LOGGER.warning(() -> "Comanda de cocina para pedido #" + marcha.idPedido()
                                + ", marcha #" + marcha.secuencia() + " despachada a visor alternativo.");
                    }
                } else if (res.modo() == infraestructura.impresion.SpoolerCocinaTcp.ModoResultado.EXITO_TCP_DIRECTO) {
                    impresa = true;
                    LOGGER.info(() -> "Comanda de cocina #" + marcha.idPedido() + " enviada por socket TCP RAW exitosamente.");
                } else if (res.modo() == infraestructura.impresion.SpoolerCocinaTcp.ModoResultado.FAILOVER_BARRA) {
                    impresa = true;
                    LOGGER.warning(() -> "Comanda de cocina #" + marcha.idPedido() + " redirigida a impresora de barra (FAILOVER).");
                } else if (res.modo() == infraestructura.impresion.SpoolerCocinaTcp.ModoResultado.ENCOLADO_DISCO) {
                    // El spooler ya dejó la comanda en su cola TCP durable; se considera atendida.
                    impresa = true;
                }
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "No se pudo procesar la comanda de cocina del pedido #"
                        + marcha.idPedido() + ", marcha #" + marcha.secuencia() + ": " + ex.getMessage(), ex);
            } finally {
                if (sesionRemota && impresa) {
                    infraestructura.impresion.ColaComandasRemotasPendientes.marcarImpresa(marcha);
                }
            }
        });
    }

    /** Resuelve los destinos de cocina/barra que deben recibir aviso de cambio de mesa. */
    public static List<String> resolverDestinosAvisoCambioMesa(
            com.restaurante.shared.dto.ResultadoCambiarMesaDto resultado) {
        if (resultado == null || !resultado.tieneComandasEnviadas()) {
            return List.of();
        }
        List<String> destinos = resultado.destinosCocinaAfectados();
        if (destinos == null || destinos.isEmpty()) {
            return List.of("COCINA");
        }
        return destinos.stream()
                .filter(d -> d != null && !d.isBlank())
                .map(d -> d.trim().toUpperCase(java.util.Locale.ROOT))
                .distinct()
                .toList();
    }

    /** Construye el texto estructurado del ticket corto de aviso de cambio de mesa. */
    public static String formatearAvisoCambioMesa(
            com.restaurante.shared.dto.ResultadoCambiarMesaDto resultado,
            String destino,
            String actor,
            LocalDateTime fechaHora) {
        if (resultado == null) {
            throw new IllegalArgumentException("El resultado del cambio de mesa es obligatorio.");
        }
        String dest = (destino != null && !destino.isBlank()) ? destino.trim().toUpperCase(java.util.Locale.ROOT) : "COCINA";
        String salaOrig = !resultado.nombreSalaOrigen().isBlank() ? resultado.nombreSalaOrigen() : ("Sala " + resultado.idSalaOrigen());
        String salaDest = !resultado.nombreSalaDestino().isBlank() ? resultado.nombreSalaDestino() : ("Sala " + resultado.idSalaDestino());
        String mesonero = !resultado.nombreMesonero().isBlank() ? resultado.nombreMesonero() : "No asignado";
        String operador = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        String fecha = (fechaHora != null ? fechaHora : LocalDateTime.now()).format(FORMATO_FECHA);

        StringBuilder sb = new StringBuilder();
        sb.append("*** CAMBIO DE MESA ***\n");
        sb.append("DESTINO: ").append(dest).append('\n');
        sb.append("------------------------------\n");
        sb.append("DE: ").append(salaOrig).append(" - Mesa ").append(resultado.numeroMesaOrigen()).append('\n');
        sb.append("A:  ").append(salaDest).append(" - Mesa ").append(resultado.numeroMesaDestino()).append('\n');
        sb.append("------------------------------\n");
        sb.append("Pedido #").append(resultado.idPedido()).append(" | Mesonero: ").append(mesonero).append('\n');
        sb.append("Por: ").append(operador).append(" | ").append(fecha).append('\n');
        if (!resultado.motivo().isBlank()) {
            sb.append("Motivo: ").append(resultado.motivo()).append('\n');
        }
        return sb.toString();
    }

    /** Genera el PDF térmico de 80 mm para el aviso corto de cambio de mesa. */
    public static Path generarDocumentoAvisoCambioMesa(
            com.restaurante.shared.dto.ResultadoCambiarMesaDto resultado,
            String destino,
            String actor,
            LocalDateTime fechaHora) throws IOException {
        String texto = formatearAvisoCambioMesa(resultado, destino, actor, fechaHora);
        Path dirSalida = Paths.get("tickets", "comandas");
        Files.createDirectories(dirSalida);
        String destSlug = (destino != null && !destino.isBlank())
                ? destino.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                : "cocina";
        String timestamp = (fechaHora != null ? fechaHora : LocalDateTime.now())
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path archivoPdf = dirSalida.resolve("aviso_cambio_mesa-" + resultado.idPedido()
                + "_" + destSlug + "_" + timestamp + ".pdf");

        Rectangle tamanoTicket = new Rectangle(ANCHO_80MM, 190f);
        Document doc = new Document(tamanoTicket, 8f, 8f, 10f, 12f);
        try (OutputStream os = Files.newOutputStream(archivoPdf)) {
            PdfWriter.getInstance(doc, os);
            doc.open();
            Font fTitulo = new Font(Font.FontFamily.HELVETICA, 11, Font.BOLD);
            Font fTexto = new Font(Font.FontFamily.COURIER, 8.5f, Font.NORMAL);
            String[] lineas = texto.split("\n");
            for (int i = 0; i < lineas.length; i++) {
                Paragraph p = new Paragraph(lineas[i], i == 0 ? fTitulo : fTexto);
                if (i == 0) {
                    p.setAlignment(Element.ALIGN_CENTER);
                    p.setSpacingAfter(4f);
                }
                doc.add(p);
            }
            doc.close();
        } catch (DocumentException ex) {
            throw new IOException("Error generando PDF de aviso de cambio de mesa: " + ex.getMessage(), ex);
        }
        return archivoPdf;
    }

    /** Imprime de forma asíncrona el aviso corto de cambio de mesa a los destinos de cocina/barra afectados. */
    public static void imprimirAvisoCambioMesaAsync(
            com.restaurante.shared.dto.ResultadoCambiarMesaDto resultado,
            String actor,
            java.util.function.Consumer<String> onError) {
        imprimirAvisoCambioMesaAsync(resultado, actor, (destino, texto) -> {
            try {
                Path pdf = generarDocumentoAvisoCambioMesa(resultado, destino, actor, LocalDateTime.now());
                boolean ok = ServicioImpresionTicket.procesarSalida(pdf);
                if (ok) {
                    LOGGER.info(() -> "Aviso de cambio de mesa #" + resultado.idPedido()
                            + " enviado a " + destino + ".");
                } else {
                    LOGGER.warning(() -> "Aviso de cambio de mesa #" + resultado.idPedido()
                            + " (" + destino + ") despachado a visor alternativo.");
                }
            } catch (Exception ex) {
                throw new IllegalStateException("No se pudo imprimir aviso para " + destino + ": " + ex.getMessage(), ex);
            }
        }, onError);
    }

    /** Sobrecarga con despachador inyectable para pruebas deterministas fuera de impresoras físicas. */
    public static void imprimirAvisoCambioMesaAsync(
            com.restaurante.shared.dto.ResultadoCambiarMesaDto resultado,
            String actor,
            java.util.function.BiConsumer<String, String> despachador,
            java.util.function.Consumer<String> onError) {
        List<String> destinos = resolverDestinosAvisoCambioMesa(resultado);
        if (destinos.isEmpty() || despachador == null) {
            return;
        }
        LocalDateTime ahora = LocalDateTime.now();
        Thread.ofVirtual().name("Hilo-Aviso-Cambio-Mesa").start(() -> {
            for (String destino : destinos) {
                try {
                    String texto = formatearAvisoCambioMesa(resultado, destino, actor, ahora);
                    despachador.accept(destino, texto);
                } catch (Exception ex) {
                    LOGGER.log(Level.WARNING, "Fallo al imprimir aviso de cambio de mesa #"
                            + resultado.idPedido() + " (" + destino + "): " + ex.getMessage(), ex);
                    if (onError != null) {
                        onError.accept(ex.getMessage() != null ? ex.getMessage() : "Error al imprimir aviso.");
                    }
                }
            }
        });
    }

    /** Resuelve los destinos de cocina/barra que deben recibir aviso de fusión de mesas. */
    public static List<String> resolverDestinosAvisoFusionMesas(
            com.restaurante.shared.dto.ResultadoUnirMesasDto resultado) {
        if (resultado == null || !resultado.tieneComandasEnviadas()) {
            return List.of();
        }
        List<String> destinos = resultado.destinosCocinaAfectados();
        if (destinos == null || destinos.isEmpty()) {
            return List.of("COCINA");
        }
        return destinos.stream()
                .filter(d -> d != null && !d.isBlank())
                .map(d -> d.trim().toUpperCase(java.util.Locale.ROOT))
                .distinct()
                .toList();
    }

    /** Construye el texto del ticket corto de aviso de fusión de mesas. */
    public static String formatearAvisoFusionMesas(
            com.restaurante.shared.dto.ResultadoUnirMesasDto resultado,
            String destino,
            String actor,
            LocalDateTime fechaHora) {
        if (resultado == null) {
            throw new IllegalArgumentException("El resultado de fusión de mesas es obligatorio.");
        }
        String dest = (destino != null && !destino.isBlank()) ? destino.trim().toUpperCase(java.util.Locale.ROOT) : "COCINA";
        String salaOrig = !resultado.nombreSalaOrigen().isBlank() ? resultado.nombreSalaOrigen() : ("Sala " + resultado.idSalaOrigen());
        String salaDest = !resultado.nombreSalaDestino().isBlank() ? resultado.nombreSalaDestino() : ("Sala " + resultado.idSalaDestino());
        String mesonero = !resultado.nombreMesoneroDestino().isBlank() ? resultado.nombreMesoneroDestino() : "No asignado";
        String operador = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        String fecha = (fechaHora != null ? fechaHora : LocalDateTime.now()).format(FORMATO_FECHA);

        StringBuilder sb = new StringBuilder();
        sb.append("*** FUSIÓN DE MESAS ***\n");
        sb.append("DESTINO: ").append(dest).append('\n');
        sb.append("------------------------------\n");
        sb.append("ABSORBIDA: ").append(salaOrig).append(" - Mesa ").append(resultado.numeroMesaOrigen())
                .append(" (Pedido #").append(resultado.idPedidoOrigen()).append(")\n");
        sb.append("SE UNE A:  ").append(salaDest).append(" - Mesa ").append(resultado.numeroMesaDestino())
                .append(" (Pedido #").append(resultado.idPedidoDestino()).append(")\n");
        sb.append("------------------------------\n");
        sb.append("Ítems sumados: ").append(resultado.itemsTransferidos())
                .append(" | Mesonero: ").append(mesonero).append('\n');
        sb.append("Por: ").append(operador).append(" | ").append(fecha).append('\n');
        if (!resultado.motivo().isBlank()) {
            sb.append("Motivo: ").append(resultado.motivo()).append('\n');
        }
        return sb.toString();
    }

    /** Genera el PDF térmico de 80 mm para el aviso corto de fusión de mesas. */
    public static Path generarDocumentoAvisoFusionMesas(
            com.restaurante.shared.dto.ResultadoUnirMesasDto resultado,
            String destino,
            String actor,
            LocalDateTime fechaHora) throws IOException {
        String texto = formatearAvisoFusionMesas(resultado, destino, actor, fechaHora);
        Path dirSalida = Paths.get("tickets", "comandas");
        Files.createDirectories(dirSalida);
        String destSlug = (destino != null && !destino.isBlank())
                ? destino.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                : "cocina";
        String timestamp = (fechaHora != null ? fechaHora : LocalDateTime.now())
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path archivoPdf = dirSalida.resolve("aviso_fusion_mesas-" + resultado.idPedidoDestino()
                + "_" + destSlug + "_" + timestamp + ".pdf");

        Rectangle tamanoTicket = new Rectangle(ANCHO_80MM, 200f);
        Document doc = new Document(tamanoTicket, 8f, 8f, 10f, 12f);
        try (OutputStream os = Files.newOutputStream(archivoPdf)) {
            PdfWriter.getInstance(doc, os);
            doc.open();
            Font fTitulo = new Font(Font.FontFamily.HELVETICA, 11, Font.BOLD);
            Font fTexto = new Font(Font.FontFamily.COURIER, 8.5f, Font.NORMAL);
            String[] lineas = texto.split("\n");
            for (int i = 0; i < lineas.length; i++) {
                Paragraph p = new Paragraph(lineas[i], i == 0 ? fTitulo : fTexto);
                if (i == 0) {
                    p.setAlignment(Element.ALIGN_CENTER);
                    p.setSpacingAfter(4f);
                }
                doc.add(p);
            }
            doc.close();
        } catch (DocumentException ex) {
            throw new IOException("Error generando PDF de aviso de fusión de mesas: " + ex.getMessage(), ex);
        }
        return archivoPdf;
    }

    /** Imprime de forma asíncrona el aviso corto de fusión de mesas a los destinos de cocina/barra afectados. */
    public static void imprimirAvisoFusionMesasAsync(
            com.restaurante.shared.dto.ResultadoUnirMesasDto resultado,
            String actor,
            java.util.function.Consumer<String> onError) {
        imprimirAvisoFusionMesasAsync(resultado, actor, (destino, texto) -> {
            try {
                Path pdf = generarDocumentoAvisoFusionMesas(resultado, destino, actor, LocalDateTime.now());
                ServicioImpresionTicket.procesarSalida(pdf);
            } catch (Exception ex) {
                throw new IllegalStateException("No se pudo imprimir aviso de fusión para " + destino + ": " + ex.getMessage(), ex);
            }
        }, onError);
    }

    /** Sobrecarga con despachador inyectable para pruebas deterministas. */
    public static void imprimirAvisoFusionMesasAsync(
            com.restaurante.shared.dto.ResultadoUnirMesasDto resultado,
            String actor,
            java.util.function.BiConsumer<String, String> despachador,
            java.util.function.Consumer<String> onError) {
        List<String> destinos = resolverDestinosAvisoFusionMesas(resultado);
        if (destinos.isEmpty() || despachador == null) {
            return;
        }
        LocalDateTime ahora = LocalDateTime.now();
        Thread.ofVirtual().name("Hilo-Aviso-Fusion-Mesas").start(() -> {
            for (String destino : destinos) {
                try {
                    String texto = formatearAvisoFusionMesas(resultado, destino, actor, ahora);
                    despachador.accept(destino, texto);
                } catch (Exception ex) {
                    LOGGER.log(Level.WARNING, "Fallo al imprimir aviso de fusión #"
                            + resultado.idPedidoDestino() + " (" + destino + "): " + ex.getMessage(), ex);
                    if (onError != null) {
                        onError.accept(ex.getMessage() != null ? ex.getMessage() : "Error al imprimir aviso.");
                    }
                }
            }
        });
    }

    /** Resuelve los destinos de cocina/barra para aviso de transferencia de ítems. */
    public static List<String> resolverDestinosAvisoTransferenciaItems(
            com.restaurante.shared.dto.ResultadoTransferirItemsDto resultado) {
        if (resultado == null || !resultado.tieneComandasEnviadas()) {
            return List.of();
        }
        List<String> destinos = resultado.destinosCocinaAfectados();
        if (destinos == null || destinos.isEmpty()) {
            return List.of("COCINA");
        }
        return destinos.stream()
                .filter(d -> d != null && !d.isBlank())
                .map(d -> d.trim().toUpperCase(java.util.Locale.ROOT))
                .distinct()
                .toList();
    }

    /** Construye el texto del ticket corto de aviso de transferencia de ítems. */
    public static String formatearAvisoTransferenciaItems(
            com.restaurante.shared.dto.ResultadoTransferirItemsDto resultado,
            String destino,
            String actor,
            LocalDateTime fechaHora) {
        if (resultado == null) {
            throw new IllegalArgumentException("El resultado de transferencia es obligatorio.");
        }
        String dest = (destino != null && !destino.isBlank()) ? destino.trim().toUpperCase(java.util.Locale.ROOT) : "COCINA";
        String salaOrig = !resultado.nombreSalaOrigen().isBlank() ? resultado.nombreSalaOrigen() : ("Sala " + resultado.idSalaOrigen());
        String salaDest = !resultado.nombreSalaDestino().isBlank() ? resultado.nombreSalaDestino() : ("Sala " + resultado.idSalaDestino());
        String operador = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        String fecha = (fechaHora != null ? fechaHora : LocalDateTime.now()).format(FORMATO_FECHA);

        StringBuilder sb = new StringBuilder();
        sb.append("*** TRANSFERENCIA DE ÍTEMS ***\n");
        sb.append("DESTINO: ").append(dest).append('\n');
        sb.append("------------------------------\n");
        sb.append("DE: ").append(salaOrig).append(" - Mesa ").append(resultado.numeroMesaOrigen())
                .append(" (Pedido #").append(resultado.idPedidoOrigen()).append(")\n");
        sb.append("A:  ").append(salaDest).append(" - Mesa ").append(resultado.numeroMesaDestino())
                .append(" (Pedido #").append(resultado.idPedidoDestino()).append(")\n");
        sb.append("------------------------------\n");
        for (var it : resultado.itemsTransferidos()) {
            sb.append("  ").append(it.cantidad()).append("x ").append(it.nombre()).append('\n');
            if (!it.variantes().isBlank()) sb.append("     [").append(it.variantes()).append("]\n");
            if (!it.comentario().isBlank()) sb.append("     Nota: ").append(it.comentario()).append('\n');
        }
        sb.append("------------------------------\n");
        sb.append("Por: ").append(operador).append(" | ").append(fecha).append('\n');
        if (!resultado.motivo().isBlank()) {
            sb.append("Motivo: ").append(resultado.motivo()).append('\n');
        }
        return sb.toString();
    }

    /** Genera el PDF térmico de 80 mm para el aviso corto de transferencia de ítems. */
    public static Path generarDocumentoAvisoTransferenciaItems(
            com.restaurante.shared.dto.ResultadoTransferirItemsDto resultado,
            String destino,
            String actor,
            LocalDateTime fechaHora) throws IOException {
        String texto = formatearAvisoTransferenciaItems(resultado, destino, actor, fechaHora);
        Path dirSalida = Paths.get("tickets", "comandas");
        Files.createDirectories(dirSalida);
        String destSlug = (destino != null && !destino.isBlank())
                ? destino.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                : "cocina";
        String timestamp = (fechaHora != null ? fechaHora : LocalDateTime.now())
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path archivoPdf = dirSalida.resolve("aviso_transferencia_items-" + resultado.idPedidoDestino()
                + "_" + destSlug + "_" + timestamp + ".pdf");

        String[] lineas = texto.split("\n");
        float alto = Math.max(190f, 90f + lineas.length * 13f);
        Rectangle tamanoTicket = new Rectangle(ANCHO_80MM, alto);
        Document doc = new Document(tamanoTicket, 8f, 8f, 10f, 12f);
        try (OutputStream os = Files.newOutputStream(archivoPdf)) {
            PdfWriter.getInstance(doc, os);
            doc.open();
            Font fTitulo = new Font(Font.FontFamily.HELVETICA, 11, Font.BOLD);
            Font fTexto = new Font(Font.FontFamily.COURIER, 8.5f, Font.NORMAL);
            for (int i = 0; i < lineas.length; i++) {
                Paragraph p = new Paragraph(lineas[i], i == 0 ? fTitulo : fTexto);
                if (i == 0) {
                    p.setAlignment(Element.ALIGN_CENTER);
                    p.setSpacingAfter(4f);
                }
                doc.add(p);
            }
            doc.close();
        } catch (DocumentException ex) {
            throw new IOException("Error generando PDF de aviso de transferencia: " + ex.getMessage(), ex);
        }
        return archivoPdf;
    }

    /** Imprime de forma asíncrona el aviso corto de transferencia de ítems a cocina/barra. */
    public static void imprimirAvisoTransferenciaItemsAsync(
            com.restaurante.shared.dto.ResultadoTransferirItemsDto resultado,
            String actor,
            java.util.function.Consumer<String> onError) {
        imprimirAvisoTransferenciaItemsAsync(resultado, actor, (destino, texto) -> {
            try {
                Path pdf = generarDocumentoAvisoTransferenciaItems(resultado, destino, actor, LocalDateTime.now());
                ServicioImpresionTicket.procesarSalida(pdf);
            } catch (Exception ex) {
                throw new IllegalStateException("No se pudo imprimir aviso de transferencia para " + destino + ": " + ex.getMessage(), ex);
            }
        }, onError);
    }

    /** Sobrecarga con despachador inyectable para pruebas deterministas. */
    public static void imprimirAvisoTransferenciaItemsAsync(
            com.restaurante.shared.dto.ResultadoTransferirItemsDto resultado,
            String actor,
            java.util.function.BiConsumer<String, String> despachador,
            java.util.function.Consumer<String> onError) {
        List<String> destinos = resolverDestinosAvisoTransferenciaItems(resultado);
        if (destinos.isEmpty() || despachador == null) {
            return;
        }
        LocalDateTime ahora = LocalDateTime.now();
        Thread.ofVirtual().name("Hilo-Aviso-Transferencia-Items").start(() -> {
            for (String destino : destinos) {
                try {
                    String texto = formatearAvisoTransferenciaItems(resultado, destino, actor, ahora);
                    despachador.accept(destino, texto);
                } catch (Exception ex) {
                    LOGGER.log(Level.WARNING, "Fallo al imprimir aviso de transferencia #"
                            + resultado.idPedidoDestino() + " (" + destino + "): " + ex.getMessage(), ex);
                    if (onError != null) {
                        onError.accept(ex.getMessage() != null ? ex.getMessage() : "Error al imprimir aviso.");
                    }
                }
            }
        });
    }
}
