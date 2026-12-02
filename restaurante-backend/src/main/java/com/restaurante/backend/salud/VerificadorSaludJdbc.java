package com.restaurante.backend.salud;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Sonda JDBC mínima contra un {@link DataSource} inyectado. */
public final class VerificadorSaludJdbc implements BooleanSupplier {

    private static final Logger LOGGER = LoggerFactory.getLogger(VerificadorSaludJdbc.class);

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
    public boolean getAsBoolean() {
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT 1")) {
            ps.setQueryTimeout(timeoutSegundos);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            LOGGER.warn("Sonda de salud JDBC sin disponibilidad: {}", ex.getMessage());
            return false;
        }
    }
}
