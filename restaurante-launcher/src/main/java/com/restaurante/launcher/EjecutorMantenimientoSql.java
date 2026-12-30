package com.restaurante.launcher;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Ejecuta scripts de mantenimiento operativo (limpiar_para_comenzar_hoy.sql, eliminar_ventas_y_tickets.sql)
 * sin requerir mysql.exe ni mysqldump.exe en el PATH: respalda primero con Restaurante.jar --respaldar,
 * ejecuta el SQL por JDBC cargando lib/mysql-connector-j-*.jar y revalida --migrate-db.
 */
public final class EjecutorMantenimientoSql {

    private EjecutorMantenimientoSql() {
    }

    public static void ejecutarConRespaldoPrevio(Path appDir, String archivoSqlNombre)
            throws IOException, InterruptedException, SQLException {
        Path archivoSql = resolverScriptSql(appDir, archivoSqlNombre);

        int rcRespaldo = LanzadorProcesos.ejecutarCliRestaurante(appDir, "--respaldar");
        if (rcRespaldo != 0) {
            throw new IOException("Falló el respaldo preventivo (--respaldar, código " + rcRespaldo + "). Se aborta.");
        }

        Map<String, String> env = LanzadorProcesos.cargarVariablesEnv(appDir);
        String url = resolverUrlJdbc(env);
        String user = valorO(env, "DB_USER", valorO(env, "MYSQL_USER", "restaurante_app"));
        String pass = valorO(env, "DB_PASSWORD", valorO(env, "MYSQL_PASSWORD", ""));
        if (pass.isEmpty()) {
            throw new IOException("No hay DB_PASSWORD configurada en .env");
        }

        Path driverJar = buscarDriverMysql(appDir);
        List<String> sentencias = parsearSentenciasSql(Files.readString(archivoSql, StandardCharsets.UTF_8));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{driverJar.toUri().toURL()},
                EjecutorMantenimientoSql.class.getClassLoader())) {
            Driver driver = (Driver) Class.forName("com.mysql.cj.jdbc.Driver", true, loader)
                    .getDeclaredConstructor().newInstance();
            Properties props = new Properties();
            props.setProperty("user", user);
            props.setProperty("password", pass);
            try (Connection con = driver.connect(url, props)) {
                if (con == null) {
                    throw new SQLException("El driver MySQL no aceptó la URL: " + url);
                }
                con.setAutoCommit(false);
                try (Statement st = con.createStatement()) {
                    for (String sql : sentencias) {
                        st.execute(sql);
                    }
                    con.commit();
                } catch (SQLException ex) {
                    con.rollback();
                    throw ex;
                }
            }
        } catch (ReflectiveOperationException ex) {
            throw new IOException("No se pudo cargar el driver JDBC MySQL desde " + driverJar, ex);
        }

        int rcMigrar = LanzadorProcesos.ejecutarCliRestaurante(appDir, "--migrate-db");
        if (rcMigrar != 0) {
            throw new IOException("Falló --migrate-db tras la limpieza (código " + rcMigrar + ")");
        }
    }

    static Path resolverScriptSql(Path appDir, String archivoSqlNombre) throws IOException {
        Path enMantenimiento = appDir.resolve("mantenimiento_avanzado").resolve(archivoSqlNombre);
        if (Files.isRegularFile(enMantenimiento)) {
            return enMantenimiento;
        }
        Path enRaiz = appDir.resolve(archivoSqlNombre);
        if (Files.isRegularFile(enRaiz)) {
            return enRaiz;
        }
        throw new IOException("No se encontró el script SQL: " + archivoSqlNombre + " en " + appDir);
    }

    static List<String> parsearSentenciasSql(String contenido) {
        StringBuilder actual = new StringBuilder();
        List<String> sentencias = new ArrayList<>();
        for (String linea : contenido.split("\\R")) {
            String trimmed = linea.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("--") || trimmed.startsWith("#")) {
                continue;
            }
            actual.append(linea).append('\n');
            if (trimmed.endsWith(";")) {
                String sql = actual.toString().trim();
                if (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                if (!sql.isEmpty()) {
                    sentencias.add(sql);
                }
                actual.setLength(0);
            }
        }
        String resto = actual.toString().trim();
        if (!resto.isEmpty()) {
            sentencias.add(resto);
        }
        return sentencias;
    }

    private static Path buscarDriverMysql(Path appDir) throws IOException {
        Path libDir = appDir.resolve("lib");
        if (Files.isDirectory(libDir)) {
            try (Stream<Path> s = Files.list(libDir)) {
                var opt = s.filter(p -> p.getFileName().toString().startsWith("mysql-connector")
                        && p.getFileName().toString().endsWith(".jar")).findFirst();
                if (opt.isPresent()) {
                    return opt.get();
                }
            }
        }
        throw new IOException("No se encontró mysql-connector-j-*.jar en " + libDir);
    }

    private static String resolverUrlJdbc(Map<String, String> env) {
        String url = env.get("DB_URL");
        if (url != null && !url.isBlank()) {
            return url.trim();
        }
        String host = valorO(env, "DB_HOST", valorO(env, "MYSQL_HOST", "127.0.0.1"));
        String port = valorO(env, "DB_PORT", valorO(env, "MYSQL_PORT", "3306"));
        String db = valorO(env, "DB_NAME", valorO(env, "MYSQL_DATABASE", "restaurante"));
        return "jdbc:mysql://" + host + ":" + port + "/" + db
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    }

    private static String valorO(Map<String, String> env, String clave, String defecto) {
        String v = env.get(clave);
        return (v != null && !v.isBlank()) ? v.trim() : defecto;
    }
}
