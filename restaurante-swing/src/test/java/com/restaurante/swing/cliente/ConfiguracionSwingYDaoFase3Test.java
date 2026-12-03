package com.restaurante.swing.cliente;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.ActualizacionTasaDao;
import Modelo.AuditoriaPreciosDao;
import Modelo.Config;
import Modelo.ConfigClaves;
import Modelo.ConfiguracionRepositorio;
import Modelo.DataAccessException;
import Modelo.ErrorAplicacionException;
import Modelo.LoginDao;
import Modelo.ResultadoActualizacionPrecios;
import Modelo.Usuario;
import Servicio.PoliticaAcceso;
import Vista.PanelAtencionMesasSplit;
import Vista.Sistema;
import com.restaurante.shared.seguridad.SoporteCifradoLicencia;
import infraestructura.PasswordHasher;
import infraestructura.ProveedorConexionJdbc;
import org.junit.jupiter.api.Test;

import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConfiguracionSwingYDaoFase3Test {

    @Test
    void configValidaTasaEIvaRechazandoPrecisionExcesivaYDesbordamiento() {
        Config cfg = new Config();

        cfg.setTasaDolar(new BigDecimal("42.50"));
        assertThat(cfg.getTasaDolar()).isEqualByComparingTo("42.5000");

        cfg.setTasaDolar(BigDecimal.ZERO);
        assertThat(cfg.getTasaDolar()).isNull();
        cfg.setTasaDolar(new BigDecimal("-1.00"));
        assertThat(cfg.getTasaDolar()).isNull();
        cfg.setTasaDolar(null);
        assertThat(cfg.getTasaDolar()).isNull();

        assertThatThrownBy(() -> cfg.setTasaDolar(new BigDecimal("42.12345")))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> cfg.setTasaDolar(new BigDecimal("123456789.00")))
                .isInstanceOf(ErrorAplicacionException.class);

        cfg.setIvaPorcentaje(new BigDecimal("16.000"));
        assertThat(cfg.getIvaPorcentaje()).isEqualByComparingTo("16.00");

        assertThatThrownBy(() -> cfg.setIvaPorcentaje(new BigDecimal("16.005")))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> cfg.setIvaPorcentaje(new BigDecimal("100.01")))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> cfg.setIvaPorcentaje(new BigDecimal("-0.01")))
                .isInstanceOf(ErrorAplicacionException.class);
    }

    @Test
    void loginDaoModificarDatosRechazaMarcadoresYReintentaDeadlockYActualizarModoPropagaFallo() throws Exception {
        ProveedorConexionJdbc connProvider = mock(ProveedorConexionJdbc.class);
        PasswordHasher hasher = mock(PasswordHasher.class);
        ConfiguracionRepositorio repoStub = mock(ConfiguracionRepositorio.class);
        LoginDao loginDao = new LoginDao(connProvider, hasher, repoStub);

        Config conBloqueo = new Config();
        conBloqueo.setId(1);
        conBloqueo.setRif(SoporteCifradoLicencia.MARCADOR_BLOQUEADO);
        conBloqueo.setNombre("Mi Restaurante");
        conBloqueo.setTasaDolar(new BigDecimal("40.0000"));
        conBloqueo.setIvaPorcentaje(new BigDecimal("16.00"));
        assertThatThrownBy(() -> loginDao.ModificarDatos(conBloqueo))
                .isInstanceOf(ErrorAplicacionException.class)
                .hasMessageContaining("marcadores");

        Config conErrorDescifrado = new Config();
        conErrorDescifrado.setId(1);
        conErrorDescifrado.setRif("J-12345678-0");
        conErrorDescifrado.setNombre(SoporteCifradoLicencia.MARCADOR_ERROR_DESCIFRADO);
        conErrorDescifrado.setTasaDolar(new BigDecimal("40.0000"));
        conErrorDescifrado.setIvaPorcentaje(new BigDecimal("16.00"));
        assertThatThrownBy(() -> loginDao.ModificarDatos(conErrorDescifrado))
                .isInstanceOf(ErrorAplicacionException.class);
        verifyNoInteractions(connProvider);

        // Deadlock en primer intento -> segundo intento actualiza config + KV sincronizado
        Connection con1 = mock(Connection.class);
        Connection con2 = mock(Connection.class);
        PreparedStatement psLockDead = mock(PreparedStatement.class);
        PreparedStatement psLock2 = mock(PreparedStatement.class);
        PreparedStatement psUpdate2 = mock(PreparedStatement.class);
        ResultSet rsLock2 = mock(ResultSet.class);

        when(connProvider.getConnection()).thenReturn(con1, con2);
        when(con1.getAutoCommit()).thenReturn(true);
        when(con2.getAutoCommit()).thenReturn(true);
        when(con1.prepareStatement(anyString())).thenReturn(psLockDead);
        when(psLockDead.executeQuery()).thenThrow(new SQLException("Deadlock", "40001", 1213));

        when(con2.prepareStatement(anyString())).thenReturn(psLock2, psUpdate2);
        when(psLock2.executeQuery()).thenReturn(rsLock2);
        when(psUpdate2.executeUpdate()).thenReturn(1);

        Config valido = new Config();
        valido.setId(1);
        valido.setRif("J-12345678-0");
        valido.setNombre("Avila Grill");
        valido.setTelefono("0212");
        valido.setDireccion("Altamira");
        valido.setTasaDolar(new BigDecimal("45.0000"));
        valido.setIvaPorcentaje(new BigDecimal("16.00"));

        assertThat(loginDao.ModificarDatos(valido)).isTrue();
        verify(con1).rollback();
        verify(repoStub).guardarVarios(eq(con2), any());
        verify(con2).commit();

        // actualizarModoAtencion: rechaza modo inválido y propaga DataAccessException
        assertThatThrownBy(() -> loginDao.actualizarModoAtencion("INVALIDO"))
                .isInstanceOf(ErrorAplicacionException.class);
        org.mockito.Mockito.doThrow(new DataAccessException("BD caída"))
                .when(repoStub).guardar(ConfigClaves.MODO_ATENCION, "OPCION_C");
        assertThatThrownBy(() -> loginDao.actualizarModoAtencion("opcion_c"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void actualizacionTasaDaoSoportaReplayIdempotenteYDetectaDesincronizacionConfigYRefrescaSinVariacion() throws Exception {
        // 1) Replay idempotente reconstruye pedidosPrevios y totales acumulados sin recalcular
        ProveedorConexionJdbc connReplay = mock(ProveedorConexionJdbc.class);
        AuditoriaPreciosDao auditReplay = mock(AuditoriaPreciosDao.class);
        Connection con1 = mock(Connection.class);
        PreparedStatement psLockCfg1 = mock(PreparedStatement.class);
        PreparedStatement psLockKv1 = mock(PreparedStatement.class);
        PreparedStatement psCheckIdem1 = mock(PreparedStatement.class);
        ResultSet rsCfg1 = mock(ResultSet.class);
        ResultSet rsKv1 = mock(ResultSet.class);
        ResultSet rsIdem1 = mock(ResultSet.class);

        when(connReplay.getConnection()).thenReturn(con1);
        when(con1.getAutoCommit()).thenReturn(true);
        when(con1.prepareStatement(anyString())).thenReturn(psLockCfg1, psLockKv1, psCheckIdem1);
        when(psLockCfg1.executeQuery()).thenReturn(rsCfg1);
        when(rsCfg1.next()).thenReturn(true);
        when(rsCfg1.getInt("id")).thenReturn(1);
        when(rsCfg1.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("45.0000"));
        when(psLockKv1.executeQuery()).thenReturn(rsKv1);
        when(rsKv1.next()).thenReturn(false);
        when(psCheckIdem1.executeQuery()).thenReturn(rsIdem1);
        when(rsIdem1.next()).thenReturn(true, true, false);
        when(rsIdem1.getString("accion")).thenReturn("CAMBIO_TASA", "CAMBIO_TASA");
        when(rsIdem1.getBigDecimal("tasa_nueva")).thenReturn(new BigDecimal("45.0000"), new BigDecimal("45.0000"));
        when(rsIdem1.getInt("pedido_id")).thenReturn(14, 19);
        when(rsIdem1.wasNull()).thenReturn(false, false);
        when(rsIdem1.getBigDecimal("total_anterior_ves")).thenReturn(new BigDecimal("100.00"), new BigDecimal("50.00"));
        when(rsIdem1.getBigDecimal("total_nuevo_ves")).thenReturn(new BigDecimal("112.50"), new BigDecimal("56.25"));

        ActualizacionTasaDao daoReplay = new ActualizacionTasaDao(connReplay, auditReplay);
        ResultadoActualizacionPrecios resReplay = daoReplay.actualizarTasaYRecalcularPendientes(
                new BigDecimal("45.0000"), "Admin", "idem-swing-1");
        assertThat(resReplay.pedidosRecalculados()).isEqualTo(2);
        assertThat(resReplay.pedidosAfectados()).containsExactly(14, 19);
        assertThat(resReplay.totalAnteriorVes()).isEqualByComparingTo("150.00");
        assertThat(resReplay.totalNuevoVes()).isEqualByComparingTo("168.75");
        verify(con1).commit();

        // 2) Desincronización config (40.0000) vs configuracion_sistema (38.0000) dispara recálculo
        ProveedorConexionJdbc connDesync = mock(ProveedorConexionJdbc.class);
        AuditoriaPreciosDao auditDesync = mock(AuditoriaPreciosDao.class);
        Connection con2 = mock(Connection.class);
        PreparedStatement psLockCfg2 = mock(PreparedStatement.class);
        PreparedStatement psLockKv2 = mock(PreparedStatement.class);
        PreparedStatement psPed2 = mock(PreparedStatement.class);
        PreparedStatement psPlatos2 = mock(PreparedStatement.class);
        PreparedStatement psUpdPlato2 = mock(PreparedStatement.class);
        PreparedStatement psUpdCfg2 = mock(PreparedStatement.class);
        PreparedStatement psUpdKv2 = mock(PreparedStatement.class);
        ResultSet rsCfg2 = mock(ResultSet.class);
        ResultSet rsKv2 = mock(ResultSet.class);
        ResultSet rsPed2 = mock(ResultSet.class);
        ResultSet rsPlatos2 = mock(ResultSet.class);

        when(connDesync.getConnection()).thenReturn(con2);
        when(con2.getAutoCommit()).thenReturn(true);
        when(con2.prepareStatement(anyString())).thenReturn(
                psLockCfg2, psLockKv2, psPed2, psPlatos2, psUpdPlato2, psUpdCfg2, psUpdKv2);
        when(psLockCfg2.executeQuery()).thenReturn(rsCfg2);
        when(rsCfg2.next()).thenReturn(true);
        when(rsCfg2.getInt("id")).thenReturn(1);
        when(rsCfg2.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psLockKv2.executeQuery()).thenReturn(rsKv2);
        when(rsKv2.next()).thenReturn(true);
        when(rsKv2.getString("valor")).thenReturn("38.0000");
        when(psPed2.executeQuery()).thenReturn(rsPed2);
        when(rsPed2.next()).thenReturn(false);
        when(psPlatos2.executeQuery()).thenReturn(rsPlatos2);
        when(rsPlatos2.next()).thenReturn(false);

        ActualizacionTasaDao daoDesync = new ActualizacionTasaDao(connDesync, auditDesync);
        daoDesync.actualizarTasaYRecalcularPendientes(new BigDecimal("40.0000"), "Admin", null);
        verify(psPed2).executeQuery();
        verify(psPlatos2).executeQuery();
        verify(psUpdCfg2).executeUpdate();
        verify(psUpdKv2).executeUpdate();
        verify(con2).commit();

        // 3) sinVariacion refresca configuracion_sistema.actualizado_en sin tocar pedidos/platos
        ProveedorConexionJdbc connNoOp = mock(ProveedorConexionJdbc.class);
        AuditoriaPreciosDao auditNoOp = mock(AuditoriaPreciosDao.class);
        Connection con3 = mock(Connection.class);
        PreparedStatement psLockCfg3 = mock(PreparedStatement.class);
        PreparedStatement psLockKv3 = mock(PreparedStatement.class);
        PreparedStatement psTouchKv3 = mock(PreparedStatement.class);
        ResultSet rsCfg3 = mock(ResultSet.class);
        ResultSet rsKv3 = mock(ResultSet.class);

        when(connNoOp.getConnection()).thenReturn(con3);
        when(con3.getAutoCommit()).thenReturn(true);
        when(con3.prepareStatement(anyString())).thenReturn(psLockCfg3, psLockKv3, psTouchKv3);
        when(psLockCfg3.executeQuery()).thenReturn(rsCfg3);
        when(rsCfg3.next()).thenReturn(true);
        when(rsCfg3.getInt("id")).thenReturn(1);
        when(rsCfg3.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(psLockKv3.executeQuery()).thenReturn(rsKv3);
        when(rsKv3.next()).thenReturn(true);
        when(rsKv3.getString("valor")).thenReturn("40.0000");

        ActualizacionTasaDao daoNoOp = new ActualizacionTasaDao(connNoOp, auditNoOp);
        ResultadoActualizacionPrecios resNoOp = daoNoOp.actualizarTasaYRecalcularPendientes(
                new BigDecimal("40.0000"), "Admin", null);
        assertThat(resNoOp.pedidosRecalculados()).isZero();
        verify(psTouchKv3).setString(1, "40.0000");
        verify(psTouchKv3).executeUpdate();
        verify(auditNoOp, never()).insertar(any(), any());
        verify(con3).commit();
    }

    @Test
    void panelAtencionMesasSplitEnModoRemotoEvitaBdYRevierteCheckComandaSiGuardarFalla() throws Exception {
        Sistema sistemaMock = mock(Sistema.class);
        when(sistemaMock.esModoRemoto()).thenReturn(true);
        when(sistemaMock.getTasaActual()).thenReturn(new BigDecimal("40.0000"));

        SalasControlador salasCtrl = mock(SalasControlador.class);
        PlatosControlador platosCtrl = mock(PlatosControlador.class);
        PedidosControlador pedidosCtrl = mock(PedidosControlador.class);
        when(platosCtrl.listarPlatosParaVenta(anyString(), anyString())).thenReturn(List.of());

        Usuario admin = new Usuario(1, "Admin", "admin@test.local", "", "Administrador", true);
        PoliticaAcceso politicaAdmin = new PoliticaAcceso(admin);

        CountDownLatch falloGuardarLatch = new CountDownLatch(1);
        AtomicBoolean lanzarErrorGuardar = new AtomicBoolean(true);
        ConfiguracionRepositorio repoMock = new ConfiguracionRepositorio() {
            @Override
            public String obtener(String clave, String valorPorDefecto) {
                return ConfigClaves.IMPRIMIR_COMANDA_COCINA.equals(clave) ? "1" : valorPorDefecto;
            }

            @Override
            public void guardar(String clave, String valor) {
                if (lanzarErrorGuardar.get()) {
                    falloGuardarLatch.countDown();
                    throw new ErrorAplicacionException("503 Servicio de backend no disponible", null);
                }
            }

            @Override
            public Map<String, String> obtenerTodos() {
                return Map.of(ConfigClaves.IMPRIMIR_COMANDA_COCINA, "1");
            }

            @Override
            public void guardarVarios(Map<String, String> configuraciones) {
            }

            @Override
            public boolean existe(String clave) {
                return ConfigClaves.IMPRIMIR_COMANDA_COCINA.equals(clave);
            }

            @Override
            public void eliminar(String clave) {
            }
        };

        AtomicReference<PanelAtencionMesasSplit> panelRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new PanelAtencionMesasSplit(
                sistemaMock, salasCtrl, platosCtrl, pedidosCtrl, politicaAdmin, repoMock)));

        PanelAtencionMesasSplit panel = panelRef.get();
        verify(sistemaMock, org.mockito.Mockito.atLeastOnce()).esModoRemoto();

        Field fChk = PanelAtencionMesasSplit.class.getDeclaredField("chkImprimirComanda");
        fChk.setAccessible(true);
        JCheckBox chk = (JCheckBox) fChk.get(panel);

        // Esperar carga inicial asíncrona de chkImprimirComanda ("1" -> seleccionado)
        long finCarga = System.currentTimeMillis() + 3000;
        while (!chk.isSelected() && System.currentTimeMillis() < finCarga) {
            Thread.sleep(20);
        }
        assertThat(chk.isSelected()).isTrue();

        Timer cierraModales = new Timer(40, evt -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isVisible()) {
                    d.dispose();
                }
            }
        });
        Thread.UncaughtExceptionHandler prevEdtHandler = Thread.getDefaultUncaughtExceptionHandler();
        cierraModales.start();
        try {
            SwingUtilities.invokeAndWait(chk::doClick);
            assertThat(falloGuardarLatch.await(3, TimeUnit.SECONDS)).isTrue();

            long limite = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < limite) {
                AtomicBoolean seleccionado = new AtomicBoolean();
                SwingUtilities.invokeAndWait(() -> seleccionado.set(chk.isSelected()));
                if (seleccionado.get()) {
                    break;
                }
                Thread.sleep(25);
            }
            AtomicBoolean seleccionadoFinal = new AtomicBoolean();
            SwingUtilities.invokeAndWait(() -> seleccionadoFinal.set(chk.isSelected()));
            assertThat(seleccionadoFinal.get())
                    .as("Si guardar() falla remotamente, chkImprimirComanda debe revertirse a true")
                    .isTrue();
        } finally {
            cierraModales.stop();
            Thread.setDefaultUncaughtExceptionHandler(prevEdtHandler);
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> {
                    for (Window w : Window.getWindows()) {
                        if (w instanceof JDialog d && d.isVisible()) {
                            d.dispose();
                        }
                    }
                });
            }
        }
    }

    @Test
    void loginDaoRechazaPrefijoEncAplicaKvEnFallbackLegacyYConfiguracionServicioReintentaTrasErrorInicial() throws Exception {
        // 1) Prefijo ENC:AES256GCM: rechazado antes de tocar BD en LoginDao.ModificarDatos
        ProveedorConexionJdbc conn = mock(ProveedorConexionJdbc.class);
        PasswordHasher hasher = mock(PasswordHasher.class);
        ConfiguracionRepositorio repo = mock(ConfiguracionRepositorio.class);
        LoginDao loginDao = new LoginDao(conn, hasher, repo, SoporteCifradoLicencia.sinLicencia("sin-lic"));

        Config conPrefijoEnc = new Config();
        conPrefijoEnc.setId(1);
        conPrefijoEnc.setRif("  " + SoporteCifradoLicencia.PREFIJO_ENC + "inyeccion  ");
        conPrefijoEnc.setNombre("Restaurante");
        conPrefijoEnc.setTasaDolar(new BigDecimal("40.0000"));
        conPrefijoEnc.setIvaPorcentaje(new BigDecimal("16.00"));
        assertThatThrownBy(() -> loginDao.ModificarDatos(conPrefijoEnc))
                .isInstanceOf(ErrorAplicacionException.class);
        verifyNoInteractions(conn);

        // 1b) ModificarDatos con id=0 sin licencia activa rechaza sobrescribir fila canónica ya cifrada en BD
        Connection conCifrada = mock(Connection.class);
        PreparedStatement psLockCifrado = mock(PreparedStatement.class);
        ResultSet rsCifrado = mock(ResultSet.class);
        when(conn.getConnection()).thenReturn(conCifrada);
        when(conCifrada.getAutoCommit()).thenReturn(true);
        when(conCifrada.prepareStatement(anyString())).thenReturn(psLockCifrado);
        when(psLockCifrado.executeQuery()).thenReturn(rsCifrado);
        when(rsCifrado.next()).thenReturn(true);
        when(rsCifrado.getString("ruc")).thenReturn(SoporteCifradoLicencia.PREFIJO_ENC + "001122:deadbeef");

        Config intentoDowngrade = new Config();
        intentoDowngrade.setId(0);
        intentoDowngrade.setRif("J-99999999-0");
        intentoDowngrade.setNombre("Restaurante Plano");
        intentoDowngrade.setTasaDolar(new BigDecimal("40.0000"));
        intentoDowngrade.setIvaPorcentaje(new BigDecimal("16.00"));
        assertThatThrownBy(() -> loginDao.ModificarDatos(intentoDowngrade))
                .isInstanceOf(ErrorAplicacionException.class);
        verify(conCifrada).rollback();
        verify(conCifrada, never()).commit();

        // 2) Fallback SQL 1054 en datosEmpresa() sigue aplicando configuracion_sistema
        Connection conSql = mock(Connection.class);
        PreparedStatement psFull = mock(PreparedStatement.class);
        PreparedStatement psLegacy1 = mock(PreparedStatement.class);
        PreparedStatement psLegacy2 = mock(PreparedStatement.class);
        PreparedStatement psLegacy3 = mock(PreparedStatement.class);
        PreparedStatement psLegacy4 = mock(PreparedStatement.class);
        PreparedStatement psLegacy5 = mock(PreparedStatement.class);
        PreparedStatement psLegacyMin = mock(PreparedStatement.class);
        ResultSet rsMin = mock(ResultSet.class);
        when(conn.getConnection()).thenReturn(conSql);
        when(conSql.prepareStatement(anyString())).thenReturn(
                psFull, psLegacy1, psLegacy2, psLegacy3, psLegacy4, psLegacy5, psLegacyMin);
        SQLException colMissing = new SQLException("Unknown column", "42S22", 1054);
        when(psFull.executeQuery()).thenThrow(colMissing);
        when(psLegacy1.executeQuery()).thenThrow(colMissing);
        when(psLegacy2.executeQuery()).thenThrow(colMissing);
        when(psLegacy3.executeQuery()).thenThrow(colMissing);
        when(psLegacy4.executeQuery()).thenThrow(colMissing);
        when(psLegacy5.executeQuery()).thenThrow(colMissing);
        when(psLegacyMin.executeQuery()).thenReturn(rsMin);
        when(rsMin.next()).thenReturn(true);
        when(rsMin.getInt("id")).thenReturn(1);
        when(rsMin.getString("ruc")).thenReturn("J-123");
        when(rsMin.getString("nombre")).thenReturn("Legacy Rest");
        when(rsMin.getString("telefono")).thenReturn("0212");
        when(rsMin.getString("direccion")).thenReturn("Dir");
        when(rsMin.getString("mensaje")).thenReturn("Gracias");
        when(repo.obtenerTodos()).thenReturn(Map.of(
                ConfigClaves.TASA_DOLAR, "47.2500",
                ConfigClaves.MODO_ATENCION, "OPCION_C"));

        Config cfgLegacy = loginDao.datosEmpresa();
        assertThat(cfgLegacy.getTasaDolar()).isEqualByComparingTo("47.2500");
        assertThat(cfgLegacy.getModoAtencion()).isEqualTo("OPCION_C");

        // 3) ConfiguracionServicio recupera caché tras error transitorio en carga inicial
        ConfiguracionRepositorio repoFlaky = mock(ConfiguracionRepositorio.class);
        when(repoFlaky.obtenerTodos())
                .thenThrow(new DataAccessException("Timeout inicial"))
                .thenReturn(Map.of(ConfigClaves.MODO_ATENCION, "OPCION_A"));
        when(repoFlaky.obtener(eq(ConfigClaves.MODO_ATENCION), any()))
                .thenThrow(new DataAccessException("Timeout fallback"));
        Servicio.ConfiguracionServicio srv = new Servicio.ConfiguracionServicio(
                repoFlaky, () -> 0, (t, u, k) -> new ResultadoActualizacionPrecios(null, 0, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), 0));
        assertThat(srv.getString(ConfigClaves.MODO_ATENCION, "OPCION_B")).isEqualTo("OPCION_B");
        assertThat(srv.getString(ConfigClaves.MODO_ATENCION, "OPCION_B")).isEqualTo("OPCION_A");
    }
}
