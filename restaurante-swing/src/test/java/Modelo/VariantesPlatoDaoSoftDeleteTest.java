package Modelo;

import infraestructura.ProveedorConexionJdbc;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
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
}
