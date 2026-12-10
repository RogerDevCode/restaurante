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
    public static final int VERSION_ESQUEMA_MINIMA = 23;

    private final DataSource dataSource;
    private final int timeoutSegundos;

    public VerificadorSaludJdbc(DataSource dataSource, int timeoutSegundos) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
        if (timeoutSegundos <= 0) {
            throw new IllegalArgumentException("timeoutSegundos debe ser positivo");
        }
        this.timeoutSegundos = timeoutSegundos;
    }

    /** Verifica al arranque que la BD tenga al menos esquema v23 (por schema_migrations o columnas DDL v23). */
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
                                + ". Ejecute actualizar_bd.bat o --migrate-db.");
            }
            if (!existenColumnasV23(con)) {
                throw new IllegalStateException(
                        "Esquema de base de datos sin columnas v" + VERSION_ESQUEMA_MINIMA
                                + " (platos.controla_stock / inventario_movimientos). "
                                + "Ejecute actualizar_bd.bat o --migrate-db.");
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

    private static boolean existenColumnasV23(Connection con) throws SQLException {
        String sql = """
                SELECT (
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND ((table_name = 'cierres_caja' AND column_name = 'idempotency_key')
                        OR (table_name = 'pedido_liquidaciones' AND column_name = 'anulacion_idempotency_key')
                        OR (table_name = 'platos' AND column_name IN ('controla_stock', 'stock_actual', 'stock_minimo')))
                ) + (
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema = DATABASE() AND table_name = 'inventario_movimientos'
                )
                """;
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() && rs.getInt(1) >= 6;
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
