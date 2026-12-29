package com.restaurante.backend.operacion;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integración MySQL 8.4 (BD desechable 3307) para estadísticas de mesoneros por período:
 * - Fronteras de día 00:00:01 y 23:59:59 con serverTimezone=UTC (sin desfase +4h).
 * - Exclusión de falsas anulaciones por FUSION_MESA y TRANSFERENCIA_ITEMS.
 * - Conteo de anulaciones reales y visibilidad de mesoneros con solo anulaciones.
 * - Descuento de cortesías en ventas netas manteniendo cortesiasUsd aparte.
 * - Consolidación de historial al renombrar mesonero vía LEFT JOIN mesoneros.
 * - Separación de ventas directas de caja (esMesoneroAsignado = false).
 */
class EstadisticasMesonerosJdbcIT {

    private static DataSource dataSourceIntegracion() {
        String url = System.getenv().getOrDefault("DB_URL",
                "jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        String user = System.getenv().getOrDefault("DB_USER", "restaurante_test_app");
        String pass = System.getenv().getOrDefault("DB_PASSWORD", "test_only_app_password");
        Assumptions.assumeTrue(url.contains(":3307/") && url.contains("restaurante_test"),
                "Requiere BD desechable restaurante_test en 3307");
        MysqlDataSource ds = new MysqlDataSource();
        ds.setURL(url);
        ds.setUser(user);
        ds.setPassword(pass);
        return ds;
    }

    @Test
    void consolidaMesonerosPorPeriodoExcluyeFalsasAnulacionesDescuentaCortesiasYRespetaFronteras() throws Exception {
        DataSource ds = dataSourceIntegracion();
        try (Connection c = ds.getConnection()) {
            Assumptions.assumeTrue(c.isValid(2), "MySQL efímero 3307 no disponible");
        } catch (Exception ex) {
            Assumptions.assumeTrue(false, "MySQL efímero 3307 no disponible: " + ex.getMessage());
        }

        var repo = new RepositorioOperacionJdbc(ds);
        LocalDate dia = LocalDate.of(2026, 11, 15);
        int idMesonero = 0;
        int idPedMadrugada = 0;
        int idPedNoche = 0;
        int idPedCortesia = 0;
        int idPedFusion = 0;
        int idPedTransf = 0;
        int idPedAnuladoReal = 0;
        int idPedSoloAnulado = 0;
        int idPedCaja = 0;
        int idPedOtroDia = 0;

        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO mesoneros (nombre_completo, cedula, telefono, activo) VALUES ('Ana Renombrada IT', 'V-99887766', '0414', 1)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.executeUpdate();
                try (var rs = ps.getGeneratedKeys()) {
                    assertThat(rs.next()).isTrue();
                    idMesonero = rs.getInt(1);
                }
            }

            // 1. Frontera madrugada 00:00:01 con nombre antiguo en snapshot -> debe consolidarse en 'Ana Renombrada IT'
            idPedMadrugada = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, id_mesonero, mesonero_nombre) "
                            + "VALUES ('admin', 'FINALIZADO', '2026-11-15 00:00:01', '2026-11-15 00:00:01', 20.00, 800.00, 40.0000, "
                            + idMesonero + ", 'Ana Nombre Viejo')");

            // 2. Frontera noche 23:59:59 con total_bs=0 pero tasa_cambio=40 -> calcula Bs 1200.00
            idPedNoche = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, id_mesonero, mesonero_nombre) "
                            + "VALUES ('admin', 'FINALIZADO', '2026-11-15 23:59:59', '2026-11-15 23:59:59', 30.00, 0.00, 40.0000, "
                            + idMesonero + ", 'Ana Renombrada IT')");

            // 3. Cortesía total $15 -> ventas netas $0, cortesiasUsd $15
            idPedCortesia = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, metodo_pago, id_mesonero, mesonero_nombre) "
                            + "VALUES ('admin', 'FINALIZADO', '2026-11-15 14:00:00', '2026-11-15 14:00:00', 15.00, 600.00, 40.0000, 'CORTESIA', "
                            + idMesonero + ", 'Ana Renombrada IT')");
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd) VALUES (?, 'CORTESIA', 'USD', 15.00, 40.0000, 600.00, 15.00)")) {
                ps.setInt(1, idPedCortesia);
                ps.executeUpdate();
            }

            // 4. Falsa anulación por FUSION_MESA (total=0.00) -> NO debe sumar en anuladas
            idPedFusion = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, id_mesonero, mesonero_nombre) "
                            + "VALUES ('admin', 'ANULADO', '2026-11-15 15:00:00', '2026-11-15 15:00:00', 0.00, 0.00, 40.0000, "
                            + idMesonero + ", 'Ana Renombrada IT')");
            insertarAuditoria(con, idPedFusion, "FUSION_MESA");

            // 5. Falsa anulación por TRANSFERENCIA_ITEMS (total=0.00) -> NO debe sumar en anuladas
            idPedTransf = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, id_mesonero, mesonero_nombre) "
                            + "VALUES ('admin', 'ANULADO', '2026-11-15 15:10:00', '2026-11-15 15:10:00', 0.00, 0.00, 40.0000, "
                            + idMesonero + ", 'Ana Renombrada IT')");
            insertarAuditoria(con, idPedTransf, "TRANSFERENCIA_ITEMS");

            // 6. Anulación real (factura anulada) -> SÍ cuenta como 1 anulada
            idPedAnuladoReal = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, id_mesonero, mesonero_nombre) "
                            + "VALUES ('admin', 'ANULADO', '2026-11-15 16:00:00', '2026-11-15 16:00:00', 12.00, 480.00, 40.0000, "
                            + idMesonero + ", 'Ana Renombrada IT')");
            insertarAuditoria(con, idPedAnuladoReal, "ANULACION_FACTURA");

            // 7. Mesonero con SOLO una anulación real -> debe aparecer con 0 facturas, 1 anulada
            idPedSoloAnulado = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, mesonero_nombre) "
                            + "VALUES ('admin', 'ANULADO', '2026-11-15 17:00:00', '2026-11-15 17:00:00', 8.00, 320.00, 40.0000, 'Solo Anulado IT')");

            // 8. Venta directa sin mesonero (caja) -> esMesoneroAsignado = false
            idPedCaja = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio) "
                            + "VALUES ('CajeroMostradorIT', 'FINALIZADO', '2026-11-15 18:00:00', '2026-11-15 18:00:00', 99.00, 3960.00, 40.0000)");

            // 9. Pedido de otro día -> no entra en el filtro de 'dia'
            idPedOtroDia = insertarPedido(con,
                    "INSERT INTO pedidos (usuario, estado, fecha, cerrada_en, total, total_bs, tasa_cambio, id_mesonero, mesonero_nombre) "
                            + "VALUES ('admin', 'FINALIZADO', '2026-11-16 00:00:01', '2026-11-16 00:00:01', 500.00, 20000.00, 40.0000, "
                            + idMesonero + ", 'Ana Renombrada IT')");

            List<ItemEstadisticaMesoneroDto> res = repo.listarEstadisticasMesoneros(dia, dia);

            ItemEstadisticaMesoneroDto ana = res.stream()
                    .filter(i -> "Ana Renombrada IT".equals(i.nombre()))
                    .findFirst().orElseThrow();
            assertThat(ana.esMesoneroAsignado()).isTrue();
            assertThat(ana.pedidos()).isEqualTo(3); // madrugada + noche + cortesia
            assertThat(ana.anuladas()).isEqualTo(1); // solo anulación real; FUSION y TRANSFERENCIA excluidas
            assertThat(ana.totalUsd()).isEqualByComparingTo("50.00"); // 20 + 30 + (15 - 15)
            assertThat(ana.totalBs()).isEqualByComparingTo("2000.00"); // 800 + 1200 + 0
            assertThat(ana.cortesiasUsd()).isEqualByComparingTo("15.00");
            assertThat(ana.ticketPromedioUsd()).isEqualByComparingTo("16.67");

            ItemEstadisticaMesoneroDto soloAn = res.stream()
                    .filter(i -> "Solo Anulado IT".equals(i.nombre()))
                    .findFirst().orElseThrow();
            assertThat(soloAn.pedidos()).isZero();
            assertThat(soloAn.anuladas()).isEqualTo(1);
            assertThat(soloAn.totalUsd()).isEqualByComparingTo("0.00");

            ItemEstadisticaMesoneroDto caja = res.stream()
                    .filter(i -> "Caja / CajeroMostradorIT".equals(i.nombre()))
                    .findFirst().orElseThrow();
            assertThat(caja.esMesoneroAsignado()).isFalse();
            assertThat(caja.totalUsd()).isEqualByComparingTo("99.00");

            // El día siguiente sí incluye el pedido de $500
            List<ItemEstadisticaMesoneroDto> rangoDosDias = repo.listarEstadisticasMesoneros(dia, dia.plusDays(1));
            ItemEstadisticaMesoneroDto ana2 = rangoDosDias.stream()
                    .filter(i -> "Ana Renombrada IT".equals(i.nombre()))
                    .findFirst().orElseThrow();
            assertThat(ana2.totalUsd()).isEqualByComparingTo("550.00");
        } finally {
            try (Connection con = ds.getConnection(); Statement st = con.createStatement()) {
                for (int id : new int[]{idPedMadrugada, idPedNoche, idPedCortesia, idPedFusion, idPedTransf,
                        idPedAnuladoReal, idPedSoloAnulado, idPedCaja, idPedOtroDia}) {
                    if (id > 0) {
                        st.executeUpdate("DELETE FROM pedido_pagos WHERE id_pedido = " + id);
                        st.executeUpdate("DELETE FROM auditoria_pedidos WHERE id_pedido = " + id);
                        st.executeUpdate("DELETE FROM pedidos WHERE id = " + id);
                    }
                }
                if (idMesonero > 0) {
                    st.executeUpdate("DELETE FROM mesoneros WHERE id = " + idMesonero);
                }
            }
        }
    }

    private static int insertarPedido(Connection con, String sql) throws Exception {
        try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            try (var rs = ps.getGeneratedKeys()) {
                assertThat(rs.next()).isTrue();
                return rs.getInt(1);
            }
        }
    }

    private static void insertarAuditoria(Connection con, int idPedido, String accion) throws Exception {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario) VALUES (?, ?, 'IT', 'admin')")) {
            ps.setInt(1, idPedido);
            ps.setString(2, accion);
            ps.executeUpdate();
        }
    }
}
