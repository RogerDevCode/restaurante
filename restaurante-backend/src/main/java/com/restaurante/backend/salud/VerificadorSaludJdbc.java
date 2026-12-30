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
    public static final int VERSION_ESQUEMA_MINIMA =
            com.restaurante.shared.config.VersionSistema.VERSION_ESQUEMA_BD;

    private final DataSource dataSource;
    private final int timeoutSegundos;

    public VerificadorSaludJdbc(DataSource dataSource, int timeoutSegundos) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
        if (timeoutSegundos <= 0) {
            throw new IllegalArgumentException("timeoutSegundos debe ser positivo");
        }
        this.timeoutSegundos = timeoutSegundos;
    }

    /** Verifica al arranque que la BD tenga al menos el esquema oficial vigente (V27). */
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
                                + ". Ejecute actualizar_sistema.bat o --migrate-db.");
            }
            if (!existenMarcadoresV27(con)) {
                throw new IllegalStateException(
                        "Esquema de base de datos sin marcadores v" + VERSION_ESQUEMA_MINIMA
                                + " (variantes / destino cocina / platos.oculto / pedido_pagos.referencia). "
                                + "Ejecute actualizar_sistema.bat o --migrate-db.");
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

    /** Consulta la versión máxima de migración aplicada en {@code schema_migrations} (null si no está disponible). */
    public Integer consultarVersionEsquemaAplicada() {
        try (Connection con = dataSource.getConnection()) {
            int version = consultarVersionMigraciones(con);
            return version > 0 ? version : null;
        } catch (SQLException ex) {
            LOGGER.debug("No se pudo consultar versión de esquema en BD: {}", ex.getMessage());
            return null;
        }
    }

    private static boolean existenMarcadoresV27(Connection con) throws SQLException {
        String sql = """
                SELECT (
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema = DATABASE() AND table_name IN ('plato_grupo_variantes', 'plato_variante_opcion')
                ) + (
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND ((table_name = 'detalle_pedidos' AND column_name = 'variantes')
                        OR (table_name = 'comandas_marchas_detalle' AND column_name = 'variantes')
                        OR (table_name = 'detalle_pedidos' AND column_name = 'enviar_cocina')
                        OR (table_name = 'categorias' AND column_name = 'va_a_cocina')
                        OR (table_name = 'platos' AND column_name = 'enviar_cocina')
                        OR (table_name = 'platos' AND column_name = 'oculto')
                        OR (table_name = 'pedido_pagos' AND column_name = 'referencia'))
                )
                """;
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() && rs.getInt(1) >= 9;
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
