package Modelo;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import infraestructura.ProveedorConexionJdbc;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VariantesPlatoDaoSoftDeleteTest {

    @Test
    void eliminarGrupoMarcaInactivoSinBorrarRegistro() throws Exception {
        ProveedorConexionJdbc proveedor = mock(ProveedorConexionJdbc.class);
        Connection conexion = mock(Connection.class);
        PreparedStatement sentencia = mock(PreparedStatement.class);
        when(proveedor.getConnection()).thenReturn(conexion);
        when(conexion.prepareStatement(anyString())).thenReturn(sentencia);
        when(sentencia.executeUpdate()).thenReturn(1);

        new VariantesPlatoDao(proveedor).eliminarGrupo(23);

        verify(conexion).prepareStatement(contains("UPDATE plato_grupo_variantes SET activo = 0 WHERE id = ? AND activo = 1"));
        verify(conexion, never()).prepareStatement(contains("DELETE FROM plato_grupo_variantes"));
        verify(sentencia).setInt(1, 23);
    }

    @Test
    void eliminarOpcionMarcaInactivaSinBorrarRegistro() throws Exception {
        ProveedorConexionJdbc proveedor = mock(ProveedorConexionJdbc.class);
        Connection conexion = mock(Connection.class);
        PreparedStatement sentencia = mock(PreparedStatement.class);
        when(proveedor.getConnection()).thenReturn(conexion);
        when(conexion.prepareStatement(anyString())).thenReturn(sentencia);
        when(sentencia.executeUpdate()).thenReturn(1);

        new VariantesPlatoDao(proveedor).eliminarOpcion(42);

        verify(conexion).prepareStatement(contains("UPDATE plato_variante_opcion SET activo = 0 WHERE id = ? AND activo = 1"));
        verify(conexion, never()).prepareStatement(contains("DELETE FROM plato_variante_opcion"));
        verify(sentencia).setInt(1, 42);
    }

    @Test
    void guardarGrupoReactivaRegistroSoftDeletedAnteError1062() throws Exception {
        ProveedorConexionJdbc proveedor = mock(ProveedorConexionJdbc.class);
        Connection conexion = mock(Connection.class);
        PreparedStatement psInsert = mock(PreparedStatement.class);
        PreparedStatement psBuscar = mock(PreparedStatement.class);
        ResultSet rsBuscar = mock(ResultSet.class);
        PreparedStatement psReactivar = mock(PreparedStatement.class);

        when(proveedor.getConnection()).thenReturn(conexion);
        when(conexion.prepareStatement(contains("INSERT INTO plato_grupo_variantes"), eq(Statement.RETURN_GENERATED_KEYS)))
                .thenReturn(psInsert);
        when(psInsert.executeUpdate()).thenThrow(new SQLException("Duplicate entry", "23000", 1062));
        when(conexion.prepareStatement(contains("SELECT id FROM plato_grupo_variantes WHERE id_plato = ? AND nombre_clave = ? AND activo = 0")))
                .thenReturn(psBuscar);
        when(psBuscar.executeQuery()).thenReturn(rsBuscar);
        when(rsBuscar.next()).thenReturn(true);
        when(rsBuscar.getInt("id")).thenReturn(55);
        when(conexion.prepareStatement(contains("UPDATE plato_grupo_variantes SET nombre = ?, seleccion = ?, orden = ?, activo = ? WHERE id = ?")))
                .thenReturn(psReactivar);
        when(psReactivar.executeUpdate()).thenReturn(1);

        int id = new VariantesPlatoDao(proveedor).guardarGrupo(
                new SolicitudGuardarGrupoVarianteDto(null, 10, "Acompañamiento", GrupoVarianteDto.Seleccion.MULTIPLE, 2, true));

        assertThat(id).isEqualTo(55);
        verify(psReactivar).setInt(4, 1);
        verify(psReactivar).setInt(5, 55);
    }

    @Test
    void guardarOpcionReactivaRegistroSoftDeletedAnteError1062() throws Exception {
        ProveedorConexionJdbc proveedor = mock(ProveedorConexionJdbc.class);
        Connection conexion = mock(Connection.class);
        PreparedStatement psInsert = mock(PreparedStatement.class);
        PreparedStatement psBuscar = mock(PreparedStatement.class);
        ResultSet rsBuscar = mock(ResultSet.class);
        PreparedStatement psReactivar = mock(PreparedStatement.class);

        when(proveedor.getConnection()).thenReturn(conexion);
        when(conexion.prepareStatement(contains("INSERT INTO plato_variante_opcion"), eq(Statement.RETURN_GENERATED_KEYS)))
                .thenReturn(psInsert);
        when(psInsert.executeUpdate()).thenThrow(new SQLException("Duplicate entry", "23000", 1062));
        when(conexion.prepareStatement(contains("SELECT id FROM plato_variante_opcion WHERE id_grupo = ? AND nombre_clave = ? AND activo = 0")))
                .thenReturn(psBuscar);
        when(psBuscar.executeQuery()).thenReturn(rsBuscar);
        when(rsBuscar.next()).thenReturn(true);
        when(rsBuscar.getInt("id")).thenReturn(88);
        when(conexion.prepareStatement(contains("UPDATE plato_variante_opcion SET nombre = ?, orden = ?, activo = ? WHERE id = ?")))
                .thenReturn(psReactivar);
        when(psReactivar.executeUpdate()).thenReturn(1);

        int id = new VariantesPlatoDao(proveedor).guardarOpcion(
                new SolicitudGuardarOpcionVarianteDto(null, 55, "Arroz", 1, true));

        assertThat(id).isEqualTo(88);
        verify(psReactivar).setInt(3, 1);
        verify(psReactivar).setInt(4, 88);
    }
}
