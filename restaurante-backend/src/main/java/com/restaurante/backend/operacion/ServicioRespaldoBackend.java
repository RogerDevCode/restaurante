package com.restaurante.backend.operacion;

import com.restaurante.shared.config.LectorArchivoEnv;
import com.restaurante.shared.dto.RespaldoCreadoDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Servicio de respaldo consistente (REPEATABLE READ + HMAC-SHA256) ejecutado en el backend.
 * Genera archivos .sql, .manifest y .sha256 compatibles con ServicioRespaldoBaseDatos.
 */
public class ServicioRespaldoBackend {

    private static final String MAGIC_HEADER = "-- RESTAURANTE_RESPALDO_V1";
    private static final String MAGIC_FOOTER = "-- FIN DEL RESPALDO RESTAURANTE 2026";
    private static final String HMAC_ALGO = "HmacSHA256";
    private static final DateTimeFormatter FORMATO_ARCHIVO = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");

    private static final Set<String> TABLAS_PERMITIDAS = Set.of(
            "config", "usuarios", "platos", "salas", "pedidos", "detalle_pedidos",
            "comandas_marchas", "comandas_marchas_detalle", "pedido_pagos",
            "pedido_liquidaciones", "pedido_saldos_movimientos", "auditoria_cambios_precio",
            "clientes", "configuracion_sistema", "auditoria_pedidos", "cierres_caja",
            "preferencias_tabla", "mesoneros", "categorias", "plato_categoria",
            "plato_favorito", "inventario_movimientos", "plato_grupo_variantes",
            "plato_variante_opcion", "ledger_fiscal", "ledger_fiscal_ancla", "test_respaldo_tmp"
    );

    private static final Set<String> TABLAS_PROTEGIDAS = Set.of(
            "restaurante_control", "schema_migrations", "login_intentos"
    );

    private record TablaExportada(String nombre, List<String> columnas, long filas) {}

    private final DataSource dataSource;
    private final Path directorioRespaldos;

    public ServicioRespaldoBackend(DataSource dataSource) {
        this(dataSource, Paths.get("respaldos"));
    }

    public ServicioRespaldoBackend(DataSource dataSource, Path directorioRespaldos) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource requerido");
        this.directorioRespaldos = directorioRespaldos != null ? directorioRespaldos : Paths.get("respaldos");
    }

    public RespaldoCreadoDto crearRespaldo() {
        byte[] claveHmac = obtenerClaveHmac();
        try {
            if (!Files.exists(directorioRespaldos)) {
                Files.createDirectories(directorioRespaldos);
            }
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO,
                    "No se pudo crear el directorio de respaldos: " + directorioRespaldos + " (" + ex.getMessage() + ")");
        }

        String timestamp = LocalDateTime.now().format(FORMATO_ARCHIVO);
        String identificador = timestamp + "_" + UUID.randomUUID();
        String prefijo = "respaldo_restaurante_";
        Path temporal = directorioRespaldos.resolve("." + prefijo + identificador + ".tmp");
        Path archivoSql = directorioRespaldos.resolve(prefijo + identificador + ".sql");
        Path manifiestoTemporal = archivoSql.resolveSibling(temporal.getFileName() + ".manifest");
        Path checksumTemporal = archivoSql.resolveSibling(temporal.getFileName() + ".sha256");
        Path manifiestoFinal = archivoSql.resolveSibling(archivoSql.getFileName() + ".manifest");
        Path checksumFinal = archivoSql.resolveSibling(archivoSql.getFileName() + ".sha256");
        List<TablaExportada> resumenTablas = new ArrayList<>();

        try (Connection con = dataSource.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            int aislamientoPrevio = con.getTransactionIsolation();
            try {
                con.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                con.setAutoCommit(false);

                validarCobertura(con);
                try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                        Files.newOutputStream(temporal, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                        StandardCharsets.UTF_8))) {
                    escribirEncabezado(writer, timestamp);
                    for (String tabla : listarTablas(con)) {
                        resumenTablas.add(exportarTabla(con, writer, tabla));
                    }
                    escribirPie(writer);
                    writer.flush();
                }

                con.commit();
                crearManifiesto(temporal, manifiestoTemporal, con.getCatalog(), resumenTablas, claveHmac);
                crearChecksum(temporal, manifiestoTemporal, checksumTemporal, temporal.getFileName().toString());

                Files.move(temporal, archivoSql);
                Files.move(manifiestoTemporal, manifiestoFinal);
                Files.deleteIfExists(checksumTemporal);
                crearChecksum(archivoSql, manifiestoFinal, checksumFinal, archivoSql.getFileName().toString());

                long size = Files.size(archivoSql);
                return new RespaldoCreadoDto(true, archivoSql.getFileName().toString(), size,
                        archivoSql.toAbsolutePath().toString());
            } catch (SQLException | IOException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                limpiarSilencioso(temporal, archivoSql, manifiestoTemporal, checksumTemporal, manifiestoFinal, checksumFinal);
                if (ex instanceof ExcepcionApi api) throw api;
                throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO,
                        "No se pudo crear el respaldo: " + ex.getMessage());
            } finally {
                try { con.setTransactionIsolation(aislamientoPrevio); } catch (SQLException ignored) {}
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) {}
            }
        } catch (SQLException ex) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO,
                    "Error de conexión durante el respaldo: " + ex.getMessage());
        }
    }

    private byte[] obtenerClaveHmac() {
        String clave = LectorArchivoEnv.resolverValor("BACKUP_HMAC_KEY", System.getProperty("BACKUP_HMAC_KEY"));
        if (clave == null || clave.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "BACKUP_HMAC_KEY es obligatoria en el servidor para crear respaldos autenticados.");
        }
        clave = clave.trim();
        byte[] bytes = clave.length() >= 64 && clave.length() % 2 == 0 && clave.matches("[0-9a-fA-F]+")
                ? HexFormat.of().parseHex(clave)
                : clave.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 16) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "BACKUP_HMAC_KEY debe tener al menos 16 bytes (32 caracteres hex).");
        }
        return bytes;
    }

    private void validarCobertura(Connection con) throws SQLException {
        DatabaseMetaData meta = con.getMetaData();
        try (ResultSet rs = meta.getTables(con.getCatalog(), null, "%", null)) {
            while (rs.next()) {
                String tipo = rs.getString("TABLE_TYPE");
                String nombre = rs.getString("TABLE_NAME");
                if (tipo != null && !"TABLE".equalsIgnoreCase(tipo) && !"BASE TABLE".equalsIgnoreCase(tipo)) {
                    throw new SQLException("Objeto no soportado en respaldo (" + tipo + "): " + nombre);
                }
            }
        }
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT TABLE_NAME, ENGINE FROM information_schema.tables WHERE table_schema = DATABASE() AND TABLE_TYPE='BASE TABLE'")) {
            while (rs.next()) {
                String engine = rs.getString("ENGINE");
                if (engine == null || !"InnoDB".equalsIgnoreCase(engine)) {
                    throw new SQLException("Tabla " + rs.getString("TABLE_NAME") + " usa motor " + engine + " (requiere InnoDB).");
                }
            }
        }
    }

    private List<String> listarTablas(Connection con) throws SQLException {
        List<String> tablas = new ArrayList<>();
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT TABLE_NAME FROM information_schema.tables WHERE table_schema=DATABASE() AND TABLE_TYPE='BASE TABLE' ORDER BY TABLE_NAME")) {
            while (rs.next()) {
                String nombre = rs.getString("TABLE_NAME");
                if (nombre == null) continue;
                String t = nombre.trim().toLowerCase(Locale.ROOT);
                if (TABLAS_PROTEGIDAS.contains(t) || !TABLAS_PERMITIDAS.contains(t)) continue;
                tablas.add(nombre);
            }
        }
        return tablas;
    }

    private TablaExportada exportarTabla(Connection con, BufferedWriter writer, String tabla) throws SQLException, IOException {
        writer.write("\n--\n-- Estructura y datos para la tabla `" + tabla + "`\n--\n\n");
        writer.write("DROP TABLE IF EXISTS `" + tabla + "`;\n");
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SHOW CREATE TABLE `" + tabla + "`")) {
            if (rs.next()) {
                writer.write(rs.getString(2) + ";\n\n");
            }
        }
        List<Integer> indices = new ArrayList<>();
        List<String> nombres = new ArrayList<>();
        try (ResultSet cols = con.getMetaData().getColumns(con.getCatalog(), null, tabla, "%")) {
            while (cols.next()) {
                if (!"YES".equalsIgnoreCase(cols.getString("IS_GENERATEDCOLUMN"))) {
                    indices.add(cols.getInt("ORDINAL_POSITION"));
                    nombres.add(cols.getString("COLUMN_NAME"));
                }
            }
        }
        String listaCols = nombres.stream().map(n -> "`" + n.replace("`", "``") + "`")
                .collect(Collectors.joining(", "));
        long count = 0;
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM `" + tabla + "`")) {
            List<String> filas = new ArrayList<>();
            while (rs.next()) {
                StringBuilder fila = new StringBuilder("(");
                for (int j = 0; j < indices.size(); j++) {
                    if (j > 0) fila.append(", ");
                    int idx = indices.get(j);
                    Object obj = rs.getObject(idx);
                    if (obj == null) fila.append("NULL");
                    else if (obj instanceof Number) fila.append(obj);
                    else if (obj instanceof Boolean b) fila.append(b ? "1" : "0");
                    else fila.append("'").append(escaparSql(rs.getString(idx))).append("'");
                }
                fila.append(")");
                filas.add(fila.toString());
                count++;
                if (filas.size() >= 100) {
                    escribirLoteInsert(writer, tabla, listaCols, filas);
                    filas.clear();
                }
            }
            if (!filas.isEmpty()) escribirLoteInsert(writer, tabla, listaCols, filas);
        }
        return new TablaExportada(tabla, List.copyOf(nombres), count);
    }

    private static void escribirLoteInsert(BufferedWriter writer, String tabla, String cols, List<String> filas) throws IOException {
        writer.write("INSERT INTO `" + tabla + "` (" + cols + ") VALUES\n");
        for (int i = 0; i < filas.size(); i++) {
            writer.write(filas.get(i));
            writer.write(i < filas.size() - 1 ? ",\n" : ";\n");
        }
    }

    private static void escribirEncabezado(BufferedWriter writer, String timestamp) throws IOException {
        writer.write("-- ========================================================\n");
        writer.write("-- RESPALDO DE BASE DE DATOS - RESTAURANTE 2026\n");
        writer.write(MAGIC_HEADER + "\n");
        writer.write("-- Fecha de generación: " + timestamp + "\n");
        writer.write("-- Generado automáticamente mediante Backend JDBC Engine\n");
        writer.write("-- ========================================================\n\n");
        writer.write("SET FOREIGN_KEY_CHECKS = 0;\n");
        writer.write("SET SQL_MODE = 'NO_AUTO_VALUE_ON_ZERO';\n\n");
    }

    private static void escribirPie(BufferedWriter writer) throws IOException {
        writer.write("\nSET FOREIGN_KEY_CHECKS = 1;\n");
        writer.write(MAGIC_FOOTER + "\n");
    }

    private static String escaparSql(String str) {
        if (str == null) return "";
        return str.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
    }

    private static void crearManifiesto(Path archivoSql, Path manifiestoPath, String catalogo,
            List<TablaExportada> tablas, byte[] claveHmac) throws IOException {
        Properties p = new Properties();
        p.setProperty("formato", "1");
        p.setProperty("sha256", sha256Hex(archivoSql));
        p.setProperty("catalogo", Base64.getEncoder().encodeToString(Objects.toString(catalogo, "").getBytes(StandardCharsets.UTF_8)));
        p.setProperty("tablas.cantidad", Integer.toString(tablas.size()));
        for (int i = 0; i < tablas.size(); i++) {
            TablaExportada t = tablas.get(i);
            p.setProperty("tabla." + i + ".nombre", t.nombre());
            p.setProperty("tabla." + i + ".filas", Long.toString(t.filas()));
            p.setProperty("tabla." + i + ".columnas", Base64.getEncoder().encodeToString(
                    String.join("\u001f", t.columnas()).getBytes(StandardCharsets.UTF_8)));
        }
        StringBuilder canonical = new StringBuilder();
        p.stringPropertyNames().stream()
                .filter(k -> !"hmac_sha256".equals(k))
                .sorted(Comparator.naturalOrder())
                .forEach(k -> {
                    String v = p.getProperty(k, "");
                    canonical.append(k.length()).append(':').append(k)
                            .append(v.length()).append(':').append(v).append('\n');
                });
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            mac.init(new SecretKeySpec(claveHmac, HMAC_ALGO));
            p.setProperty("hmac_sha256", HexFormat.of().formatHex(mac.doFinal(canonical.toString().getBytes(StandardCharsets.UTF_8))));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IOException("No se pudo firmar manifiesto HMAC-SHA256: " + ex.getMessage(), ex);
        }
        try (BufferedWriter w = Files.newBufferedWriter(manifiestoPath, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            p.store(w, "Manifiesto de respaldo Restaurante");
        }
    }

    private static void crearChecksum(Path sqlPath, Path manifestPath, Path checksumPath, String nombrePublicado) throws IOException {
        Files.writeString(checksumPath,
                "archivo=" + nombrePublicado + System.lineSeparator()
                        + "sql=" + sha256Hex(sqlPath) + System.lineSeparator()
                        + "manifest=" + sha256Hex(manifestPath) + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    private static String sha256Hex(Path p) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(Files.readAllBytes(p)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException("SHA-256 no disponible", ex);
        }
    }

    private static void limpiarSilencioso(Path... paths) {
        for (Path p : paths) {
            if (p != null) {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            }
        }
    }
}
