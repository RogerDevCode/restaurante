package Servicio;

import Modelo.Config;
import Modelo.ErrorAplicacionException;
import Modelo.EstadisticasDashboard;
import Modelo.EstadisticasDashboard.ItemEstadistica;
import Modelo.Platos;
import com.itextpdf.text.BaseColor;
import com.itextpdf.text.Document;
import com.itextpdf.text.DocumentException;
import com.itextpdf.text.Element;
import com.itextpdf.text.Font;
import com.itextpdf.text.PageSize;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;
import com.restaurante.shared.config.LectorArchivoEnv;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.ItemVentaProductoDto;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * Generador unificado de reportes PDF operativos:
 * inventario, catálogo general de platos e informe gerencial del dashboard.
 */
public final class GeneradorPdfReportesOperativos {

    private static final BaseColor COLOR_PRIMARIO = new BaseColor(30, 41, 59);
    private static final BaseColor COLOR_ACENTO = new BaseColor(15, 118, 110);
    private static final BaseColor COLOR_ZEBRA = new BaseColor(241, 245, 249);
    private static final BaseColor COLOR_FONDO_KPI = new BaseColor(248, 250, 252);
    private static final BaseColor COLOR_BORDE = new BaseColor(226, 232, 240);
    private static final BaseColor COLOR_ALERTA = new BaseColor(180, 83, 9);
    private static final BaseColor COLOR_PELIGRO = new BaseColor(185, 28, 28);

    private static final Font FONT_TITULO = new Font(Font.FontFamily.HELVETICA, 14f, Font.BOLD, COLOR_PRIMARIO);
    private static final Font FONT_SECCION = new Font(Font.FontFamily.HELVETICA, 10.5f, Font.BOLD, COLOR_PRIMARIO);
    private static final Font FONT_EMPRESA = new Font(Font.FontFamily.HELVETICA, 10.5f, Font.BOLD, COLOR_ACENTO);
    private static final Font FONT_SUB = new Font(Font.FontFamily.HELVETICA, 8.5f, Font.NORMAL, BaseColor.DARK_GRAY);
    private static final Font FONT_TH = new Font(Font.FontFamily.HELVETICA, 8f, Font.BOLD, BaseColor.WHITE);
    private static final Font FONT_TD = new Font(Font.FontFamily.HELVETICA, 8f, Font.NORMAL, BaseColor.BLACK);
    private static final Font FONT_TD_BOLD = new Font(Font.FontFamily.HELVETICA, 8f, Font.BOLD, BaseColor.BLACK);
    private static final Font FONT_KPI_VAL = new Font(Font.FontFamily.HELVETICA, 11f, Font.BOLD, COLOR_PRIMARIO);
    private static final Font FONT_KPI_LBL = new Font(Font.FontFamily.HELVETICA, 7.5f, Font.BOLD, BaseColor.DARK_GRAY);
    private static final Font FONT_PIE = new Font(Font.FontFamily.HELVETICA, 7.5f, Font.ITALIC, BaseColor.GRAY);

    private final Path directorioSalida;

    public GeneradorPdfReportesOperativos() {
        this(LectorArchivoEnv.resolverDirectorioFacturasPorDefecto());
    }

    public GeneradorPdfReportesOperativos(Path directorioSalida) {
        if (directorioSalida == null) {
            throw ErrorAplicacionException.validacion("El directorio de salida es obligatorio.");
        }
        this.directorioSalida = directorioSalida;
    }

    public Path generarInventario(List<ItemInventarioDto> items, Config config, String usuarioEmisor) {
        List<ItemInventarioDto> lista = items != null ? items : List.of();
        Path salida = prepararArchivo("reporte_inventario");
        Document doc = new Document(PageSize.A4, 24f, 24f, 24f, 24f);
        try (OutputStream os = new FileOutputStream(salida.toFile())) {
            PdfWriter.getInstance(doc, os).setPdfVersion(PdfWriter.PDF_VERSION_1_7);
            doc.open();
            agregarCabecera(doc, "REPORTE DE INVENTARIO DE PRODUCTOS", config, usuarioEmisor);

            long bajos = lista.stream().filter(ItemInventarioDto::bajoMinimo).count();
            long negativos = lista.stream().filter(ItemInventarioDto::negativo).count();
            int totalEntradas = lista.stream().mapToInt(ItemInventarioDto::totalEntradas).sum();
            int unidades = lista.stream().mapToInt(ItemInventarioDto::stockActual).sum();
            int totalVendidos = lista.stream().mapToInt(ItemInventarioDto::totalVendido).sum();
            agregarKpis(doc, new String[][]{
                    {"PRODUCTOS", String.valueOf(lista.size())},
                    {"ENTRADAS", String.valueOf(totalEntradas)},
                    {"VENDIDAS", String.valueOf(totalVendidos)},
                    {"STOCK ACTUAL", String.valueOf(unidades)},
                    {"BAJO MÍNIMO", String.valueOf(bajos)},
                    {"NEGATIVOS", String.valueOf(negativos)}
            });

            PdfPTable tabla = new PdfPTable(new float[]{0.5f, 2.35f, 1.35f, 0.85f, 0.8f, 1.1f, 0.95f, 0.7f, 1.3f});
            tabla.setWidthPercentage(100);
            agregarEncabezados(tabla, "ID", "Producto", "Categoría", "Entradas", "Vendido", "Stock Actual", "Stock Mín.", "Pedir", "Estado");
            int totalSugeridoPedir = 0;
            for (int i = 0; i < lista.size(); i++) {
                ItemInventarioDto it = lista.get(i);
                BaseColor bg = (i % 2 == 1) ? COLOR_ZEBRA : BaseColor.WHITE;
                String estado = it.negativo() ? "NEGATIVO" : (it.bajoMinimo() ? "BAJO MÍNIMO" : "DISPONIBLE");
                Font fEstado = it.negativo()
                        ? new Font(Font.FontFamily.HELVETICA, 8f, Font.BOLD, COLOR_PELIGRO)
                        : (it.bajoMinimo() ? new Font(Font.FontFamily.HELVETICA, 8f, Font.BOLD, COLOR_ALERTA) : FONT_TD);
                int sugerido = it.stockActual() < it.stockMinimo() ? (it.stockMinimo() - it.stockActual()) : 0;
                totalSugeridoPedir += sugerido;
                tabla.addCell(celda(String.valueOf(it.idPlato()), FONT_TD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(it.nombre(), FONT_TD_BOLD, Element.ALIGN_LEFT, bg));
                tabla.addCell(celda(it.categoriaNombre(), FONT_TD, Element.ALIGN_LEFT, bg));
                tabla.addCell(celda(String.valueOf(it.totalEntradas()), FONT_TD_BOLD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(String.valueOf(it.totalVendido()), FONT_TD_BOLD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(String.valueOf(it.stockActual()), FONT_TD_BOLD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(String.valueOf(it.stockMinimo()), FONT_TD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(sugerido > 0 ? String.valueOf(sugerido) : "-", FONT_TD_BOLD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(estado, fEstado, Element.ALIGN_CENTER, bg));
            }
            if (lista.isEmpty()) {
                PdfPCell vacio = celda("No hay productos con control de stock habilitado.", FONT_SUB, Element.ALIGN_CENTER, BaseColor.WHITE);
                vacio.setColspan(9);
                tabla.addCell(vacio);
            } else {
                BaseColor bgTotal = new BaseColor(226, 232, 240);
                PdfPCell lblTotal = celda("TOTALES (" + lista.size() + " productos)", FONT_TD_BOLD, Element.ALIGN_LEFT, bgTotal);
                lblTotal.setColspan(3);
                tabla.addCell(lblTotal);
                tabla.addCell(celda(String.valueOf(totalEntradas), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda(String.valueOf(totalVendidos), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda(String.valueOf(unidades), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda("-", FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda(String.valueOf(totalSugeridoPedir), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda("Bajo mín: " + bajos, FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
            }
            doc.add(tabla);
            Paragraph nota = new Paragraph(
                    "* Entradas = stock inicial + movimientos ENTRADA. "
                            + "Las diferencias entre (Entradas - Vendido) y Stock Actual corresponden a mermas/ajustes o comandas pendientes de facturar.",
                    FONT_PIE);
            nota.setSpacingBefore(6f);
            doc.add(nota);
            agregarPie(doc);
            doc.close();
            return salida;
        } catch (Exception ex) {
            throw new ErrorAplicacionException("No se pudo generar el PDF de inventario: " + ex.getMessage(), ex);
        }
    }

    public Path generarCatalogoPlatos(List<Platos> platos, Config config, String usuarioEmisor) {
        List<Platos> lista = platos != null ? platos : List.of();
        Path salida = prepararArchivo("reporte_catalogo_platos");
        Document doc = new Document(PageSize.A4.rotate(), 22f, 22f, 22f, 22f);
        try (OutputStream os = new FileOutputStream(salida.toFile())) {
            PdfWriter.getInstance(doc, os).setPdfVersion(PdfWriter.PDF_VERSION_1_7);
            doc.open();
            agregarCabecera(doc, "CATÁLOGO GENERAL DE PLATOS Y PRODUCTOS", config, usuarioEmisor);

            long conStock = lista.stream().filter(Platos::isControlaStock).count();
            long conIva = lista.stream().filter(Platos::isAplicaIva).count();
            long exentos = lista.size() - conIva;
            agregarKpis(doc, new String[][]{
                    {"TOTAL PRODUCTOS", String.valueOf(lista.size())},
                    {"CON CONTROL DE STOCK", String.valueOf(conStock)},
                    {"GRAVADOS IVA", String.valueOf(conIva)},
                    {"EXENTOS", String.valueOf(exentos)}
            });

            PdfPTable tabla = new PdfPTable(new float[]{0.7f, 3.0f, 1.8f, 0.9f, 1.2f, 1.4f, 1.1f, 1.2f});
            tabla.setWidthPercentage(100);
            agregarEncabezados(tabla, "ID", "Nombre", "Categoría", "Moneda", "Precio USD", "Precio Bs.", "IVA", "Inventario");
            int totalStockControlado = 0;
            BigDecimal totalPrecioUsd = BigDecimal.ZERO;
            BigDecimal totalPrecioBs = BigDecimal.ZERO;
            for (int i = 0; i < lista.size(); i++) {
                Platos p = lista.get(i);
                BaseColor bg = (i % 2 == 1) ? COLOR_ZEBRA : BaseColor.WHITE;
                String cat = (p.getCategoriaNombre() != null && !p.getCategoriaNombre().isBlank()) ? p.getCategoriaNombre() : "Sin categoría";
                String moneda = (p.getMonedaBase() != null && !p.getMonedaBase().isBlank()) ? p.getMonedaBase() : "USD";
                BigDecimal precioUsd = p.getPrecioUsd() != null ? p.getPrecioUsd() : p.getPrecioDecimal();
                String usd = "$ " + fmt(precioUsd);
                String bs = p.getPrecioVes() != null ? "Bs. " + fmt(p.getPrecioVes()) : "-";
                if (precioUsd != null) {
                    totalPrecioUsd = totalPrecioUsd.add(precioUsd);
                }
                if (p.getPrecioVes() != null) {
                    totalPrecioBs = totalPrecioBs.add(p.getPrecioVes());
                }
                if (p.isControlaStock()) {
                    totalStockControlado += p.getStockActual();
                }
                String iva = !p.isAplicaIva() ? "Exento" : (Boolean.TRUE.equals(p.getPrecioIncluyeIva()) ? "Incluido" : "+ IVA");
                String inv = p.isControlaStock() ? "Stock: " + p.getStockActual() : "No controla";
                tabla.addCell(celda(String.valueOf(p.getId()), FONT_TD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(p.getNombre(), FONT_TD_BOLD, Element.ALIGN_LEFT, bg));
                tabla.addCell(celda(cat, FONT_TD, Element.ALIGN_LEFT, bg));
                tabla.addCell(celda(moneda, FONT_TD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(usd, FONT_TD, Element.ALIGN_RIGHT, bg));
                tabla.addCell(celda(bs, FONT_TD, Element.ALIGN_RIGHT, bg));
                tabla.addCell(celda(iva, FONT_TD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(inv, FONT_TD, Element.ALIGN_CENTER, bg));
            }
            if (lista.isEmpty()) {
                PdfPCell vacio = celda("No hay productos registrados en el catálogo.", FONT_SUB, Element.ALIGN_CENTER, BaseColor.WHITE);
                vacio.setColspan(8);
                tabla.addCell(vacio);
            } else {
                BaseColor bgTotal = new BaseColor(226, 232, 240);
                PdfPCell lblTotal = celda("TOTALES (" + lista.size() + " productos)", FONT_TD_BOLD, Element.ALIGN_LEFT, bgTotal);
                lblTotal.setColspan(4);
                tabla.addCell(lblTotal);
                tabla.addCell(celda("$ " + fmt(totalPrecioUsd), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
                tabla.addCell(celda("Bs. " + fmt(totalPrecioBs), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
                tabla.addCell(celda(conIva + " grav. / " + exentos + " ex.", FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda(conStock + " ctrl / " + totalStockControlado + " uds", FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
            }
            doc.add(tabla);
            agregarPie(doc);
            doc.close();
            return salida;
        } catch (Exception ex) {
            throw new ErrorAplicacionException("No se pudo generar el PDF del catálogo de platos: " + ex.getMessage(), ex);
        }
    }

    public Path generarVentasPorProducto(
            List<ItemVentaProductoDto> items,
            String etiquetaPeriodo,
            java.time.LocalDate desde,
            java.time.LocalDate hasta,
            boolean soloControlStock,
            Config config,
            String usuarioEmisor) {
        List<ItemVentaProductoDto> lista = items != null ? items : List.of();
        Path salida = prepararArchivo("reporte_ventas_productos");
        Document doc = new Document(PageSize.A4, 24f, 24f, 24f, 24f);
        try (OutputStream os = new FileOutputStream(salida.toFile())) {
            PdfWriter.getInstance(doc, os).setPdfVersion(PdfWriter.PDF_VERSION_1_7);
            doc.open();
            agregarCabecera(doc, "VENTAS CONSOLIDADAS POR PRODUCTO", config, usuarioEmisor);

            String rangoTxt = (desde != null && hasta != null) ? (desde + " al " + hasta) : "-";
            String filtroTxt = soloControlStock ? "Solo productos con control de stock" : "Todos los productos vendidos";
            Paragraph pFiltro = new Paragraph(
                    "Período: " + (etiquetaPeriodo != null && !etiquetaPeriodo.isBlank() ? etiquetaPeriodo : rangoTxt)
                            + " (" + rangoTxt + ")   |   " + filtroTxt,
                    FONT_SUB);
            pFiltro.setSpacingAfter(8f);
            doc.add(pFiltro);

            int totalUnidades = lista.stream().mapToInt(ItemVentaProductoDto::cantidad).sum();
            BigDecimal totalUsd = lista.stream()
                    .map(ItemVentaProductoDto::totalUsd)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalBs = lista.stream()
                    .map(ItemVentaProductoDto::totalBs)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            agregarKpis(doc, new String[][]{
                    {"PRODUCTOS VENDIDOS", String.valueOf(lista.size())},
                    {"UNIDADES TOTALES", String.valueOf(totalUnidades)},
                    {"TOTAL USD", "$ " + fmt(totalUsd)},
                    {"TOTAL Bs.", "Bs. " + fmt(totalBs)}
            });

            PdfPTable tabla = new PdfPTable(new float[]{2.9f, 1.7f, 0.9f, 1.25f, 1.4f, 0.85f});
            tabla.setWidthPercentage(100);
            agregarEncabezados(tabla, "Producto", "Categoría", "Cantidad", "Total USD", "Total Bs.", "% USD");
            for (int i = 0; i < lista.size(); i++) {
                ItemVentaProductoDto it = lista.get(i);
                BaseColor bg = (i % 2 == 1) ? COLOR_ZEBRA : BaseColor.WHITE;
                String pct = totalUsd.signum() > 0
                        ? it.totalUsd().multiply(BigDecimal.valueOf(100))
                                .divide(totalUsd, 2, RoundingMode.HALF_UP).toPlainString() + "%"
                        : "0.00%";
                tabla.addCell(celda(it.nombre(), FONT_TD_BOLD, Element.ALIGN_LEFT, bg));
                tabla.addCell(celda(it.categoriaNombre(), FONT_TD, Element.ALIGN_LEFT, bg));
                tabla.addCell(celda(String.valueOf(it.cantidad()), FONT_TD_BOLD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda("$ " + fmt(it.totalUsd()), FONT_TD, Element.ALIGN_RIGHT, bg));
                tabla.addCell(celda("Bs. " + fmt(it.totalBs()), FONT_TD, Element.ALIGN_RIGHT, bg));
                tabla.addCell(celda(pct, FONT_TD, Element.ALIGN_RIGHT, bg));
            }
            if (lista.isEmpty()) {
                PdfPCell vacio = celda("No se registraron ventas finalizadas en el período seleccionado.",
                        FONT_SUB, Element.ALIGN_CENTER, BaseColor.WHITE);
                vacio.setColspan(6);
                tabla.addCell(vacio);
            } else {
                BaseColor bgTotal = new BaseColor(226, 232, 240);
                PdfPCell lblTotal = celda("TOTALES (" + lista.size() + " productos)",
                        FONT_TD_BOLD, Element.ALIGN_LEFT, bgTotal);
                lblTotal.setColspan(2);
                tabla.addCell(lblTotal);
                tabla.addCell(celda(String.valueOf(totalUnidades), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda("$ " + fmt(totalUsd), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
                tabla.addCell(celda("Bs. " + fmt(totalBs), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
                tabla.addCell(celda(totalUsd.signum() > 0 ? "100.00%" : "0.00%", FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
            }
            doc.add(tabla);
            agregarPie(doc);
            doc.close();
            return salida;
        } catch (Exception ex) {
            throw new ErrorAplicacionException("No se pudo generar el PDF de ventas por producto: " + ex.getMessage(), ex);
        }
    }

    public Path generarVentasPorProductoCsv(
            List<ItemVentaProductoDto> items,
            String etiquetaPeriodo,
            java.time.LocalDate desde,
            java.time.LocalDate hasta,
            boolean soloControlStock) {
        List<ItemVentaProductoDto> lista = items != null ? items : List.of();
        try {
            Files.createDirectories(directorioSalida);
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            Path salida = directorioSalida.resolve("reporte_ventas_productos_" + ts + "_"
                    + UUID.randomUUID().toString().substring(0, 6) + ".csv");
            int totalUnidades = lista.stream().mapToInt(ItemVentaProductoDto::cantidad).sum();
            BigDecimal totalUsd = lista.stream()
                    .map(ItemVentaProductoDto::totalUsd)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalBs = lista.stream()
                    .map(ItemVentaProductoDto::totalBs)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            StringBuilder sb = new StringBuilder();
            sb.append('\uFEFF');
            sb.append("VENTAS CONSOLIDADAS POR PRODUCTO\r\n");
            sb.append("Período:;").append(csvCelda(etiquetaPeriodo))
                    .append(";Desde:;").append(desde != null ? desde : "")
                    .append(";Hasta:;").append(hasta != null ? hasta : "")
                    .append(";Solo control stock:;").append(soloControlStock ? "SI" : "NO").append("\r\n\r\n");
            sb.append("Producto;Categoría;Cantidad;Total USD;Total Bs.;% USD;Controla Stock\r\n");
            for (ItemVentaProductoDto it : lista) {
                String pct = totalUsd.signum() > 0
                        ? it.totalUsd().multiply(BigDecimal.valueOf(100))
                                .divide(totalUsd, 2, RoundingMode.HALF_UP).toPlainString()
                        : "0.00";
                sb.append(csvCelda(it.nombre())).append(';')
                        .append(csvCelda(it.categoriaNombre())).append(';')
                        .append(it.cantidad()).append(';')
                        .append(fmt(it.totalUsd())).append(';')
                        .append(fmt(it.totalBs())).append(';')
                        .append(pct).append(';')
                        .append(it.controlaStock() ? "SI" : "NO").append("\r\n");
            }
            sb.append("TOTALES (").append(lista.size()).append(" productos);;").append(totalUnidades).append(';')
                    .append(fmt(totalUsd)).append(';')
                    .append(fmt(totalBs)).append(';')
                    .append(totalUsd.signum() > 0 ? "100.00" : "0.00").append(";\r\n");
            Files.writeString(salida, sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
            return salida;
        } catch (IOException ex) {
            throw new ErrorAplicacionException("No se pudo generar el CSV de ventas por producto: " + ex.getMessage(), ex);
        }
    }

    private static String csvCelda(String v) {
        String s = v == null ? "" : v;
        if (!s.isEmpty() && "=+-@|\t".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.indexOf(';') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    public Path generarInformeDashboard(EstadisticasDashboard stats, Config config, String usuarioEmisor) {
        if (stats == null) {
            throw ErrorAplicacionException.validacion("Las métricas del dashboard son obligatorias.");
        }
        Path salida = prepararArchivo("informe_dashboard");
        Document doc = new Document(PageSize.A4, 24f, 24f, 24f, 24f);
        try (OutputStream os = new FileOutputStream(salida.toFile())) {
            PdfWriter.getInstance(doc, os).setPdfVersion(PdfWriter.PDF_VERSION_1_7);
            doc.open();
            agregarCabecera(doc, "INFORME GERENCIAL DEL DASHBOARD", config, usuarioEmisor);

            BigDecimal ticketPromedioHoy = stats.getPedidosHoy() > 0 && stats.getVentasHoyDolares() != null
                    ? stats.getVentasHoyDolares().divide(BigDecimal.valueOf(stats.getPedidosHoy()), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            agregarKpis(doc, new String[][]{
                    {"VENTAS HOY", "$ " + fmt(stats.getVentasHoyDolares()) + " / Bs. " + fmt(stats.getVentasHoyBs())},
                    {"PEDIDOS / TICKET PROM.", stats.getPedidosHoy() + " / $ " + fmt(ticketPromedioHoy)},
                    {"VENTAS HISTÓRICAS", "$ " + fmt(stats.getVentasHistoricasDolares())},
                    {"CLIENTES / MESAS OCUP.", stats.getTotalClientes() + " / " + stats.getMesasOcupadasActuales()}
            });

            agregarTablaEstadistica(doc, "Top Platos Más Vendidos", "Plato", stats.getTopPlatos());
            agregarTablaEstadistica(doc, "Rendimiento por Mesonero", "Mesonero", stats.getEstadisticasMesoneros());
            agregarTablaEstadistica(doc, "Pagos por Método (Hoy)", "Método", stats.getPagosPorMetodoHoy());
            agregarTablaEstadistica(doc, "Ventas por Sala", "Sala", stats.getTopSalas());

            agregarPie(doc);
            doc.close();
            return salida;
        } catch (Exception ex) {
            throw new ErrorAplicacionException("No se pudo generar el informe PDF del dashboard: " + ex.getMessage(), ex);
        }
    }

    public Path generarEstadisticasMesoneros(
            List<ItemEstadisticaMesoneroDto> items,
            java.time.LocalDate desde,
            java.time.LocalDate hasta,
            String etiquetaPeriodo,
            Config config,
            String usuarioEmisor) {
        List<ItemEstadisticaMesoneroDto> lista = items != null ? items : List.of();
        Path salida = prepararArchivo("estadisticas_mesoneros");
        Document doc = new Document(PageSize.A4.rotate(), 22f, 22f, 22f, 22f);
        try (OutputStream os = new FileOutputStream(salida.toFile())) {
            PdfWriter.getInstance(doc, os).setPdfVersion(PdfWriter.PDF_VERSION_1_7);
            doc.open();
            agregarCabecera(doc, "ESTADÍSTICAS DE ATENCIÓN POR MESONERO", config, usuarioEmisor);

            String rangoTxt = (desde != null && hasta != null)
                    ? (desde + " al " + hasta)
                    : "Histórico total";
            String etiqueta = (etiquetaPeriodo != null && !etiquetaPeriodo.isBlank())
                    ? etiquetaPeriodo.trim()
                    : rangoTxt;
            Paragraph pFiltro = new Paragraph(
                    "Período: " + etiqueta + (etiqueta.equals(rangoTxt) ? "" : " (" + rangoTxt + ")"),
                    FONT_SUB);
            pFiltro.setSpacingAfter(8f);
            doc.add(pFiltro);

            int totalPedidos = lista.stream().mapToInt(ItemEstadisticaMesoneroDto::pedidos).sum();
            int totalAnuladas = lista.stream().mapToInt(ItemEstadisticaMesoneroDto::anuladas).sum();
            BigDecimal totalUsd = lista.stream()
                    .map(ItemEstadisticaMesoneroDto::totalUsd)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalBs = lista.stream()
                    .map(ItemEstadisticaMesoneroDto::totalBs)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalCortesias = lista.stream()
                    .map(ItemEstadisticaMesoneroDto::cortesiasUsd)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal ticketPromGlobal = totalPedidos > 0
                    ? totalUsd.divide(BigDecimal.valueOf(totalPedidos), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            String destacado = lista.stream()
                    .filter(it -> it.esMesoneroAsignado() && it.pedidos() > 0)
                    .findFirst()
                    .or(() -> lista.stream().filter(it -> it.pedidos() > 0).findFirst())
                    .map(ItemEstadisticaMesoneroDto::nombre)
                    .orElse("—");

            agregarKpis(doc, new String[][]{
                    {"MESONERO DESTACADO", destacado},
                    {"VENTAS NETAS USD", "$ " + fmt(totalUsd)},
                    {"FACTURAS / ANULADAS", totalPedidos + " / " + totalAnuladas},
                    {"TICKET PROM. / CORTESÍAS", "$ " + fmt(ticketPromGlobal) + " / $ " + fmt(totalCortesias)}
            });

            PdfPTable tabla = new PdfPTable(new float[]{2.8f, 0.9f, 0.9f, 1.25f, 1.4f, 1.25f, 1.15f});
            tabla.setWidthPercentage(100);
            agregarEncabezados(tabla, "Mesonero", "Facturas", "Anuladas", "Ventas USD", "Ventas Bs.", "Ticket Prom. USD", "Cortesías USD");
            for (int i = 0; i < lista.size(); i++) {
                ItemEstadisticaMesoneroDto it = lista.get(i);
                BaseColor bg = (i % 2 == 1) ? COLOR_ZEBRA : BaseColor.WHITE;
                tabla.addCell(celda(it.nombre(), FONT_TD_BOLD, Element.ALIGN_LEFT, bg));
                tabla.addCell(celda(String.valueOf(it.pedidos()), FONT_TD_BOLD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda(String.valueOf(it.anuladas()), FONT_TD, Element.ALIGN_CENTER, bg));
                tabla.addCell(celda("$ " + fmt(it.totalUsd()), FONT_TD, Element.ALIGN_RIGHT, bg));
                tabla.addCell(celda("Bs. " + fmt(it.totalBs()), FONT_TD, Element.ALIGN_RIGHT, bg));
                tabla.addCell(celda("$ " + fmt(it.ticketPromedioUsd()), FONT_TD, Element.ALIGN_RIGHT, bg));
                tabla.addCell(celda("$ " + fmt(it.cortesiasUsd()), FONT_TD, Element.ALIGN_RIGHT, bg));
            }
            if (lista.isEmpty()) {
                PdfPCell vacio = celda("No se registraron pedidos atendidos ni anulados en el período seleccionado.",
                        FONT_SUB, Element.ALIGN_CENTER, BaseColor.WHITE);
                vacio.setColspan(7);
                tabla.addCell(vacio);
            } else {
                BaseColor bgTotal = new BaseColor(226, 232, 240);
                tabla.addCell(celda("TOTALES (" + lista.size() + " registros)", FONT_TD_BOLD, Element.ALIGN_LEFT, bgTotal));
                tabla.addCell(celda(String.valueOf(totalPedidos), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda(String.valueOf(totalAnuladas), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
                tabla.addCell(celda("$ " + fmt(totalUsd), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
                tabla.addCell(celda("Bs. " + fmt(totalBs), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
                tabla.addCell(celda("$ " + fmt(ticketPromGlobal), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
                tabla.addCell(celda("$ " + fmt(totalCortesias), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
            }
            doc.add(tabla);

            Paragraph nota = new Paragraph(
                    "* Ventas netas en USD y Bs. excluyen pagos por cortesía. "
                            + "Las anulaciones contabilizan únicamente anulaciones reales (excluyen fusiones de mesa y transferencias de ítems).",
                    FONT_PIE);
            nota.setSpacingBefore(6f);
            doc.add(nota);
            agregarPie(doc);
            doc.close();
            return salida;
        } catch (Exception ex) {
            throw new ErrorAplicacionException("No se pudo generar el PDF de estadísticas de mesoneros: " + ex.getMessage(), ex);
        }
    }

    private void agregarTablaEstadistica(Document doc, String titulo, String colNombre, List<ItemEstadistica> items)
            throws DocumentException {
        Paragraph p = new Paragraph(titulo, FONT_SECCION);
        p.setSpacingBefore(10f);
        p.setSpacingAfter(4f);
        doc.add(p);

        PdfPTable tabla = new PdfPTable(new float[]{3.4f, 1.0f, 1.4f, 1.6f});
        tabla.setWidthPercentage(100);
        agregarEncabezados(tabla, colNombre, "Cantidad", "Total USD", "Total Bs.");
        List<ItemEstadistica> lista = items != null ? items : List.of();
        int totalCant = 0;
        BigDecimal totalUsd = BigDecimal.ZERO;
        BigDecimal totalBs = BigDecimal.ZERO;
        for (int i = 0; i < lista.size(); i++) {
            ItemEstadistica it = lista.get(i);
            BaseColor bg = (i % 2 == 1) ? COLOR_ZEBRA : BaseColor.WHITE;
            totalCant += it.getCantidad();
            if (it.getTotalDolares() != null) totalUsd = totalUsd.add(it.getTotalDolares());
            if (it.getTotalBs() != null) totalBs = totalBs.add(it.getTotalBs());
            tabla.addCell(celda(it.getNombre(), FONT_TD_BOLD, Element.ALIGN_LEFT, bg));
            tabla.addCell(celda(String.valueOf(it.getCantidad()), FONT_TD, Element.ALIGN_CENTER, bg));
            tabla.addCell(celda("$ " + fmt(it.getTotalDolares()), FONT_TD, Element.ALIGN_RIGHT, bg));
            tabla.addCell(celda("Bs. " + fmt(it.getTotalBs()), FONT_TD, Element.ALIGN_RIGHT, bg));
        }
        if (lista.isEmpty()) {
            PdfPCell vacio = celda("Sin registros disponibles.", FONT_SUB, Element.ALIGN_CENTER, BaseColor.WHITE);
            vacio.setColspan(4);
            tabla.addCell(vacio);
        } else {
            BaseColor bgTotal = new BaseColor(226, 232, 240);
            tabla.addCell(celda("SUB-TOTAL / TOTAL (" + lista.size() + " ítems)", FONT_TD_BOLD, Element.ALIGN_LEFT, bgTotal));
            tabla.addCell(celda(String.valueOf(totalCant), FONT_TD_BOLD, Element.ALIGN_CENTER, bgTotal));
            tabla.addCell(celda("$ " + fmt(totalUsd), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
            tabla.addCell(celda("Bs. " + fmt(totalBs), FONT_TD_BOLD, Element.ALIGN_RIGHT, bgTotal));
        }
        doc.add(tabla);
    }

    private Path prepararArchivo(String prefijo) {
        try {
            Files.createDirectories(directorioSalida);
        } catch (IOException ex) {
            throw new ErrorAplicacionException("No se pudo crear el directorio de salida PDF: " + ex.getMessage(), ex);
        }
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        String nombre = prefijo + "_" + ts + "_" + UUID.randomUUID().toString().substring(0, 6) + ".pdf";
        return directorioSalida.resolve(nombre);
    }

    private void agregarCabecera(Document doc, String titulo, Config config, String usuario) throws DocumentException {
        String empresa = (config != null && config.getNombre() != null && !config.getNombre().isBlank())
                ? config.getNombre() : "Restaurante 2026";
        String rif = (config != null && config.getRif() != null && !config.getRif().isBlank())
                ? "RIF: " + config.getRif() : "";
        String fecha = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"));
        String emisor = (usuario != null && !usuario.isBlank()) ? usuario : "Sistema";

        Paragraph pEmp = new Paragraph(empresa + (rif.isEmpty() ? "" : "   |   " + rif), FONT_EMPRESA);
        doc.add(pEmp);
        Paragraph pTit = new Paragraph(titulo, FONT_TITULO);
        pTit.setSpacingBefore(2f);
        doc.add(pTit);
        Paragraph pMeta = new Paragraph("Emitido: " + fecha + "   |   Usuario: " + emisor, FONT_SUB);
        pMeta.setSpacingAfter(8f);
        doc.add(pMeta);
    }

    private void agregarKpis(Document doc, String[][] kpis) throws DocumentException {
        PdfPTable tabla = new PdfPTable(kpis.length);
        tabla.setWidthPercentage(100);
        tabla.setSpacingAfter(10f);
        for (String[] kpi : kpis) {
            PdfPCell cell = new PdfPCell();
            cell.setBackgroundColor(COLOR_FONDO_KPI);
            cell.setBorderColor(COLOR_BORDE);
            cell.setPadding(6f);
            Paragraph lbl = new Paragraph(kpi[0], FONT_KPI_LBL);
            lbl.setAlignment(Element.ALIGN_CENTER);
            Paragraph val = new Paragraph(kpi[1], FONT_KPI_VAL);
            val.setAlignment(Element.ALIGN_CENTER);
            cell.addElement(lbl);
            cell.addElement(val);
            tabla.addCell(cell);
        }
        doc.add(tabla);
    }

    private static void agregarEncabezados(PdfPTable tabla, String... titulos) {
        for (String t : titulos) {
            PdfPCell c = new PdfPCell(new Phrase(t, FONT_TH));
            c.setBackgroundColor(COLOR_PRIMARIO);
            c.setHorizontalAlignment(Element.ALIGN_CENTER);
            c.setPadding(5f);
            c.setBorderColor(COLOR_PRIMARIO);
            tabla.addCell(c);
        }
    }

    private static PdfPCell celda(String texto, Font font, int align, BaseColor bg) {
        PdfPCell c = new PdfPCell(new Phrase(texto != null ? texto : "", font));
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(4f);
        c.setBackgroundColor(bg);
        c.setBorderColor(COLOR_BORDE);
        return c;
    }

    private static void agregarPie(Document doc) throws DocumentException {
        Paragraph pie = new Paragraph("Documento operativo generado por Sistema Restaurante 2026.", FONT_PIE);
        pie.setSpacingBefore(10f);
        pie.setAlignment(Element.ALIGN_RIGHT);
        doc.add(pie);
    }

    private static String fmt(BigDecimal v) {
        return (v != null ? v : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
