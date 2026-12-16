package com.restaurante.backend.auth;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Repositorio JDBC transaccional de usuarios, intentos de login y permisos de rol. */
public final class RepositorioAutenticacionJdbc implements RepositorioAutenticacion {

    private static final int MAX_REINTENTOS_DEADLOCK = 3;

    private final DataSource dataSource;
    private final Clock clock;

    public RepositorioAutenticacionJdbc(DataSource dataSource) {
        this(dataSource, Clock.systemUTC());
    }

    public RepositorioAutenticacionJdbc(DataSource dataSource, Clock clock) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    @Override
    public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String identificador) {
        String sql = """
                SELECT id, nombre, correo, pass, rol, COALESCE(activo, 1) AS activo
                FROM usuarios
                WHERE correo = ? OR nombre = ?
                ORDER BY (correo = ?) DESC, id ASC
                LIMIT 1
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, identificador);
            ps.setString(2, identificador);
            ps.setString(3, identificador);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearUsuario(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw traducirErrorSql("Error consultando usuario por identificador", ex);
        }
    }

    @Override
    public Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId) {
        String sql = """
                SELECT id, nombre, correo, pass, rol, COALESCE(activo, 1) AS activo
                FROM usuarios
                WHERE id = ?
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, usuarioId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearUsuario(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw traducirErrorSql("Error consultando usuario por id", ex);
        }
    }

    @Override
    public boolean estaBloqueado(int usuarioId, long ahoraMs) {
        String sql = "SELECT bloqueado_hasta_ms FROM login_intentos WHERE usuario_id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, usuarioId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong("bloqueado_hasta_ms") > ahoraMs;
            }
        } catch (SQLException ex) {
            throw traducirErrorSql("Error verificando bloqueo de usuario", ex);
        }
    }

    @Override
    public void registrarIntentoFallidoAtomico(int usuarioId, int maxIntentos, long duracionBloqueoMs, long ahoraMs) {
        for (int reintento = 1; reintento <= MAX_REINTENTOS_DEADLOCK; reintento++) {
            try (Connection con = dataSource.getConnection()) {
                boolean autoCommitPrevio = con.getAutoCommit();
                con.setAutoCommit(false);
                try {
                    int intentosActuales = 0;
                    long bloqueadoHastaActual = 0;
                    try (PreparedStatement psSel = con.prepareStatement(
                            "SELECT intentos, bloqueado_hasta_ms FROM login_intentos WHERE usuario_id = ? FOR UPDATE")) {
                        psSel.setInt(1, usuarioId);
                        try (ResultSet rs = psSel.executeQuery()) {
                            if (rs.next()) {
                                intentosActuales = rs.getInt("intentos");
                                bloqueadoHastaActual = rs.getLong("bloqueado_hasta_ms");
                            }
                        }
                    }

                    // Si ya había bloqueo activo por otra petición paralela, no reiniciarlo ni sobrescribirlo.
                    if (bloqueadoHastaActual > ahoraMs) {
                        con.commit();
                        return;
                    }
                    int base = (bloqueadoHastaActual > 0) ? 0 : intentosActuales;
                    int nuevosIntentos = base + 1;
                    long nuevoBloqueo = nuevosIntentos >= maxIntentos ? ahoraMs + duracionBloqueoMs : 0L;

                    try (PreparedStatement psUpsert = con.prepareStatement("""
                            INSERT INTO login_intentos (usuario_id, intentos, bloqueado_hasta_ms)
                            VALUES (?, ?, ?)
                            ON DUPLICATE KEY UPDATE intentos = VALUES(intentos), bloqueado_hasta_ms = VALUES(bloqueado_hasta_ms)
                            """)) {
                        psUpsert.setInt(1, usuarioId);
                        psUpsert.setInt(2, nuevosIntentos);
                        psUpsert.setLong(3, nuevoBloqueo);
                        psUpsert.executeUpdate();
                    }
                    con.commit();
                    return;
                } catch (SQLException exTx) {
                    try {
                        con.rollback();
                    } catch (SQLException rb) {
                        exTx.addSuppressed(rb);
                    }
                    if (esDeadlock(exTx) && reintento < MAX_REINTENTOS_DEADLOCK) {
                        continue;
                    }
                    throw exTx;
                } finally {
                    try {
                        con.setAutoCommit(autoCommitPrevio);
                    } catch (SQLException ignored) {
                    }
                }
            } catch (SQLException ex) {
                if (esDeadlock(ex) && reintento < MAX_REINTENTOS_DEADLOCK) {
                    continue;
                }
                throw traducirErrorSql("Error registrando intento fallido de login", ex);
            }
        }
    }

    @Override
    public void limpiarIntentos(int usuarioId) {
        String sql = "DELETE FROM login_intentos WHERE usuario_id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, usuarioId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw traducirErrorSql("Error limpiando intentos de login", ex);
        }
    }

    @Override
    public void actualizarHashPasswordSiCoincide(int usuarioId, String passwordEsperada, String hashActualizado) {
        String sql = "UPDATE usuarios SET pass = ? WHERE id = ? AND BINARY pass = BINARY ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, hashActualizado);
            ps.setInt(2, usuarioId);
            ps.setString(3, passwordEsperada);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw traducirErrorSql("Error actualizando hash de contraseña", ex);
        }
    }

    @Override
    public Set<String> cargarPermisosRol(String rol) {
        if (!CatalogoRolesPermisos.esRolReconocido(rol)) {
            return Set.of();
        }
        String rolNormalizado = rol.trim();
        if (CatalogoRolesPermisos.ROL_ADMINISTRADOR.equals(rolNormalizado)) {
            return CatalogoRolesPermisos.todosLosPermisos();
        }
        String sql = "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE 'seguridad.rol.%'";
        Map<String, String> valores = new HashMap<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                valores.put(rs.getString("clave"), rs.getString("valor"));
            }
        } catch (SQLException ex) {
            throw traducirErrorSql("Error cargando matriz de permisos", ex);
        }
        return CatalogoRolesPermisos.resolverPermisos(rolNormalizado, valores);
    }

    private static RuntimeException traducirErrorSql(String operacion, SQLException ex) {
        return ErroresJdbcBackend.traducirErrorSql(operacion, ex);
    }

    @Override
    public void guardarCorteRevocacionUsuario(int usuarioId, long corteMs) {
        if (usuarioId <= 0) {
            return;
        }
        guardarCorteConfiguracion("seguridad.revocacion.usuario." + usuarioId, corteMs,
                "Corte durable de revocación de sesiones para usuario #" + usuarioId);
    }

    @Override
    public long obtenerCorteRevocacionUsuario(int usuarioId) {
        if (usuarioId <= 0) {
            return 0L;
        }
        return obtenerCorteConfiguracion("seguridad.revocacion.usuario." + usuarioId);
    }

    @Override
    public void guardarCorteRevocacionRol(String rol, long corteMs) {
        if (rol == null || rol.isBlank()) {
            return;
        }
        String clave = "seguridad.revocacion.rol." + rol.trim().toLowerCase(java.util.Locale.ROOT);
        guardarCorteConfiguracion(clave, corteMs, "Corte durable de revocación de sesiones para rol " + rol.trim());
    }

    @Override
    public long obtenerCorteRevocacionRol(String rol) {
        if (rol == null || rol.isBlank()) {
            return 0L;
        }
        return obtenerCorteConfiguracion("seguridad.revocacion.rol." + rol.trim().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public void registrarTokenRevocado(String idToken, long expiraEnMs) {
        if (idToken == null || idToken.isBlank()) {
            return;
        }
        String sqlPurga = "DELETE FROM configuracion_sistema WHERE clave LIKE 'seguridad.revocacion.jti.%' "
                + "AND valor REGEXP '^[0-9]+$' AND CAST(valor AS UNSIGNED) <= ?";
        String sqlUpsert = "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE valor = GREATEST("
                + "IF(valor REGEXP '^[0-9]+$', CAST(valor AS UNSIGNED), 0), CAST(VALUES(valor) AS UNSIGNED))";
        long ahoraMs = clock.instant().toEpochMilli();
        try (Connection con = dataSource.getConnection()) {
            try (PreparedStatement psPurga = con.prepareStatement(sqlPurga)) {
                psPurga.setLong(1, ahoraMs);
                psPurga.executeUpdate();
            }
            try (PreparedStatement psUpsert = con.prepareStatement(sqlUpsert)) {
                psUpsert.setString(1, "seguridad.revocacion.jti." + idToken.trim());
                psUpsert.setString(2, String.valueOf(Math.max(0L, expiraEnMs)));
                psUpsert.setString(3, "Token Bearer revocado por cierre de sesión");
                psUpsert.executeUpdate();
            }
        } catch (SQLException ex) {
            throw traducirErrorSql("Error persistiendo corte de revocación de sesión", ex);
        }
    }

    @Override
    public boolean esTokenRevocado(String idToken) {
        if (idToken == null || idToken.isBlank()) {
            return false;
        }
        return obtenerCorteConfiguracion("seguridad.revocacion.jti." + idToken.trim()) > 0L;
    }

    private void guardarCorteConfiguracion(String clave, long corteMs, String descripcion) {
        String sql = "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE valor = GREATEST("
                + "IF(valor REGEXP '^[0-9]+$', CAST(valor AS UNSIGNED), 0), CAST(VALUES(valor) AS UNSIGNED))";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, clave);
            ps.setString(2, String.valueOf(Math.max(0L, corteMs)));
            ps.setString(3, descripcion);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw traducirErrorSql("Error persistiendo corte de revocación de sesión", ex);
        }
    }

    private long obtenerCorteConfiguracion(String clave) {
        String sql = "SELECT valor FROM configuracion_sistema WHERE clave = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, clave);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return 0L;
                }
                String raw = rs.getString(1);
                if (raw == null || raw.isBlank()) {
                    return 0L;
                }
                try {
                    long parsed = Long.parseLong(raw.trim());
                    return parsed < 0L ? Long.MAX_VALUE : parsed;
                } catch (NumberFormatException ex) {
                    return Long.MAX_VALUE;
                }
            }
        } catch (SQLException ex) {
            throw traducirErrorSql("Error leyendo corte de revocación de sesión", ex);
        }
    }

    private static boolean esDeadlock(SQLException ex) {
        return ErroresJdbcBackend.esDeadlock(ex);
    }

    private static UsuarioAuthRegistro mapearUsuario(ResultSet rs) throws SQLException {
        String rol = rs.getString("rol");
        return new UsuarioAuthRegistro(
                rs.getInt("id"),
                rs.getString("nombre"),
                rs.getString("correo"),
                rs.getString("pass"),
                rol != null ? rol.trim() : null,
                rs.getBoolean("activo")
        );
    }
}
