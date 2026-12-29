package com.restaurante.backend.informes;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Consultas SQL de los informes gerenciales; cada tipo produce su {@link InformeTabla} formateada. */
public final class RepositorioInformesJdbc implements RepositorioInformesBackend {
    private static final int MAX_FILAS_DETALLE = 10_000;

    private final DataSource dataSource;

    public RepositorioInformesJdbc(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
    }

    @Override
    public InformeTabla obtener(SolicitudInformeDto solicitud) {
        return switch (solicitud.tipo()) {
            case VENTAS -> ventas(solicitud);
            case INVENTARIO -> inventario(solicitud);
            case DASHBOARD -> dashboard(solicitud);
            case CAJA -> caja(solicitud);
            case PLATOS_MAS_VENDIDOS -> platosMasVendidos(solicitud);
            case MESONEROS -> mesoneros(solicitud);
            case ANULADOS -> anulados(solicitud);
            case OCUPACION -> ocupacion(solicitud);
        };
    }

    private static final String TOTAL_BS_PEDIDO =
            "COALESCE(NULLIF(total_bs, 0), CASE WHEN tasa_cambio IS NOT NULL AND tasa_cambio > 0 "
                    + "THEN ROUND(total * tasa_cambio, 2) ELSE 0.00 END)";
    private static final String TOTAL_BS_PEDIDO_P =
            "COALESCE(NULLIF(p.total_bs, 0), CASE WHEN p.tasa_cambio IS NOT NULL AND p.tasa_cambio > 0 "
                    + "THEN ROUND(p.total * p.tasa_cambio, 2) ELSE 0.00 END)";

    private InformeTabla inventario(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Fecha", "Plato", "Tipo", "Cantidad", "Stock anterior",
                "Stock nuevo", "Pedido", "Usuario", "Motivo");
        List<List<String>> filas = new ArrayList<>();
        boolean truncado = false;
        try (Connection con = dataSource.getConnection()) {
            String sql = """
                    SELECT DATE(m.creado_en) AS fecha,
                           p.nombre AS plato,
                           m.tipo,
                           m.cantidad_delta,
                           m.stock_anterior,
                           m.stock_nuevo,
                           COALESCE(m.referencia_pedido_id, '') AS pedido,
                           m.usuario,
                           COALESCE(m.motivo, '') AS motivo
                    FROM inventario_movimientos m
                    INNER JOIN platos p ON p.id = m.id_plato
                    WHERE DATE(m.creado_en) BETWEEN ? AND ?
                    ORDER BY m.id ASC
                    LIMIT ?
                    """;
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                ps.setInt(3, MAX_FILAS_DETALLE + 1);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (filas.size() >= MAX_FILAS_DETALLE) {
                            truncado = true;
                            break;
                        }
                        filas.add(List.of(
                                texto(rs.getDate("fecha")), texto(rs.getString("plato")), texto(rs.getString("tipo")),
                                entero(rs.getInt("cantidad_delta")), entero(rs.getInt("stock_anterior")),
                                entero(rs.getInt("stock_nuevo")), texto(rs.getString("pedido")),
                                texto(rs.getString("usuario")), texto(rs.getString("motivo"))));
                    }
                }
            }
            List<String> pie = new ArrayList<>();
            int netoMovs = filas.stream()
                    .mapToInt(f -> Integer.parseInt(f.get(3)))
                    .sum();
            int absMovs = filas.stream()
                    .mapToInt(f -> Math.abs(Integer.parseInt(f.get(3))))
                    .sum();
            pie.add("TOTAL MOVIMIENTOS EN EL PERÍODO: " + filas.size()
                    + " | Unidades movidas (abs): " + absMovs
                    + " | Balance neto: " + (netoMovs > 0 ? "+" : "") + netoMovs);
            String sqlResumenMovs = """
                    SELECT m.tipo, COUNT(m.id) AS cant, COALESCE(SUM(ABS(m.cantidad_delta)), 0) AS unidades
                    FROM inventario_movimientos m
                    WHERE DATE(m.creado_en) BETWEEN ? AND ?
                    GROUP BY m.tipo
                    ORDER BY m.tipo ASC
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlResumenMovs)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        pie.add("Subtotal " + texto(rs.getString("tipo")) + ": "
                                + rs.getInt("cant") + " movs (" + rs.getInt("unidades") + " uds)");
                    }
                }
            }
            String sqlBajoStock = """
                    SELECT nombre, stock_actual, stock_minimo
                    FROM platos
                    WHERE controla_stock = 1 AND stock_actual <= stock_minimo
                    ORDER BY stock_actual ASC, nombre ASC
                    LIMIT 50
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlBajoStock);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int actual = rs.getInt("stock_actual");
                    int min = rs.getInt("stock_minimo");
                    int sugerido = Math.max(1, min - actual);
                    pie.add("BAJO STOCK / REPONER: " + texto(rs.getString("nombre"))
                            + " (actual " + actual + ", mínimo " + min + ", pedir >= " + sugerido + " uds)");
                }
            }
            if (truncado) pie.add("Nota: el detalle se truncó a " + MAX_FILAS_DETALLE + " filas; reduzca el período.");
            return new InformeTabla("Informe de Inventario", encabezados, filas, pie);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el informe de inventario", ex);
        }
    }

    private InformeTabla dashboard(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Grupo", "Concepto", "Cantidad", "USD", "Bs");
        List<List<String>> filas = new ArrayList<>();
        try (Connection con = dataSource.getConnection()) {
            ResumenCortesias resumen = consultarResumenCortesias(con, solicitud);
            BigDecimal ingresoUsd = resumen.consumoUsd().subtract(resumen.cortesiaUsd());
            BigDecimal ingresoBs = resumen.consumoBs().subtract(resumen.cortesiaBs());
            filas.add(List.of("Resumen", "Consumo facturado", entero(resumen.facturas()),
                    dinero(resumen.consumoUsd()), dinero(resumen.consumoBs())));
            filas.add(List.of("Resumen", "Cortesías", entero(resumen.cortesias()),
                    dinero(resumen.cortesiaUsd()), dinero(resumen.cortesiaBs())));
            filas.add(List.of("Resumen", "Ingreso por ventas", "", dinero(ingresoUsd), dinero(ingresoBs)));
            if (ingresoUsd.signum() < 0 || ingresoBs.signum() < 0) {
                filas.add(List.of("Resumen", "REVISAR: cortesías > facturado en el período", "", "", ""));
            }
            BigDecimal ticket = resumen.facturas() > 0
                    ? ingresoUsd.divide(BigDecimal.valueOf(resumen.facturas()), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2);
            filas.add(List.of("Resumen", "Ticket promedio cobrado USD", "", dinero(ticket), ""));
            int anuladas = 0;
            String sqlAnuladas = """
                    SELECT COUNT(id) AS cant FROM pedidos
                    WHERE estado = 'ANULADO'
                      AND DATE(COALESCE(cerrada_en, fecha)) BETWEEN ? AND ?
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlAnuladas)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) anuladas = rs.getInt("cant");
                }
            }
            filas.add(List.of("Resumen", "Facturas anuladas", entero(anuladas), "", ""));

            filas.addAll(consultar(con, """
                    SELECT pg.metodo_pago AS nombre, COUNT(pg.id) AS cant,
                           COALESCE(SUM(pg.monto_usd), 0) AS total_usd,
                           COALESCE(SUM(pg.monto_bs), 0) AS total_bs
                    FROM pedido_pagos pg
                    INNER JOIN pedidos p ON p.id = pg.id_pedido
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    GROUP BY pg.metodo_pago
                    ORDER BY total_usd DESC
                    """, solicitud, rs -> List.of("Pagos por método", texto(rs.getString("nombre")),
                    entero(rs.getInt("cant")), dinero(rs.getBigDecimal("total_usd")), dinero(rs.getBigDecimal("total_bs")))));

            filas.addAll(consultar(con, """
                    SELECT dp.nombre AS nombre,
                           COALESCE(SUM(dp.cantidad), 0) AS cant,
                           COALESCE(SUM(ROUND(dp.precio * dp.cantidad, 2)), 0) AS total_usd,
                           COALESCE(SUM(ROUND(dp.precio * dp.cantidad * COALESCE(NULLIF(p.tasa_cambio, 0), 0), 2)), 0) AS total_bs
                    FROM detalle_pedidos dp
                    INNER JOIN pedidos p ON p.id = dp.id_pedido
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    GROUP BY dp.nombre
                    ORDER BY cant DESC, total_usd DESC
                    LIMIT 10
                    """, solicitud, rs -> List.of("Top platos", texto(rs.getString("nombre")),
                    entero(rs.getInt("cant")), dinero(rs.getBigDecimal("total_usd")), dinero(rs.getBigDecimal("total_bs")))));

            filas.addAll(consultar(con, """
                    SELECT COALESCE(s.nombre, 'Pedido rápido') AS nombre,
                           COUNT(p.id) AS cant,
                           COALESCE(SUM(p.total), 0) AS total_usd,
                    """ + "COALESCE(SUM(" + TOTAL_BS_PEDIDO_P + "), 0) AS total_bs\n"
                    + """
                    FROM pedidos p
                    LEFT JOIN salas s ON s.id = p.id_sala
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    GROUP BY COALESCE(s.nombre, 'Pedido rápido')
                    ORDER BY total_usd DESC
                    LIMIT 10
                    """, solicitud, rs -> List.of("Top salas", texto(rs.getString("nombre")),
                    entero(rs.getInt("cant")), dinero(rs.getBigDecimal("total_usd")), dinero(rs.getBigDecimal("total_bs")))));

            filas.addAll(consultar(con, """
                    SELECT COALESCE(NULLIF(TRIM(p.mesonero_nombre), ''), NULLIF(TRIM(p.usuario), ''), 'Caja') AS nombre,
                           COUNT(p.id) AS cant,
                           COALESCE(SUM(p.total), 0) AS total_usd,
                           COALESCE(SUM(p.total_bs), 0) AS total_bs
                    FROM pedidos p
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    GROUP BY COALESCE(NULLIF(TRIM(p.mesonero_nombre), ''), NULLIF(TRIM(p.usuario), ''), 'Caja')
                    ORDER BY total_usd DESC
                    LIMIT 15
                    """, solicitud, rs -> List.of("Mesoneros", texto(rs.getString("nombre")),
                    entero(rs.getInt("cant")), dinero(rs.getBigDecimal("total_usd")), dinero(rs.getBigDecimal("total_bs")))));

            int mesasOcupadas = 0;
            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) AS cant FROM pedidos WHERE estado = 'PENDIENTE'")) {
                if (rs.next()) mesasOcupadas = rs.getInt("cant");
            }
            filas.add(List.of("Operación", "Mesas ocupadas ahora", entero(mesasOcupadas), "", ""));

            List<String> pieDash = new ArrayList<>();
            for (String grupo : List.of("Pagos por método", "Top platos", "Top salas", "Mesoneros")) {
                int cantGrp = 0;
                BigDecimal usdGrp = BigDecimal.ZERO;
                BigDecimal bsGrp = BigDecimal.ZERO;
                int itemsGrp = 0;
                for (List<String> f : filas) {
                    if (grupo.equals(f.get(0))) {
                        itemsGrp++;
                        if (!f.get(2).isBlank()) cantGrp += Integer.parseInt(f.get(2));
                        if (!f.get(3).isBlank()) usdGrp = usdGrp.add(new BigDecimal(f.get(3)));
                        if (!f.get(4).isBlank()) bsGrp = bsGrp.add(new BigDecimal(f.get(4)));
                    }
                }
                if (itemsGrp > 0) {
                    pieDash.add("TOTAL " + grupo + " (" + itemsGrp + " ítems): "
                            + cantGrp + " | USD " + dinero(usdGrp) + " | Bs " + dinero(bsGrp));
                }
            }
            return new InformeTabla("Dashboard gerencial", encabezados, filas, pieDash);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el dashboard gerencial", ex);
        }
    }

    private InformeTabla caja(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Jornada", "Tipo", "Usuario", "Ventas USD", "Ventas Bs",
                "Efectivo esp. USD", "Efectivo decl. USD", "Diferencia USD",
                "Efectivo esp. Bs", "Efectivo decl. Bs", "Diferencia Bs", "Estado conciliación");
        List<List<String>> filas = new ArrayList<>();
        try (Connection con = dataSource.getConnection()) {
            String sql = """
                    SELECT fecha_jornada, tipo, usuario_emisor,
                           total_ventas_usd, total_ventas_bs,
                           efectivo_esperado_usd, COALESCE(efectivo_declarado_usd, 0) AS decl_usd,
                           COALESCE(diferencia_usd, 0) AS dif_usd,
                           efectivo_esperado_bs, COALESCE(efectivo_declarado_bs, 0) AS decl_bs,
                           COALESCE(diferencia_bs, 0) AS dif_bs,
                           CONCAT(COALESCE(estado_conciliacion_usd, '-'), ' / ', COALESCE(estado_conciliacion_bs, '-')) AS estado
                    FROM cierres_caja
                    WHERE fecha_jornada BETWEEN ? AND ?
                    ORDER BY fecha_jornada, id
                    """;
            filas.addAll(consultar(con, sql, solicitud, rs -> List.of(
                    texto(rs.getDate("fecha_jornada")), texto(rs.getString("tipo")), texto(rs.getString("usuario_emisor")),
                    dinero(rs.getBigDecimal("total_ventas_usd")), dinero(rs.getBigDecimal("total_ventas_bs")),
                    dinero(rs.getBigDecimal("efectivo_esperado_usd")), dinero(rs.getBigDecimal("decl_usd")),
                    dinero(rs.getBigDecimal("dif_usd")),
                    dinero(rs.getBigDecimal("efectivo_esperado_bs")), dinero(rs.getBigDecimal("decl_bs")),
                    dinero(rs.getBigDecimal("dif_bs")), texto(rs.getString("estado")))));

            List<String> pie = new ArrayList<>();
            BigDecimal sumVentasUsd = BigDecimal.ZERO;
            BigDecimal sumVentasBs = BigDecimal.ZERO;
            BigDecimal sumEspUsd = BigDecimal.ZERO;
            BigDecimal sumDeclUsd = BigDecimal.ZERO;
            BigDecimal sumDifUsd = BigDecimal.ZERO;
            BigDecimal sumEspBs = BigDecimal.ZERO;
            BigDecimal sumDeclBs = BigDecimal.ZERO;
            BigDecimal sumDifBs = BigDecimal.ZERO;
            for (List<String> f : filas) {
                sumVentasUsd = sumVentasUsd.add(new BigDecimal(f.get(3)));
                sumVentasBs = sumVentasBs.add(new BigDecimal(f.get(4)));
                sumEspUsd = sumEspUsd.add(new BigDecimal(f.get(5)));
                sumDeclUsd = sumDeclUsd.add(new BigDecimal(f.get(6)));
                sumDifUsd = sumDifUsd.add(new BigDecimal(f.get(7)));
                sumEspBs = sumEspBs.add(new BigDecimal(f.get(8)));
                sumDeclBs = sumDeclBs.add(new BigDecimal(f.get(9)));
                sumDifBs = sumDifBs.add(new BigDecimal(f.get(10)));
            }
            pie.add("TOTALES (" + filas.size() + " cierres): Ventas USD " + dinero(sumVentasUsd)
                    + " | Ventas Bs " + dinero(sumVentasBs));
            pie.add("EFECTIVO USD — Esperado: " + dinero(sumEspUsd)
                    + " | Declarado: " + dinero(sumDeclUsd)
                    + " | Diferencia: " + dinero(sumDifUsd));
            pie.add("EFECTIVO Bs — Esperado: " + dinero(sumEspBs)
                    + " | Declarado: " + dinero(sumDeclBs)
                    + " | Diferencia: " + dinero(sumDifBs));
            pie.addAll(consultar(con, """
                    SELECT pg.metodo_pago AS metodo, COUNT(pg.id) AS cantidad,
                           COALESCE(SUM(pg.monto_usd), 0) AS total_usd,
                           COALESCE(SUM(pg.monto_bs), 0) AS total_bs
                    FROM pedido_pagos pg
                    INNER JOIN pedidos p ON p.id = pg.id_pedido
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    GROUP BY pg.metodo_pago
                    ORDER BY total_usd DESC
                    """, solicitud, rs -> List.of("Método " + texto(rs.getString("metodo")) + ": " + rs.getInt("cantidad")
                    + " pagos | USD " + dinero(rs.getBigDecimal("total_usd")) + " | Bs " + dinero(rs.getBigDecimal("total_bs"))))
                    .stream().map(f -> f.get(0)).toList());
            return new InformeTabla("Informe de Caja / Cierre Z", encabezados, filas, pie);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el informe de caja", ex);
        }
    }

    private InformeTabla platosMasVendidos(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Plato", "Categoría", "Cantidad", "Importe USD", "Importe Bs", "% s/ventas");
        List<List<String>> filas = new ArrayList<>();
        boolean truncado = false;
        BigDecimal totalVentasUsd = BigDecimal.ZERO;
        try (Connection con = dataSource.getConnection()) {
            String sqlTotal = """
                    SELECT COALESCE(SUM(total), 0) AS total_usd FROM pedidos
                    WHERE estado = 'FINALIZADO'
                      AND DATE(COALESCE(cerrada_en, fecha)) BETWEEN ? AND ?
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlTotal)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) totalVentasUsd = rs.getBigDecimal("total_usd");
                }
            }
            String sql = """
                    SELECT dp.nombre AS plato,
                           COALESCE(cat.nombre, '') AS categoria,
                           COALESCE(SUM(dp.cantidad), 0) AS cant,
                           COALESCE(SUM(ROUND(dp.precio * dp.cantidad, 2)), 0) AS total_usd,
                           COALESCE(SUM(ROUND(dp.precio * dp.cantidad * COALESCE(NULLIF(p.tasa_cambio, 0), 0), 2)), 0) AS total_bs
                    FROM detalle_pedidos dp
                    INNER JOIN pedidos p ON p.id = dp.id_pedido
                    LEFT JOIN (
                        SELECT pc.nombre_clave, MIN(c.nombre) AS nombre
                        FROM plato_categoria pc
                        INNER JOIN categorias c ON c.id = pc.id_categoria
                        GROUP BY pc.nombre_clave
                    ) cat ON cat.nombre_clave = dp.nombre_clave
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    GROUP BY dp.nombre, cat.nombre
                    ORDER BY cant DESC, total_usd DESC
                    LIMIT ?
                    """;
            final BigDecimal totalBase = totalVentasUsd;
            int totalUnidades = 0;
            BigDecimal totalBsPlatos = BigDecimal.ZERO;
            java.util.Map<String, BigDecimal> subtotalesCategoria = new java.util.LinkedHashMap<>();
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                ps.setInt(3, MAX_FILAS_DETALLE + 1);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (filas.size() >= MAX_FILAS_DETALLE) {
                            truncado = true;
                            break;
                        }
                        int cant = rs.getInt("cant");
                        BigDecimal usd = rs.getBigDecimal("total_usd");
                        BigDecimal bs = rs.getBigDecimal("total_bs");
                        String cat = texto(rs.getString("categoria"));
                        totalUnidades += cant;
                        if (bs != null) totalBsPlatos = totalBsPlatos.add(bs);
                        subtotalesCategoria.merge(cat.isBlank() ? "Sin categoría" : cat,
                                usd != null ? usd : BigDecimal.ZERO, BigDecimal::add);
                        String pct = totalBase != null && totalBase.signum() > 0
                                ? usd.multiply(BigDecimal.valueOf(100)).divide(totalBase, 2, RoundingMode.HALF_UP).toPlainString() + "%"
                                : "0.00%";
                        filas.add(List.of(
                                texto(rs.getString("plato")), cat,
                                entero(cant), dinero(usd), dinero(bs), pct));
                    }
                }
            }
            List<String> pie = new ArrayList<>();
            pie.add("TOTAL VENTAS DEL PERÍODO: " + totalUnidades + " uds | USD " + dinero(totalVentasUsd)
                    + " | Bs " + dinero(totalBsPlatos));
            subtotalesCategoria.entrySet().stream()
                    .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                    .limit(8)
                    .forEach(e -> {
                        String pctCat = totalBase != null && totalBase.signum() > 0
                                ? e.getValue().multiply(BigDecimal.valueOf(100))
                                        .divide(totalBase, 2, RoundingMode.HALF_UP).toPlainString() + "%"
                                : "0.00%";
                        pie.add("Subtotal categoría " + e.getKey() + ": USD " + dinero(e.getValue()) + " (" + pctCat + ")");
                    });
            List<String> pieFinal = truncado
                    ? concat(pie, List.of("Nota: el ranking se truncó a " + MAX_FILAS_DETALLE + " platos."))
                    : pie;
            return new InformeTabla("Platos más vendidos", encabezados, filas, pieFinal);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el informe de platos más vendidos", ex);
        }
    }

    private InformeTabla mesoneros(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Mesonero", "Facturas", "Anuladas", "Importe USD", "Importe Bs", "Ticket promedio USD");
        try (Connection con = dataSource.getConnection()) {
            String sql = """
                    SELECT t.nombre,
                           SUM(t.es_finalizado) AS cant,
                           SUM(t.es_anulada_real) AS anuladas,
                           COALESCE(SUM(t.importe_usd), 0.00) AS total_usd,
                           COALESCE(SUM(t.importe_bs), 0.00) AS total_bs
                    FROM (
                        SELECT COALESCE(NULLIF(TRIM(m.nombre_completo), ''), NULLIF(TRIM(p.mesonero_nombre), ''), NULLIF(TRIM(p.usuario), ''), 'Sin Mesonero Asignado') AS nombre,
                               CASE WHEN p.estado = 'FINALIZADO' THEN 1 ELSE 0 END AS es_finalizado,
                               CASE WHEN p.estado = 'ANULADO'
                                         AND NOT (
                                             COALESCE(p.total, 0.00) = 0.00
                                             AND EXISTS (
                                                 SELECT 1 FROM auditoria_pedidos a
                                                 WHERE a.id_pedido = p.id
                                                   AND a.accion IN ('FUSION_MESA', 'TRANSFERENCIA_ITEMS')
                                             )
                                             AND NOT EXISTS (
                                                 SELECT 1 FROM auditoria_pedidos a2
                                                 WHERE a2.id_pedido = p.id
                                                   AND a2.accion LIKE 'ANULACION%'
                                             )
                                         )
                                    THEN 1 ELSE 0 END AS es_anulada_real,
                               CASE WHEN p.estado = 'FINALIZADO' THEN COALESCE(p.total, 0.00) ELSE 0.00 END AS importe_usd,
                               CASE WHEN p.estado = 'FINALIZADO' THEN\s""" + TOTAL_BS_PEDIDO_P + """
                                    ELSE 0.00 END AS importe_bs
                        FROM pedidos p
                        LEFT JOIN mesoneros m ON m.id = p.id_mesonero
                        WHERE p.estado IN ('FINALIZADO', 'ANULADO')
                          AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    ) t
                    GROUP BY t.nombre
                    HAVING cant > 0 OR anuladas > 0
                    ORDER BY total_usd DESC, cant DESC, t.nombre ASC
                    """;
            List<List<String>> completas = new ArrayList<>();
            int totalFacturas = 0;
            int totalAnuladas = 0;
            BigDecimal totalUsdMes = BigDecimal.ZERO;
            BigDecimal totalBsMes = BigDecimal.ZERO;
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setObject(1, solicitud.desde());
                ps.setObject(2, solicitud.hasta());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int cant = rs.getInt("cant");
                        int an = rs.getInt("anuladas");
                        BigDecimal usd = rs.getBigDecimal("total_usd");
                        BigDecimal bs = rs.getBigDecimal("total_bs");
                        BigDecimal ticket = cant > 0
                                ? usd.divide(BigDecimal.valueOf(cant), 2, RoundingMode.HALF_UP)
                                : BigDecimal.ZERO.setScale(2);
                        completas.add(List.of(texto(rs.getString("nombre")), entero(cant), entero(an),
                                dinero(usd), dinero(bs), dinero(ticket)));
                        totalFacturas += cant;
                        totalAnuladas += an;
                        totalUsdMes = totalUsdMes.add(usd);
                        totalBsMes = totalBsMes.add(bs);
                    }
                }
            }
            BigDecimal ticketMes = totalFacturas > 0
                    ? totalUsdMes.divide(BigDecimal.valueOf(totalFacturas), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2);
            List<String> pieMes = List.of(
                    "TOTALES: " + totalFacturas + " facturas | " + totalAnuladas + " anuladas | USD "
                            + dinero(totalUsdMes) + " | Bs " + dinero(totalBsMes)
                            + " | Ticket promedio USD " + dinero(ticketMes));
            return new InformeTabla("Ventas por mesonero", encabezados, completas, pieMes);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el informe de mesoneros", ex);
        }
    }

    private InformeTabla anulados(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Fecha", "Tipo", "N.º", "Control", "Cliente", "Usuario", "USD", "Bs", "Detalle");
        try (Connection con = dataSource.getConnection()) {
            String sql = """
                    SELECT fecha, tipo, id, numero_control, cliente, usuario, total_usd, total_bs, detalle
                    FROM (
                        SELECT DATE(COALESCE(p.cerrada_en, p.fecha)) AS fecha,
                               'ANULADA' AS tipo,
                               p.id AS id,
                               COALESCE(p.numero_control, '') AS numero_control,
                               p.cliente_nombre AS cliente,
                               p.usuario AS usuario,
                               p.total AS total_usd,
                               COALESCE(p.total_bs, 0) AS total_bs,
                               COALESCE(p.tipo_pedido, '') AS detalle
                        FROM pedidos p
                        WHERE p.estado = 'ANULADO'
                          AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                        UNION ALL
                        SELECT DATE(COALESCE(p.cerrada_en, p.fecha)) AS fecha,
                               'CORTESÍA' AS tipo,
                               p.id AS id,
                               COALESCE(p.numero_control, '') AS numero_control,
                               p.cliente_nombre AS cliente,
                               p.usuario AS usuario,
                               pg.monto_usd AS total_usd,
                               pg.monto_bs AS total_bs,
                               pg.metodo_pago AS detalle
                        FROM pedido_pagos pg
                        INNER JOIN pedidos p ON p.id = pg.id_pedido
                        WHERE pg.metodo_pago = 'CORTESIA'
                          AND p.estado = 'FINALIZADO'
                          AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    ) eventos
                    ORDER BY fecha ASC, id ASC
                    LIMIT ?
                    """;
            List<List<String>> filas = new ArrayList<>();
            boolean truncado = false;
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                ps.setDate(3, Date.valueOf(solicitud.desde()));
                ps.setDate(4, Date.valueOf(solicitud.hasta()));
                ps.setInt(5, MAX_FILAS_DETALLE + 1);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (filas.size() >= MAX_FILAS_DETALLE) {
                            truncado = true;
                            break;
                        }
                        filas.add(List.of(
                                texto(rs.getDate("fecha")), texto(rs.getString("tipo")), entero(rs.getInt("id")),
                                texto(rs.getString("numero_control")), texto(rs.getString("cliente")),
                                texto(rs.getString("usuario")), dinero(rs.getBigDecimal("total_usd")),
                                dinero(rs.getBigDecimal("total_bs")), texto(rs.getString("detalle"))));
                    }
                }
            }
            long cantAnuladas = 0;
            long cantCortesias = 0;
            BigDecimal totalUsdAnul = BigDecimal.ZERO;
            BigDecimal totalBsAnul = BigDecimal.ZERO;
            BigDecimal totalUsdCort = BigDecimal.ZERO;
            BigDecimal totalBsCort = BigDecimal.ZERO;
            for (List<String> f : filas) {
                BigDecimal usd = new BigDecimal(f.get(6));
                BigDecimal bs = new BigDecimal(f.get(7));
                if ("ANULADA".equals(f.get(1))) {
                    cantAnuladas++;
                    totalUsdAnul = totalUsdAnul.add(usd);
                    totalBsAnul = totalBsAnul.add(bs);
                } else if ("CORTESÍA".equals(f.get(1))) {
                    cantCortesias++;
                    totalUsdCort = totalUsdCort.add(usd);
                    totalBsCort = totalBsCort.add(bs);
                }
            }
            List<String> pie = new ArrayList<>();
            pie.add("Anuladas: " + cantAnuladas + " | USD " + dinero(totalUsdAnul) + " | Bs " + dinero(totalBsAnul));
            pie.add("Cortesías: " + cantCortesias + " | USD " + dinero(totalUsdCort) + " | Bs " + dinero(totalBsCort));
            pie.add("TOTAL GENERAL: " + (cantAnuladas + cantCortesias) + " eventos | USD "
                    + dinero(totalUsdAnul.add(totalUsdCort)) + " | Bs " + dinero(totalBsAnul.add(totalBsCort)));
            if (truncado) pie.add("Nota: el detalle se truncó a " + MAX_FILAS_DETALLE + " filas; reduzca el período.");
            return new InformeTabla("Anulados y cortesías", encabezados, filas, pie);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el informe de anulados", ex);
        }
    }

    private InformeTabla ocupacion(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Hora", "Aperturas", "Cierres", "Importe USD", "Importe Bs");
        java.util.Map<Integer, String[]> porHora = new java.util.TreeMap<>();
        try (Connection con = dataSource.getConnection()) {
            for (List<String> fila : consultar(con, """
                    SELECT HOUR(fecha) AS hora, COUNT(id) AS cant
                    FROM pedidos
                    WHERE DATE(fecha) BETWEEN ? AND ?
                    GROUP BY HOUR(fecha)
                    """, solicitud, rs -> List.of(entero(rs.getInt("hora")), entero(rs.getInt("cant"))))) {
                int hora = Integer.parseInt(fila.get(0));
                porHora.computeIfAbsent(hora, h -> new String[]{"", "0", "", ""})[0] = fila.get(1);
            }
            for (List<String> fila : consultar(con, """
                    SELECT HOUR(cerrada_en) AS hora, COUNT(id) AS cant,
                           COALESCE(SUM(total), 0) AS total_usd,
                    """ + "COALESCE(SUM(" + TOTAL_BS_PEDIDO + "), 0) AS total_bs\n"
                    + """
                    FROM pedidos
                    WHERE estado = 'FINALIZADO' AND cerrada_en IS NOT NULL
                      AND DATE(cerrada_en) BETWEEN ? AND ?
                    GROUP BY HOUR(cerrada_en)
                    """, solicitud, rs -> List.of(entero(rs.getInt("hora")), entero(rs.getInt("cant")),
                    dinero(rs.getBigDecimal("total_usd")), dinero(rs.getBigDecimal("total_bs"))))) {
                int hora = Integer.parseInt(fila.get(0));
                String[] valores = porHora.computeIfAbsent(hora, h -> new String[]{"", "0", "", ""});
                valores[1] = fila.get(1);
                valores[2] = fila.get(2);
                valores[3] = fila.get(3);
            }
            List<List<String>> filas = new ArrayList<>();
            int totalAperturas = 0;
            int totalCierres = 0;
            BigDecimal totalUsdOcup = BigDecimal.ZERO;
            BigDecimal totalBsOcup = BigDecimal.ZERO;
            for (java.util.Map.Entry<Integer, String[]> entry : porHora.entrySet()) {
                int hora = entry.getKey();
                String[] valores = entry.getValue();
                if (!valores[0].isBlank()) totalAperturas += Integer.parseInt(valores[0]);
                if (!valores[1].isBlank()) totalCierres += Integer.parseInt(valores[1]);
                if (!valores[2].isBlank()) totalUsdOcup = totalUsdOcup.add(new BigDecimal(valores[2]));
                if (!valores[3].isBlank()) totalBsOcup = totalBsOcup.add(new BigDecimal(valores[3]));
                filas.add(List.of(String.format("%02d:00", hora), valores[0], valores[1], valores[2], valores[3]));
            }
            BigDecimal ticketOcup = totalCierres > 0
                    ? totalUsdOcup.divide(BigDecimal.valueOf(totalCierres), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2);
            List<String> pieOcup = List.of(
                    "TOTALES: " + totalAperturas + " aperturas | " + totalCierres + " cierres | USD "
                            + dinero(totalUsdOcup) + " | Bs " + dinero(totalBsOcup)
                            + " | Ticket promedio USD " + dinero(ticketOcup));
            return new InformeTabla("Ocupación y horas pico", encabezados, filas, pieOcup);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el informe de ocupación", ex);
        }
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> resultado = new ArrayList<>(a);
        resultado.addAll(b);
        return resultado;
    }

    @FunctionalInterface
    private interface LectorFila {
        List<String> leer(ResultSet rs) throws SQLException;
    }

    /** Ejecuta una consulta con los dos parámetros de fecha del rango y mapea cada fila a celdas de texto. */
    private static List<List<String>> consultar(Connection con, String sql, SolicitudInformeDto solicitud,
                                                LectorFila lector) throws SQLException {
        List<List<String>> filas = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(solicitud.desde()));
            ps.setDate(2, Date.valueOf(solicitud.hasta()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    filas.add(lector.leer(rs));
                }
            }
        }
        return filas;
    }

    private static ResumenCortesias consultarResumenCortesias(Connection con, SolicitudInformeDto solicitud)
            throws SQLException {
        String sql = """
                SELECT COUNT(p.id) AS facturas,
                       COALESCE(SUM(p.total), 0) AS consumo_usd,
                       COALESCE(SUM(COALESCE(NULLIF(p.total_bs, 0),
                           CASE WHEN p.tasa_cambio IS NOT NULL AND p.tasa_cambio > 0
                                THEN ROUND(p.total * p.tasa_cambio, 2) ELSE 0.00 END)), 0) AS consumo_bs,
                       COALESCE(SUM(CASE WHEN COALESCE(c.usd, 0) > 0 OR COALESCE(c.bs, 0) > 0 THEN 1 ELSE 0 END), 0) AS cortesias,
                       COALESCE(SUM(COALESCE(c.usd, 0)), 0) AS cortesia_usd,
                       COALESCE(SUM(COALESCE(c.bs, 0)), 0) AS cortesia_bs
                FROM pedidos p
                LEFT JOIN (
                    SELECT id_pedido, SUM(monto_usd) AS usd, SUM(monto_bs) AS bs
                    FROM pedido_pagos
                    WHERE metodo_pago = 'CORTESIA'
                    GROUP BY id_pedido
                ) c ON c.id_pedido = p.id
                WHERE p.estado = 'FINALIZADO'
                  AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                """;
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(solicitud.desde()));
            ps.setDate(2, Date.valueOf(solicitud.hasta()));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return ResumenCortesias.vacio();
                return new ResumenCortesias(
                        rs.getInt("facturas"), rs.getInt("cortesias"),
                        rs.getBigDecimal("consumo_usd"), rs.getBigDecimal("consumo_bs"),
                        rs.getBigDecimal("cortesia_usd"), rs.getBigDecimal("cortesia_bs"));
            }
        }
    }

    private record ResumenCortesias(int facturas, int cortesias, BigDecimal consumoUsd, BigDecimal consumoBs,
                                    BigDecimal cortesiaUsd, BigDecimal cortesiaBs) {
        private ResumenCortesias {
            consumoUsd = consumoUsd == null ? BigDecimal.ZERO : consumoUsd;
            consumoBs = consumoBs == null ? BigDecimal.ZERO : consumoBs;
            cortesiaUsd = cortesiaUsd == null ? BigDecimal.ZERO : cortesiaUsd;
            cortesiaBs = cortesiaBs == null ? BigDecimal.ZERO : cortesiaBs;
        }

        private static ResumenCortesias vacio() {
            return new ResumenCortesias(0, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }

    private InformeTabla ventas(SolicitudInformeDto solicitud) {
        List<String> encabezados = List.of("Fecha", "N.º", "Control", "Tipo", "Sala", "Mesa", "Mesonero",
                "Cliente", "Documento", "Subtotal USD", "IVA USD", "Total USD", "Total Bs", "Método", "Pagos");
        List<List<String>> filas = new ArrayList<>();
        boolean truncado = false;
        try (Connection con = dataSource.getConnection()) {
            String sql = """
                    SELECT DATE(COALESCE(p.cerrada_en, p.fecha)) AS fecha_cierre,
                           p.id,
                           COALESCE(p.numero_control, '') AS numero_control,
                           p.tipo_pedido,
                           COALESCE(p.id_sala, 0) AS id_sala,
                           COALESCE(p.num_mesa, 0) AS num_mesa,
                           COALESCE(NULLIF(TRIM(p.mesonero_nombre), ''), NULLIF(TRIM(p.usuario), ''), 'Caja') AS mesonero,
                           p.cliente_nombre,
                           p.cliente_documento,
                           p.subtotal,
                           p.iva_monto,
                           p.total,
                           COALESCE(p.total_bs, 0) AS total_bs,
                           COALESCE(p.metodo_pago, '') AS metodo_pago,
                           (SELECT GROUP_CONCAT(CONCAT(pg.metodo_pago, ' ', pg.monto_usd) ORDER BY pg.id SEPARATOR '; ')
                              FROM pedido_pagos pg WHERE pg.id_pedido = p.id) AS pagos_detalle
                    FROM pedidos p
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    ORDER BY p.id ASC
                    LIMIT ?
                    """;
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                ps.setInt(3, MAX_FILAS_DETALLE + 1);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (filas.size() >= MAX_FILAS_DETALLE) {
                            truncado = true;
                            break;
                        }
                        filas.add(List.of(
                                texto(rs.getDate("fecha_cierre")),
                                entero(rs.getInt("id")),
                                texto(rs.getString("numero_control")),
                                texto(rs.getString("tipo_pedido")),
                                entero(rs.getInt("id_sala")),
                                entero(rs.getInt("num_mesa")),
                                texto(rs.getString("mesonero")),
                                texto(rs.getString("cliente_nombre")),
                                texto(rs.getString("cliente_documento")),
                                dinero(rs.getBigDecimal("subtotal")),
                                dinero(rs.getBigDecimal("iva_monto")),
                                dinero(rs.getBigDecimal("total")),
                                dinero(rs.getBigDecimal("total_bs")),
                                texto(rs.getString("metodo_pago")),
                                texto(rs.getString("pagos_detalle"))));
                    }
                }
            }

            List<String> pie = new ArrayList<>();
            ResumenCortesias resumen = consultarResumenCortesias(con, solicitud);
            BigDecimal ingresoUsd = resumen.consumoUsd().subtract(resumen.cortesiaUsd());
            BigDecimal ingresoBs = resumen.consumoBs().subtract(resumen.cortesiaBs());
            pie.add("CONSUMO FACTURADO: USD " + dinero(resumen.consumoUsd()) + " | Bs " + dinero(resumen.consumoBs()));
            pie.add("CORTESÍAS: " + resumen.cortesias() + " | USD " + dinero(resumen.cortesiaUsd())
                    + " | Bs " + dinero(resumen.cortesiaBs()));
            pie.add("INGRESO POR VENTAS (SIN CORTESÍAS): USD " + dinero(ingresoUsd) + " | Bs " + dinero(ingresoBs));
            if (ingresoUsd.signum() < 0 || ingresoBs.signum() < 0) {
                pie.add("REVISAR inconsistencia histórica: cortesías exceden lo facturado en el período");
            }
            String sqlTotales = """
                    SELECT COUNT(id) AS pedidos,
                           COALESCE(SUM(subtotal), 0) AS subtotal_usd,
                           COALESCE(SUM(iva_monto), 0) AS iva_usd,
                           COALESCE(SUM(total), 0) AS total_usd,
                           COALESCE(SUM(total_bs), 0) AS total_bs
                    FROM pedidos
                    WHERE estado = 'FINALIZADO'
                      AND DATE(COALESCE(cerrada_en, fecha)) BETWEEN ? AND ?
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlTotales)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        int pedidos = rs.getInt("pedidos");
                        BigDecimal subtotalUsd = rs.getBigDecimal("subtotal_usd");
                        BigDecimal ivaUsd = rs.getBigDecimal("iva_usd");
                        BigDecimal totalUsd = rs.getBigDecimal("total_usd");
                        BigDecimal totalBs = rs.getBigDecimal("total_bs");
                        BigDecimal ticket = pedidos > 0
                                ? totalUsd.divide(BigDecimal.valueOf(pedidos), 2, RoundingMode.HALF_UP)
                                : BigDecimal.ZERO.setScale(2);
                        pie.add("SUBTOTAL USD: " + dinero(subtotalUsd) + " | IVA USD: " + dinero(ivaUsd));
                        pie.add("TOTALES: " + pedidos + " facturas | USD " + dinero(totalUsd)
                                + " | Bs " + dinero(totalBs) + " | Ticket promedio USD " + dinero(ticket));
                    }
                }
            }
            String sqlMetodos = """
                    SELECT pg.metodo_pago AS metodo,
                           COUNT(pg.id) AS cantidad,
                           COALESCE(SUM(pg.monto_usd), 0) AS total_usd,
                           COALESCE(SUM(pg.monto_bs), 0) AS total_bs
                    FROM pedido_pagos pg
                    INNER JOIN pedidos p ON p.id = pg.id_pedido
                    WHERE p.estado = 'FINALIZADO'
                      AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                    GROUP BY pg.metodo_pago
                    ORDER BY total_usd DESC
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlMetodos)) {
                ps.setDate(1, Date.valueOf(solicitud.desde()));
                ps.setDate(2, Date.valueOf(solicitud.hasta()));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        pie.add("Método " + texto(rs.getString("metodo")) + ": " + rs.getInt("cantidad")
                                + " pagos | USD " + dinero(rs.getBigDecimal("total_usd"))
                                + " | Bs " + dinero(rs.getBigDecimal("total_bs")));
                    }
                }
            }
            if (truncado) {
                pie.add("Nota: el detalle se truncó a " + MAX_FILAS_DETALLE + " filas; reduzca el período para el detalle completo.");
            }
            return new InformeTabla("Informe de Ventas", encabezados, filas, pie);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error generando el informe de ventas", ex);
        }
    }

    private static String texto(Object valor) {
        return valor == null ? "" : valor.toString();
    }

    private static String entero(int valor) {
        return Integer.toString(valor);
    }

    private static String dinero(BigDecimal valor) {
        return (valor == null ? BigDecimal.ZERO : valor).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
