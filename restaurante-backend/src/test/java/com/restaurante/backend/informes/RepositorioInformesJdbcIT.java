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
            assertThat(tabla.pie().get(0)).contains("USD 30.00").contains("Bs 1095.00");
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
}
