package com.restaurante.backend.operacion;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Integración JDBC de Fase 7 en MySQL 8.4 efímero (usuarios, roles, clientes, dashboard, libro SENIAT y KDS). */
class RepositorioOperacionJdbcIT {

    private static MysqlDataSource dataSourceIntegracion() {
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
    void dashboardIncluyeCortesiaSeparadaDelConsumoFacturado() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioOperacionJdbc repo = new RepositorioOperacionJdbc(ds);
        var antes = repo.obtenerDashboardGerencial();
        int idPedido;
        try (var con = ds.getConnection();
             var ps = con.prepareStatement("""
                     INSERT INTO pedidos (usuario, estado, fecha, total, total_bs, tasa_cambio, metodo_pago,
                                          cerrada_en, cliente_nombre, cliente_documento)
                     VALUES ('it-dashboard-cortesia', 'FINALIZADO', CURRENT_TIMESTAMP, 30.00, 1095.00, 36.5000,
                             'CORTESIA', CURRENT_TIMESTAMP, 'Cliente Cortesia Dashboard', 'V-33333333')
                     """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            try (var keys = ps.getGeneratedKeys()) {
                assertThat(keys.next()).isTrue();
                idPedido = keys.getInt(1);
            }
        }
        try {
            try (var con = ds.getConnection();
                 var ps = con.prepareStatement("""
                         INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd)
                         VALUES (?, 'CORTESIA', 'USD', 30.00, 36.5000, 1095.00, 30.00)
                         """)) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }

            var despues = repo.obtenerDashboardGerencial();

            assertThat(despues.ventasHoyDolares().subtract(antes.ventasHoyDolares())).isEqualByComparingTo("30.00");
            assertThat(despues.cortesiasHoyUsd().subtract(antes.cortesiasHoyUsd())).isEqualByComparingTo("30.00");
            assertThat(despues.cortesiasHoyBs().subtract(antes.cortesiasHoyBs())).isEqualByComparingTo("1095.00");
            assertThat(despues.ventasHistoricasDolares().subtract(antes.ventasHistoricasDolares())).isEqualByComparingTo("30.00");
            assertThat(despues.cortesiasHistoricasUsd().subtract(antes.cortesiasHistoricasUsd())).isEqualByComparingTo("30.00");
            assertThat(despues.cortesiasHistoricasBs().subtract(antes.cortesiasHistoricasBs())).isEqualByComparingTo("1095.00");
        } finally {
            try (var con = ds.getConnection();
                 var ps = con.prepareStatement("DELETE FROM pedido_pagos WHERE id_pedido=?")) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
            try (var con = ds.getConnection();
                 var ps = con.prepareStatement("DELETE FROM pedidos WHERE id=?")) {
                ps.setInt(1, idPedido);
                ps.executeUpdate();
            }
        }
    }

    @Test
    void gestionaUsuariosPermisosDashboardLibroVentasYAuditoriaEnMysqlReal() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioOperacionJdbc repo = new RepositorioOperacionJdbc(ds);
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(
                repo, new CodificadorContrasenaPbkdf2(), Clock.systemUTC());

        String correo = "fase7-" + UUID.randomUUID().toString().substring(0, 8) + "@restaurante.com";
        UsuarioResumenDto creado = servicio.crearUsuario(
                new SolicitudCrearUsuarioDto("Operador F7", correo, "Segura1234", "Cajero"));
        assertThat(creado.id()).isPositive();
        assertThat(servicio.listarUsuarios()).anyMatch(u -> u.id() == creado.id() && u.activo());

        servicio.cambiarEstadoUsuario(creado.id(), 999999, false);
        assertThat(servicio.listarUsuarios()).anyMatch(u -> u.id() == creado.id() && !u.activo());

        servicio.eliminarUsuario(creado.id(), 999999);
        assertThat(servicio.listarUsuarios()).noneMatch(u -> u.id() == creado.id());

        Map<String, Boolean> permisos = new LinkedHashMap<>();
        for (CatalogoRolesPermisos.AccionDefinida accion : CatalogoRolesPermisos.acciones()) {
            permisos.put(accion.nombre(), "COBRAR_PEDIDOS".equals(accion.nombre()) || "CONSULTAR_HISTORIAL".equals(accion.nombre()));
        }
        MatrizPermisosRolDto guardada = servicio.guardarPermisosRol("Cajero", new MatrizPermisosRolDto("Cajero", permisos));
        assertThat(guardada.permisos()).containsEntry("CONSULTAR_HISTORIAL", true);
        assertThat(servicio.obtenerPermisosRol("Cajero").permisos()).containsEntry("CONSULTAR_HISTORIAL", true);

        DashboardGerencialDto dash = servicio.obtenerDashboardGerencial();
        assertThat(dash).isNotNull();
        assertThat(servicio.obtenerResumenVentas(LocalDate.now(), LocalDate.now(), "admin")).isNotNull();
        assertThat(servicio.buscarClientes("")).isNotNull();
        assertThat(servicio.listarFacturasCliente("V-00000000")).isNotNull();
        assertThat(servicio.listarFacturasRecientesDelDia()).isNotNull();

        LocalDate hoy = LocalDate.now();
        var libro = servicio.consultarLibroVentas(hoy.getYear(), hoy.getMonthValue(), "MES_COMPLETO");
        assertThat(libro.resumen()).isNotNull();

        assertThat(servicio.consultarTicketsAnulados(hoy.minusDays(1), hoy, null, null, null, null)).isNotNull();
        assertThat(servicio.listarUsuariosInvolucradosAnulados()).isNotNull();
        assertThat(servicio.listarAuditoriaPedidos(null, 20)).isNotNull();
        assertThat(servicio.listarMesonerosActivos()).isNotNull();
        assertThat(servicio.obtenerEstadoCocina(true).ok()).isTrue();

        // Persistencia KDS entre reinicios del servicio
        servicio.despacharCocina(new com.restaurante.shared.dto.SolicitudDespachoCocinaDto("ITEM", 0, 777));
        ServicioOperacionBackend servicioReiniciado = new ServicioOperacionBackend(
                repo, new CodificadorContrasenaPbkdf2(), Clock.systemUTC());
        assertThat(servicioReiniciado.obtenerEstadoCocina(true).ok()).isTrue();
        assertThat(repo.cargarClavesPrefijo("kds.")).containsKey("kds.items_listos");

        // Persistencia de preferencias de tabla por usuario
        var guardadaPref = servicio.guardarPreferenciaTabla(1, "dash_clientes", "{\"v\":1,\"w\":[0.5,0.5]}");
        assertThat(guardadaPref.tablaClave()).isEqualTo("dash_clientes");
        assertThat(servicio.cargarPreferenciaTabla(1, "dash_clientes"))
                .isPresent()
                .get()
                .extracting(com.restaurante.shared.dto.PreferenciaTablaDto::layoutJson)
                .isEqualTo("{\"v\":1,\"w\":[0.5,0.5]}");

        // Inventario básico: entrada, ajuste y alertas de mínimo/negativo
        int idProdInv;
        String nombreProductoIt = "Bebida IT " + UUID.randomUUID().toString().substring(0, 8);
        try (var con = ds.getConnection();
             var ps = con.prepareStatement("""
                     INSERT INTO platos (nombre, precio, fecha, aplica_iva, moneda_base, precio_usd, precio_ves,
                                         precio_clasificado, precio_incluye_iva, activo, controla_stock, stock_actual, stock_minimo)
                     VALUES (?, 2.00, CURRENT_DATE(), 1, 'USD', 2.00, 90.00, 1, 0, 1, 1, 5, 3)
                     """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nombreProductoIt);
            ps.executeUpdate();
            try (var keys = ps.getGeneratedKeys()) {
                keys.next();
                idProdInv = keys.getInt(1);
            }
        }
        assertThat(servicio.listarInventario())
                .anyMatch(i -> i.idPlato() == idProdInv && i.stockActual() == 5 && !i.bajoMinimo() && !i.negativo()
                        && i.totalVendido() == 0 && i.totalEntradas() == 5);

        // Total vendido: solo suma detalle_pedidos de pedidos FINALIZADO (excluye PENDIENTE y ANULADO)
        try (var con = ds.getConnection()) {
            Object[][] escenarios = {
                    {"FINALIZADO", 4},
                    {"FINALIZADO", 3},
                    {"PENDIENTE", 10},
                    {"ANULADO", 5}
            };
            for (Object[] esc : escenarios) {
                int idPed;
                try (var psPed = con.prepareStatement("""
                        INSERT INTO pedidos (total, estado, usuario)
                        VALUES (10.00, ?, 'admin-it')
                        """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
                    psPed.setString(1, (String) esc[0]);
                    psPed.executeUpdate();
                    try (var keys = psPed.getGeneratedKeys()) {
                        keys.next();
                        idPed = keys.getInt(1);
                    }
                }
                try (var psDet = con.prepareStatement("""
                        INSERT INTO detalle_pedidos (nombre, precio, id_plato, cantidad, id_pedido, aplica_iva)
                        VALUES (?, 2.00, ?, ?, ?, 1)
                        """)) {
                    psDet.setString(1, nombreProductoIt);
                    psDet.setInt(2, idProdInv);
                    psDet.setInt(3, (Integer) esc[1]);
                    psDet.setInt(4, idPed);
                    psDet.executeUpdate();
                }
            }
        }
        assertThat(servicio.listarInventario())
                .anyMatch(i -> i.idPlato() == idProdInv && i.totalVendido() == 7);

        var movEntrada = servicio.registrarMovimientoInventario(
                new com.restaurante.shared.dto.SolicitudMovimientoInventarioDto(idProdInv, "ENTRADA", 10, "Reposición IT"),
                "admin-it");
        assertThat(movEntrada.stockAnterior()).isEqualTo(5);
        assertThat(movEntrada.stockNuevo()).isEqualTo(15);

        var movAjuste = servicio.registrarMovimientoInventario(
                new com.restaurante.shared.dto.SolicitudMovimientoInventarioDto(idProdInv, "AJUSTE", -18, "Merma física IT"),
                "admin-it");
        assertThat(movAjuste.stockNuevo()).isEqualTo(-3);

        assertThat(servicio.listarInventario())
                .anyMatch(i -> i.idPlato() == idProdInv && i.stockActual() == -3 && i.bajoMinimo() && i.negativo()
                        && i.totalVendido() == 7 && i.totalEntradas() == 15);

        // Escenario cuenta.jpeg: postre con stock inicial 13 (sin movimiento), 9 salidas por comanda => actual 4, entradas 13
        int idPostre;
        try (var con = ds.getConnection()) {
            try (var ps = con.prepareStatement("""
                    INSERT INTO platos (nombre, precio, fecha, aplica_iva, moneda_base, precio_usd, precio_ves,
                                        precio_clasificado, precio_incluye_iva, activo, controla_stock, stock_actual, stock_minimo)
                    VALUES (?, 5.00, CURRENT_DATE(), 1, 'USD', 5.00, 225.00, 1, 0, 1, 1, 4, 5)
                    """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "Postre IT " + UUID.randomUUID().toString().substring(0, 6));
                ps.executeUpdate();
                try (var keys = ps.getGeneratedKeys()) {
                    keys.next();
                    idPostre = keys.getInt(1);
                }
            }
            try (var psMov = con.prepareStatement("""
                    INSERT INTO inventario_movimientos
                        (id_plato, tipo, cantidad_delta, stock_anterior, stock_nuevo, referencia_pedido_id, motivo, usuario)
                    VALUES (?, 'SALIDA_COMANDA', -9, 13, 4, NULL, 'Comanda IT', 'admin-it')
                    """)) {
                psMov.setInt(1, idPostre);
                psMov.executeUpdate();
            }
        }
        assertThat(servicio.listarInventario())
                .anyMatch(i -> i.idPlato() == idPostre && i.stockActual() == 4 && i.stockMinimo() == 5
                        && i.bajoMinimo() && !i.negativo() && i.totalEntradas() == 13);

        // Consolidado de ventas por producto en rango de fechas (cantidades y montos USD/Bs.)
        var fechaHoy = java.time.LocalDate.now();
        var consolidadoStock = servicio.listarVentasPorProducto(fechaHoy, fechaHoy, true);
        assertThat(consolidadoStock).anyMatch(v ->
                v.cantidad() == 7
                        && v.totalUsd().compareTo(new java.math.BigDecimal("14.00")) == 0
                        && v.controlaStock());
        assertThat(servicio.listarVentasPorProducto(fechaHoy.minusDays(1), fechaHoy.minusDays(1), true)).isEmpty();
        assertThat(servicio.listarMovimientosInventario(idProdInv, 10))
                .extracting(com.restaurante.shared.dto.MovimientoInventarioDto::tipo)
                .containsExactly("AJUSTE", "ENTRADA");
    }
}
