package com.restaurante.backend.auth;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RepositorioAutenticacionJdbcTest {

    @Mock
    private DataSource dataSource;
    @Mock
    private Connection connection;
    @Mock
    private PreparedStatement statement;
    @Mock
    private ResultSet resultSet;

    @Test
    void administradorRecibeTodosLosPermisosSinConsultarTablaConfiguracion() {
        RepositorioAutenticacionJdbc repo = new RepositorioAutenticacionJdbc(dataSource);

        Set<String> permisos = repo.cargarPermisosRol("Administrador");

        assertThat(permisos).contains("COBRAR_PEDIDOS", "GESTIONAR_USUARIOS", "ANULAR_FACTURA_COBRADA");
        assertThat(repo.cargarPermisosRol("RolDesconocido")).isEmpty();
    }

    @Test
    void rolNoAdminFiltraPermisosSoloAdministradorYDeniegaSiMatrizEstaVacia() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);

        when(resultSet.next()).thenReturn(false);
        RepositorioAutenticacionJdbc repo = new RepositorioAutenticacionJdbc(dataSource);
        assertThat(repo.cargarPermisosRol("Cajero")).isEmpty();

        when(resultSet.next()).thenReturn(true, true, true, false);
        when(resultSet.getString("clave")).thenReturn(
                "seguridad.rol.cajero.cobrar_pedidos",
                "seguridad.rol.cajero.anular_factura_cobrada",
                "seguridad.rol.cajero.consultar_historial"
        );
        when(resultSet.getString("valor")).thenReturn("1", "1", "0");

        Set<String> permisos = repo.cargarPermisosRol("Cajero");
        assertThat(permisos).containsExactly("COBRAR_PEDIDOS");
        verify(statement, times(2)).executeQuery();
    }

    @Test
    void buscarPorIdentificadorYPorIdMapeanUsuarioYEstadoActivo() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getInt("id")).thenReturn(12);
        when(resultSet.getString("nombre")).thenReturn("Cajero1");
        when(resultSet.getString("correo")).thenReturn("cajero@rest.local");
        when(resultSet.getString("pass")).thenReturn("hash");
        when(resultSet.getString("rol")).thenReturn("Cajero");
        when(resultSet.getBoolean("activo")).thenReturn(true);

        RepositorioAutenticacionJdbc repo = new RepositorioAutenticacionJdbc(dataSource);
        Optional<RepositorioAutenticacion.UsuarioAuthRegistro> encontrado = repo.buscarPorIdentificador("cajero@rest.local");

        assertThat(encontrado).isPresent();
        assertThat(encontrado.get().id()).isEqualTo(12);
        assertThat(encontrado.get().activo()).isTrue();
        assertThat(repo.buscarPorId(999)).isEmpty();
    }

    @Test
    void registraIntentoFallidoEnTransaccionForUpdateReintentaDeadlockYUsaCasEnPassword() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getInt("intentos")).thenReturn(4);
        when(resultSet.getLong("bloqueado_hasta_ms")).thenReturn(0L);
        when(statement.executeUpdate()).thenThrow(new SQLException("Deadlock found", "40001", 1213)).thenReturn(1);

        RepositorioAutenticacionJdbc repo = new RepositorioAutenticacionJdbc(dataSource);
        repo.registrarIntentoFallidoAtomico(7, 5, 30_000L, 1_000_000L);

        verify(connection, times(2)).setAutoCommit(false);
        verify(connection).rollback();
        verify(connection).commit();
        verify(connection, times(2)).prepareStatement(contains("FOR UPDATE"));
        verify(statement, times(2)).setInt(2, 5);
        verify(statement, times(2)).setLong(3, 1_030_000L);

        repo.actualizarHashPasswordSiCoincide(7, "admin", "pbkdf2-sha256$600000$s$h");
        verify(connection).prepareStatement(contains("BINARY pass = BINARY ?"));

        // Bloqueo ya vencido (bloqueado_hasta_ms <= ahoraMs) debe reiniciar intentos a 1 y limpiar bloqueo
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getInt("intentos")).thenReturn(5);
        when(resultSet.getLong("bloqueado_hasta_ms")).thenReturn(500_000L);
        when(statement.executeUpdate()).thenReturn(1);
        repo.registrarIntentoFallidoAtomico(7, 5, 30_000L, 1_000_000L);
        verify(statement).setInt(2, 1);
        verify(statement).setLong(3, 0L);

        // Error SQL de conectividad / transitorio se traduce a 503 SERVICIO_NO_DISPONIBLE
        org.mockito.Mockito.doThrow(new SQLTransientConnectionException("DB caída"))
                .when(dataSource).getConnection();
        assertThatThrownBy(() -> repo.buscarPorIdentificador("a"))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));

        org.mockito.Mockito.doThrow(new SQLException("Socket closed", "08003"))
                .when(dataSource).getConnection();
        assertThatThrownBy(() -> repo.buscarPorId(1))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));

        // Error SQL no transitorio (ej. sintaxis 42000) permanece como IllegalStateException (HTTP 500)
        org.mockito.Mockito.doThrow(new SQLException("Syntax error", "42000"))
                .when(dataSource).getConnection();
        assertThatThrownBy(() -> repo.buscarPorIdentificador("a")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RepositorioAutenticacionJdbc(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void purgaJtiExpiradosYFallaCerradoAnteValorCorruptoDeCorte() throws Exception {
        java.time.Clock relojFijo = java.time.Clock.fixed(java.time.Instant.ofEpochMilli(500_000L), java.time.ZoneOffset.UTC);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);

        RepositorioAutenticacionJdbc repo = new RepositorioAutenticacionJdbc(dataSource, relojFijo);
        repo.registrarTokenRevocado("jti-nuevo", 900_000L);
        verify(connection).prepareStatement(contains("DELETE FROM configuracion_sistema WHERE clave LIKE 'seguridad.revocacion.jti.%'"));
        verify(statement).setLong(1, 500_000L);
        verify(statement).setString(1, "seguridad.revocacion.jti.jti-nuevo");
        verify(statement).setString(2, "900000");

        when(resultSet.next()).thenReturn(true, true);
        when(resultSet.getString(1)).thenReturn("corrupto-no-numerico", "-15");
        assertThat(repo.obtenerCorteRevocacionUsuario(9)).isEqualTo(Long.MAX_VALUE);
        assertThat(repo.obtenerCorteRevocacionRol("Cajero")).isEqualTo(Long.MAX_VALUE);
    }
}
