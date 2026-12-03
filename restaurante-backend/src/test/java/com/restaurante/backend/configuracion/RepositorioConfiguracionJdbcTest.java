package com.restaurante.backend.configuracion;

import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.SoporteCifradoLicencia;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RepositorioConfiguracionJdbcTest {

    @Test
    void consultaEmpresaFiltraClavesSqlYSobrescribeConTasaYModo() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psEmpresa = mock(PreparedStatement.class);
        PreparedStatement psKv = mock(PreparedStatement.class);
        ResultSet rsEmpresa = mock(ResultSet.class);
        ResultSet rsKv = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.prepareStatement(anyString())).thenReturn(psEmpresa, psKv);
        when(psEmpresa.executeQuery()).thenReturn(rsEmpresa);
        when(psKv.executeQuery()).thenReturn(rsKv);

        when(rsEmpresa.next()).thenReturn(true, false);
        when(rsEmpresa.getInt("id")).thenReturn(2);
        when(rsEmpresa.getString("ruc")).thenReturn("J-12345678-0");
        when(rsEmpresa.getString("nombre")).thenReturn("Arepera Avila");
        when(rsEmpresa.getString("telefono")).thenReturn("0212-1112233");
        when(rsEmpresa.getString("direccion")).thenReturn("Chacao");
        when(rsEmpresa.getString("mensaje")).thenReturn("Gracias");
        when(rsEmpresa.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(rsEmpresa.getBigDecimal("iva_porcentaje")).thenReturn(new BigDecimal("16.00"));
        when(rsEmpresa.getString("logo_path")).thenReturn("/logo.png");
        when(rsEmpresa.getString("cliente_predeterminado_nombre")).thenReturn("Consumidor Final");
        when(rsEmpresa.getString("cliente_predeterminado_documento")).thenReturn("V-00000000");
        when(rsEmpresa.getInt("meses_retencion_pedidos")).thenReturn(24);
        when(rsEmpresa.getInt("imprimir_logo_ticket")).thenReturn(1);
        when(rsEmpresa.getString("impresora_tickets")).thenReturn("DEFAULT");
        when(rsEmpresa.getString("modo_salida_tickets")).thenReturn("TERMICA_DIRECTA");

        when(rsKv.next()).thenReturn(true, true, false);
        when(rsKv.getString("clave")).thenReturn("modo_atencion", "tasa_dolar");
        when(rsKv.getString("valor")).thenReturn("OPCION_C", "42.5000");

        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("test"));
        Optional<EmpresaConfigDto> opt = repo.consultarEmpresa();
        assertThat(opt).isPresent();
        EmpresaConfigDto dto = opt.orElseThrow();
        assertThat(dto.id()).isEqualTo(2);
        assertThat(dto.rif()).isEqualTo("J-12345678-0");
        assertThat(dto.modoAtencion()).isEqualTo("OPCION_C");
        assertThat(dto.tasaDolar()).isEqualByComparingTo("42.5000");
        verify(con).prepareStatement(argThat(sql -> sql.contains("WHERE clave IN")));
    }

    @Test
    void actualizarTasaReintentaEnDeadlockYRechazaConflictoIdempotenciaConOtraTasa() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con1 = mock(Connection.class);
        Connection con2 = mock(Connection.class);
        PreparedStatement psLockConfigDeadlock = mock(PreparedStatement.class);
        PreparedStatement psLockConfig2 = mock(PreparedStatement.class);
        PreparedStatement psLockKv2 = mock(PreparedStatement.class);
        PreparedStatement psCheckIdem = mock(PreparedStatement.class);
        ResultSet rsLock2 = mock(ResultSet.class);
        ResultSet rsLockKv2 = mock(ResultSet.class);
        ResultSet rsIdem = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con1, con2);
        when(con1.getAutoCommit()).thenReturn(true);
        when(con2.getAutoCommit()).thenReturn(true);
        when(con1.prepareStatement(anyString())).thenReturn(psLockConfigDeadlock);
        when(psLockConfigDeadlock.executeQuery()).thenThrow(new SQLException("Lock wait", "40001", 1205));

        when(con2.prepareStatement(anyString())).thenReturn(psLockConfig2, psLockKv2, psCheckIdem);
        when(psLockConfig2.executeQuery()).thenReturn(rsLock2);
        when(rsLock2.next()).thenReturn(true);
        when(rsLock2.getInt("id")).thenReturn(1);
        when(rsLock2.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psLockKv2.executeQuery()).thenReturn(rsLockKv2);
        when(rsLockKv2.next()).thenReturn(false);

        when(psCheckIdem.executeQuery()).thenReturn(rsIdem);
        when(rsIdem.next()).thenReturn(true, false);
        when(rsIdem.getString("accion")).thenReturn("CAMBIO_TASA");
        when(rsIdem.getBigDecimal("tasa_nueva")).thenReturn(new BigDecimal("48.0000"));

        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("test"));
        SolicitudActualizarTasaDto sol = new SolicitudActualizarTasaDto(new BigDecimal("45.0000"), "dup-key");

        assertThatThrownBy(() -> repo.actualizarTasaYRecalcularPendientes(sol, "Admin"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);
        verify(con1).rollback();
        verify(con2).rollback();
        verify(con2, never()).commit();
    }

    @Test
    void actualizarTasaRespetaOrdenCanonicoPedidosAntesDePlatosYSoportaConfigIdDistintoDe1() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psLockConfig = mock(PreparedStatement.class);
        PreparedStatement psLockKv = mock(PreparedStatement.class);
        PreparedStatement psCheckIdem = mock(PreparedStatement.class);
        PreparedStatement psLockPedidos = mock(PreparedStatement.class);
        PreparedStatement psLockDet = mock(PreparedStatement.class);
        PreparedStatement psUpdPedido = mock(PreparedStatement.class);
        PreparedStatement psAudit = mock(PreparedStatement.class);
        PreparedStatement psLockPlatos = mock(PreparedStatement.class);
        PreparedStatement psUpdPlatos = mock(PreparedStatement.class);
        PreparedStatement psUpdConfig = mock(PreparedStatement.class);
        PreparedStatement psUpdKv = mock(PreparedStatement.class);

        ResultSet rsConfig = mock(ResultSet.class);
        ResultSet rsLockKv = mock(ResultSet.class);
        ResultSet rsIdem = mock(ResultSet.class);
        ResultSet rsPedidos = mock(ResultSet.class);
        ResultSet rsDet = mock(ResultSet.class);
        ResultSet rsPlatos = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        // Orden canónico esperado: config -> kv tasa -> idem -> pedidos -> detalle -> updPedido -> audit -> platos -> updPlatos -> updConfig -> kv
        when(con.prepareStatement(anyString())).thenReturn(
                psLockConfig, psLockKv, psCheckIdem, psLockPedidos, psLockDet,
                psUpdPedido, psAudit, psLockPlatos, psUpdPlatos, psUpdConfig, psUpdKv);

        when(psLockConfig.executeQuery()).thenReturn(rsConfig);
        when(rsConfig.next()).thenReturn(true);
        when(rsConfig.getInt("id")).thenReturn(2);
        when(rsConfig.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psLockKv.executeQuery()).thenReturn(rsLockKv);
        when(rsLockKv.next()).thenReturn(false);

        when(psCheckIdem.executeQuery()).thenReturn(rsIdem);
        when(rsIdem.next()).thenReturn(false);

        when(psLockPedidos.executeQuery()).thenReturn(rsPedidos);
        when(rsPedidos.next()).thenReturn(true, false);
        when(rsPedidos.getInt("id")).thenReturn(77);
        when(rsPedidos.getBigDecimal("total_bs")).thenReturn(new BigDecimal("400.00"));
        when(rsPedidos.getBigDecimal("iva_porcentaje")).thenReturn(new BigDecimal("16.00"));

        when(psLockDet.executeQuery()).thenReturn(rsDet);
        when(rsDet.next()).thenReturn(true, false);
        when(rsDet.getInt("id")).thenReturn(501);
        when(rsDet.getString("nombre")).thenReturn("Pabellon");
        when(rsDet.getBigDecimal("precio")).thenReturn(new BigDecimal("10.00"));
        when(rsDet.getInt("cantidad")).thenReturn(1);
        when(rsDet.getBoolean("aplica_iva")).thenReturn(false);
        when(rsDet.wasNull()).thenReturn(false, false);
        when(rsDet.getString("moneda_base")).thenReturn("USD");
        when(rsDet.getInt("precio_incluye_iva")).thenReturn(0);
        when(rsDet.getBigDecimal("iva_porcentaje")).thenReturn(new BigDecimal("0.00"));

        when(psUpdPedido.executeUpdate()).thenReturn(1);

        when(psLockPlatos.executeQuery()).thenReturn(rsPlatos);
        when(rsPlatos.next()).thenReturn(true, false);
        when(rsPlatos.getInt("id")).thenReturn(1);
        when(rsPlatos.getString("moneda_base")).thenReturn("USD");
        when(rsPlatos.getBigDecimal("precio_usd")).thenReturn(new BigDecimal("10.00"));
        when(rsPlatos.getBigDecimal("precio_ves")).thenReturn(new BigDecimal("400.00"));

        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("test"));
        ResultadoTasaCambioDto res = repo.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("50.0000"), "k".repeat(95)), "Admin");

        assertThat(res.tasaAnterior()).isEqualByComparingTo("40.0000");
        assertThat(res.tasaNueva()).isEqualByComparingTo("50.0000");
        assertThat(res.pedidosRecalculados()).isEqualTo(1);
        assertThat(res.totalAnteriorVes()).isEqualByComparingTo("400.00");
        assertThat(res.totalNuevoVes()).isEqualByComparingTo("500.00");
        assertThat(res.pedidosAfectados()).containsExactly(77);
        assertThat(res.aplicadaPorIdempotencia()).isFalse();

        // Verifica orden estricto de bloqueo pedidos -> platos y actualización sobre config id=2
        InOrder orden = inOrder(psLockPedidos, psLockPlatos, psUpdConfig, con);
        orden.verify(psLockPedidos).executeQuery();
        orden.verify(psLockPlatos).executeQuery();
        orden.verify(psUpdConfig).setInt(2, 2);
        orden.verify(con).commit();
    }

    @Test
    void actualizarTasaReproduceIdempotenciaYRegistraAuditCuandoTasaNoCambiaYRechazaCongeladoSinClasificar() throws Exception {
        // 1) Replay idempotente con llave > 80 chars y multiples pedidos
        DataSource dsReplay = mock(DataSource.class);
        Connection conReplay = mock(Connection.class);
        PreparedStatement psLockConfig = mock(PreparedStatement.class);
        PreparedStatement psLockKv = mock(PreparedStatement.class);
        PreparedStatement psCheckIdem = mock(PreparedStatement.class);
        ResultSet rsLock = mock(ResultSet.class);
        ResultSet rsLockKv = mock(ResultSet.class);
        ResultSet rsIdem = mock(ResultSet.class);

        when(dsReplay.getConnection()).thenReturn(conReplay);
        when(conReplay.getAutoCommit()).thenReturn(true);
        when(conReplay.prepareStatement(anyString())).thenReturn(psLockConfig, psLockKv, psCheckIdem);
        when(psLockConfig.executeQuery()).thenReturn(rsLock);
        when(rsLock.next()).thenReturn(true);
        when(rsLock.getInt("id")).thenReturn(1);
        when(rsLock.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("45.0000"));
        when(psLockKv.executeQuery()).thenReturn(rsLockKv);
        when(rsLockKv.next()).thenReturn(false);

        when(psCheckIdem.executeQuery()).thenReturn(rsIdem);
        when(rsIdem.next()).thenReturn(true, true, false);
        when(rsIdem.getString("accion")).thenReturn("CAMBIO_TASA", "CAMBIO_TASA");
        when(rsIdem.getBigDecimal("tasa_nueva")).thenReturn(new BigDecimal("45.0000"), new BigDecimal("45.0000"));
        when(rsIdem.getBigDecimal("tasa_anterior")).thenReturn(new BigDecimal("40.0000"), new BigDecimal("40.0000"));
        when(rsIdem.getInt("pedido_id")).thenReturn(10, 12);
        when(rsIdem.wasNull()).thenReturn(false, false);
        when(rsIdem.getBigDecimal("total_anterior_ves")).thenReturn(new BigDecimal("200.00"), new BigDecimal("100.00"));
        when(rsIdem.getBigDecimal("total_nuevo_ves")).thenReturn(new BigDecimal("225.00"), new BigDecimal("112.50"));

        RepositorioConfiguracionJdbc repoReplay = new RepositorioConfiguracionJdbc(dsReplay, SoporteCifradoLicencia.sinLicencia("test"));
        ResultadoTasaCambioDto replay = repoReplay.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("45.0000"), "id_con_%_literal_" + "x".repeat(80)), "Admin");
        assertThat(replay.aplicadaPorIdempotencia()).isTrue();
        assertThat(replay.pedidosAfectados()).containsExactly(10, 12);
        assertThat(replay.totalAnteriorVes()).isEqualByComparingTo("300.00");
        assertThat(replay.totalNuevoVes()).isEqualByComparingTo("337.50");
        verify(conReplay).commit();

        // 2) Detalle sin clasificar (aunque esté marcado como congelado) -> 409 CONFLICTO y rollback
        DataSource dsConflicto = mock(DataSource.class);
        Connection conConflicto = mock(Connection.class);
        PreparedStatement psLockCfg2 = mock(PreparedStatement.class);
        PreparedStatement psLockKv2 = mock(PreparedStatement.class);
        PreparedStatement psLockPed2 = mock(PreparedStatement.class);
        PreparedStatement psLockDet2 = mock(PreparedStatement.class);
        ResultSet rsCfg2 = mock(ResultSet.class);
        ResultSet rsLockKv2 = mock(ResultSet.class);
        ResultSet rsPed2 = mock(ResultSet.class);
        ResultSet rsDet2 = mock(ResultSet.class);

        when(dsConflicto.getConnection()).thenReturn(conConflicto);
        when(conConflicto.getAutoCommit()).thenReturn(true);
        when(conConflicto.prepareStatement(anyString())).thenReturn(psLockCfg2, psLockKv2, psLockPed2, psLockDet2);
        when(psLockCfg2.executeQuery()).thenReturn(rsCfg2);
        when(rsCfg2.next()).thenReturn(true);
        when(rsCfg2.getInt("id")).thenReturn(1);
        when(rsCfg2.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psLockKv2.executeQuery()).thenReturn(rsLockKv2);
        when(rsLockKv2.next()).thenReturn(false);
        when(psLockPed2.executeQuery()).thenReturn(rsPed2);
        when(rsPed2.next()).thenReturn(true, false);
        when(rsPed2.getInt("id")).thenReturn(88);
        when(rsPed2.getBigDecimal("total_bs")).thenReturn(new BigDecimal("100.00"));
        when(rsPed2.getBigDecimal("iva_porcentaje")).thenReturn(new BigDecimal("16.00"));
        when(psLockDet2.executeQuery()).thenReturn(rsDet2);
        when(rsDet2.next()).thenReturn(true, false);
        when(rsDet2.getInt("id")).thenReturn(9);
        when(rsDet2.getString("nombre")).thenReturn("Plato Congelado Sin Moneda");
        when(rsDet2.getBigDecimal("precio")).thenReturn(new BigDecimal("10.00"));
        when(rsDet2.getInt("cantidad")).thenReturn(1);
        when(rsDet2.getString("moneda_base")).thenReturn(null);

        RepositorioConfiguracionJdbc repoConflicto = new RepositorioConfiguracionJdbc(dsConflicto, SoporteCifradoLicencia.sinLicencia("test"));
        assertThatThrownBy(() -> repoConflicto.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("50.0000"), null), "Admin"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);
        verify(conConflicto).rollback();
        verify(conConflicto, never()).commit();

        // 3) Tasa igual con idempotencyKey refresca timestamp KV y registra fila de auditoría
        DataSource dsSinCambio = mock(DataSource.class);
        Connection conSinCambio = mock(Connection.class);
        PreparedStatement psLockCfg3 = mock(PreparedStatement.class);
        PreparedStatement psLockKv3 = mock(PreparedStatement.class);
        PreparedStatement psIdem3 = mock(PreparedStatement.class);
        PreparedStatement psUpdKv3 = mock(PreparedStatement.class);
        PreparedStatement psAudit3 = mock(PreparedStatement.class);
        ResultSet rsCfg3 = mock(ResultSet.class);
        ResultSet rsLockKv3 = mock(ResultSet.class);
        ResultSet rsIdem3 = mock(ResultSet.class);

        when(dsSinCambio.getConnection()).thenReturn(conSinCambio);
        when(conSinCambio.getAutoCommit()).thenReturn(true);
        when(conSinCambio.prepareStatement(anyString())).thenReturn(psLockCfg3, psLockKv3, psIdem3, psUpdKv3, psAudit3);
        when(psLockCfg3.executeQuery()).thenReturn(rsCfg3);
        when(rsCfg3.next()).thenReturn(true);
        when(rsCfg3.getInt("id")).thenReturn(1);
        when(rsCfg3.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psLockKv3.executeQuery()).thenReturn(rsLockKv3);
        when(rsLockKv3.next()).thenReturn(true);
        when(rsLockKv3.getString("valor")).thenReturn("40.0000");
        when(psIdem3.executeQuery()).thenReturn(rsIdem3);
        when(rsIdem3.next()).thenReturn(false);

        RepositorioConfiguracionJdbc repoSinCambio = new RepositorioConfiguracionJdbc(dsSinCambio, SoporteCifradoLicencia.sinLicencia("test"));
        ResultadoTasaCambioDto resSinCambio = repoSinCambio.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("40.0000"), "misma-tasa-key"), "Admin");
        assertThat(resSinCambio.pedidosRecalculados()).isZero();
        verify(psUpdKv3).setString(1, "tasa_dolar");
        verify(psUpdKv3).setString(2, "40.0000");
        verify(psUpdKv3).executeBatch();
        verify(psAudit3).executeUpdate();
        verify(conSinCambio).commit();
    }

    @Test
    void actualizarConfiguracionOperativaSincronizaConfigAntesDeKvOrdenadoYReintentaDeadlock() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection conDeadlock = mock(Connection.class);
        Connection conOk = mock(Connection.class);
        Connection conConsulta = mock(Connection.class);

        PreparedStatement psSyncDeadlock = mock(PreparedStatement.class);
        PreparedStatement psCanon2 = mock(PreparedStatement.class);
        PreparedStatement psUpdCfg2 = mock(PreparedStatement.class);
        PreparedStatement psBatchKv2 = mock(PreparedStatement.class);
        PreparedStatement psConsulta = mock(PreparedStatement.class);

        ResultSet rsCanon2 = mock(ResultSet.class);
        ResultSet rsConsulta = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(conDeadlock, conOk, conConsulta);
        when(conDeadlock.getAutoCommit()).thenReturn(true);
        when(conOk.getAutoCommit()).thenReturn(true);

        when(conDeadlock.prepareStatement(anyString())).thenReturn(psSyncDeadlock);
        when(psSyncDeadlock.executeQuery()).thenThrow(new SQLException("Deadlock", "40001", 1213));

        when(conOk.prepareStatement(anyString())).thenReturn(psCanon2, psUpdCfg2, psBatchKv2);
        when(psCanon2.executeQuery()).thenReturn(rsCanon2);
        when(rsCanon2.next()).thenReturn(true);
        when(rsCanon2.getInt("id")).thenReturn(2);

        when(conConsulta.prepareStatement(anyString())).thenReturn(psConsulta);
        when(psConsulta.executeQuery()).thenReturn(rsConsulta);
        when(rsConsulta.next()).thenReturn(true, true, false);
        when(rsConsulta.getString("clave")).thenReturn("impresora_tickets", "modo_atencion");
        when(rsConsulta.getString("valor")).thenReturn("EPSON", "OPCION_A");
        Instant ts = Instant.parse("2026-12-02T16:00:00Z");
        when(rsConsulta.getTimestamp("actualizado_en")).thenReturn(Timestamp.from(ts), Timestamp.from(ts));

        Map<String, String> entradaInvertida = new LinkedHashMap<>();
        entradaInvertida.put("modo_atencion", "opcion_a");
        entradaInvertida.put("impresora_tickets", "EPSON");

        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("test"));
        ConfiguracionOperativaDto res = repo.actualizarConfiguracionOperativa(
                new SolicitudActualizarConfiguracionDto(entradaInvertida));

        assertThat(res.valores()).containsEntry("impresora_tickets", "EPSON").containsEntry("modo_atencion", "OPCION_A");
        // Verifica claves ordenadas lexicográficamente en batch KV ("impresora_tickets" antes de "modo_atencion")
        InOrder ordenKv = inOrder(psUpdCfg2, psBatchKv2, conOk);
        ordenKv.verify(psUpdCfg2).executeUpdate();
        ordenKv.verify(psBatchKv2).setString(1, "impresora_tickets");
        ordenKv.verify(psBatchKv2).addBatch();
        ordenKv.verify(psBatchKv2).setString(1, "modo_atencion");
        ordenKv.verify(psBatchKv2).addBatch();
        ordenKv.verify(psBatchKv2).executeBatch();
        ordenKv.verify(conOk).commit();
    }

    @Test
    void consultarTasaFaltanteResponde404YErrorTransitorioResponde503YActualizarEmpresaInexistente404() throws Exception {
        DataSource dsMissingTasa = mock(DataSource.class);
        Connection conTasa = mock(Connection.class);
        PreparedStatement psCfg = mock(PreparedStatement.class);
        PreparedStatement psKv = mock(PreparedStatement.class);
        ResultSet rsCfg = mock(ResultSet.class);
        ResultSet rsKv = mock(ResultSet.class);
        when(dsMissingTasa.getConnection()).thenReturn(conTasa);
        when(conTasa.prepareStatement(anyString())).thenReturn(psCfg, psKv);
        when(psCfg.executeQuery()).thenReturn(rsCfg);
        when(rsCfg.next()).thenReturn(false);
        when(psKv.executeQuery()).thenReturn(rsKv);
        when(rsKv.next()).thenReturn(true);
        when(rsKv.getString("valor")).thenReturn("invalido");

        RepositorioConfiguracionJdbc repoMissing = new RepositorioConfiguracionJdbc(dsMissingTasa, SoporteCifradoLicencia.sinLicencia("test"));
        assertThatThrownBy(repoMissing::consultarTasaCambioCruda)
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.NO_ENCONTRADO);

        DataSource ds503 = mock(DataSource.class);
        when(ds503.getConnection()).thenThrow(new SQLTransientConnectionException("Pool agotado"));
        RepositorioConfiguracionJdbc repo503 = new RepositorioConfiguracionJdbc(ds503, SoporteCifradoLicencia.sinLicencia("test"));
        assertThatThrownBy(repo503::consultarEmpresa)
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE);

        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psLock = mock(PreparedStatement.class);
        ResultSet rsLock = mock(ResultSet.class);
        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(anyString())).thenReturn(psLock);
        when(psLock.executeQuery()).thenReturn(rsLock);
        when(rsLock.next()).thenReturn(false);

        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("test"));
        SolicitudActualizarEmpresaDto sol = new SolicitudActualizarEmpresaDto(
                99, "J-12345678-0", "Rest", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B");

        assertThatThrownBy(() -> repo.actualizarEmpresa(sol))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.NO_ENCONTRADO);
        verify(con).rollback();
        verify(con, never()).commit();
    }

    @Test
    void desincronizacionEntreConfigYConfiguracionSistemaDisparaRecalculoYSinVariacionRefrescaKv() throws Exception {
        // Caso 1: config.tasa_dolar ya es 40.0000, pero configuracion_sistema tiene 38.0000 -> no es no-op
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psLockConfig = mock(PreparedStatement.class);
        PreparedStatement psLockKv = mock(PreparedStatement.class);
        PreparedStatement psLockPedidos = mock(PreparedStatement.class);
        PreparedStatement psAudit = mock(PreparedStatement.class);
        PreparedStatement psLockPlatos = mock(PreparedStatement.class);
        PreparedStatement psUpdPlatos = mock(PreparedStatement.class);
        PreparedStatement psUpdConfig = mock(PreparedStatement.class);
        PreparedStatement psUpdKv = mock(PreparedStatement.class);
        ResultSet rsConfig = mock(ResultSet.class);
        ResultSet rsLockKv = mock(ResultSet.class);
        ResultSet rsPedidos = mock(ResultSet.class);
        ResultSet rsPlatos = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(anyString())).thenReturn(
                psLockConfig, psLockKv, psLockPedidos, psAudit, psLockPlatos, psUpdPlatos, psUpdConfig, psUpdKv);
        when(psLockConfig.executeQuery()).thenReturn(rsConfig);
        when(rsConfig.next()).thenReturn(true);
        when(rsConfig.getInt("id")).thenReturn(1);
        when(rsConfig.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psLockKv.executeQuery()).thenReturn(rsLockKv);
        when(rsLockKv.next()).thenReturn(true);
        when(rsLockKv.getString("valor")).thenReturn("38.0000");
        when(psLockPedidos.executeQuery()).thenReturn(rsPedidos);
        when(rsPedidos.next()).thenReturn(false);
        when(psLockPlatos.executeQuery()).thenReturn(rsPlatos);
        when(rsPlatos.next()).thenReturn(false);

        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("test"));
        ResultadoTasaCambioDto res = repo.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("40.0000"), null), "Admin");

        assertThat(res.aplicadaPorIdempotencia()).isFalse();
        verify(psLockPedidos).executeQuery();
        verify(psLockPlatos).executeQuery();
        verify(psUpdConfig).executeUpdate();
        verify(psUpdKv).executeBatch();
        verify(con).commit();

        // Caso 2: Ambas fuentes en 40.0000 y sin idempotencyKey -> refresca configuracion_sistema sin recalcular
        DataSource dsNoOp = mock(DataSource.class);
        Connection conNoOp = mock(Connection.class);
        PreparedStatement psCfg2 = mock(PreparedStatement.class);
        PreparedStatement psKv2 = mock(PreparedStatement.class);
        PreparedStatement psUpdKv2 = mock(PreparedStatement.class);
        ResultSet rsCfg2 = mock(ResultSet.class);
        ResultSet rsKv2 = mock(ResultSet.class);
        when(dsNoOp.getConnection()).thenReturn(conNoOp);
        when(conNoOp.getAutoCommit()).thenReturn(true);
        when(conNoOp.prepareStatement(anyString())).thenReturn(psCfg2, psKv2, psUpdKv2);
        when(psCfg2.executeQuery()).thenReturn(rsCfg2);
        when(rsCfg2.next()).thenReturn(true);
        when(rsCfg2.getInt("id")).thenReturn(1);
        when(rsCfg2.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psKv2.executeQuery()).thenReturn(rsKv2);
        when(rsKv2.next()).thenReturn(true);
        when(rsKv2.getString("valor")).thenReturn("40.0000");

        RepositorioConfiguracionJdbc repoNoOp = new RepositorioConfiguracionJdbc(dsNoOp, SoporteCifradoLicencia.sinLicencia("test"));
        ResultadoTasaCambioDto resNoOp = repoNoOp.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("40.0000"), null), "Admin");
        assertThat(resNoOp.pedidosRecalculados()).isZero();
        verify(psUpdKv2).executeBatch();
        verify(conNoOp).commit();
    }

    @Test
    void detalleConMonedaInvalidaO3DecimalesRechaza409YDesbordamientoCatalogoRevierte() throws Exception {
        // Caso 1: moneda_base = "EUR" en detalle_pedidos -> 409 CONFLICTO y rollback
        DataSource dsEur = mock(DataSource.class);
        Connection conEur = mock(Connection.class);
        PreparedStatement psCfgEur = mock(PreparedStatement.class);
        PreparedStatement psKvEur = mock(PreparedStatement.class);
        PreparedStatement psPedEur = mock(PreparedStatement.class);
        PreparedStatement psDetEur = mock(PreparedStatement.class);
        ResultSet rsCfgEur = mock(ResultSet.class);
        ResultSet rsKvEur = mock(ResultSet.class);
        ResultSet rsPedEur = mock(ResultSet.class);
        ResultSet rsDetEur = mock(ResultSet.class);

        when(dsEur.getConnection()).thenReturn(conEur);
        when(conEur.getAutoCommit()).thenReturn(true);
        when(conEur.prepareStatement(anyString())).thenReturn(psCfgEur, psKvEur, psPedEur, psDetEur);
        when(psCfgEur.executeQuery()).thenReturn(rsCfgEur);
        when(rsCfgEur.next()).thenReturn(true);
        when(rsCfgEur.getInt("id")).thenReturn(1);
        when(rsCfgEur.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psKvEur.executeQuery()).thenReturn(rsKvEur);
        when(rsKvEur.next()).thenReturn(false);
        when(psPedEur.executeQuery()).thenReturn(rsPedEur);
        when(rsPedEur.next()).thenReturn(true, false);
        when(rsPedEur.getInt("id")).thenReturn(91);
        when(rsPedEur.getBigDecimal("total_bs")).thenReturn(new BigDecimal("100.00"));
        when(rsPedEur.getBigDecimal("iva_porcentaje")).thenReturn(new BigDecimal("16.00"));
        when(psDetEur.executeQuery()).thenReturn(rsDetEur);
        when(rsDetEur.next()).thenReturn(true, false);
        when(rsDetEur.getInt("id")).thenReturn(5);
        when(rsDetEur.getString("nombre")).thenReturn("Item EUR");
        when(rsDetEur.getBigDecimal("precio")).thenReturn(new BigDecimal("10.00"));
        when(rsDetEur.getInt("cantidad")).thenReturn(1);
        when(rsDetEur.getString("moneda_base")).thenReturn("EUR");
        when(rsDetEur.getBoolean("aplica_iva")).thenReturn(false);
        when(rsDetEur.wasNull()).thenReturn(false, false);

        RepositorioConfiguracionJdbc repoEur = new RepositorioConfiguracionJdbc(dsEur, SoporteCifradoLicencia.sinLicencia("test"));
        assertThatThrownBy(() -> repoEur.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("45.0000"), null), "Admin"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);
        verify(conEur).rollback();
        verify(conEur, never()).commit();

        // Caso 2: precio detalle con 3 decimales -> 409 CONFLICTO y rollback
        DataSource ds3Dec = mock(DataSource.class);
        Connection con3Dec = mock(Connection.class);
        PreparedStatement psCfg3D = mock(PreparedStatement.class);
        PreparedStatement psKv3D = mock(PreparedStatement.class);
        PreparedStatement psPed3D = mock(PreparedStatement.class);
        PreparedStatement psDet3D = mock(PreparedStatement.class);
        ResultSet rsCfg3D = mock(ResultSet.class);
        ResultSet rsKv3D = mock(ResultSet.class);
        ResultSet rsPed3D = mock(ResultSet.class);
        ResultSet rsDet3D = mock(ResultSet.class);

        when(ds3Dec.getConnection()).thenReturn(con3Dec);
        when(con3Dec.getAutoCommit()).thenReturn(true);
        when(con3Dec.prepareStatement(anyString())).thenReturn(psCfg3D, psKv3D, psPed3D, psDet3D);
        when(psCfg3D.executeQuery()).thenReturn(rsCfg3D);
        when(rsCfg3D.next()).thenReturn(true);
        when(rsCfg3D.getInt("id")).thenReturn(1);
        when(rsCfg3D.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psKv3D.executeQuery()).thenReturn(rsKv3D);
        when(rsKv3D.next()).thenReturn(false);
        when(psPed3D.executeQuery()).thenReturn(rsPed3D);
        when(rsPed3D.next()).thenReturn(true, false);
        when(rsPed3D.getInt("id")).thenReturn(92);
        when(rsPed3D.getBigDecimal("total_bs")).thenReturn(new BigDecimal("100.00"));
        when(rsPed3D.getBigDecimal("iva_porcentaje")).thenReturn(new BigDecimal("16.00"));
        when(psDet3D.executeQuery()).thenReturn(rsDet3D);
        when(rsDet3D.next()).thenReturn(true, false);
        when(rsDet3D.getInt("id")).thenReturn(6);
        when(rsDet3D.getString("nombre")).thenReturn("Item 3 Dec");
        when(rsDet3D.getBigDecimal("precio")).thenReturn(new BigDecimal("10.123"));
        when(rsDet3D.getInt("cantidad")).thenReturn(1);
        when(rsDet3D.getString("moneda_base")).thenReturn("USD");
        when(rsDet3D.getBoolean("aplica_iva")).thenReturn(false);
        when(rsDet3D.wasNull()).thenReturn(false, false);
        when(rsDet3D.getInt("precio_incluye_iva")).thenReturn(0);

        RepositorioConfiguracionJdbc repo3Dec = new RepositorioConfiguracionJdbc(ds3Dec, SoporteCifradoLicencia.sinLicencia("test"));
        assertThatThrownBy(() -> repo3Dec.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("45.0000"), null), "Admin"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);
        verify(con3Dec).rollback();
        verify(con3Dec, never()).commit();

        // Caso 3: desbordamiento al recalcular precio de catálogo (platos) -> rollback
        DataSource dsOv = mock(DataSource.class);
        Connection conOv = mock(Connection.class);
        PreparedStatement psCfgOv = mock(PreparedStatement.class);
        PreparedStatement psKvOv = mock(PreparedStatement.class);
        PreparedStatement psPedOv = mock(PreparedStatement.class);
        PreparedStatement psAuditOv = mock(PreparedStatement.class);
        PreparedStatement psPlatosOv = mock(PreparedStatement.class);
        PreparedStatement psUpdPlatoOv = mock(PreparedStatement.class);
        ResultSet rsCfgOv = mock(ResultSet.class);
        ResultSet rsKvOv = mock(ResultSet.class);
        ResultSet rsPedOv = mock(ResultSet.class);
        ResultSet rsPlatosOv = mock(ResultSet.class);

        when(dsOv.getConnection()).thenReturn(conOv);
        when(conOv.getAutoCommit()).thenReturn(true);
        when(conOv.prepareStatement(anyString())).thenReturn(
                psCfgOv, psKvOv, psPedOv, psAuditOv, psPlatosOv, psUpdPlatoOv);
        when(psCfgOv.executeQuery()).thenReturn(rsCfgOv);
        when(rsCfgOv.next()).thenReturn(true);
        when(rsCfgOv.getInt("id")).thenReturn(1);
        when(rsCfgOv.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psKvOv.executeQuery()).thenReturn(rsKvOv);
        when(rsKvOv.next()).thenReturn(false);
        when(psPedOv.executeQuery()).thenReturn(rsPedOv);
        when(rsPedOv.next()).thenReturn(false);
        when(psPlatosOv.executeQuery()).thenReturn(rsPlatosOv);
        when(rsPlatosOv.next()).thenReturn(true, false);
        when(rsPlatosOv.getInt("id")).thenReturn(15);
        when(rsPlatosOv.getString("moneda_base")).thenReturn("USD");
        when(rsPlatosOv.getBigDecimal("precio_usd")).thenReturn(new BigDecimal("99999999999.00"));
        when(rsPlatosOv.getBigDecimal("precio_ves")).thenReturn(new BigDecimal("1.00"));

        RepositorioConfiguracionJdbc repoOv = new RepositorioConfiguracionJdbc(dsOv, SoporteCifradoLicencia.sinLicencia("test"));
        assertThatThrownBy(() -> repoOv.actualizarTasaYRecalcularPendientes(
                new SolicitudActualizarTasaDto(new BigDecimal("50.0000"), null), "Admin"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);
        verify(conOv).rollback();
        verify(conOv, never()).commit();
    }

    @Test
    void actualizarEmpresaReintentaDeadlockYSoportaIdMenorIgualCeroPorOrdenCanonico() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection conDead = mock(Connection.class);
        Connection conOk = mock(Connection.class);
        PreparedStatement psLockDead = mock(PreparedStatement.class);
        PreparedStatement psLockOk = mock(PreparedStatement.class);
        PreparedStatement psUpdate = mock(PreparedStatement.class);
        PreparedStatement psTasaKv = mock(PreparedStatement.class);
        PreparedStatement psBatchKv = mock(PreparedStatement.class);
        ResultSet rsLock = mock(ResultSet.class);
        ResultSet rsTasaKv = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(conDead, conOk);
        when(conDead.getAutoCommit()).thenReturn(true);
        when(conOk.getAutoCommit()).thenReturn(true);

        when(conDead.prepareStatement(anyString())).thenReturn(psLockDead);
        when(psLockDead.executeQuery()).thenThrow(new SQLException("Deadlock", "40001", 1213));

        when(conOk.prepareStatement(anyString())).thenReturn(psLockOk, psUpdate, psTasaKv, psBatchKv);
        when(psLockOk.executeQuery()).thenReturn(rsLock);
        when(rsLock.next()).thenReturn(true);
        when(rsLock.getInt("id")).thenReturn(3);
        when(rsLock.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psUpdate.executeUpdate()).thenReturn(1);
        when(psTasaKv.executeQuery()).thenReturn(rsTasaKv);
        when(rsTasaKv.next()).thenReturn(true);
        when(rsTasaKv.getString("valor")).thenReturn("42.5000");

        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("test"));
        SolicitudActualizarEmpresaDto sol = new SolicitudActualizarEmpresaDto(
                0, "J-12345678-0", "Mi Restaurante", "0212", "Caracas", "Hola",
                new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                24, true, "EPSON", "TERMICA_DIRECTA", "OPCION_B");

        EmpresaConfigDto res = repo.actualizarEmpresa(sol);
        assertThat(res.id()).isEqualTo(3);
        assertThat(res.tasaDolar()).isEqualByComparingTo("42.5000");
        verify(conDead).rollback();
        verify(psLockOk, never()).setInt(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        verify(psUpdate).setInt(14, 3);
        verify(psBatchKv).executeBatch();
        verify(conOk).commit();
    }

    @Test
    void actualizarEmpresaSinLicenciaRechazaSobrescribirDatosCifradosYConfigOperativaSinEspejoBloqueaConfig() throws Exception {
        // 1) BD con RUC cifrado + instancia sin licencia -> 409 CONFLICTO y rollback
        DataSource dsEnc = mock(DataSource.class);
        Connection conEnc = mock(Connection.class);
        PreparedStatement psLockEnc = mock(PreparedStatement.class);
        ResultSet rsEnc = mock(ResultSet.class);
        when(dsEnc.getConnection()).thenReturn(conEnc);
        when(conEnc.getAutoCommit()).thenReturn(true);
        when(conEnc.prepareStatement(anyString())).thenReturn(psLockEnc);
        when(psLockEnc.executeQuery()).thenReturn(rsEnc);
        when(rsEnc.next()).thenReturn(true);
        when(rsEnc.getInt("id")).thenReturn(1);
        when(rsEnc.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(rsEnc.getString("ruc")).thenReturn(SoporteCifradoLicencia.PREFIJO_ENC + "001122:deadbeef");

        RepositorioConfiguracionJdbc repoEnc = new RepositorioConfiguracionJdbc(dsEnc, SoporteCifradoLicencia.sinLicencia("sin-lic"));
        SolicitudActualizarEmpresaDto solPlano = new SolicitudActualizarEmpresaDto(
                1, "J-12345678-0", "Rest", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B");
        assertThatThrownBy(() -> repoEnc.actualizarEmpresa(solPlano))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);
        verify(conEnc).rollback();
        verify(conEnc, never()).commit();

        // 2) actualizarConfiguracionOperativa solo con filtro_rapido_platos (sin columnas espejo) bloquea config antes de KV
        DataSource dsKvOnly = mock(DataSource.class);
        Connection conKvOnly = mock(Connection.class);
        Connection conKvRead = mock(Connection.class);
        PreparedStatement psLockCfg = mock(PreparedStatement.class);
        PreparedStatement psBatchKv = mock(PreparedStatement.class);
        PreparedStatement psReadKv = mock(PreparedStatement.class);
        ResultSet rsLockCfg = mock(ResultSet.class);
        ResultSet rsReadKv = mock(ResultSet.class);
        when(dsKvOnly.getConnection()).thenReturn(conKvOnly, conKvRead);
        when(conKvOnly.getAutoCommit()).thenReturn(true);
        when(conKvOnly.prepareStatement(anyString())).thenReturn(psLockCfg, psBatchKv);
        when(psLockCfg.executeQuery()).thenReturn(rsLockCfg);
        when(rsLockCfg.next()).thenReturn(true);
        when(rsLockCfg.getInt("id")).thenReturn(1);
        when(conKvRead.prepareStatement(anyString())).thenReturn(psReadKv);
        when(psReadKv.executeQuery()).thenReturn(rsReadKv);
        when(rsReadKv.next()).thenReturn(false);

        RepositorioConfiguracionJdbc repoKvOnly = new RepositorioConfiguracionJdbc(dsKvOnly, SoporteCifradoLicencia.sinLicencia("test"));
        repoKvOnly.actualizarConfiguracionOperativa(new SolicitudActualizarConfiguracionDto(Map.of("filtro_rapido_platos", "1")));
        InOrder ord = inOrder(psLockCfg, psBatchKv, conKvOnly);
        ord.verify(psLockCfg).executeQuery();
        ord.verify(psBatchKv).executeBatch();
        ord.verify(conKvOnly).commit();

        // 3) Clave con '-ped-' se normaliza por hash h256: para evitar colisión de prefijo LIKE
        DataSource dsIdem = mock(DataSource.class);
        Connection conIdem = mock(Connection.class);
        PreparedStatement psIdemCfg = mock(PreparedStatement.class);
        PreparedStatement psIdemKv = mock(PreparedStatement.class);
        PreparedStatement psIdemCheck = mock(PreparedStatement.class);
        ResultSet rsIdemCfg = mock(ResultSet.class);
        ResultSet rsIdemKv = mock(ResultSet.class);
        ResultSet rsIdemCheck = mock(ResultSet.class);
        when(dsIdem.getConnection()).thenReturn(conIdem);
        when(conIdem.getAutoCommit()).thenReturn(true);
        when(conIdem.prepareStatement(anyString())).thenReturn(psIdemCfg, psIdemKv, psIdemCheck);
        when(psIdemCfg.executeQuery()).thenReturn(rsIdemCfg);
        when(rsIdemCfg.next()).thenReturn(true);
        when(rsIdemCfg.getInt("id")).thenReturn(1);
        when(rsIdemCfg.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psIdemKv.executeQuery()).thenReturn(rsIdemKv);
        when(rsIdemKv.next()).thenReturn(false);
        when(psIdemCheck.executeQuery()).thenReturn(rsIdemCheck);
        when(rsIdemCheck.next()).thenReturn(true, false);
        when(rsIdemCheck.getString("accion")).thenReturn("CAMBIO_TASA");
        when(rsIdemCheck.getBigDecimal("tasa_nueva")).thenReturn(new BigDecimal("45.0000"));
        when(rsIdemCheck.getInt("pedido_id")).thenReturn(0);
        when(rsIdemCheck.wasNull()).thenReturn(true);

        RepositorioConfiguracionJdbc repoIdem = new RepositorioConfiguracionJdbc(dsIdem, SoporteCifradoLicencia.sinLicencia("test"));
        repoIdem.actualizarTasaYRecalcularPendientes(new SolicitudActualizarTasaDto(new BigDecimal("45.0000"), "k1-ped-10"), "Admin");
        verify(psIdemCheck).setString(org.mockito.ArgumentMatchers.eq(1), argThat(s -> s.startsWith("h256:")));
        verify(conIdem).commit();
    }
}
