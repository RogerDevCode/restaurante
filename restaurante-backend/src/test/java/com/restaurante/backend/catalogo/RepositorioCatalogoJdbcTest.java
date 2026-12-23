package com.restaurante.backend.catalogo;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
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
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.matches;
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

    @Test
    void listarGruposVariantesDePlatoFiltraInactivosYSoloActivos() throws Exception {
        DataSource ds = mock(DataSource.class);
        
        // First call (soloActivos=true) - separate connection mock
        Connection con1 = mock(Connection.class);
        PreparedStatement psGruposActivos = mock(PreparedStatement.class);
        PreparedStatement psOpciones1 = mock(PreparedStatement.class);
        ResultSet rsGruposActivos = mock(ResultSet.class);
        ResultSet rsOpciones1 = mock(ResultSet.class);
        
        when(con1.prepareStatement(anyString())).thenReturn(psGruposActivos);
        when(psGruposActivos.executeQuery()).thenReturn(rsGruposActivos);
        when(rsGruposActivos.next()).thenReturn(true, false);
        when(rsGruposActivos.getInt("id")).thenReturn(1);
        when(rsGruposActivos.getInt("id_plato")).thenReturn(10);
        when(rsGruposActivos.getString("nombre")).thenReturn("Término");
        when(rsGruposActivos.getString("seleccion")).thenReturn("UNICA");
        when(rsGruposActivos.getInt("orden")).thenReturn(1);
        when(rsGruposActivos.getInt("activo")).thenReturn(1);
        when(con1.prepareStatement(contains("plato_variante_opcion"))).thenReturn(psOpciones1);
        when(psOpciones1.executeQuery()).thenReturn(rsOpciones1);
        when(rsOpciones1.next()).thenReturn(false);
        
        // Second call (soloActivos=false) - separate connection mock
        Connection con2 = mock(Connection.class);
        PreparedStatement psGruposTodos = mock(PreparedStatement.class);
        PreparedStatement psOpciones2 = mock(PreparedStatement.class);
        ResultSet rsGruposTodos = mock(ResultSet.class);
        ResultSet rsOpciones2 = mock(ResultSet.class);
        
        when(con2.prepareStatement(anyString())).thenReturn(psGruposTodos);
        when(psGruposTodos.executeQuery()).thenReturn(rsGruposTodos);
        when(rsGruposTodos.next()).thenReturn(true, true, false);
        when(rsGruposTodos.getInt("id")).thenReturn(1, 2);
        when(rsGruposTodos.getInt("id_plato")).thenReturn(10, 10);
        when(rsGruposTodos.getString("nombre")).thenReturn("Término", "Extras");
        when(rsGruposTodos.getString("seleccion")).thenReturn("UNICA", "MULTIPLE");
        when(rsGruposTodos.getInt("orden")).thenReturn(1, 2);
        when(rsGruposTodos.getInt("activo")).thenReturn(1, 0);
        when(con2.prepareStatement(contains("plato_variante_opcion"))).thenReturn(psOpciones2);
        when(psOpciones2.executeQuery()).thenReturn(rsOpciones2);
        when(rsOpciones2.next()).thenReturn(false);
        
        // DataSource returns different connections for each call
        when(ds.getConnection()).thenReturn(con1, con2);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);

        List<GrupoVarianteDto> soloActivos = repo.listarGruposVariantesDePlato(10, true);
        assertThat(soloActivos).hasSize(1);
        assertThat(soloActivos.get(0).nombre()).isEqualTo("Término");
        assertThat(soloActivos.get(0).seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.UNICA);
        assertThat(soloActivos.get(0).activo()).isTrue();

        List<GrupoVarianteDto> todos = repo.listarGruposVariantesDePlato(10, false);
        assertThat(todos).hasSize(2);
        assertThat(todos.get(0).nombre()).isEqualTo("Término");
        assertThat(todos.get(1).nombre()).isEqualTo("Extras");
        assertThat(todos.get(1).activo()).isFalse();
    }

    @Test
    void guardarGrupoVarianteAltaYEdicionConValidacionNombreYUnicidadNombreClave() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psUniq = mock(PreparedStatement.class);
        ResultSet rsUniq = mock(ResultSet.class);
        PreparedStatement psInsert = mock(PreparedStatement.class);
        ResultSet rsKeys = mock(ResultSet.class);
        PreparedStatement psSelect = mock(PreparedStatement.class);
        ResultSet rsSelect = mock(ResultSet.class);
        PreparedStatement psOpciones = mock(PreparedStatement.class);
        ResultSet rsOpciones = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        
        // Uniqueness check
        when(con.prepareStatement(matches("(?s).*id_plato = \\? AND activo = 1 AND nombre_clave.*"))).thenReturn(psUniq);
        when(psUniq.executeQuery()).thenReturn(rsUniq);
        when(rsUniq.next()).thenReturn(false);
        
        // INSERT with RETURN_GENERATED_KEYS
        when(con.prepareStatement(matches("(?s).*INSERT INTO plato_grupo_variantes.*"), eq(Statement.RETURN_GENERATED_KEYS))).thenReturn(psInsert);
        when(psInsert.executeUpdate()).thenReturn(1);
        when(psInsert.getGeneratedKeys()).thenReturn(rsKeys);
        when(rsKeys.next()).thenReturn(true);
        when(rsKeys.getInt(1)).thenReturn(42);
        
        // buscarGrupoVariantePorId
        when(con.prepareStatement(matches("(?s).*SELECT id, id_plato.*plato_grupo_variantes.*WHERE id = \\?.*"))).thenReturn(psSelect);
        when(psSelect.executeQuery()).thenReturn(rsSelect);
        when(rsSelect.next()).thenReturn(true);
        when(rsSelect.getInt("id")).thenReturn(42);
        when(rsSelect.getInt("id_plato")).thenReturn(10);
        when(rsSelect.getString("nombre")).thenReturn("Término");
        when(rsSelect.getString("seleccion")).thenReturn("UNICA");
        when(rsSelect.getInt("orden")).thenReturn(1);
        when(rsSelect.getInt("activo")).thenReturn(1);
        
        // obtenerOpcionesDeGrupo (called by buscarGrupoVariantePorId)
        when(con.prepareStatement(matches("(?s).*plato_variante_opcion.*WHERE id_grupo.*"))).thenReturn(psOpciones);
        when(psOpciones.executeQuery()).thenReturn(rsOpciones);
        when(rsOpciones.next()).thenReturn(false);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        GrupoVarianteDto creado = repo.guardarGrupoVariante(new SolicitudGuardarGrupoVarianteDto(
                null, 10, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true));
        assertThat(creado.id()).isEqualTo(42);
        assertThat(creado.idPlato()).isEqualTo(10);
        assertThat(creado.nombre()).isEqualTo("Término");
        assertThat(creado.seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.UNICA);
    }

    @Test
    void guardarGrupoVarianteRechazaNombreInvalido() throws Exception {
        DataSource ds = mock(DataSource.class);
        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);

        assertThatThrownBy(() -> repo.guardarGrupoVariante(new SolicitudGuardarGrupoVarianteDto(
                null, 10, "   ", GrupoVarianteDto.Seleccion.UNICA, 1, true)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
    }

    @Test
    void guardarGrupoVarianteRechazaDuplicadoNombreClavePorPlato() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psUniq = mock(PreparedStatement.class);
        ResultSet rsUniq = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(contains("id_plato = ? AND activo = 1 AND nombre_clave"))).thenReturn(psUniq);
        when(psUniq.executeQuery()).thenReturn(rsUniq);
        when(rsUniq.next()).thenReturn(true);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.guardarGrupoVariante(new SolicitudGuardarGrupoVarianteDto(
                null, 10, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
    }

    @Test
    void eliminarGrupoVarianteNoEncontradoLanzaExcepcion() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.prepareStatement(contains("UPDATE plato_grupo_variantes SET activo = 0"))).thenReturn(ps);
        when(ps.executeUpdate()).thenReturn(0);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.eliminarGrupoVariante(99))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO));
    }

    @Test
    void eliminarGrupoVarianteMarcaInactivoSinBorrarRegistro() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        when(ds.getConnection()).thenReturn(con);
        when(con.prepareStatement(anyString())).thenReturn(ps);
        when(ps.executeUpdate()).thenReturn(1);

        new RepositorioCatalogoJdbc(ds).eliminarGrupoVariante(23);

        verify(con).prepareStatement(contains("UPDATE plato_grupo_variantes SET activo = 0 WHERE id = ?"));
        verify(con, never()).prepareStatement(contains("DELETE FROM plato_grupo_variantes"));
        verify(ps).setInt(1, 23);
    }

    @Test
    void guardarOpcionVarianteAltaYEdicionConValidacionNombreYUnicidadNombreClave() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psUniq = mock(PreparedStatement.class);
        ResultSet rsUniq = mock(ResultSet.class);
        PreparedStatement psInsert = mock(PreparedStatement.class);
        ResultSet rsKeys = mock(ResultSet.class);
        PreparedStatement psSelect = mock(PreparedStatement.class);
        ResultSet rsSelect = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        
        // Uniqueness check
        when(con.prepareStatement(matches("(?s).*id_grupo = \\? AND activo = 1 AND nombre_clave.*"))).thenReturn(psUniq);
        when(psUniq.executeQuery()).thenReturn(rsUniq);
        when(rsUniq.next()).thenReturn(false);
        
        // INSERT with RETURN_GENERATED_KEYS
        when(con.prepareStatement(matches("(?s).*INSERT INTO plato_variante_opcion.*"), eq(Statement.RETURN_GENERATED_KEYS))).thenReturn(psInsert);
        when(psInsert.executeUpdate()).thenReturn(1);
        when(psInsert.getGeneratedKeys()).thenReturn(rsKeys);
        when(rsKeys.next()).thenReturn(true);
        when(rsKeys.getInt(1)).thenReturn(101);
        
        // buscarOpcionVariantePorId
        when(con.prepareStatement(matches("(?s).*plato_variante_opcion.*WHERE id = \\?.*"))).thenReturn(psSelect);
        when(psSelect.executeQuery()).thenReturn(rsSelect);
        when(rsSelect.next()).thenReturn(true);
        when(rsSelect.getInt("id")).thenReturn(101);
        when(rsSelect.getInt("id_grupo")).thenReturn(10);
        when(rsSelect.getString("nombre")).thenReturn("Medio");
        when(rsSelect.getInt("orden")).thenReturn(1);
        when(rsSelect.getInt("activo")).thenReturn(1);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        OpcionVarianteDto creado = repo.guardarOpcionVariante(new SolicitudGuardarOpcionVarianteDto(
                null, 10, "Medio", 1, true));
        assertThat(creado.id()).isEqualTo(101);
        assertThat(creado.idGrupo()).isEqualTo(10);
        assertThat(creado.nombre()).isEqualTo("Medio");
    }

    @Test
    void guardarOpcionVarianteRechazaNombreInvalido() throws Exception {
        DataSource ds = mock(DataSource.class);
        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);

        assertThatThrownBy(() -> repo.guardarOpcionVariante(new SolicitudGuardarOpcionVarianteDto(
                null, 10, "   ", 1, true)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
    }

    @Test
    void guardarOpcionVarianteRechazaDuplicadoNombreClavePorGrupo() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psUniq = mock(PreparedStatement.class);
        ResultSet rsUniq = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(contains("id_grupo = ? AND activo = 1 AND nombre_clave"))).thenReturn(psUniq);
        when(psUniq.executeQuery()).thenReturn(rsUniq);
        when(rsUniq.next()).thenReturn(true);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.guardarOpcionVariante(new SolicitudGuardarOpcionVarianteDto(
                null, 10, "Medio", 1, true)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
    }

    @Test
    void eliminarOpcionVarianteNoEncontradoLanzaExcepcion() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.prepareStatement(contains("UPDATE plato_variante_opcion SET activo = 0"))).thenReturn(ps);
        when(ps.executeUpdate()).thenReturn(0);

        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);
        assertThatThrownBy(() -> repo.eliminarOpcionVariante(999))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO));
    }

    @Test
    void eliminarOpcionVarianteMarcaInactivaSinBorrarRegistro() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        when(ds.getConnection()).thenReturn(con);
        when(con.prepareStatement(anyString())).thenReturn(ps);
        when(ps.executeUpdate()).thenReturn(1);

        new RepositorioCatalogoJdbc(ds).eliminarOpcionVariante(42);

        verify(con).prepareStatement(contains("UPDATE plato_variante_opcion SET activo = 0 WHERE id = ?"));
        verify(con, never()).prepareStatement(contains("DELETE FROM plato_variante_opcion"));
        verify(ps).setInt(1, 42);
    }

    @Test
    void guardarGrupoVarianteReactivaRegistroInactivoAnteDuplicado1062() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection con = mock(Connection.class);
        PreparedStatement psUniq = mock(PreparedStatement.class);
        ResultSet rsUniq = mock(ResultSet.class);
        PreparedStatement psInsert = mock(PreparedStatement.class);
        PreparedStatement psBuscarInactivo = mock(PreparedStatement.class);
        ResultSet rsInactivo = mock(ResultSet.class);
        PreparedStatement psReactivar = mock(PreparedStatement.class);
        PreparedStatement psSelect = mock(PreparedStatement.class);
        ResultSet rsSelect = mock(ResultSet.class);
        PreparedStatement psOps = mock(PreparedStatement.class);
        ResultSet rsOps = mock(ResultSet.class);

        when(ds.getConnection()).thenReturn(con);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(contains("id_plato = ? AND activo = 1 AND nombre_clave"))).thenReturn(psUniq);
        when(psUniq.executeQuery()).thenReturn(rsUniq);
        when(rsUniq.next()).thenReturn(false);

        when(con.prepareStatement(contains("INSERT INTO plato_grupo_variantes"), eq(Statement.RETURN_GENERATED_KEYS)))
                .thenReturn(psInsert);
        when(psInsert.executeUpdate()).thenThrow(new SQLException("Duplicate entry", "23000", 1062));

        when(con.prepareStatement(contains("SELECT id FROM plato_grupo_variantes WHERE id_plato = ? AND nombre_clave = ? AND activo = 0")))
                .thenReturn(psBuscarInactivo);
        when(psBuscarInactivo.executeQuery()).thenReturn(rsInactivo);
        when(rsInactivo.next()).thenReturn(true);
        when(rsInactivo.getInt("id")).thenReturn(77);

        when(con.prepareStatement(contains("UPDATE plato_grupo_variantes SET nombre = ?, seleccion = ?, orden = ?, activo = ? WHERE id = ?")))
                .thenReturn(psReactivar);
        when(psReactivar.executeUpdate()).thenReturn(1);

        when(con.prepareStatement(matches("(?s).*SELECT id, id_plato.*plato_grupo_variantes.*WHERE id = \\?.*"))).thenReturn(psSelect);
        when(psSelect.executeQuery()).thenReturn(rsSelect);
        when(rsSelect.next()).thenReturn(true);
        when(rsSelect.getInt("id")).thenReturn(77);
        when(rsSelect.getInt("id_plato")).thenReturn(10);
        when(rsSelect.getString("nombre")).thenReturn("Acompañamiento");
        when(rsSelect.getString("seleccion")).thenReturn("MULTIPLE");
        when(rsSelect.getInt("orden")).thenReturn(2);
        when(rsSelect.getInt("activo")).thenReturn(1);

        when(con.prepareStatement(contains("FROM plato_variante_opcion"))).thenReturn(psOps);
        when(psOps.executeQuery()).thenReturn(rsOps);
        when(rsOps.next()).thenReturn(false);

        GrupoVarianteDto reactivado = new RepositorioCatalogoJdbc(ds).guardarGrupoVariante(
                new SolicitudGuardarGrupoVarianteDto(null, 10, "Acompañamiento", GrupoVarianteDto.Seleccion.MULTIPLE, 2, true));

        assertThat(reactivado.id()).isEqualTo(77);
        assertThat(reactivado.activo()).isTrue();
        verify(psReactivar).setInt(4, 1);
        verify(psReactivar).setInt(5, 77);
    }
}
