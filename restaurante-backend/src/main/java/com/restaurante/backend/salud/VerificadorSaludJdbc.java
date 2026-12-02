package com.restaurante.backend.salud;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;

/** Sonda JDBC mínima contra un {@link DataSource} inyectado. */
public final class VerificadorSaludJdbc implements PuertoSaludBaseDatos {

    private final DataSource dataSource;
    private final int timeoutSegundos;

    public VerificadorSaludJdbc(DataSource dataSource, int timeoutSegundos) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
        if (timeoutSegundos <= 0) {
            throw new IllegalArgumentException("timeoutSegundos debe ser positivo");
        }
        this.timeoutSegundos = timeoutSegundos;
    }

    @Override
    public boolean estaDisponible() {
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT 1")) {
            ps.setQueryTimeout(timeoutSegundos);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            return false;
        }
    }
}
