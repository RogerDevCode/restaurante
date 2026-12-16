package com.restaurante.backend.auth;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;

import javax.sql.DataSource;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/** Consulta y asegura la credencial HMAC del servidor PWA y verifica mesoneros activos. */
public final class RepositorioSesionMesoneroJdbc implements RepositorioSesionMesoneroBackend {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final DataSource dataSource;

    public RepositorioSesionMesoneroJdbc(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
    }

    @Override
    public Optional<String> claveActualHex() {
        String sql = "SELECT valor FROM configuracion_sistema WHERE clave='api_tablets_jwt_secret'";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.ofNullable(rs.getString(1)) : Optional.empty();
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando la clave de sesión PWA", ex);
        }
    }

    @Override
    public Optional<String> asegurarClaveActualHex() {
        Optional<String> actual = claveActualHex();
        if (actual.isPresent() && actual.get().trim().matches("^[0-9a-fA-F]{64}$")) {
            return Optional.of(actual.get().trim());
        }
        byte[] nuevo = new byte[32];
        RANDOM.nextBytes(nuevo);
        String hex = HexFormat.of().formatHex(nuevo);
        String sqlUpsert = "INSERT INTO configuracion_sistema (clave, valor, descripcion) "
                + "VALUES ('api_tablets_jwt_secret', ?, 'Secreto HMAC-SHA256 para sesiones PWA de mesoneros') "
                + "ON DUPLICATE KEY UPDATE valor = IF(CHAR_LENGTH(TRIM(valor)) = 64, TRIM(valor), VALUES(valor))";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sqlUpsert)) {
            ps.setString(1, hex);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error asegurando la clave de sesión PWA", ex);
        }
        return claveActualHex().map(String::trim);
    }

    @Override
    public Optional<String> nombreMesoneroActivo(int idMesonero) {
        String sql = "SELECT nombre_completo FROM mesoneros WHERE id=? AND activo=1 AND eliminado=0";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idMesonero);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.ofNullable(rs.getString(1)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error verificando mesonero activo", ex);
        }
    }

    @Override
    public java.util.List<MesoneroActivoRow> listarMesonerosActivosConPin() {
        String sql = "SELECT m.id, m.cedula, m.nombre_completo, cs.valor AS pin_hash "
                + "FROM mesoneros m "
                + "LEFT JOIN configuracion_sistema cs ON cs.clave = CONCAT('seguridad.mesonero.pin.', m.id) "
                + "WHERE m.activo = 1 AND m.eliminado = 0 ORDER BY m.id ASC";
        java.util.List<MesoneroActivoRow> lista = new java.util.ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String pinHash = rs.getString("pin_hash");
                lista.add(new MesoneroActivoRow(
                        rs.getInt("id"),
                        rs.getString("cedula") != null ? rs.getString("cedula").trim() : "",
                        rs.getString("nombre_completo"),
                        pinHash != null ? pinHash.trim() : ""
                ));
            }
            return lista;
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error cargando mesoneros activos", ex);
        }
    }

    @Override
    public void registrarTokenMesoneroRevocado(String jti, long expiraEnMs) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        String sql = "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE valor = GREATEST(CAST(COALESCE(NULLIF(valor, ''), '0') AS UNSIGNED), CAST(VALUES(valor) AS UNSIGNED))";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, "seguridad.revocacion.mesonero.jti." + jti.trim());
            ps.setString(2, String.valueOf(Math.max(0L, expiraEnMs)));
            ps.setString(3, "Token PWA de mesonero revocado por cierre de sesión");
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error revocando token de mesonero", ex);
        }
    }

    @Override
    public boolean esTokenMesoneroRevocado(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        String sql = "SELECT valor FROM configuracion_sistema WHERE clave = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, "seguridad.revocacion.mesonero.jti." + jti.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error verificando revocación de token mesonero", ex);
        }
    }

    @Override
    public void guardarCorteRevocacionMesonero(int idMesonero, long corteMs) {
        if (idMesonero <= 0) {
            return;
        }
        String clave = "seguridad.revocacion.mesonero." + idMesonero;
        String sql = "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE valor = GREATEST(CAST(COALESCE(NULLIF(valor, ''), '0') AS UNSIGNED), CAST(VALUES(valor) AS UNSIGNED))";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, clave);
            ps.setString(2, String.valueOf(Math.max(0L, corteMs)));
            ps.setString(3, "Corte durable de revocación de sesión PWA para mesonero #" + idMesonero);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error persistiendo revocación de mesonero", ex);
        }
    }

    @Override
    public long obtenerCorteRevocacionMesonero(int idMesonero) {
        if (idMesonero <= 0) {
            return 0L;
        }
        String sql = "SELECT valor FROM configuracion_sistema WHERE clave = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, "seguridad.revocacion.mesonero." + idMesonero);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return 0L;
                }
                String raw = rs.getString(1);
                if (raw == null || raw.isBlank()) {
                    return 0L;
                }
                try {
                    return Long.parseLong(raw.trim());
                } catch (NumberFormatException ex) {
                    return 0L;
                }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error leyendo revocación de mesonero", ex);
        }
    }
}
