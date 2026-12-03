package com.restaurante.backend.configuracion;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.SoporteCifradoLicencia;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pruebas de integración de {@link RepositorioConfiguracionJdbc} contra MySQL 8.4 efímero ({@code restaurante_test} en 3307). */
class RepositorioConfiguracionJdbcIT {

    private static MysqlDataSource dataSourceIntegracion() {
        String url = System.getProperty("DB_URL",
                "jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        String user = System.getProperty("DB_USER", "restaurante_test_app");
        String pass = System.getProperty("DB_PASSWORD", "test_only_app_password");
        assertThat(url).matches("jdbc:mysql://127\\.0\\.0\\.1:3307/restaurante_test(?:\\?.*)?");

        MysqlDataSource ds = new MysqlDataSource();
        ds.setURL(url);
        ds.setUser(user);
        ds.setPassword(pass);
        return ds;
    }

    @Test
    void cicloCompletoEmpresaConfiguracionYTasaConMysql84() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioConfiguracionJdbc repo = new RepositorioConfiguracionJdbc(ds, SoporteCifradoLicencia.sinLicencia("it"));

        EmpresaConfigDto inicial = repo.consultarEmpresa().orElseThrow();
        assertThat(inicial.id()).isPositive();
        assertThat(inicial.tasaDolar()).isPositive();

        // Actualizar empresa usando id=0 (resolución canónica) sin alterar tasa_dolar
        EmpresaConfigDto actualizada = repo.actualizarEmpresa(new SolicitudActualizarEmpresaDto(
                0,
                "J-87654321-9",
                "Restaurante Prueba IT",
                "0212-9990000",
                "Los Palos Grandes",
                "Gracias por visitarnos IT",
                new BigDecimal("16.00"),
                null,
                "Consumidor Final",
                "V-00000000",
                36,
                false,
                "EPSON-IT",
                "VISOR_PDF",
                "OPCION_C"
        ));
        assertThat(actualizada.id()).isEqualTo(inicial.id());
        assertThat(actualizada.tasaDolar()).isEqualByComparingTo(inicial.tasaDolar());
        assertThat(actualizada.modoAtencion()).isEqualTo("OPCION_C");

        // Actualizar clave operativa sincroniza configuracion_sistema y columnas espejo en config
        ConfiguracionOperativaDto cfg = repo.actualizarConfiguracionOperativa(
                new SolicitudActualizarConfiguracionDto(Map.of(
                        CatalogoConfiguracionOperativa.MODO_ATENCION, "OPCION_A",
                        CatalogoConfiguracionOperativa.IMPRESORA_TICKETS, "STAR-TSP"
                )));
        assertThat(cfg.valores())
                .containsEntry(CatalogoConfiguracionOperativa.MODO_ATENCION, "OPCION_A")
                .containsEntry(CatalogoConfiguracionOperativa.IMPRESORA_TICKETS, "STAR-TSP")
                .doesNotContainKey("pantalla_cocina_token");
        assertThat(repo.consultarEmpresa().orElseThrow().modoAtencion()).isEqualTo("OPCION_A");
        assertThat(repo.consultarEmpresa().orElseThrow().impresoraTickets()).isEqualTo("STAR-TSP");

        // Crear pedido PENDIENTE real para validar recálculo transaccional de tasa, idempotencia y conflicto
        int idPedidoPendiente;
        try (Connection con = ds.getConnection()) {
            try (PreparedStatement psPed = con.prepareStatement("""
                    INSERT INTO pedidos (id_sala, num_mesa, tipo_pedido, subtotal, iva_porcentaje, iva_monto, total,
                                         subtotal_bs, iva_bs, total_bs, tasa_cambio, usuario, estado, fecha, cerrada_en,
                                         cliente_nombre, cliente_documento)
                    VALUES (1, 2, 'MESA', 10.00, 16.00, 1.60, 11.60, 400.00, 64.00, 464.00, 40.0000,
                            'admin', 'PENDIENTE', NOW(), NULL, 'Consumidor Final', 'V-00000000')
                    """, Statement.RETURN_GENERATED_KEYS)) {
                psPed.executeUpdate();
                try (ResultSet rs = psPed.getGeneratedKeys()) {
                    assertThat(rs.next()).isTrue();
                    idPedidoPendiente = rs.getInt(1);
                }
            }
            try (PreparedStatement psDet = con.prepareStatement("""
                    INSERT INTO detalle_pedidos (id_pedido, nombre, precio, cantidad, comentario, aplica_iva,
                                                 id_plato, moneda_base, precio_incluye_iva, iva_porcentaje)
                    VALUES (?, 'Arepa IT', 10.00, 1, '', 1, 1, 'USD', 0, 16.00)
                    """)) {
                psDet.setInt(1, idPedidoPendiente);
                psDet.executeUpdate();
            }
        }

        try {
            String idemKey = "it-tasa-50-" + idPedidoPendiente;
            ResultadoTasaCambioDto resCambio = repo.actualizarTasaYRecalcularPendientes(
                    new SolicitudActualizarTasaDto(new BigDecimal("50.0000"), idemKey), "Administrador");
            assertThat(resCambio.tasaNueva()).isEqualByComparingTo("50.0000");
            assertThat(resCambio.aplicadaPorIdempotencia()).isFalse();
            assertThat(resCambio.pedidosAfectados()).contains(idPedidoPendiente);

            try (Connection con = ds.getConnection();
                 PreparedStatement ps = con.prepareStatement("SELECT total_bs, tasa_cambio FROM pedidos WHERE id = ?")) {
                ps.setInt(1, idPedidoPendiente);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getBigDecimal("tasa_cambio")).isEqualByComparingTo("50.0000");
                    assertThat(rs.getBigDecimal("total_bs")).isEqualByComparingTo("580.00");
                }
            }

            // Replay idempotente
            ResultadoTasaCambioDto resReplay = repo.actualizarTasaYRecalcularPendientes(
                    new SolicitudActualizarTasaDto(new BigDecimal("50.0000"), idemKey), "Administrador");
            assertThat(resReplay.aplicadaPorIdempotencia()).isTrue();
            assertThat(resReplay.pedidosAfectados()).contains(idPedidoPendiente);

            // Conflicto 409 al reutilizar llave con tasa distinta
            assertThatThrownBy(() -> repo.actualizarTasaYRecalcularPendientes(
                    new SolicitudActualizarTasaDto(new BigDecimal("55.0000"), idemKey), "Administrador"))
                    .isInstanceOf(ExcepcionApi.class)
                    .extracting(e -> ((ExcepcionApi) e).getCodigo())
                    .isEqualTo(CodigoErrorApi.CONFLICTO);

            // sinVariacion refresca timestamp y devuelve pedidosRecalculados == 0
            ResultadoTasaCambioDto sinVariacion = repo.actualizarTasaYRecalcularPendientes(
                    new SolicitudActualizarTasaDto(new BigDecimal("50.0000"), null), "Administrador");
            assertThat(sinVariacion.pedidosRecalculados()).isZero();
            assertThat(repo.consultarTasaCambioCruda().tasaDolar()).isEqualByComparingTo("50.0000");

            // Desincronización real config != configuracion_sistema dispara recálculo incluso pidiendo la misma tasa de config
            try (Connection con = ds.getConnection();
                 PreparedStatement psDesync = con.prepareStatement(
                         "UPDATE configuracion_sistema SET valor = '45.0000' WHERE clave = 'tasa_dolar'")) {
                psDesync.executeUpdate();
            }
            repo.actualizarTasaYRecalcularPendientes(
                    new SolicitudActualizarTasaDto(new BigDecimal("50.0000"), null), "Administrador");
            try (Connection con = ds.getConnection();
                 PreparedStatement psCheckKv = con.prepareStatement(
                         "SELECT valor FROM configuracion_sistema WHERE clave = 'tasa_dolar'");
                 ResultSet rsKv = psCheckKv.executeQuery()) {
                assertThat(rsKv.next()).isTrue();
                assertThat(new BigDecimal(rsKv.getString("valor"))).isEqualByComparingTo("50.0000");
            }

            // Pedido mixto (USD + VES, exento + gravado, IVA incluido + mas IVA)
            try (Connection con = ds.getConnection();
                 PreparedStatement psDetMix = con.prepareStatement("""
                         INSERT INTO detalle_pedidos (id_pedido, nombre, precio, cantidad, comentario, aplica_iva,
                                                      id_plato, moneda_base, precio_incluye_iva, iva_porcentaje)
                         VALUES (?, 'Bebida VES Exenta', 100.00, 1, '', 0, 1, 'VES', 0, 0.00),
                                (?, 'Postre USD Incl', 11.60, 1, '', 1, 1, 'USD', 1, 16.00)
                         """)) {
                psDetMix.setInt(1, idPedidoPendiente);
                psDetMix.setInt(2, idPedidoPendiente);
                psDetMix.executeUpdate();
            }
            repo.actualizarTasaYRecalcularPendientes(
                    new SolicitudActualizarTasaDto(new BigDecimal("60.0000"), null), "Administrador");
            try (Connection con = ds.getConnection();
                 PreparedStatement ps = con.prepareStatement("SELECT subtotal_bs, iva_bs, total_bs FROM pedidos WHERE id = ?")) {
                ps.setInt(1, idPedidoPendiente);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    // Linea 1 (10 USD + 16% -> 600 + 96 Bs), Linea 2 (100 Bs exenta), Linea 3 (11.60 USD incl IVA -> 600 + 96 Bs)
                    assertThat(rs.getBigDecimal("subtotal_bs")).isEqualByComparingTo("1300.00");
                    assertThat(rs.getBigDecimal("iva_bs")).isEqualByComparingTo("192.00");
                    assertThat(rs.getBigDecimal("total_bs")).isEqualByComparingTo("1492.00");
                }
            }

            // Rollback atómico ante pedido PENDIENTE con IVA inválido (-1.00)
            int idPedidoInvalido;
            try (Connection con = ds.getConnection();
                 PreparedStatement psPedInv = con.prepareStatement("""
                         INSERT INTO pedidos (id_sala, num_mesa, tipo_pedido, subtotal, iva_porcentaje, iva_monto, total,
                                              subtotal_bs, iva_bs, total_bs, tasa_cambio, usuario, estado, fecha, cerrada_en,
                                              cliente_nombre, cliente_documento)
                         VALUES (1, 3, 'MESA', 10.00, -1.00, 0.00, 10.00, 600.00, 0.00, 600.00, 60.0000,
                                 'admin', 'PENDIENTE', NOW(), NULL, 'Consumidor Final', 'V-00000000')
                         """, Statement.RETURN_GENERATED_KEYS)) {
                psPedInv.executeUpdate();
                try (ResultSet rs = psPedInv.getGeneratedKeys()) {
                    assertThat(rs.next()).isTrue();
                    idPedidoInvalido = rs.getInt(1);
                }
            }
            try {
                assertThatThrownBy(() -> repo.actualizarTasaYRecalcularPendientes(
                        new SolicitudActualizarTasaDto(new BigDecimal("70.0000"), "roll-key"), "Administrador"))
                        .isInstanceOf(ExcepcionApi.class)
                        .extracting(e -> ((ExcepcionApi) e).getCodigo())
                        .isEqualTo(CodigoErrorApi.CONFLICTO);
                assertThat(repo.consultarTasaCambioCruda().tasaDolar()).isEqualByComparingTo("60.0000");
            } finally {
                try (Connection con = ds.getConnection();
                     PreparedStatement psDel = con.prepareStatement("DELETE FROM pedidos WHERE id = ?")) {
                    psDel.setInt(1, idPedidoInvalido);
                    psDel.executeUpdate();
                }
            }

            // Concurrencia multi-hilo real (actualizarTasa, actualizarEmpresa y actualizarConfiguracionOperativa)
            ExecutorService pool = Executors.newFixedThreadPool(4);
            CountDownLatch inicio = new CountDownLatch(1);
            List<Future<?>> tareas = new ArrayList<>();
            tareas.add(pool.submit((Callable<Void>) () -> {
                inicio.await();
                repo.actualizarTasaYRecalcularPendientes(new SolicitudActualizarTasaDto(new BigDecimal("62.0000"), null), "Hilo1");
                return null;
            }));
            tareas.add(pool.submit((Callable<Void>) () -> {
                inicio.await();
                repo.actualizarConfiguracionOperativa(new SolicitudActualizarConfiguracionDto(Map.of(
                        CatalogoConfiguracionOperativa.MODO_ATENCION, "OPCION_B",
                        CatalogoConfiguracionOperativa.FILTRO_RAPIDO_PLATOS, "0")));
                return null;
            }));
            tareas.add(pool.submit((Callable<Void>) () -> {
                inicio.await();
                repo.actualizarEmpresa(new SolicitudActualizarEmpresaDto(
                        0, "J-87654321-9", "Restaurante Concurrencia IT", "0212-9990000", "Chacao",
                        "Gracias", new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                        24, true, "EPSON-CONC", "TERMICA_DIRECTA", "OPCION_B"));
                return null;
            }));
            inicio.countDown();
            for (Future<?> f : tareas) {
                f.get();
            }
            pool.shutdown();
            assertThat(repo.consultarTasaCambioCruda().tasaDolar()).isEqualByComparingTo("62.0000");
            assertThat(repo.consultarEmpresa().orElseThrow().tasaDolar()).isEqualByComparingTo("62.0000");
        } finally {
            try (Connection con = ds.getConnection()) {
                for (String sql : new String[]{
                        "DELETE FROM auditoria_cambios_precio WHERE pedido_id = ?",
                        "DELETE FROM detalle_pedidos WHERE id_pedido = ?",
                        "DELETE FROM pedidos WHERE id = ?"
                }) {
                    try (PreparedStatement psDel = con.prepareStatement(sql)) {
                        psDel.setInt(1, idPedidoPendiente);
                        psDel.executeUpdate();
                    }
                }
            }
        }
    }
}
