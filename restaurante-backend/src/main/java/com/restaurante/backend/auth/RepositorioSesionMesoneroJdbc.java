package com.restaurante.backend.auth;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;

/** Consulta la credencial HMAC guardada por el servidor PWA y verifica que el mesonero siga activo. */
public final class RepositorioSesionMesoneroJdbc implements RepositorioSesionMesoneroBackend {
    private final DataSource dataSource;

    public RepositorioSesionMesoneroJdbc(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
    }

    @Override
    public Optional<String> claveActualHex() {
        String sql = "SELECT valor FROM configuracion_sistema WHERE clave='api_tablets_jwt_secret'";
        try (Connection con=dataSource.getConnection(); PreparedStatement ps=con.prepareStatement(sql); ResultSet rs=ps.executeQuery()) {
            return rs.next() ? Optional.ofNullable(rs.getString(1)) : Optional.empty();
        } catch(SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando la clave de sesión PWA", ex);
        }
    }

    @Override
    public Optional<String> nombreMesoneroActivo(int idMesonero) {
        String sql = "SELECT nombre_completo FROM mesoneros WHERE id=? AND activo=1 AND eliminado=0";
        try (Connection con=dataSource.getConnection(); PreparedStatement ps=con.prepareStatement(sql)) {
            ps.setInt(1,idMesonero);
            try(ResultSet rs=ps.executeQuery()) { return rs.next()?Optional.ofNullable(rs.getString(1)):Optional.empty(); }
        } catch(SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error verificando mesonero activo", ex);
        }
    }
}
