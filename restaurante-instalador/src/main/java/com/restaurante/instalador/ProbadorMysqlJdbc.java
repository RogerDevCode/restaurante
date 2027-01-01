package com.restaurante.instalador;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Conector real JDBC contra MySQL para probar credenciales, detectar si la BD
 * ya tiene tablas con datos y leer schema_migrations.
 */
public final class ProbadorMysqlJdbc {

    private ProbadorMysqlJdbc() {
    }

    public static ResultadoPruebaMysql probar(String host, int puerto, String baseDatos, String usuario, String clave) {
        String db = baseDatos == null ? "" : baseDatos.trim();
        if (db.isEmpty()) {
            return new ResultadoPruebaMysql(false, false, "Indique el nombre de la base de datos.");
        }
        String urlServidor = "jdbc:mysql://" + host.trim() + ":" + puerto
                + "/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectTimeout=5000&socketTimeout=8000";
        try (Connection con = DriverManager.getConnection(urlServidor, usuario.trim(), clave == null ? "" : clave)) {
            boolean existeBd;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = ?")) {
                ps.setString(1, db);
                try (ResultSet rs = ps.executeQuery()) {
                    existeBd = rs.next() && rs.getInt(1) > 0;
                }
            }
            if (!existeBd) {
                return new ResultadoPruebaMysql(true, false,
                        "Conexión OK · la BD '" + db + "' se creará durante la instalación.");
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ?")) {
                ps.setString(1, db);
                try (ResultSet rs = ps.executeQuery()) {
                    int tablas = rs.next() ? rs.getInt(1) : 0;
                    if (tablas > 0) {
                        return new ResultadoPruebaMysql(true, true,
                                "La BD '" + db + "' ya existe con " + tablas + (tablas == 1 ? " tabla." : " tablas."));
                    }
                }
            }
            return new ResultadoPruebaMysql(true, false,
                    "Conexión OK · la BD '" + db + "' está vacía y lista.");
        } catch (Exception ex) {
            return new ResultadoPruebaMysql(false, false,
                    "No se pudo conectar a MySQL: " + ex.getMessage());
        }
    }

    public static Integer leerVersionEsquema(String host, int puerto, String baseDatos, String usuario, String clave) {
        String url = "jdbc:mysql://" + host.trim() + ":" + puerto + "/" + baseDatos.trim()
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectTimeout=4000&socketTimeout=6000";
        try (Connection con = DriverManager.getConnection(url, usuario.trim(), clave == null ? "" : clave);
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_migrations WHERE estado = 'APLICADA'")) {
            if (rs.next()) {
                int v = rs.getInt(1);
                return rs.wasNull() ? null : v;
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
