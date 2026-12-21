package com.restaurante.backend.configuracion;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

/**
 * Único punto de lectura de la tasa de cambio en backend (SSOT).
 *
 * <p>Fuente autoritativa: {@code configuracion_sistema} con clave
 * {@link CatalogoConfiguracionOperativa#TASA_DOLAR}; {@code config.tasa_dolar} es el
 * espejo legado y solo resuelve si el KV falta o no es positivo (ver
 * {@link CatalogoConfiguracionOperativa#resolverTasaDolar}). El orden de bloqueo es el
 * canónico del sistema: primero la fila de {@code config} y después la fila KV.</p>
 */
public final class TasaDolarVigente {

    /** Tasa efectiva ya resuelta y fecha de actualización del KV (null si el KV no existe). */
    public record Lectura(BigDecimal tasa, Instant actualizadoEnKv) {
    }

    private TasaDolarVigente() {
    }

    public static Lectura leer(Connection con, boolean bloquear) throws SQLException {
        String sufijo = bloquear ? " FOR UPDATE" : "";
        BigDecimal tasaConfig = null;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT tasa_dolar FROM config ORDER BY id ASC LIMIT 1" + sufijo);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                tasaConfig = rs.getBigDecimal("tasa_dolar");
            }
        }
        BigDecimal tasaKv = null;
        Instant actualizadoEnKv = null;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor, actualizado_en FROM configuracion_sistema WHERE clave = ?" + sufijo)) {
            ps.setString(1, CatalogoConfiguracionOperativa.TASA_DOLAR);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    tasaKv = CatalogoConfiguracionOperativa.parsearTasaDolar(rs.getString("valor"));
                    Timestamp ts = rs.getTimestamp("actualizado_en");
                    if (ts != null) {
                        actualizadoEnKv = ts.toInstant();
                    }
                }
            }
        }
        return new Lectura(CatalogoConfiguracionOperativa.resolverTasaDolar(tasaKv, tasaConfig), actualizadoEnKv);
    }
}
