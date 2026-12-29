package Servicio;

import Modelo.ErrorAplicacionException;
import com.restaurante.shared.config.LectorArchivoEnv;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.informes.SanitizadorCsv;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * Exportador local a CSV (UTF-8 con BOM, separador ';') para estadísticas de
 * atención por mesonero. Delega la sanitización contra inyección de fórmulas
 * en {@link SanitizadorCsv}.
 */
public final class GeneradorCsvEstadisticasMesoneros {

    private final Path directorioSalida;

    public GeneradorCsvEstadisticasMesoneros() {
        this(LectorArchivoEnv.resolverDirectorioFacturasPorDefecto());
    }

    public GeneradorCsvEstadisticasMesoneros(Path directorioSalida) {
        if (directorioSalida == null) {
            throw ErrorAplicacionException.validacion("El directorio de salida CSV es obligatorio.");
        }
        this.directorioSalida = directorioSalida;
    }

    public static String nombreSugerido(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null) {
            return "estadisticas-mesoneros-" + desde + "-" + hasta + ".csv";
        }
        return "estadisticas-mesoneros-historico.csv";
    }

    public Path generar(
            List<ItemEstadisticaMesoneroDto> items,
            LocalDate desde,
            LocalDate hasta,
            String etiquetaPeriodo) {
        try {
            Files.createDirectories(directorioSalida);
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String base = (desde != null && hasta != null)
                    ? "estadisticas_mesoneros_" + desde + "_" + hasta
                    : "estadisticas_mesoneros_historico";
            Path destino = directorioSalida.resolve(base + "_" + ts + "_"
                    + UUID.randomUUID().toString().substring(0, 6) + ".csv");
            return generarEnArchivo(items, desde, hasta, etiquetaPeriodo, destino);
        } catch (IOException ex) {
            throw new ErrorAplicacionException("No se pudo preparar el directorio para el CSV: " + ex.getMessage(), ex);
        }
    }

    public Path generarEnArchivo(
            List<ItemEstadisticaMesoneroDto> items,
            LocalDate desde,
            LocalDate hasta,
            String etiquetaPeriodo,
            Path archivoDestino) {
        if (archivoDestino == null) {
            throw ErrorAplicacionException.validacion("El archivo destino CSV es obligatorio.");
        }
        try {
            Path padre = archivoDestino.toAbsolutePath().getParent();
            if (padre != null) {
                Files.createDirectories(padre);
            }
            String contenido = construirContenido(items, desde, hasta, etiquetaPeriodo);
            Files.writeString(archivoDestino, contenido, StandardCharsets.UTF_8);
            return archivoDestino;
        } catch (IOException ex) {
            throw new ErrorAplicacionException("No se pudo generar el CSV de estadísticas de mesoneros: " + ex.getMessage(), ex);
        }
    }

    public String construirContenido(
            List<ItemEstadisticaMesoneroDto> items,
            LocalDate desde,
            LocalDate hasta,
            String etiquetaPeriodo) {
        List<ItemEstadisticaMesoneroDto> lista = items != null ? items : List.of();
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

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append(SanitizadorCsv.linea(List.of("ESTADISTICAS DE ATENCION POR MESONERO"))).append("\r\n");
        sb.append(SanitizadorCsv.linea(List.of(
                "Periodo",
                etiquetaPeriodo != null && !etiquetaPeriodo.isBlank() ? etiquetaPeriodo.trim() : "Historico total",
                "Desde",
                desde != null ? desde.toString() : "Historico",
                "Hasta",
                hasta != null ? hasta.toString() : "Historico"))).append("\r\n\r\n");
        sb.append(SanitizadorCsv.linea(List.of(
                "Mesonero", "Facturas", "Anuladas", "Ventas USD", "Ventas Bs.", "Ticket Prom. USD", "Cortesias USD")))
                .append("\r\n");

        for (ItemEstadisticaMesoneroDto it : lista) {
            sb.append(SanitizadorCsv.linea(List.of(
                    it.nombre(),
                    String.valueOf(it.pedidos()),
                    String.valueOf(it.anuladas()),
                    fmt(it.totalUsd()),
                    fmt(it.totalBs()),
                    fmt(it.ticketPromedioUsd()),
                    fmt(it.cortesiasUsd())))).append("\r\n");
        }

        sb.append(SanitizadorCsv.linea(List.of(
                "TOTALES (" + lista.size() + " registros)",
                String.valueOf(totalPedidos),
                String.valueOf(totalAnuladas),
                fmt(totalUsd),
                fmt(totalBs),
                fmt(ticketPromGlobal),
                fmt(totalCortesias)))).append("\r\n");
        return sb.toString();
    }

    private static String fmt(BigDecimal v) {
        return (v != null ? v : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
