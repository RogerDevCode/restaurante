package com.restaurante.backend.salud;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VerificadorSaludJdbcTest {

    @Mock
    private DataSource dataSource;
    @Mock
    private Connection connection;
    @Mock
    private PreparedStatement statement;
    @Mock
    private ResultSet resultSet;

    @Test
    void retornaTrueCuandoSelect1RespondeFilaYCierraRecursos() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT 1")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);

        VerificadorSaludJdbc verificador = new VerificadorSaludJdbc(dataSource, 1);

        assertThat(verificador.getAsBoolean()).isTrue();
        verify(statement).setQueryTimeout(1);
        verify(resultSet).close();
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void retornaFalseCuandoResultSetNoTieneFilas() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT 1")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(false);

        VerificadorSaludJdbc verificador = new VerificadorSaludJdbc(dataSource, 2);

        assertThat(verificador.getAsBoolean()).isFalse();
        verify(resultSet).close();
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void retornaFalseAnteSqlExceptionEnCualquierEtapaJdbc() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));
        assertThat(new VerificadorSaludJdbc(dataSource, 2).getAsBoolean()).isFalse();

        doReturn(connection).when(dataSource).getConnection();
        when(connection.prepareStatement("SELECT 1")).thenThrow(new SQLException("Prepare error"));
        assertThat(new VerificadorSaludJdbc(dataSource, 2).getAsBoolean()).isFalse();

        doReturn(statement).when(connection).prepareStatement("SELECT 1");
        doThrow(new SQLException("Timeout error")).when(statement).setQueryTimeout(2);
        assertThat(new VerificadorSaludJdbc(dataSource, 2).getAsBoolean()).isFalse();
        verify(statement).close();
        verify(connection, times(2)).close();
    }

    @Test
    void rechazaEsquemaDesactualizadoCuandoVersionEsMenorAV27() throws Exception {
        assertThat(VerificadorSaludJdbc.VERSION_ESQUEMA_MINIMA)
                .isEqualTo(com.restaurante.shared.config.VersionSistema.VERSION_ESQUEMA_BD);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT COALESCE(MAX(version), 0) FROM schema_migrations WHERE estado = 'APLICADA'"))
                .thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getInt(1)).thenReturn(26);

        assertThatThrownBy(() -> VerificadorSaludJdbc.verificarEsquemaCompatible(dataSource))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("versión 26")
                .hasMessageContaining("actualizar_sistema.bat");
    }

    @Test
    void aceptaEsquemaCuandoVersionEsV27() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT COALESCE(MAX(version), 0) FROM schema_migrations WHERE estado = 'APLICADA'"))
                .thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getInt(1)).thenReturn(27);

        VerificadorSaludJdbc.verificarEsquemaCompatible(dataSource);
    }

    @Test
    void rechazaArgumentosInvalidosYPropagaErroresNoJdbc() throws Exception {
        assertThatThrownBy(() -> new VerificadorSaludJdbc(null, 2)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new VerificadorSaludJdbc(dataSource, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VerificadorSaludJdbc(dataSource, -3)).isInstanceOf(IllegalArgumentException.class);

        when(dataSource.getConnection()).thenThrow(new IllegalStateException("Fallo inesperado"));
        assertThatThrownBy(() -> new VerificadorSaludJdbc(dataSource, 1).getAsBoolean())
                .isInstanceOf(IllegalStateException.class);
    }
}
