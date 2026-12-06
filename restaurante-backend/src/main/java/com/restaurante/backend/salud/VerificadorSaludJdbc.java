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
    public static final int VERSION_ESQUEMA_MINIMA = 22;

    private final DataSource dataSource;
    private final int timeoutSegundos;

    public VerificadorSaludJdbc(DataSource dataSource, int timeoutSegundos) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
        if (timeoutSegundos <= 0) {
            throw new IllegalArgumentException("timeoutSegundos debe ser positivo");
        }
        this.timeoutSegundos = timeoutSegundos;
    }

    /** Verifica al arranque que la BD tenga al menos esquema v22 (por schema_migrations o columnas DDL v22). */
    public static void verificarEsquemaCompatible(DataSource dataSource) {
        if (dataSource == null) {
            return;
        }
        try (Connection con = dataSource.getConnection()) {
            int version = consultarVersionMigraciones(con);
            if (version >= VERSION_ESQUEMA_MINIMA) {
                return;
            }
            if (version > 0) {
                throw new IllegalStateException(
                        "Esquema de base de datos desactualizado: versión " + version
                                + ", requerida >= " + VERSION_ESQUEMA_MINIMA
                                + ". Ejecute --migrate-db o actualizar_bd.sql.");
            }
            if (!existenColumnasV22(con)) {
                throw new IllegalStateException(
                        "Esquema de base de datos sin columnas v" + VERSION_ESQUEMA_MINIMA
                                + " (cierres_caja.idempotency_key / pedido_liquidaciones.anulacion_idempotency_key). "
                                + "Ejecute --migrate-db o actualizar_bd.sql.");
            }
        } catch (SQLException ex) {
            LOGGER.warn("No se pudo verificar versión de esquema al arrancar (modo degradado): {}", ex.getMessage());
        }
    }

    private static int consultarVersionMigraciones(Connection con) {
        String sql = "SELECT COALESCE(MAX(version), 0) FROM schema_migrations WHERE estado = 'APLICADA'";
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException ex) {
            return 0;
        }
    }

    private static boolean existenColumnasV22(Connection con) throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE()
                  AND ((table_name = 'cierres_caja' AND column_name = 'idempotency_key')
                    OR (table_name = 'pedido_liquidaciones' AND column_name = 'anulacion_idempotency_key'))
                """;
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() && rs.getInt(1) >= 2;
        }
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
