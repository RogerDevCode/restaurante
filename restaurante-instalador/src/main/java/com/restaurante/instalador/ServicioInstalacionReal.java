package com.restaurante.instalador;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Ejecutor real de las etapas de PlanInstalacion en Windows 10/11
 * (con respaldo SQL verificado antes de reiniciar o migrar, preservación de .env/licencia
 * y creación de acceso directo e informe en el Escritorio).
 */
public class ServicioInstalacionReal {

    private final ContextoInstalacion ctx;
    private String ultimoRespaldo;

    public ServicioInstalacionReal(ContextoInstalacion ctx) {
        this.ctx = ctx;
    }

    public String ejecutarEtapa(EtapaInstalacion etapa) throws Exception {
        return switch (etapa.codigo()) {
            case "CERRAR_APP" -> cerrarAppWindows();
            case "RESPALDO_BD" -> respaldarYVerificarBd();
            case "BACKUP_BINARIOS" -> respaldarBinariosPrevios();
            case "CARPETA" -> prepararCarpeta();
            case "EXTRAER" -> extraerPayload(false);
            case "ACTUALIZAR_BINARIOS" -> extraerPayload(true);
            case "LICENCIA_ENV" -> guardarLicenciaYEnv();
            case "ESQUEMA_BD" -> crearEsquemaBd();
            case "SEED_DEMO" -> ejecutarCliRestaurante("--seed-demo");
            case "DATOS_RESTAURANTE" -> guardarDatosRestaurante();
            case "MIGRAR_BD" -> ejecutarCliRestaurante("--migrate-db");
            case "ACCESO_INFORME" -> crearAccesoDirectoEInforme();
            default -> "Completado";
        };
    }

    private String cerrarAppWindows() throws Exception {
        if (!esWindows()) {
            return "Sin procesos Windows que cerrar.";
        }
        String[] cmds = {
                "taskkill /F /IM RestauranteLauncher.exe /T >nul 2>&1",
                "wmic process where \"CommandLine like '%Restaurante%jar%'\" call terminate >nul 2>&1"
        };
        for (String c : cmds) {
            new ProcessBuilder("cmd.exe", "/c", c).start().waitFor();
        }
        return "Procesos previos cerrados.";
    }

    private String respaldarYVerificarBd() throws Exception {
        Path dirRespaldos = ctx.carpetaDestino().resolve("respaldos");
        Files.createDirectories(dirRespaldos);
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path archivo = dirRespaldos.resolve("respaldo_pre_instalacion_" + ts + ".sql");

        Path jar = ctx.carpetaDestino().resolve("Restaurante.jar");
        if (Files.isRegularFile(jar) && ctx.escenario() == EscenarioInstalacion.ACTUALIZAR) {
            Process p = new ProcessBuilder(javaEjecutable(), "-jar", jar.toString(), "--respaldar", dirRespaldos.toString())
                    .directory(ctx.carpetaDestino().toFile())
                    .redirectErrorStream(true)
                    .start();
            int exit = p.waitFor();
            if (exit != 0) {
                throw new IllegalStateException("El respaldo previo con Restaurante.jar --respaldar falló (código " + exit + ").");
            }
            Path ultimo = buscarUltimoSql(dirRespaldos);
            if (ultimo == null || Files.size(ultimo) <= 0) {
                throw new IllegalStateException("No se encontró un archivo de respaldo SQL válido tras ejecutar --respaldar.");
            }
            ultimoRespaldo = ultimo.toAbsolutePath().toString();
            return ultimoRespaldo;
        }

        // Respaldo directo con mysqldump (busca en rutas estándar de Windows si no está en PATH)
        String mysqldump = resolverMysqldump(candidatosMysqldumpWindows(), esWindows());
        List<String> cmd = List.of(
                mysqldump,
                "-h", ctx.hostMysql(),
                "-P", String.valueOf(ctx.puertoMysql()),
                "-u", ctx.usuarioMysql(),
                "--single-transaction",
                "--routines",
                "--triggers",
                ctx.baseDatosMysql()
        );
        ProcessBuilder pb = new ProcessBuilder(cmd);
        if (ctx.claveMysql() != null && !ctx.claveMysql().isEmpty()) {
            pb.environment().put("MYSQL_PWD", ctx.claveMysql());
        }
        pb.redirectOutput(archivo.toFile());
        pb.redirectErrorStream(false);
        Process p = pb.start();
        int exit = p.waitFor();
        if (exit != 0 || !Files.isRegularFile(archivo) || Files.size(archivo) <= 0) {
            Files.deleteIfExists(archivo);
            throw new IllegalStateException("No se pudo generar el respaldo SQL con mysqldump (código " + exit + ").");
        }
        ultimoRespaldo = archivo.toAbsolutePath().toString();
        return ultimoRespaldo;
    }

    private String respaldarBinariosPrevios() throws IOException {
        Path dest = ctx.carpetaDestino();
        Path backup = dest.resolve("backup_anterior");
        Files.createDirectories(backup);
        String[] raices = {
                "Restaurante.jar", "RestauranteBackend.jar", "RestauranteCliente.jar", "RestauranteLauncher.jar",
                "VERSION.txt", "licencia.lic", "iniciar_restaurante.bat", "iniciar_backend.bat", "iniciar_cliente.bat",
                "iniciar_restaurante_silencioso.vbs"
        };
        for (String nombre : raices) {
            Path src = dest.resolve(nombre);
            if (Files.isRegularFile(src)) {
                Files.copy(src, backup.resolve(nombre), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Path libSrc = dest.resolve("lib");
        if (Files.isDirectory(libSrc)) {
            Path libDst = backup.resolve("lib");
            Files.createDirectories(libDst);
            try (Stream<Path> s = Files.list(libSrc)) {
                for (Path f : s.filter(Files::isRegularFile).toList()) {
                    Files.copy(f, libDst.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        return "Respaldo previo guardado en backup_anterior.";
    }

    private String prepararCarpeta() throws IOException {
        Path dest = ctx.carpetaDestino();
        Files.createDirectories(dest);
        Files.createDirectories(dest.resolve("respaldos"));
        Files.createDirectories(dest.resolve("logs"));
        Files.createDirectories(dest.resolve("facturas"));
        Files.createDirectories(dest.resolve("pdf"));
        return "Preparada: " + dest;
    }

    private String extraerPayload(boolean preservarDatosCliente) throws IOException {
        if (ctx.payloadZip() == null || !Files.isRegularFile(ctx.payloadZip())) {
            throw new IOException("No se encontró payload.zip del instalador.");
        }
        ExtractorPayload.extraer(ctx.payloadZip(), ctx.carpetaDestino(), preservarDatosCliente);
        // Asegura que nunca quede .env.example en la carpeta instalada
        Files.deleteIfExists(ctx.carpetaDestino().resolve(".env.example"));
        if (preservarDatosCliente && ctx.licenciaSeleccionada() != null && Files.isRegularFile(ctx.licenciaSeleccionada())) {
            Files.copy(ctx.licenciaSeleccionada(), ctx.carpetaDestino().resolve("licencia.lic"),
                    StandardCopyOption.REPLACE_EXISTING);
            return "Archivos extraídos y licencia.lic actualizada en " + ctx.carpetaDestino();
        }
        return "Archivos extraídos en " + ctx.carpetaDestino();
    }

    private String guardarLicenciaYEnv() throws IOException {
        Path dest = ctx.carpetaDestino();
        Path licDestino = dest.resolve("licencia.lic");
        if (ctx.modo() == ModoInstalacion.DEMO) {
            Path licDemo = dest.resolve("licencia_demo.lic");
            if (!Files.isRegularFile(licDemo)) {
                throw new IOException("Falta licencia_demo.lic dentro del paquete.");
            }
            Files.copy(licDemo, licDestino, StandardCopyOption.REPLACE_EXISTING);
        } else {
            if (ctx.licenciaSeleccionada() == null || !Files.isRegularFile(ctx.licenciaSeleccionada())) {
                throw new IOException("No se seleccionó un archivo licencia.lic válido.");
            }
            Files.copy(ctx.licenciaSeleccionada(), licDestino, StandardCopyOption.REPLACE_EXISTING);
        }
        String contenidoEnv = GeneradorEnvInstalador.generarContenido(
                ctx.hostMysql(), ctx.puertoMysql(), ctx.baseDatosMysql(), ctx.usuarioMysql(), ctx.claveMysql());
        Files.writeString(dest.resolve(".env"), contenidoEnv, StandardCharsets.UTF_8);
        Files.deleteIfExists(dest.resolve(".env.example"));
        return "Licencia y .env configurados (sin .env.example).";
    }

    private String crearEsquemaBd() throws Exception {
        String db = ctx.baseDatosMysql();
        String urlServidor = "jdbc:mysql://" + ctx.hostMysql() + ":" + ctx.puertoMysql()
                + "/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
        try (Connection con = DriverManager.getConnection(urlServidor, ctx.usuarioMysql(), ctx.claveMysql());
             Statement st = con.createStatement()) {
            if (ctx.respaldarYReiniciarBd()) {
                st.execute("DROP DATABASE IF EXISTS `" + db.replace("`", "") + "`");
            }
            st.execute("CREATE DATABASE IF NOT EXISTS `" + db.replace("`", "")
                    + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }

        String archivoSql = ctx.modo() == ModoInstalacion.DEMO ? "BD-con-platos.sql" : "BD.sql";
        Path sqlPath = ctx.carpetaDestino().resolve(archivoSql);
        if (!Files.isRegularFile(sqlPath)) {
            throw new IOException("Falta archivo SQL requerido: " + archivoSql);
        }
        String contenido = Files.readString(sqlPath, StandardCharsets.UTF_8);
        String urlDb = "jdbc:mysql://" + ctx.hostMysql() + ":" + ctx.puertoMysql() + "/" + db
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
        try (Connection con = DriverManager.getConnection(urlDb, ctx.usuarioMysql(), ctx.claveMysql());
             Statement st = con.createStatement()) {
            st.execute("SET NAMES utf8mb4");
            st.execute("SET UNIQUE_CHECKS = 0");
            st.execute("SET FOREIGN_KEY_CHECKS = 0");
            try {
                for (String stmt : dividirSentenciasSql(contenido)) {
                    st.execute(stmt);
                }
            } finally {
                try {
                    st.execute("SET FOREIGN_KEY_CHECKS = 1");
                    st.execute("SET UNIQUE_CHECKS = 1");
                } catch (Exception ignored) {
                }
            }
        }
        return "Esquema importado desde " + archivoSql + ".";
    }

    private String guardarDatosRestaurante() throws Exception {
        if (ctx.nombreRestaurante() == null || ctx.nombreRestaurante().isBlank()) {
            return "Sin nombre personalizado.";
        }
        Map<String, String> env = GeneradorEnvInstalador.leerEnv(ctx.carpetaDestino().resolve(".env"));
        String host = env.getOrDefault("DB_HOST", ctx.hostMysql());
        int port = Integer.parseInt(env.getOrDefault("DB_PORT", String.valueOf(ctx.puertoMysql())));
        String db = env.getOrDefault("DB_NAME", ctx.baseDatosMysql());
        String usr = env.getOrDefault("DB_USER", ctx.usuarioMysql());
        String pwd = env.getOrDefault("DB_PASSWORD", ctx.claveMysql());

        String urlDb = "jdbc:mysql://" + host + ":" + port + "/" + db
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
        try (Connection con = DriverManager.getConnection(urlDb, usr, pwd);
             PreparedStatement ps = con.prepareStatement(
                     "UPDATE config SET nombre = ?, ruc = COALESCE(NULLIF(?, ''), ruc) WHERE id = (SELECT id FROM (SELECT MIN(id) AS id FROM config) x)")) {
            ps.setString(1, ctx.nombreRestaurante().trim());
            ps.setString(2, ctx.rif() == null ? "" : ctx.rif().trim());
            ps.executeUpdate();
        }
        return "Datos del restaurante registrados.";
    }

    private String ejecutarCliRestaurante(String flag) throws Exception {
        Path jar = ctx.carpetaDestino().resolve("Restaurante.jar");
        Process p = new ProcessBuilder(javaEjecutable(), "-jar", jar.toString(), flag)
                .directory(ctx.carpetaDestino().toFile())
                .redirectErrorStream(true)
                .start();
        int exit = p.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("Falló ejecución de Restaurante.jar " + flag + " (código " + exit + ").");
        }
        return "Ejecutado " + flag + " correctamente.";
    }

    private String crearAccesoDirectoEInforme() throws Exception {
        if (esWindows()) {
            String psScript = "$ErrorActionPreference = 'Stop'\r\n"
                    + construirComandoAccesoDirectoEscritorioReal(ctx.carpetaDestino()) + "\r\n";
            Path tmpPs1 = Files.createTempFile("rest2026_shortcut_", ".ps1");
            try {
                // UTF-8 con BOM para compatibilidad con PowerShell 5.1 en Windows 10
                byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
                byte[] body = psScript.getBytes(StandardCharsets.UTF_8);
                byte[] full = new byte[bom.length + body.length];
                System.arraycopy(bom, 0, full, 0, bom.length);
                System.arraycopy(body, 0, full, bom.length, body.length);
                Files.write(tmpPs1, full);

                Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
                        "-File", tmpPs1.toAbsolutePath().toString())
                        .redirectErrorStream(true)
                        .start();
                String salida = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                int exit = p.waitFor();
                if (exit != 0) {
                    String detalle = salida.isEmpty() ? "" : ": " + salida;
                    throw new IllegalStateException("No se pudo crear el acceso directo en el Escritorio (código PowerShell "
                            + exit + ")" + detalle);
                }
            } finally {
                Files.deleteIfExists(tmpPs1);
            }
        }
        Files.createDirectories(ctx.carpetaEscritorio());
        String prefijo = ctx.escenario() == EscenarioInstalacion.ACTUALIZAR ? "ACTUALIZACION_" : "INSTALACION_";
        Path informe = ctx.carpetaEscritorio().resolve(prefijo + LocalDate.now() + ".txt");
        String texto = "Restaurante 2026 - Informe de " + ctx.escenario() + "\r\n"
                + "Fecha: " + LocalDateTime.now() + "\r\n"
                + "Carpeta: " + ctx.carpetaDestino() + "\r\n"
                + "Modo: " + ctx.modo() + "\r\n"
                + (ultimoRespaldo != null ? "Respaldo SQL: " + ultimoRespaldo + "\r\n" : "")
                + "Acceso inicial (instalación nueva): admin / admin\r\n"
                + "Guía de edición .env: " + ctx.carpetaDestino().resolve(EmpaquetadorPayloadWindows.NOMBRE_LEEME_ENV) + "\r\n";
        Files.writeString(informe, texto, StandardCharsets.UTF_8);
        return informe.toAbsolutePath().toString();
    }

    static String construirComandoAccesoDirectoPowerShell(Path carpetaDestino, Path archivoLnk) {
        String dir = normWin(carpetaDestino.toString());
        String lnk = normWin(archivoLnk.toString());
        String vbs = dir + "\\iniciar_restaurante_silencioso.vbs";
        String ico = dir + "\\icono_restaurante.ico,0";
        return "$ws = New-Object -ComObject WScript.Shell; "
                + "$s = $ws.CreateShortcut('" + escaparPs(lnk) + "'); "
                + "$s.TargetPath = \"$env:SystemRoot\\System32\\wscript.exe\"; "
                + "$s.Arguments = '\"" + escaparPs(vbs) + "\"'; "
                + "$s.WorkingDirectory = '" + escaparPs(dir) + "'; "
                + "$s.IconLocation = '" + escaparPs(ico) + "'; "
                + "$s.Save();";
    }

    static String construirComandoAccesoDirectoEscritorioReal(Path carpetaDestino) {
        String dir = normWin(carpetaDestino.toString());
        String vbs = dir + "\\iniciar_restaurante_silencioso.vbs";
        String ico = dir + "\\icono_restaurante.ico,0";
        return "$ws = New-Object -ComObject WScript.Shell; "
                + "$d = [Environment]::GetFolderPath('Desktop'); "
                + "if ([string]::IsNullOrWhiteSpace($d)) { $d = [Environment]::GetFolderPath('CommonDesktopDirectory'); }; "
                + "$lnk = Join-Path $d 'Restaurante 2026.lnk'; "
                + "$s = $ws.CreateShortcut($lnk); "
                + "$s.TargetPath = \"$env:SystemRoot\\System32\\wscript.exe\"; "
                + "$s.Arguments = '\"" + escaparPs(vbs) + "\"'; "
                + "$s.WorkingDirectory = '" + escaparPs(dir) + "'; "
                + "$s.IconLocation = '" + escaparPs(ico) + "'; "
                + "$s.Save(); "
                + "$pub = [Environment]::GetFolderPath('CommonDesktopDirectory'); "
                + "if (-not [string]::IsNullOrWhiteSpace($pub) -and $pub -ne $d) { "
                + "  try { Copy-Item -LiteralPath $lnk -Destination (Join-Path $pub 'Restaurante 2026.lnk') -Force -ErrorAction Stop } catch {} "
                + "}";
    }

    private static String normWin(String ruta) {
        String s = ruta.replace('/', '\\');
        while (s.endsWith("\\") && s.length() > 3) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String escaparPs(String valor) {
        return valor.replace("'", "''");
    }

    public static List<String> dividirSentenciasSql(String sql) {
        List<String> sentencias = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        boolean enStringSimple = false;
        boolean enStringDoble = false;
        boolean enComentarioLinea = false;
        boolean enComentarioBloque = false;
        boolean enComentarioCondicional = false;

        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            char next2 = i + 2 < sql.length() ? sql.charAt(i + 2) : '\0';

            if (enComentarioLinea) {
                if (c == '\n') enComentarioLinea = false;
                continue;
            }
            if (enComentarioBloque) {
                if (c == '*' && next == '/') {
                    enComentarioBloque = false;
                    i++;
                }
                continue;
            }
            if (!enStringSimple && !enStringDoble) {
                if (!enComentarioCondicional && c == '-' && next == '-'
                        && (next2 == ' ' || next2 == '\t' || next2 == '\r' || next2 == '\n' || next2 == '\0')) {
                    enComentarioLinea = true;
                    i++;
                    continue;
                }
                if (!enComentarioCondicional && c == '/' && next == '*') {
                    if (next2 == '!') {
                        enComentarioCondicional = true;
                        actual.append(c).append(next);
                        i++;
                        continue;
                    }
                    enComentarioBloque = true;
                    i++;
                    continue;
                }
                if (enComentarioCondicional && c == '*' && next == '/') {
                    enComentarioCondicional = false;
                    actual.append(c).append(next);
                    i++;
                    continue;
                }
            }
            if ((enStringSimple || enStringDoble) && c == '\\' && i + 1 < sql.length()) {
                actual.append(c).append(next);
                i++;
                continue;
            }
            if (c == '\'' && !enStringDoble) {
                enStringSimple = !enStringSimple;
            } else if (c == '"' && !enStringSimple) {
                enStringDoble = !enStringDoble;
            }
            if (c == ';' && !enStringSimple && !enStringDoble && !enComentarioCondicional) {
                String s = actual.toString().trim();
                if (!s.isEmpty()) sentencias.add(s);
                actual.setLength(0);
            } else {
                actual.append(c);
            }
        }
        String resto = actual.toString().trim();
        if (!resto.isEmpty()) sentencias.add(resto);
        return sentencias;
    }

    private static Path buscarUltimoSql(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".sql"))
                    .max((a, b) -> {
                        try {
                            return Files.getLastModifiedTime(a).compareTo(Files.getLastModifiedTime(b));
                        } catch (IOException ex) {
                            return 0;
                        }
                    })
                    .orElse(null);
        }
    }

    private static boolean esWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    static String resolverMysqldump(List<Path> candidatos, boolean permitirFallbackPath) {
        if (candidatos != null) {
            for (Path p : candidatos) {
                if (p != null && Files.isRegularFile(p)) {
                    return p.toAbsolutePath().toString();
                }
            }
        }
        return permitirFallbackPath ? "mysqldump.exe" : "mysqldump";
    }

    private static List<Path> candidatosMysqldumpWindows() {
        List<Path> lista = new ArrayList<>();
        String[] fijos = {
                "C:\\Program Files\\MySQL\\MySQL Server 8.4\\bin\\mysqldump.exe",
                "C:\\Program Files\\MySQL\\MySQL Server 8.3\\bin\\mysqldump.exe",
                "C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqldump.exe",
                "C:\\Program Files\\MySQL\\MySQL Server 5.7\\bin\\mysqldump.exe",
                "C:\\xampp\\mysql\\bin\\mysqldump.exe",
                "C:\\wamp64\\bin\\mysql\\mysql8.4.0\\bin\\mysqldump.exe",
                "C:\\laragon\\bin\\mysql\\mysql-8.0.30-winx64\\bin\\mysqldump.exe"
        };
        for (String f : fijos) {
            lista.add(Path.of(f));
        }
        return lista;
    }

    private static String javaEjecutable() {
        return Path.of(System.getProperty("java.home"), "bin", esWindows() ? "java.exe" : "java").toString();
    }
}
