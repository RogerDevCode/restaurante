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
    void retornaTrueCuandoSelect1RespondeFila() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT 1")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);

        VerificadorSaludJdbc verificador = new VerificadorSaludJdbc(dataSource, 2);

        assertThat(verificador.estaDisponible()).isTrue();
        verify(statement).setQueryTimeout(2);
    }

    @Test
    void retornaFalseCuandoFallaConexionJdbc() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        VerificadorSaludJdbc verificador = new VerificadorSaludJdbc(dataSource, 2);

        assertThat(verificador.estaDisponible()).isFalse();
    }

    @Test
    void rechazaTimeoutNoPositivo() {
        assertThatThrownBy(() -> new VerificadorSaludJdbc(dataSource, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
