package com.restaurante.backend.informes;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.TipoInforme;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Integración del informe de Ventas contra MySQL efímero, nunca en producción. */
class RepositorioInformesJdbcIT {
    private static DataSource dataSourceIntegracion() {
        String url = System.getProperty("DB_URL",
                "jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        assertThat(url).matches("jdbc:mysql://127\\.0\\.0\\.1:3307/restaurante_test(?:\\?.*)?");
        MysqlDataSource ds = new MysqlDataSource();
        ds.setURL(url);
        ds.setUser(System.getProperty("DB_USER", "restaurante_test_app"));
        ds.setPassword(System.getProperty("DB_PASSWORD", "test_only_app_password"));
        return ds;
    }

    @Test
    void informeVentasCuadraTotalesConLosPagosSembrados() throws Exception {
        DataSource ds = dataSourceIntegracion();
        int idPedido;
        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO pedidos (usuario, estado, total, subtotal, iva_monto, total_bs,
                                         metodo_pago, cerrada_en, cliente_nombre, cliente_documento)
                    VALUES ('it-informes', 'FINALIZADO', 30.00, 25.00, 5.00, 1095.00,
                            'EFECTIVO', '2026-12-01 12:00:00', 'Cliente IT', 'V-11111111')
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.executeUpdate();
                try (var rs = ps.getGeneratedKeys()) {
                    assertThat(rs.next()).isTrue();
                    idPedido = rs.getInt(1);
                }
            }
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd)
                    VALUES (?, 'EFECTIVO', 'USD', 30.00, 36.5000, 1095.00, 30.00)
                    """)) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
        }
        try {
            var repo = new RepositorioInformesJdbc(ds);
            InformeTabla tabla = repo.obtener(new SolicitudInformeDto(TipoInforme.VENTAS,
                    LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), FormatoInforme.CSV));

            assertThat(tabla.titulo()).isEqualTo("Informe de Ventas");
            assertThat(tabla.filas()).anySatisfy(fila -> {
                assertThat(fila).contains("30.00", "1095.00", "Cliente IT");
                assertThat(fila.get(fila.size() - 1)).contains("EFECTIVO 30.00");
            });
            assertThat(tabla.pie()).anySatisfy(linea -> assertThat(linea)
                    .contains("TOTALES:").contains("USD 30.00").contains("Bs 1095.00"));
            assertThat(tabla.pie()).anySatisfy(linea -> assertThat(linea)
                    .contains("Método EFECTIVO").contains("USD 30.00"));
        } finally {
            try (Connection con = ds.getConnection();
                 PreparedStatement ps = con.prepareStatement("DELETE FROM pedido_pagos WHERE id_pedido=?")) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
            try (Connection con = ds.getConnection();
                 PreparedStatement ps = con.prepareStatement("DELETE FROM pedidos WHERE id=?")) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
        }
    }

    @Test
    void dashboardDistingueConsumoFacturadoCortesiaEIngresoReal() throws Exception {
        DataSource ds = dataSourceIntegracion();
        RepositorioInformesJdbc repositorio = new RepositorioInformesJdbc(ds);
        SolicitudInformeDto solicitud = new SolicitudInformeDto(
                TipoInforme.DASHBOARD, LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20), FormatoInforme.CSV);
        InformeTabla antes = repositorio.obtener(solicitud);
        int idPedido = 0;
        try (Connection con = ds.getConnection()) {
            idPedido = insertarPedido(con, """
                    INSERT INTO pedidos (usuario, estado, fecha, total, subtotal, iva_monto, total_bs, tasa_cambio,
                                         metodo_pago, cerrada_en, cliente_nombre, cliente_documento)
                    VALUES ('it-cortesia', 'FINALIZADO', '2026-12-20 12:00:00', 30.00, 25.00, 5.00, 1095.00, 36.5000,
                            'CORTESIA', '2026-12-20 12:00:00', 'Cliente Cortesia IT', 'V-22222222')
                    """);
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd)
                    VALUES (?, 'CORTESIA', 'USD', 30.00, 36.5000, 1095.00, 30.00)
                    """)) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
        }
        try {
            InformeTabla despues = repositorio.obtener(solicitud);
            assertDelta(antes, despues, "Consumo facturado", 1, "30.00", "1095.00");
            assertDelta(antes, despues, "Cortesías", 1, "30.00", "1095.00");
            assertDelta(antes, despues, "Ingreso por ventas", null, "0.00", "0.00");
        } finally {
            if (idPedido != 0) {
                try (Connection con = ds.getConnection();
                     PreparedStatement ps = con.prepareStatement("DELETE FROM pedido_pagos WHERE id_pedido=?")) {
                    ps.setInt(1, idPedido);
                    ps.executeUpdate();
                }
                try (Connection con = ds.getConnection();
                     PreparedStatement ps = con.prepareStatement("DELETE FROM pedidos WHERE id=?")) {
                    ps.setInt(1, idPedido);
                    ps.executeUpdate();
                }
            }
        }
    }

    @Test
    void cortesiaSoloEnBsCuentaComoCortesiaEIgresoBsCuadra() throws Exception {
        // La UI crea la cortesia en VES con monto_usd=0 (Sistema.ejecutarCortesiaPedido):
        // el contador no debe depender solo del USD.
        DataSource ds = dataSourceIntegracion();
        RepositorioInformesJdbc repositorio = new RepositorioInformesJdbc(ds);
        SolicitudInformeDto solicitud = new SolicitudInformeDto(
                TipoInforme.DASHBOARD, LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20), FormatoInforme.CSV);
        InformeTabla antes = repositorio.obtener(solicitud);
        int idPedido = 0;
        try (Connection con = ds.getConnection()) {
            idPedido = insertarPedido(con, """
                    INSERT INTO pedidos (usuario, estado, fecha, total, subtotal, iva_monto, total_bs, tasa_cambio,
                                         metodo_pago, cerrada_en, cliente_nombre, cliente_documento)
                    VALUES ('it-cortesia-bs', 'FINALIZADO', '2026-12-20 13:00:00', 30.00, 25.00, 5.00, 1095.00, 36.5000,
                            'CORTESIA', '2026-12-20 13:00:00', 'Cliente Cortesia Bs IT', 'V-33333333')
                    """);
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd)
                    VALUES (?, 'CORTESIA', 'VES', 1095.00, 36.5000, 1095.00, 0.00)
                    """)) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
        }
        try {
            InformeTabla despues = repositorio.obtener(solicitud);
            assertDelta(antes, despues, "Consumo facturado", 1, "30.00", "1095.00");
            assertDelta(antes, despues, "Cortesías", 1, "0.00", "1095.00");
            assertDelta(antes, despues, "Ingreso por ventas", null, "30.00", "0.00");
        } finally {
            if (idPedido != 0) {
                try (Connection con = ds.getConnection();
                     PreparedStatement ps = con.prepareStatement("DELETE FROM pedido_pagos WHERE id_pedido=?")) {
                    ps.setInt(1, idPedido);
                    ps.executeUpdate();
                }
                try (Connection con = ds.getConnection();
                     PreparedStatement ps = con.prepareStatement("DELETE FROM pedidos WHERE id=?")) {
                    ps.setInt(1, idPedido);
                    ps.executeUpdate();
                }
            }
        }
    }

    @Test
    void informeAvisaCuandoCortesiaSuperaLoFacturado() throws Exception {
        DataSource ds = dataSourceIntegracion();
        RepositorioInformesJdbc repositorio = new RepositorioInformesJdbc(ds);
        var dia = LocalDate.of(2026, 12, 21);
        int idPedido = 0;
        try (Connection con = ds.getConnection()) {
            idPedido = insertarPedido(con, """
                    INSERT INTO pedidos (usuario, estado, fecha, total, subtotal, iva_monto, total_bs, tasa_cambio,
                                         metodo_pago, cerrada_en, cliente_nombre, cliente_documento)
                    VALUES ('it-cortesia-neg', 'FINALIZADO', '2026-12-21 12:00:00', 10.00, 10.00, 0.00, 365.00, 36.5000,
                            'CORTESIA', '2026-12-21 12:00:00', 'Cliente Negativo IT', 'V-44444444')
                    """);
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd)
                    VALUES (?, 'CORTESIA', 'VES', 730.00, 36.5000, 730.00, 0.00)
                    """)) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
        }
        try {
            InformeTabla dashboard = repositorio.obtener(new SolicitudInformeDto(
                    TipoInforme.DASHBOARD, dia, dia, FormatoInforme.CSV));
            assertThat(dashboard.filas()).anySatisfy(fila ->
                    assertThat(fila.toString()).contains("REVISAR"));
            assertThat(dashboard.filas()).anySatisfy(fila ->
                    assertThat(fila.toString()).contains("Ingreso por ventas").contains("-365.00"));

            InformeTabla ventas = repositorio.obtener(new SolicitudInformeDto(
                    TipoInforme.VENTAS, dia, dia, FormatoInforme.CSV));
            assertThat(ventas.pie()).anySatisfy(linea ->
                    assertThat(linea).contains("REVISAR"));
        } finally {
            if (idPedido != 0) {
                try (Connection con = ds.getConnection();
                     PreparedStatement ps = con.prepareStatement("DELETE FROM pedido_pagos WHERE id_pedido=?")) {
                    ps.setInt(1, idPedido);
                    ps.executeUpdate();
                }
                try (Connection con = ds.getConnection();
                     PreparedStatement ps = con.prepareStatement("DELETE FROM pedidos WHERE id=?")) {
                    ps.setInt(1, idPedido);
                    ps.executeUpdate();
                }
            }
        }
    }

    private static void assertDelta(InformeTabla antes, InformeTabla despues, String concepto,
                                    Integer deltaCantidad, String deltaUsd, String deltaBs) {
        List<String> filaAntes = antes.filas().stream()
                .filter(fila -> fila.size() > 1 && concepto.equals(fila.get(1))).findFirst().orElseThrow();
        List<String> filaDespues = despues.filas().stream()
                .filter(fila -> fila.size() > 1 && concepto.equals(fila.get(1))).findFirst().orElseThrow();
        if (deltaCantidad != null) {
            assertThat(Integer.parseInt(filaDespues.get(2)) - Integer.parseInt(filaAntes.get(2)))
                    .isEqualTo(deltaCantidad);
        } else {
            assertThat(filaAntes.get(2)).isEmpty();
            assertThat(filaDespues.get(2)).isEmpty();
        }
        assertThat(new java.math.BigDecimal(filaDespues.get(3)).subtract(new java.math.BigDecimal(filaAntes.get(3))))
                .isEqualByComparingTo(deltaUsd);
        assertThat(new java.math.BigDecimal(filaDespues.get(4)).subtract(new java.math.BigDecimal(filaAntes.get(4))))
                .isEqualByComparingTo(deltaBs);
    }

    @Test
    void restoDeInformesCuadranConLaSiembra() throws Exception {
        DataSource ds = dataSourceIntegracion();
        var repo = new RepositorioInformesJdbc(ds);
        var fecha = LocalDate.of(2026, 12, 1);
        int idFinalizado = 0;
        int idAnulado = 0;
        int idPlato = 0;
        int idCierre = 0;
        long idMovimiento = 0;
        try (Connection con = ds.getConnection()) {
            idFinalizado = insertarPedido(con, """
                    INSERT INTO pedidos (usuario, estado, fecha, total, subtotal, iva_monto, total_bs, tasa_cambio,
                                         metodo_pago, cerrada_en, cliente_nombre, cliente_documento, mesonero_nombre,
                                         id_sala, num_mesa, numero_control)
                    VALUES ('it-informes', 'FINALIZADO', '2026-12-01 12:00:00', 30.00, 25.00, 5.00, 1095.00, 36.5000,
                            'EFECTIVO', '2026-12-01 12:00:00', 'Cliente IT', 'V-11111111', 'Mesonero IT XYZ', 1, 1, 'CTL-IT-1')
                    """);
            idAnulado = insertarPedido(con, """
                    INSERT INTO pedidos (usuario, estado, fecha, total, subtotal, iva_monto, total_bs, tasa_cambio,
                                         cerrada_en, cliente_nombre, mesonero_nombre, numero_control)
                    VALUES ('it-informes', 'ANULADO', '2026-12-01 13:00:00', 5.00, 5.00, 0.00, 182.50, 36.5000,
                            '2026-12-01 13:00:00', 'Cliente IT', 'Mesonero IT XYZ', 'CTL-IT-2')
                    """);
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO detalle_pedidos (nombre, precio, cantidad, id_pedido, aplica_iva)
                    VALUES ('Plato IT XYZ', 10.00, 3, ?, 1)
                    """)) {
                ps.setInt(1, idFinalizado);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd)
                    VALUES (?, 'EFECTIVO', 'USD', 30.00, 36.5000, 1095.00, 30.00)
                    """)) {
                ps.setInt(1, idFinalizado);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd)
                    VALUES (?, 'CORTESIA', 'USD', 30.00, 36.5000, 1095.00, 30.00)
                    """)) {
                ps.setInt(1, idFinalizado);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO cierres_caja (tipo, fecha_jornada, fecha_hora_emision, usuario_emisor,
                                              total_ventas_usd, total_ventas_bs, efectivo_esperado_usd,
                                              efectivo_declarado_usd, diferencia_usd, estado_conciliacion_usd,
                                              efectivo_esperado_bs, efectivo_declarado_bs, diferencia_bs,
                                              estado_conciliacion_bs, idempotency_key)
                    VALUES ('PARCIAL', '2026-12-01', '2026-12-01 23:00:00', 'it-informes',
                            30.00, 1095.00, 30.00, 30.00, 0.00, 'CUADRADO', 1095.00, 1095.00, 0.00, 'CUADRADO',
                            'it-informes-cierre-xyz')
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.executeUpdate();
                try (var rs = ps.getGeneratedKeys()) {
                    assertThat(rs.next()).isTrue();
                    idCierre = rs.getInt(1);
                }
            }
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO platos (nombre, precio, controla_stock, stock_actual, stock_minimo)
                    VALUES ('Plato IT XYZ', 10.00, 1, 8, 2)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.executeUpdate();
                try (var rs = ps.getGeneratedKeys()) {
                    assertThat(rs.next()).isTrue();
                    idPlato = rs.getInt(1);
                }
            }
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO inventario_movimientos (id_plato, tipo, cantidad_delta, stock_anterior,
                                                        stock_nuevo, referencia_pedido_id, motivo, usuario, creado_en)
                    VALUES (?, 'ENTRADA', 5, 3, 8, ?, 'Compra IT', 'it-informes', '2026-12-01 09:00:00')
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, idPlato);
                ps.setInt(2, idFinalizado);
                ps.executeUpdate();
                try (var rs = ps.getGeneratedKeys()) {
                    assertThat(rs.next()).isTrue();
                    idMovimiento = rs.getLong(1);
                }
            }
        }
        try {
            InformeTabla inventario = repo.obtener(new SolicitudInformeDto(TipoInforme.INVENTARIO, fecha, fecha, FormatoInforme.CSV));
            assertThat(inventario.titulo()).isEqualTo("Informe de Inventario");
            assertThat(inventario.filas()).anySatisfy(f -> assertThat(f)
                    .contains("Plato IT XYZ", "ENTRADA", "5", "3", "8", "Compra IT"));
            assertThat(inventario.pie()).anySatisfy(l -> assertThat(l)
                    .contains("TOTAL MOVIMIENTOS EN EL PERÍODO:").contains("Balance neto:"));

            InformeTabla dashboard = repo.obtener(new SolicitudInformeDto(TipoInforme.DASHBOARD, fecha, fecha, FormatoInforme.CSV));
            assertThat(dashboard.filas()).anySatisfy(f -> assertThat(f)
                    .contains("Resumen", "Consumo facturado", "1", "30.00", "1095.00"));
            assertThat(dashboard.filas()).anySatisfy(f -> assertThat(f).contains("Pagos por método", "EFECTIVO"));
            assertThat(dashboard.filas()).anySatisfy(f -> assertThat(f).contains("Top platos", "Plato IT XYZ"));
            assertThat(dashboard.pie()).anySatisfy(l -> assertThat(l).contains("TOTAL Pagos por método"));
            assertThat(dashboard.pie()).anySatisfy(l -> assertThat(l).contains("TOTAL Top platos"));

            InformeTabla caja = repo.obtener(new SolicitudInformeDto(TipoInforme.CAJA, fecha, fecha, FormatoInforme.CSV));
            assertThat(caja.filas()).anySatisfy(f -> assertThat(f)
                    .contains("it-informes", "30.00", "1095.00", "CUADRADO / CUADRADO"));
            assertThat(caja.pie()).anySatisfy(l -> assertThat(l).contains("TOTALES (").contains("Ventas USD"));
            assertThat(caja.pie()).anySatisfy(l -> assertThat(l).contains("EFECTIVO USD — Esperado:"));
            assertThat(caja.pie()).anySatisfy(l -> assertThat(l).contains("Método EFECTIVO").contains("USD 30.00"));

            InformeTabla platos = repo.obtener(new SolicitudInformeDto(TipoInforme.PLATOS_MAS_VENDIDOS, fecha, fecha, FormatoInforme.CSV));
            assertThat(platos.filas()).anySatisfy(f -> assertThat(f)
                    .contains("Plato IT XYZ", "3", "30.00", "1095.00"));

            InformeTabla mesoneros = repo.obtener(new SolicitudInformeDto(TipoInforme.MESONEROS, fecha, fecha, FormatoInforme.CSV));
            assertThat(mesoneros.filas()).anySatisfy(f -> assertThat(f)
                    .contains("Mesonero IT XYZ", "1", "1", "30.00", "1095.00"));

            InformeTabla anulados = repo.obtener(new SolicitudInformeDto(TipoInforme.ANULADOS, fecha, fecha, FormatoInforme.CSV));
            assertThat(anulados.filas()).anySatisfy(f -> assertThat(f).contains("ANULADA", "CTL-IT-2", "5.00"));
            assertThat(anulados.filas()).anySatisfy(f -> assertThat(f).contains("CORTESÍA", "Cliente IT"));
            assertThat(anulados.pie()).anySatisfy(l -> assertThat(l).contains("Anuladas:").contains("USD 5.00"));
            assertThat(anulados.pie()).anySatisfy(l -> assertThat(l).contains("Cortesías:").contains("USD 30.00"));
            assertThat(anulados.pie()).anySatisfy(l -> assertThat(l).contains("TOTAL GENERAL:").contains("USD 35.00"));

            InformeTabla ocupacion = repo.obtener(new SolicitudInformeDto(TipoInforme.OCUPACION, fecha, fecha, FormatoInforme.CSV));
            assertThat(ocupacion.filas()).anySatisfy(f -> assertThat(f)
                    .contains("12:00", "1", "1", "30.00", "1095.00"));
        } finally {
            try (Connection con = ds.getConnection()) {
                if (idMovimiento != 0) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "DELETE FROM inventario_movimientos WHERE id=?")) {
                        ps.setLong(1, idMovimiento);
                        ps.executeUpdate();
                    }
                }
                if (idPlato != 0) {
                    try (PreparedStatement ps = con.prepareStatement("DELETE FROM platos WHERE id=?")) {
                        ps.setInt(1, idPlato);
                        ps.executeUpdate();
                    }
                }
                if (idCierre != 0) {
                    try (PreparedStatement ps = con.prepareStatement("DELETE FROM cierres_caja WHERE id=?")) {
                        ps.setInt(1, idCierre);
                        ps.executeUpdate();
                    }
                }
                for (int id : new int[]{idFinalizado, idAnulado}) {
                    if (id == 0) continue;
                    try (PreparedStatement ps = con.prepareStatement("DELETE FROM pedido_pagos WHERE id_pedido=?")) {
                        ps.setInt(1, id);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = con.prepareStatement("DELETE FROM detalle_pedidos WHERE id_pedido=?")) {
                        ps.setInt(1, id);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = con.prepareStatement("DELETE FROM pedidos WHERE id=?")) {
                        ps.setInt(1, id);
                        ps.executeUpdate();
                    }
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
}
