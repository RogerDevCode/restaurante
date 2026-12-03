package com.restaurante.backend.catalogo;

import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RepositorioCatalogoJdbcTest {

    @Test
    void eliminarSalaConPedidosTraduceError1451AConflicto() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.prepareStatement(anyString())).thenReturn(ps);
        when(ps.executeUpdate()).thenThrow(new SQLException("Cannot delete or update a parent row", "23000", 1451));

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.eliminarSala(5))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
    }

    @Test
    void listarSalasTraduceFalloTransitorioAServicioNoDisponible() throws Exception {
        DataSource ds = mock(DataSource.class);
        when(ds.getConnection()).thenThrow(new SQLTransientConnectionException("Pool agotado"));

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(repo::listarSalas)
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
    }

    @Test
    void recalculoPlatoRespetaOrdenCanonicoDeBloqueoYReintentaEnDeadlock() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con1 = mock(Connection.class);
        Connection con2 = mock(Connection.class);
        PreparedStatement psDeadlock = mock(PreparedStatement.class);

        PreparedStatement psTasaConfig = mock(PreparedStatement.class);
        ResultSet rsTasaConfig = mock(ResultSet.class);
        PreparedStatement psTasaKv = mock(PreparedStatement.class);
        ResultSet rsTasaKv = mock(ResultSet.class);
        PreparedStatement psPed = mock(PreparedStatement.class);
        ResultSet rsPed = mock(ResultSet.class);
        PreparedStatement psLockPlato = mock(PreparedStatement.class);
        ResultSet rsLockPlato = mock(ResultSet.class);
        PreparedStatement psUniq = mock(PreparedStatement.class);
        ResultSet rsUniq = mock(ResultSet.class);
        PreparedStatement psUpPlato = mock(PreparedStatement.class);
        PreparedStatement psClaveNva = mock(PreparedStatement.class);
        ResultSet rsClaveNva = mock(ResultSet.class);
        PreparedStatement psNoEnl = mock(PreparedStatement.class);
        ResultSet rsNoEnl = mock(ResultSet.class);
        PreparedStatement psAudit = mock(PreparedStatement.class);
        PreparedStatement psSelectFin = mock(PreparedStatement.class);
        ResultSet rsSelectFin = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con1, con2);
        when(con1.getAutoCommit()).thenReturn(true);
        when(con1.prepareStatement(anyString())).thenReturn(psDeadlock);
        when(psDeadlock.executeQuery()).thenThrow(new SQLException("Deadlock found", "40001", 1213));

        when(con2.getAutoCommit()).thenReturn(true);
        when(con2.prepareStatement(contains("FROM config ORDER"))).thenReturn(psTasaConfig);
        when(psTasaConfig.executeQuery()).thenReturn(rsTasaConfig);
        when(rsTasaConfig.next()).thenReturn(true);
        when(rsTasaConfig.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));

        when(con2.prepareStatement(contains("FROM configuracion_sistema"))).thenReturn(psTasaKv);
        when(psTasaKv.executeQuery()).thenReturn(rsTasaKv);
        when(rsTasaKv.next()).thenReturn(false);

        when(con2.prepareStatement(contains("FROM pedidos"))).thenReturn(psPed);
        when(psPed.executeQuery()).thenReturn(rsPed);
        when(rsPed.next()).thenReturn(false);

        when(con2.prepareStatement(contains("SELECT activo, nombre_clave, precio_usd, precio_ves FROM platos"))).thenReturn(psLockPlato);
        when(psLockPlato.executeQuery()).thenReturn(rsLockPlato);
        when(rsLockPlato.next()).thenReturn(true);
        when(rsLockPlato.getInt("activo")).thenReturn(1);
        when(rsLockPlato.getString("nombre_clave")).thenReturn("arepa");
        when(rsLockPlato.getBigDecimal("precio_usd")).thenReturn(new BigDecimal("5.00"));
        when(rsLockPlato.getBigDecimal("precio_ves")).thenReturn(new BigDecimal("200.00"));

        when(con2.prepareStatement(contains("activo = 1 AND nombre_clave"))).thenReturn(psUniq);
        when(psUniq.executeQuery()).thenReturn(rsUniq);
        when(rsUniq.next()).thenReturn(false);

        when(con2.prepareStatement(contains("UPDATE platos"))).thenReturn(psUpPlato);
        when(psUpPlato.executeUpdate()).thenReturn(1);

        when(con2.prepareStatement(contains("SELECT nombre_clave FROM platos WHERE id"))).thenReturn(psClaveNva);
        when(psClaveNva.executeQuery()).thenReturn(rsClaveNva);
        when(rsClaveNva.next()).thenReturn(true);
        when(rsClaveNva.getString(1)).thenReturn("arepa");

        when(con2.prepareStatement(contains("d.id_plato IS NULL"))).thenReturn(psNoEnl);
        when(psNoEnl.executeQuery()).thenReturn(rsNoEnl);
        when(rsNoEnl.next()).thenReturn(true);
        when(rsNoEnl.getInt(1)).thenReturn(0);

        when(con2.prepareStatement(contains("INSERT INTO auditoria_cambios_precio"))).thenReturn(psAudit);
        when(psAudit.executeUpdate()).thenReturn(1);

        when(con2.prepareStatement(contains("WHERE p.id = ? LIMIT 1"))).thenReturn(psSelectFin);
        when(psSelectFin.executeQuery()).thenReturn(rsSelectFin);
        when(rsSelectFin.next()).thenReturn(true);
        when(rsSelectFin.getInt("id")).thenReturn(7);
        when(rsSelectFin.getString("nombre")).thenReturn("Arepa");
        when(rsSelectFin.getDate("fecha")).thenReturn(java.sql.Date.valueOf("2026-12-03"));
        when(rsSelectFin.getString("moneda_base")).thenReturn("USD");
        when(rsSelectFin.getBigDecimal("precio_usd")).thenReturn(new BigDecimal("6.00"));
        when(rsSelectFin.getBigDecimal("precio_ves")).thenReturn(new BigDecimal("240.00"));
        when(rsSelectFin.getBigDecimal("precio")).thenReturn(new BigDecimal("6.00"));
        when(rsSelectFin.getInt("aplica_iva")).thenReturn(1);
        when(rsSelectFin.getInt("precio_incluye_iva")).thenReturn(0);
        when(rsSelectFin.getInt("precio_clasificado")).thenReturn(1);
        when(rsSelectFin.getInt("activo")).thenReturn(1);
        when(rsSelectFin.getInt("id_categoria")).thenReturn(0);
        when(rsSelectFin.getInt("favorito")).thenReturn(0);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        ResultadoActualizacionPreciosPlatoDto res = repo.modificarPlatoYRecalcularPendientes(
                7,
                new SolicitudGuardarPlatoDto("Arepa", "USD", new BigDecimal("6.00"), "2026-12-03", true, false, null),
                "Admin"
        );

        assertThat(res.productoActualizado().precioUsd()).isEqualByComparingTo("6.00");
        assertThat(res.productoActualizado().precioVes()).isEqualByComparingTo("240.00");
        verify(con1).rollback();
        verify(con1, never()).commit();
        verify(con2).commit();

        InOrder orden = inOrder(con2);
        inOrder(con2);
        orden.verify(con2).prepareStatement(contains("FROM config ORDER"));
        orden.verify(con2).prepareStatement(contains("FROM configuracion_sistema"));
        orden.verify(con2).prepareStatement(contains("FROM pedidos"));
        orden.verify(con2).prepareStatement(contains("SELECT activo, nombre_clave, precio_usd, precio_ves FROM platos"));
    }

    @Test
    void rechazaEditarPlatoInactivoSinAlterarCatalogoNiMigracion() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psTasaConfig = mock(PreparedStatement.class);
        ResultSet rsTasaConfig = mock(ResultSet.class);
        PreparedStatement psTasaKv = mock(PreparedStatement.class);
        ResultSet rsTasaKv = mock(ResultSet.class);
        PreparedStatement psLockPlato = mock(PreparedStatement.class);
        ResultSet rsLockPlato = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(contains("FROM config ORDER"))).thenReturn(psTasaConfig);
        when(psTasaConfig.executeQuery()).thenReturn(rsTasaConfig);
        when(rsTasaConfig.next()).thenReturn(true);
        when(rsTasaConfig.getBigDecimal("tasa_dolar")).thenReturn(new BigDecimal("40.0000"));
        when(con.prepareStatement(contains("FROM configuracion_sistema"))).thenReturn(psTasaKv);
        when(psTasaKv.executeQuery()).thenReturn(rsTasaKv);
        when(rsTasaKv.next()).thenReturn(false);
        when(con.prepareStatement(contains("SELECT activo, nombre_clave FROM platos"))).thenReturn(psLockPlato);
        when(psLockPlato.executeQuery()).thenReturn(rsLockPlato);
        when(rsLockPlato.next()).thenReturn(true);
        when(rsLockPlato.getInt("activo")).thenReturn(0);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.modificarPlato(
                12, new SolicitudGuardarPlatoDto("Arepa Vieja", "USD", BigDecimal.TEN, "2026-12-03", false, false, null)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        verify(con).rollback();
        verify(con, never()).commit();
    }

    @Test
    void reintentaDeadlock1205YAgotaIntentosTraduciendoAServicioNoDisponible() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(anyString())).thenReturn(ps);
        when(ps.executeQuery()).thenThrow(new SQLException("Lock wait timeout exceeded", "40001", 1205));

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.modificarPlatoYRecalcularPendientes(
                7,
                new SolicitudGuardarPlatoDto("Arepa", "USD", BigDecimal.TEN, "2026-12-03", false, false, null),
                "Chef"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void asignarCategoriaOFavoritoAPlatoInexistenteRetornaNoEncontrado() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psCheck = mock(PreparedStatement.class);
        ResultSet rsCheck = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(contains("SELECT 1 FROM platos"))).thenReturn(psCheck);
        when(psCheck.executeQuery()).thenReturn(rsCheck);
        when(rsCheck.next()).thenReturn(false);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.marcarFavorito("Fantasma", true))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO));
        assertThatThrownBy(() -> repo.asignarCategoriaPlato("Fantasma", 1))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO));
    }

    @Test
    void modificarSalaRechazaReducirMesasPorDebajoDePedidoPendiente() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psPend = mock(PreparedStatement.class);
        ResultSet rsPend = mock(ResultSet.class);
        PreparedStatement psLock = mock(PreparedStatement.class);
        ResultSet rsLock = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(contains("FROM pedidos"))).thenReturn(psPend);
        when(psPend.executeQuery()).thenReturn(rsPend);
        when(rsPend.next()).thenReturn(true, false);
        when(rsPend.getInt("num_mesa")).thenReturn(6);

        when(con.prepareStatement(contains("SELECT id FROM salas"))).thenReturn(psLock);
        when(psLock.executeQuery()).thenReturn(rsLock);
        when(rsLock.next()).thenReturn(true);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.modificarSala(1, new SolicitudGuardarSalaDto("Principal", 4, "SALON")))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        verify(con).rollback();
        verify(con, never()).commit();
    }
}
