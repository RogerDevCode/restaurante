package infraestructura.impresion;

import Modelo.ComandaMarcha;
import Modelo.MovimientoComanda;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Outbox local durable para comandas recibidas en modo remoto que Swing debe imprimir.
 * La marcha queda persistida antes del despacho y se elimina solo cuando la impresión
 * fue aceptada (TCP directo, failover o spooler local).
 */
public final class ColaComandasRemotasPendientes {

    private static final String PROP_DIR = "restaurante.cola.comandas.dir";
    private static final String DIR_DEFECTO = "tickets/cola_comandas_remotas";

    public record Pendiente(ComandaMarcha marcha, String nombreSala, int numMesa,
            String nombreMesonero, Path archivo) {
    }

    private ColaComandasRemotasPendientes() {
    }

    public static Path directorio() {
        return Paths.get(System.getProperty(PROP_DIR, DIR_DEFECTO));
    }

    public static Path registrar(ComandaMarcha marcha, String nombreSala, int numMesa, String nombreMesonero) {
        if (marcha == null || marcha.movimientos().isEmpty()) {
            throw new IllegalArgumentException("La comanda pendiente debe contener movimientos.");
        }
        try {
            Path dir = directorio();
            Files.createDirectories(dir);
            Path destino = dir.resolve(nombreArchivo(marcha));
            String contenido = serializar(marcha, nombreSala, numMesa, nombreMesonero);
            Path temporal = dir.resolve(destino.getFileName() + ".tmp-" + System.nanoTime());
            Files.writeString(temporal, contenido, StandardCharsets.UTF_8);
            try {
                Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
            }
            return destino;
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo persistir la comanda pendiente: " + ex.getMessage(), ex);
        }
    }

    public static void marcarImpresa(ComandaMarcha marcha) {
        if (marcha == null) {
            return;
        }
        try {
            Files.deleteIfExists(directorio().resolve(nombreArchivo(marcha)));
        } catch (IOException ignored) {
        }
    }

    public static List<Pendiente> listarPendientes() {
        Path dir = directorio();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Pendiente> salida = new ArrayList<>();
        try (Stream<Path> archivos = Files.list(dir)) {
            archivos.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".dat"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .forEach(p -> {
                        try {
                            salida.add(deserializar(p));
                        } catch (Exception ignored) {
                        }
                    });
        } catch (IOException ignored) {
        }
        return List.copyOf(salida);
    }

    private static String nombreArchivo(ComandaMarcha marcha) {
        return "comanda-" + marcha.idPedido() + "-m" + marcha.secuencia() + "-" + marcha.tipo().name() + ".dat";
    }

    private static String serializar(ComandaMarcha marcha, String nombreSala, int numMesa, String nombreMesonero) {
        StringBuilder sb = new StringBuilder();
        sb.append("V\t1\n");
        sb.append("SALA\t").append(enc(nombreSala)).append('\n');
        sb.append("MESA\t").append(numMesa).append('\n');
        sb.append("MESONERO\t").append(enc(nombreMesonero)).append('\n');
        sb.append("PEDIDO\t").append(marcha.idPedido()).append('\n');
        sb.append("SEC\t").append(marcha.secuencia()).append('\n');
        sb.append("TIPO\t").append(marcha.tipo().name()).append('\n');
        sb.append("MOV\t").append(marcha.movimientos().size()).append('\n');
        for (MovimientoComanda m : marcha.movimientos()) {
            sb.append("M\t").append(m.accion().name())
                    .append('\t').append(enc(m.nombre()))
                    .append('\t').append(m.cantidad())
                    .append('\t').append(enc(m.comentario()))
                    .append('\t').append(m.idPlato() == null ? "-" : m.idPlato())
                    .append('\t').append(enc(m.monedaBase()))
                    .append('\t').append(m.precio() == null ? "-" : m.precio().toPlainString())
                    .append('\t').append(bool(m.aplicaIva()))
                    .append('\t').append(bool(m.precioIncluyeIva()))
                    .append('\t').append(m.ivaPorcentaje() == null ? "-" : m.ivaPorcentaje().toPlainString())
                    .append('\t').append(enc(m.variantes())).append('\n');
        }
        return sb.toString();
    }

    private static Pendiente deserializar(Path archivo) throws IOException {
        List<String> lineas = Files.readAllLines(archivo, StandardCharsets.UTF_8);
        if (lineas.size() < 8) {
            throw new IOException("Comanda pendiente incompleta.");
        }
        String sala = "";
        int mesa = 0;
        String mesonero = "";
        int idPedido = 0;
        int secuencia = 0;
        ComandaMarcha.Tipo tipo = null;
        int movimientosEsperados = -1;
        List<MovimientoComanda> movimientos = new ArrayList<>();
        for (String linea : lineas) {
            String[] p = linea.split("\t", -1);
            if (p.length == 0) continue;
            switch (p[0]) {
                case "SALA" -> sala = dec(p[1]);
                case "MESA" -> mesa = Integer.parseInt(p[1]);
                case "MESONERO" -> mesonero = dec(p[1]);
                case "PEDIDO" -> idPedido = Integer.parseInt(p[1]);
                case "SEC" -> secuencia = Integer.parseInt(p[1]);
                case "TIPO" -> tipo = ComandaMarcha.Tipo.valueOf(p[1]);
                case "MOV" -> movimientosEsperados = Integer.parseInt(p[1]);
                case "M" -> {
                    if (p.length < 12) throw new IOException("Movimiento incompleto.");
                    movimientos.add(new MovimientoComanda(
                            MovimientoComanda.Accion.valueOf(p[1]),
                            dec(p[2]), Integer.parseInt(p[3]), dec(p[4]),
                            "-".equals(p[5]) ? null : Integer.parseInt(p[5]),
                            dec(p[6]),
                            "-".equals(p[7]) ? BigDecimal.ZERO.setScale(2) : new BigDecimal(p[7]),
                            boolParse(p[8]), boolParse(p[9]),
                            "-".equals(p[10]) ? null : new BigDecimal(p[10]),
                            dec(p[11])));
                }
                default -> {
                }
            }
        }
        if (idPedido <= 0 || secuencia <= 0 || tipo == null || movimientosEsperados < 0
                || movimientos.size() != movimientosEsperados) {
            throw new IOException("Comanda pendiente corrupta.");
        }
        return new Pendiente(new ComandaMarcha(idPedido, idPedido, secuencia, tipo, movimientos),
                sala, mesa, mesonero, archivo);
    }

    private static String enc(String valor) {
        if (valor == null) return "-";
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(valor.getBytes(StandardCharsets.UTF_8));
    }

    private static String dec(String valor) {
        if ("-".equals(valor)) return "";
        return new String(Base64.getUrlDecoder().decode(valor), StandardCharsets.UTF_8);
    }

    private static String bool(Boolean valor) {
        return valor == null ? "-" : (valor ? "1" : "0");
    }

    private static Boolean boolParse(String valor) {
        if ("-".equals(valor)) return null;
        return "1".equals(valor);
    }
}
