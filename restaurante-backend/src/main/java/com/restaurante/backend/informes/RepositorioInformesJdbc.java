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
            default -> throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "El informe " + solicitud.tipo().titulo() + " aún no está implementado en el servidor.");
        };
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
            String sqlTotales = """
                    SELECT COUNT(id) AS pedidos,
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
                        BigDecimal totalUsd = rs.getBigDecimal("total_usd");
                        BigDecimal totalBs = rs.getBigDecimal("total_bs");
                        BigDecimal ticket = pedidos > 0
                                ? totalUsd.divide(BigDecimal.valueOf(pedidos), 2, RoundingMode.HALF_UP)
                                : BigDecimal.ZERO.setScale(2);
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
