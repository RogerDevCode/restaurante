package Modelo;

import infraestructura.ProveedorConexionJdbc;
import java.sql.Connection;
import java.sql.SQLException;

public class Conexion {
    private final ProveedorConexionJdbc proveedor;

    public Conexion() {
        this(new ProveedorConexionJdbc());
    }

    public Conexion(ProveedorConexionJdbc proveedor) {
        this.proveedor = proveedor != null ? proveedor : new ProveedorConexionJdbc();
    }

    public Connection getConnection() throws SQLException {
        return proveedor.getConnection();
    }
}
