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
    public Optional<MesoneroActivoRow> buscarMesoneroActivoPorCodigo(String codigoRaw) {
        if (codigoRaw == null || codigoRaw.isBlank()) {
            return Optional.empty();
        }
        String codigo = codigoRaw.trim();
        String soloDigitos = codigo.replaceAll("[^0-9]", "");
        String sql = "SELECT id, cedula, nombre_completo FROM mesoneros WHERE activo=1 AND eliminado=0 ORDER BY id ASC";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int id = rs.getInt("id");
                String cedula = rs.getString("cedula") != null ? rs.getString("cedula").trim() : "";
                String nombre = rs.getString("nombre_completo");
                String digitosCedula = cedula.replaceAll("[^0-9]", "");
                if (String.valueOf(id).equals(codigo)
                        || cedula.equalsIgnoreCase(codigo)
                        || (!soloDigitos.isEmpty() && soloDigitos.length() >= 4 && soloDigitos.equals(digitosCedula))) {
                    return Optional.of(new MesoneroActivoRow(id, cedula, nombre));
                }
            }
            return Optional.empty();
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error buscando mesonero por código o cédula", ex);
        }
    }
}
