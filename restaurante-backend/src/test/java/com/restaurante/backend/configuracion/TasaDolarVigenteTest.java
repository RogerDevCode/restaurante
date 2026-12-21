package com.restaurante.backend.configuracion;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SSOT backend: el helper único {@link TasaDolarVigente} lee config y KV (orden de
 * bloqueo canónico) y resuelve con precedencia KV &gt; config.
 */
class TasaDolarVigenteTest {

    private Connection con;
    private PreparedStatement psConfig;
    private PreparedStatement psKv;
    private ResultSet rsConfig;
    private ResultSet rsKv;

    @BeforeEach
    void setUp() throws Exception {
        con = mock(Connection.class);
        psConfig = mock(PreparedStatement.class);
        psKv = mock(PreparedStatement.class);
        rsConfig = mock(ResultSet.class);
        rsKv = mock(ResultSet.class);
        when(con.prepareStatement(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM configuracion_sistema")) {
                return psKv;
            }
            return psConfig;
        });
        when(psConfig.executeQuery()).thenReturn(rsConfig);
        when(psKv.executeQuery()).thenReturn(rsKv);
    }

    private void fijarConfig(String tasa) throws Exception {
        when(rsConfig.next()).thenReturn(true);
        when(rsConfig.getBigDecimal("tasa_dolar")).thenReturn(tasa == null ? null : new BigDecimal(tasa));
    }

    private void fijarKv(String valor, Instant actualizado) throws Exception {
        when(rsKv.next()).thenReturn(true);
        when(rsKv.getString("valor")).thenReturn(valor);
        when(rsKv.getTimestamp("actualizado_en")).thenReturn(
                actualizado == null ? null : Timestamp.from(actualizado));
    }

    @Test
    void kvGanaSobreConfigYSinBloqueoNoAgregaForUpdate() throws Exception {
        fijarConfig("1014.0000");
        fijarKv("947.4000", Instant.parse("2026-12-20T13:00:00Z"));

        var lectura = TasaDolarVigente.leer(con, false);

        assertThat(lectura.tasa()).isEqualByComparingTo("947.4000");
        assertThat(lectura.actualizadoEnKv()).isEqualTo(Instant.parse("2026-12-20T13:00:00Z"));
        ArgumentCaptor<String> sqls = ArgumentCaptor.forClass(String.class);
        verify(con, org.mockito.Mockito.atLeast(2)).prepareStatement(sqls.capture());
        assertThat(sqls.getAllValues()).allMatch(s -> !s.contains("FOR UPDATE"));
    }

    @Test
    void kvInvalidoUsaConfigYBloqueoAgregaForUpdate() throws Exception {
        fijarConfig("1014.0000");
        fijarKv("0.0000", null);

        var lectura = TasaDolarVigente.leer(con, true);

        assertThat(lectura.tasa()).isEqualByComparingTo("1014.0000");
        assertThat(lectura.actualizadoEnKv()).isNull();
        ArgumentCaptor<String> sqls = ArgumentCaptor.forClass(String.class);
        verify(con, org.mockito.Mockito.atLeast(2)).prepareStatement(sqls.capture());
        assertThat(sqls.getAllValues()).allMatch(s -> s.contains("FOR UPDATE"));
    }

    @Test
    void ambasFuentesInvalidasResuelvenNull() throws Exception {
        when(rsConfig.next()).thenReturn(false);
        when(rsKv.next()).thenReturn(false);

        var lectura = TasaDolarVigente.leer(con, false);

        assertThat(lectura.tasa()).isNull();
    }
}
