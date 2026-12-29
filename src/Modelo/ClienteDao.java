package Modelo;

import infraestructura.ProveedorConexionJdbc;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ClienteDao implements ClienteRepositorio {
    private static final java.util.logging.Logger LOGGER = java.util.logging.Logger.getLogger(ClienteDao.class.getName());
    private final ProveedorConexionJdbc conexiones;

    public ClienteDao() {
        this(new ProveedorConexionJdbc());
    }

    public ClienteDao(ProveedorConexionJdbc conexiones) {
        if (conexiones == null) {
            throw ErrorAplicacionException.validacion("El proveedor de conexiones es obligatorio.");
        }
        this.conexiones = conexiones;
    }

    @Override
    public boolean guardarOActualizar(Cliente cliente) {
        if (cliente == null || cliente.getDocumento() == null || cliente.getDocumento().trim().isEmpty()
                || cliente.getNombre() == null || cliente.getNombre().trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("El documento y nombre del cliente son obligatorios.");
        }
        String sql = """
            INSERT INTO clientes (documento, nombre, telefono, direccion)
            VALUES (?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                nombre = VALUES(nombre),
                telefono = VALUES(telefono),
                direccion = VALUES(direccion)
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, cliente.getDocumento().trim());
            sentencia.setString(2, cliente.getNombre().trim());
            sentencia.setString(3, cliente.getTelefono() != null ? cliente.getTelefono().trim() : null);
            sentencia.setString(4, cliente.getDireccion() != null ? cliente.getDireccion().trim() : null);
            return sentencia.executeUpdate() >= 0;
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo guardar o actualizar el cliente.", ex);
        }
    }

    @Override
    public List<Cliente> buscarClientes(String criterio) {
        List<Cliente> clientes = new ArrayList<>();
        boolean tieneFiltro = criterio != null && !criterio.trim().isEmpty();
        String filtroLike = tieneFiltro ? "%" + criterio.trim() + "%" : "%";

        String sql = """
            SELECT c.id, c.documento, c.nombre, c.telefono, c.direccion, c.creado_en,
                   COUNT(p.id) AS total_facturas,
                   COALESCE(SUM(p.total), 0) AS total_gastado_usd,
                   COALESCE(SUM(p.total_bs), 0) AS total_gastado_bs
            FROM clientes c
            LEFT JOIN pedidos p ON (p.cliente_documento = c.documento AND p.estado = 'FINALIZADO')
            WHERE (? = '%' OR c.documento LIKE ? OR c.nombre LIKE ?)
            GROUP BY c.id, c.documento, c.nombre, c.telefono, c.direccion, c.creado_en
            ORDER BY c.nombre ASC
            """;

        try (Connection conexion = conexiones.getConnection()) {
            infraestructura.MigradorEsquemaJdbc.migrarSiEsNecesario(conexiones);
            try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
                sentencia.setString(1, filtroLike);
                sentencia.setString(2, filtroLike);
                sentencia.setString(3, filtroLike);

                try (ResultSet rs = sentencia.executeQuery()) {
                    while (rs.next()) {
                        Cliente cli = new Cliente();
                        cli.setId(rs.getInt("id"));
                        cli.setDocumento(rs.getString("documento"));
                        cli.setNombre(rs.getString("nombre"));
                        cli.setTelefono(rs.getString("telefono"));
                        cli.setDireccion(rs.getString("direccion"));
                        cli.setCreadoEn(rs.getString("creado_en"));
                        cli.setTotalFacturas(rs.getInt("total_facturas"));
                        cli.setTotalGastadoDolares(rs.getBigDecimal("total_gastado_usd"));
                        cli.setTotalGastadoBs(rs.getBigDecimal("total_gastado_bs"));
                        clientes.add(cli);
                    }
                }
            } catch (SQLException exQuery) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Consulta de clientes con agregados falló, usando consulta base: " + exQuery.getMessage());
                String sqlBase = "SELECT id, documento, nombre, telefono, direccion, creado_en FROM clientes WHERE (? = '%' OR documento LIKE ? OR nombre LIKE ?) ORDER BY nombre ASC";
                try (PreparedStatement sb = conexion.prepareStatement(sqlBase)) {
                    sb.setString(1, filtroLike);
                    sb.setString(2, filtroLike);
                    sb.setString(3, filtroLike);
                    try (ResultSet rs = sb.executeQuery()) {
                        while (rs.next()) {
                            Cliente cli = new Cliente();
                            cli.setId(rs.getInt("id"));
                            cli.setDocumento(rs.getString("documento"));
                            cli.setNombre(rs.getString("nombre"));
                            cli.setTelefono(rs.getString("telefono"));
                            cli.setDireccion(rs.getString("direccion"));
                            cli.setCreadoEn(rs.getString("creado_en"));
                            clientes.add(cli);
                        }
                    }
                }
            }
        } catch (SQLException ex) {
            LOGGER.log(java.util.logging.Level.WARNING, "No se pudieron consultar los clientes: " + ex.getMessage(), ex);
            return clientes;
        }
        if (clientes.isEmpty()) {
            LOGGER.log(java.util.logging.Level.INFO, "[CARGA_DATOS] Carga de clientes retornó 0 items (criterio: ''{0}'').", criterio != null ? criterio : "");
        }
        return clientes;
    }

    @Override
    public Cliente buscarPorDocumento(String documento) {
        if (documento == null || documento.trim().isEmpty()) {
            return null;
        }
        String sql = """
            SELECT id, documento, nombre, telefono, direccion, creado_en
            FROM clientes
            WHERE documento = ?
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, documento.trim());
            try (ResultSet rs = sentencia.executeQuery()) {
                if (rs.next()) {
                    Cliente cli = new Cliente();
                    cli.setId(rs.getInt("id"));
                    cli.setDocumento(rs.getString("documento"));
                    cli.setNombre(rs.getString("nombre"));
                    cli.setTelefono(rs.getString("telefono"));
                    cli.setDireccion(rs.getString("direccion"));
                    cli.setCreadoEn(rs.getString("creado_en"));
                    return cli;
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Error al buscar cliente por documento.", ex);
        }
        return null;
    }

    @Override
    public List<Pedidos> listarFacturasCliente(String documentoOCriterio) {
        List<Pedidos> facturas = new ArrayList<>();
        if (documentoOCriterio == null || documentoOCriterio.trim().isEmpty()) {
            return facturas;
        }
        String docOTexto = documentoOCriterio.trim();
        String likeTexto = "%" + docOTexto + "%";

        String sql = """
            SELECT p.id, p.id_sala, p.num_mesa, p.fecha, p.subtotal, p.iva_porcentaje, p.iva_monto,
                   p.total, p.subtotal_bs, p.iva_bs, p.total_bs, p.tasa_cambio, p.usuario, p.estado,
                   p.tipo_pedido, COALESCE(s.nombre, 'Pedido rápido') AS nombre_sala, p.cliente_nombre, p.cliente_documento
            FROM pedidos p
            LEFT JOIN salas s ON p.id_sala = s.id
            WHERE (p.cliente_documento = ? OR p.cliente_nombre LIKE ?)
              AND p.estado = 'FINALIZADO'
            ORDER BY p.fecha DESC
            """;

        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, docOTexto);
            sentencia.setString(2, likeTexto);

            try (ResultSet rs = sentencia.executeQuery()) {
                while (rs.next()) {
                    Pedidos ped = new Pedidos();
                    ped.setId(rs.getInt("id"));
                    ped.setId_sala(rs.getInt("id_sala"));
                    ped.setTipoPedido(rs.getString("tipo_pedido"));
                    ped.setSala(rs.getString("nombre_sala"));
                    ped.setNum_mesa(rs.getInt("num_mesa"));
                    ped.setFecha(rs.getString("fecha"));
                    ped.setSubtotal(rs.getBigDecimal("subtotal"));
                    ped.setIvaPorcentaje(rs.getBigDecimal("iva_porcentaje"));
                    ped.setIvaMonto(rs.getBigDecimal("iva_monto"));
                    ped.setTotalDecimal(rs.getBigDecimal("total"));
                    ped.setSubtotalBs(rs.getBigDecimal("subtotal_bs"));
                    ped.setIvaBs(rs.getBigDecimal("iva_bs"));
                    ped.setTotalBs(rs.getBigDecimal("total_bs"));
                    ped.setTasaCambio(rs.getBigDecimal("tasa_cambio"));
                    ped.setUsuario(rs.getString("usuario"));
                    ped.setEstado(rs.getString("estado"));
                    ped.setClienteNombre(rs.getString("cliente_nombre"));
                    ped.setClienteDocumento(rs.getString("cliente_documento"));
                    facturas.add(ped);
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron listar las facturas del cliente.", ex);
        }
        if (facturas.isEmpty()) {
            LOGGER.log(java.util.logging.Level.INFO, "[CARGA_DATOS] Carga de facturas para cliente retornó 0 items (criterio: ''{0}'').", documentoOCriterio);
        }
        return facturas;
    }

    @Override
    public List<Pedidos> listarFacturasRecientesDelDia() {
        List<Pedidos> facturas = new ArrayList<>();
        String sql = """
            SELECT p.id, p.id_sala, p.num_mesa, p.tipo_pedido, p.fecha, p.subtotal, p.iva_porcentaje, p.iva_monto,
                   p.total, p.subtotal_bs, p.iva_bs, p.total_bs, p.tasa_cambio, p.usuario, p.estado,
                   p.cliente_nombre, p.cliente_documento, s.nombre AS nombre_sala
            FROM pedidos p
            LEFT JOIN salas s ON p.id_sala = s.id
            WHERE p.estado = 'FINALIZADO'
              AND p.fecha >= CURRENT_DATE() AND p.fecha < DATE_ADD(CURRENT_DATE(), INTERVAL 1 DAY)
            ORDER BY p.id DESC
            LIMIT 100
            """;
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql);
             ResultSet rs = sentencia.executeQuery()) {
            while (rs.next()) {
                Pedidos ped = new Pedidos();
                ped.setId(rs.getInt("id"));
                ped.setId_sala(rs.getInt("id_sala"));
                ped.setTipoPedido(rs.getString("tipo_pedido"));
                ped.setSala(rs.getString("nombre_sala"));
                ped.setNum_mesa(rs.getInt("num_mesa"));
                ped.setFecha(rs.getString("fecha"));
                ped.setSubtotal(rs.getBigDecimal("subtotal"));
                ped.setIvaPorcentaje(rs.getBigDecimal("iva_porcentaje"));
                ped.setIvaMonto(rs.getBigDecimal("iva_monto"));
                ped.setTotalDecimal(rs.getBigDecimal("total"));
                ped.setSubtotalBs(rs.getBigDecimal("subtotal_bs"));
                ped.setIvaBs(rs.getBigDecimal("iva_bs"));
                ped.setTotalBs(rs.getBigDecimal("total_bs"));
                ped.setTasaCambio(rs.getBigDecimal("tasa_cambio"));
                ped.setUsuario(rs.getString("usuario"));
                ped.setEstado(rs.getString("estado"));
                ped.setClienteNombre(rs.getString("cliente_nombre"));
                ped.setClienteDocumento(rs.getString("cliente_documento"));
                facturas.add(ped);
            }
            if (facturas.isEmpty()) {
                String sqlFallback = """
                    SELECT p.id, p.id_sala, p.num_mesa, p.tipo_pedido, p.fecha, p.subtotal, p.iva_porcentaje, p.iva_monto,
                           p.total, p.subtotal_bs, p.iva_bs, p.total_bs, p.tasa_cambio, p.usuario, p.estado,
                           p.cliente_nombre, p.cliente_documento, s.nombre AS nombre_sala
                    FROM pedidos p
                    LEFT JOIN salas s ON p.id_sala = s.id
                    WHERE p.estado = 'FINALIZADO'
                    ORDER BY p.id DESC
                    LIMIT 50
                    """;
                try (PreparedStatement sentenciaFb = conexion.prepareStatement(sqlFallback);
                     ResultSet rsFb = sentenciaFb.executeQuery()) {
                    while (rsFb.next()) {
                        Pedidos ped = new Pedidos();
                        ped.setId(rsFb.getInt("id"));
                        ped.setId_sala(rsFb.getInt("id_sala"));
                        ped.setTipoPedido(rsFb.getString("tipo_pedido"));
                        ped.setSala(rsFb.getString("nombre_sala"));
                        ped.setNum_mesa(rsFb.getInt("num_mesa"));
                        ped.setFecha(rsFb.getString("fecha"));
                        ped.setSubtotal(rsFb.getBigDecimal("subtotal"));
                        ped.setIvaPorcentaje(rsFb.getBigDecimal("iva_porcentaje"));
                        ped.setIvaMonto(rsFb.getBigDecimal("iva_monto"));
                        ped.setTotalDecimal(rsFb.getBigDecimal("total"));
                        ped.setSubtotalBs(rsFb.getBigDecimal("subtotal_bs"));
                        ped.setIvaBs(rsFb.getBigDecimal("iva_bs"));
                        ped.setTotalBs(rsFb.getBigDecimal("total_bs"));
                        ped.setTasaCambio(rsFb.getBigDecimal("tasa_cambio"));
                        ped.setUsuario(rsFb.getString("usuario"));
                        ped.setEstado(rsFb.getString("estado"));
                        ped.setClienteNombre(rsFb.getString("cliente_nombre"));
                        ped.setClienteDocumento(rsFb.getString("cliente_documento"));
                        facturas.add(ped);
                    }
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron listar las facturas recientes del día.", ex);
        }
        return facturas;
    }

    @Override
    public EstadisticasDashboard obtenerEstadisticasDashboard() {
        EstadisticasDashboard stats = new EstadisticasDashboard();
        try (Connection conexion = conexiones.getConnection()) {
            infraestructura.MigradorEsquemaJdbc.migrarSiEsNecesario(conexiones);

            // 1. Ventas Hoy
            try {
                String sqlHoy = """
                    SELECT COALESCE(SUM(total), 0) AS total_usd,
                           COALESCE(SUM(COALESCE(NULLIF(total_bs, 0), CASE WHEN tasa_cambio IS NOT NULL AND tasa_cambio > 0 THEN ROUND(total * tasa_cambio, 2) ELSE 0.00 END)), 0) AS total_bs,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_usd), 0) FROM pedido_pagos pg WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_usd,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_bs), 0) FROM pedido_pagos pg WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_bs,
                           COUNT(id) AS cant
                    FROM pedidos
                    WHERE estado = 'FINALIZADO'
                      AND fecha >= CURRENT_DATE()
                      AND fecha < DATE_ADD(CURRENT_DATE(), INTERVAL 1 DAY)
                    """;
                try (PreparedStatement s = conexion.prepareStatement(sqlHoy);
                        ResultSet rs = s.executeQuery()) {
                    if (rs.next()) {
                        stats.setVentasHoyDolares(rs.getBigDecimal("total_usd"));
                        stats.setVentasHoyBs(rs.getBigDecimal("total_bs"));
                        stats.setCortesiasHoyUsd(rs.getBigDecimal("cortesia_usd"));
                        stats.setCortesiasHoyBs(rs.getBigDecimal("cortesia_bs"));
                        stats.setPedidosHoy(rs.getInt("cant"));
                    }
                }
            } catch (SQLException exHoy) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando ventas de hoy: " + exHoy.getMessage());
                try {
                    String sqlHoyFallback = "SELECT COALESCE(SUM(total), 0) AS total_usd, COUNT(id) AS cant FROM pedidos WHERE estado = 'FINALIZADO' AND DATE(fecha) = CURRENT_DATE()";
                    try (PreparedStatement s = conexion.prepareStatement(sqlHoyFallback);
                            ResultSet rs = s.executeQuery()) {
                        if (rs.next()) {
                            stats.setVentasHoyDolares(rs.getBigDecimal("total_usd"));
                            stats.setPedidosHoy(rs.getInt("cant"));
                        }
                    }
                } catch (SQLException ignored) {
                }
            }

            // 2. Ventas Históricas
            try {
                String sqlHist = """
                    SELECT COALESCE(SUM(total), 0) AS total_usd,
                           COALESCE(SUM(COALESCE(NULLIF(total_bs, 0), CASE WHEN tasa_cambio IS NOT NULL AND tasa_cambio > 0 THEN ROUND(total * tasa_cambio, 2) ELSE 0.00 END)), 0) AS total_bs,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_usd), 0) FROM pedido_pagos pg WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_usd,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_bs), 0) FROM pedido_pagos pg WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_bs,
                           COUNT(id) AS cant
                    FROM pedidos
                    WHERE estado = 'FINALIZADO'
                    """;
                try (PreparedStatement s = conexion.prepareStatement(sqlHist);
                        ResultSet rs = s.executeQuery()) {
                    if (rs.next()) {
                        stats.setVentasHistoricasDolares(rs.getBigDecimal("total_usd"));
                        stats.setVentasHistoricasBs(rs.getBigDecimal("total_bs"));
                        stats.setCortesiasHistoricasUsd(rs.getBigDecimal("cortesia_usd"));
                        stats.setCortesiasHistoricasBs(rs.getBigDecimal("cortesia_bs"));
                        stats.setPedidosHistoricos(rs.getInt("cant"));
                    }
                }
            } catch (SQLException exHist) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando ventas históricas: " + exHist.getMessage());
                try {
                    String sqlHistFallback = "SELECT COALESCE(SUM(total), 0) AS total_usd, COUNT(id) AS cant FROM pedidos WHERE estado = 'FINALIZADO'";
                    try (PreparedStatement s = conexion.prepareStatement(sqlHistFallback);
                            ResultSet rs = s.executeQuery()) {
                        if (rs.next()) {
                            stats.setVentasHistoricasDolares(rs.getBigDecimal("total_usd"));
                            stats.setPedidosHistoricos(rs.getInt("cant"));
                        }
                    }
                } catch (SQLException ignored) {
                }
            }

            // 3. Total Clientes
            try {
                String sqlClientes = "SELECT COUNT(*) AS cant FROM clientes";
                try (PreparedStatement s = conexion.prepareStatement(sqlClientes);
                        ResultSet rs = s.executeQuery()) {
                    if (rs.next()) {
                        stats.setTotalClientes(rs.getInt("cant"));
                    }
                }
            } catch (SQLException exClientes) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando total de clientes: " + exClientes.getMessage());
                stats.setTotalClientes(0);
            }

            // 4. Mesas Ocupadas
            try {
                String sqlMesas = "SELECT COUNT(*) AS cant FROM pedidos WHERE estado = 'PENDIENTE'";
                try (PreparedStatement s = conexion.prepareStatement(sqlMesas);
                        ResultSet rs = s.executeQuery()) {
                    if (rs.next()) {
                        stats.setMesasOcupadasActuales(rs.getInt("cant"));
                    }
                }
            } catch (SQLException exMesas) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando mesas ocupadas: " + exMesas.getMessage());
                stats.setMesasOcupadasActuales(0);
            }

            // 5. Top 5 Platos Más Vendidos
            try {
                String sqlTopPlatos = """
                    SELECT d.nombre,
                           SUM(d.cantidad) AS cant,
                           ROUND(SUM(CASE
                               WHEN UPPER(TRIM(COALESCE(d.moneda_base, 'USD'))) = 'VES' AND p.tasa_cambio IS NOT NULL AND p.tasa_cambio > 0
                                   THEN (d.precio * d.cantidad) / p.tasa_cambio
                               ELSE (d.precio * d.cantidad)
                           END), 2) AS total_usd,
                           ROUND(SUM(CASE
                               WHEN UPPER(TRIM(COALESCE(d.moneda_base, 'USD'))) = 'VES'
                                   THEN (d.precio * d.cantidad)
                               ELSE (d.precio * d.cantidad) * COALESCE(p.tasa_cambio, 1)
                           END), 2) AS total_bs
                    FROM detalle_pedidos d
                    INNER JOIN pedidos p ON d.id_pedido = p.id
                    WHERE p.estado = 'FINALIZADO'
                    GROUP BY d.nombre
                    ORDER BY cant DESC
                    LIMIT 5
                    """;
                List<EstadisticasDashboard.ItemEstadistica> topPlatos = new ArrayList<>();
                try (PreparedStatement s = conexion.prepareStatement(sqlTopPlatos);
                        ResultSet rs = s.executeQuery()) {
                    while (rs.next()) {
                        topPlatos.add(new EstadisticasDashboard.ItemEstadistica(
                                rs.getString("nombre"),
                                rs.getInt("cant"),
                                rs.getBigDecimal("total_usd"),
                                rs.getBigDecimal("total_bs")
                        ));
                    }
                }
                stats.setTopPlatos(topPlatos);
            } catch (SQLException exPlatos) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando top platos: " + exPlatos.getMessage());
                stats.setTopPlatos(new ArrayList<>());
            }

            // 6. Top Salas con mayor movimiento
            try {
                String sqlTopSalas = """
                    SELECT COALESCE(s.nombre, 'Pedido rápido') AS nombre, COUNT(p.id) AS cant, SUM(p.total) AS total_usd
                    FROM pedidos p
                    LEFT JOIN salas s ON p.id_sala = s.id
                    WHERE p.estado = 'FINALIZADO'
                    GROUP BY COALESCE(s.nombre, 'Pedido rápido')
                    ORDER BY total_usd DESC
                    LIMIT 5
                    """;
                List<EstadisticasDashboard.ItemEstadistica> topSalas = new ArrayList<>();
                try (PreparedStatement s = conexion.prepareStatement(sqlTopSalas);
                        ResultSet rs = s.executeQuery()) {
                    while (rs.next()) {
                        topSalas.add(new EstadisticasDashboard.ItemEstadistica(
                                rs.getString("nombre"),
                                rs.getInt("cant"),
                                rs.getBigDecimal("total_usd"),
                                null
                        ));
                    }
                }
                stats.setTopSalas(topSalas);
            } catch (SQLException exSalas) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando top salas: " + exSalas.getMessage());
                stats.setTopSalas(new ArrayList<>());
            }

            // 7. Estadísticas de Mesoneros (Ventas y pedidos atendidos, incluyendo pedidos sin mesonero asignado)
            try {
                String sqlMesoneros = """
                    SELECT
                        COALESCE(p.mesonero_nombre, 'Sin Mesonero Asignado') AS nombre_mesonero,
                        COUNT(p.id) AS cant,
                        SUM(p.total) AS total_usd,
                        SUM(COALESCE(p.total_bs, 0.00)) AS total_bs
                    FROM pedidos p
                    WHERE p.estado = 'FINALIZADO'
                    GROUP BY nombre_mesonero
                    ORDER BY total_usd DESC
                    """;
                List<EstadisticasDashboard.ItemEstadistica> statsMesoneros = new ArrayList<>();
                try (PreparedStatement s = conexion.prepareStatement(sqlMesoneros);
                        ResultSet rs = s.executeQuery()) {
                    while (rs.next()) {
                        statsMesoneros.add(new EstadisticasDashboard.ItemEstadistica(
                                rs.getString("nombre_mesonero"),
                                rs.getInt("cant"),
                                rs.getBigDecimal("total_usd"),
                                rs.getBigDecimal("total_bs")
                        ));
                    }
                }
                stats.setEstadisticasMesoneros(statsMesoneros);
            } catch (SQLException exMesoneros) {
                // Si la columna aún no existiera por migración pendiente, retornar lista vacía
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando estadísticas de mesoneros: " + exMesoneros.getMessage());
                stats.setEstadisticasMesoneros(new ArrayList<>());
            }

            // 8. Pagos Procesados Hoy Agrupados por Método
            try {
                String sqlPagosMetodo = """
                    SELECT p.metodo_pago,
                           COUNT(p.id) AS cant,
                           ROUND(SUM(COALESCE(p.monto_usd, 0)), 2) AS total_usd,
                           ROUND(SUM(COALESCE(p.monto_bs, 0)), 2) AS total_bs
                    FROM pedido_pagos p
                    INNER JOIN pedidos ped ON p.id_pedido = ped.id
                    WHERE ped.estado = 'FINALIZADO'
                      AND ped.fecha >= CURRENT_DATE()
                      AND ped.fecha < DATE_ADD(CURRENT_DATE(), INTERVAL 1 DAY)
                    GROUP BY p.metodo_pago
                    ORDER BY total_usd DESC
                    """;
                List<EstadisticasDashboard.ItemEstadistica> pagosMetodos = new ArrayList<>();
                try (PreparedStatement s = conexion.prepareStatement(sqlPagosMetodo);
                        ResultSet rs = s.executeQuery()) {
                    while (rs.next()) {
                        pagosMetodos.add(new EstadisticasDashboard.ItemEstadistica(
                                rs.getString("metodo_pago"),
                                rs.getInt("cant"),
                                rs.getBigDecimal("total_usd"),
                                rs.getBigDecimal("total_bs")
                        ));
                    }
                }
                stats.setPagosPorMetodoHoy(pagosMetodos);
            } catch (SQLException exPagos) {
                java.util.logging.Logger.getLogger(ClienteDao.class.getName())
                        .log(java.util.logging.Level.WARNING, "Aviso consultando pagos por método: " + exPagos.getMessage());
                stats.setPagosPorMetodoHoy(new ArrayList<>());
            }

        } catch (SQLException ex) {
            LOGGER.log(java.util.logging.Level.SEVERE, "Error crítico de conexión al cargar estadísticas del dashboard", ex);
            throw new DataAccessException("No se pudieron cargar las estadísticas del dashboard (" + ex.getMessage() + ")", ex);
        }
        if (stats.getTopPlatos() == null || stats.getTopPlatos().isEmpty()) {
            LOGGER.log(java.util.logging.Level.INFO, "[CARGA_DATOS] Carga de Top Platos en Dashboard retornó 0 items.");
        }
        if (stats.getEstadisticasMesoneros() == null || stats.getEstadisticasMesoneros().isEmpty()) {
            LOGGER.log(java.util.logging.Level.INFO, "[CARGA_DATOS] Carga de estadísticas de Mesoneros en Dashboard retornó 0 items.");
        }
        return stats;
    }

    @Override
    public List<com.restaurante.shared.dto.ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(
            java.time.LocalDate desde, java.time.LocalDate hasta) {
        if ((desde == null) != (hasta == null)) {
            throw ErrorAplicacionException.validacion(
                    "Debe indicar ambas fechas (desde y hasta) o ninguna para histórico.");
        }
        if (desde != null && hasta.isBefore(desde)) {
            throw ErrorAplicacionException.validacion(
                    "La fecha inicial no puede ser posterior a la final.");
        }
        boolean filtrarFechas = desde != null && hasta != null;
        String filtroFecha = filtrarFechas
                ? "  AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?\n"
                : "";
        String sql = """
                SELECT t.nombre,
                       MAX(t.es_mesonero) AS es_mesonero,
                       SUM(t.es_finalizado) AS cant,
                       SUM(t.es_anulada_real) AS anuladas,
                       COALESCE(SUM(t.venta_usd), 0.00) AS total_usd,
                       COALESCE(SUM(t.venta_bs), 0.00) AS total_bs,
                       COALESCE(SUM(t.cortesia_usd), 0.00) AS cortesias_usd
                FROM (
                    SELECT CASE
                               WHEN COALESCE(NULLIF(TRIM(m.nombre_completo), ''), NULLIF(TRIM(p.mesonero_nombre), '')) IS NOT NULL
                                   THEN COALESCE(NULLIF(TRIM(m.nombre_completo), ''), NULLIF(TRIM(p.mesonero_nombre), ''))
                               WHEN NULLIF(TRIM(p.usuario), '') IS NOT NULL
                                   THEN CONCAT('Caja / ', TRIM(p.usuario))
                               ELSE 'Sin Mesonero Asignado'
                           END AS nombre,
                           CASE
                               WHEN COALESCE(NULLIF(TRIM(m.nombre_completo), ''), NULLIF(TRIM(p.mesonero_nombre), '')) IS NOT NULL
                                   THEN 1 ELSE 0
                           END AS es_mesonero,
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
                           CASE WHEN p.estado = 'FINALIZADO'
                                THEN GREATEST(ROUND(COALESCE(p.total, 0.00) - COALESCE(cort.c_usd, 0.00), 2), 0.00)
                                ELSE 0.00 END AS venta_usd,
                           CASE WHEN p.estado = 'FINALIZADO'
                                THEN GREATEST(ROUND(
                                     COALESCE(NULLIF(p.total_bs, 0),
                                         CASE WHEN p.tasa_cambio IS NOT NULL AND p.tasa_cambio > 0
                                              THEN ROUND(COALESCE(p.total, 0.00) * p.tasa_cambio, 2)
                                              ELSE 0.00 END)
                                     - COALESCE(cort.c_bs, 0.00), 2), 0.00)
                                ELSE 0.00 END AS venta_bs,
                           CASE WHEN p.estado = 'FINALIZADO'
                                THEN COALESCE(cort.c_usd, 0.00)
                                ELSE 0.00 END AS cortesia_usd
                    FROM pedidos p
                    LEFT JOIN mesoneros m ON m.id = p.id_mesonero
                    LEFT JOIN (
                        SELECT id_pedido,
                               COALESCE(SUM(monto_usd), 0.00) AS c_usd,
                               COALESCE(SUM(monto_bs), 0.00) AS c_bs
                        FROM pedido_pagos
                        WHERE metodo_pago = 'CORTESIA'
                        GROUP BY id_pedido
                    ) cort ON cort.id_pedido = p.id
                    WHERE p.estado IN ('FINALIZADO', 'ANULADO')
                """ + filtroFecha + """
                ) t
                GROUP BY t.nombre
                HAVING cant > 0 OR anuladas > 0
                ORDER BY total_usd DESC, cant DESC, t.nombre ASC
                """;
        List<com.restaurante.shared.dto.ItemEstadisticaMesoneroDto> salida = new ArrayList<>();
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement ps = conexion.prepareStatement(sql)) {
            if (filtrarFechas) {
                ps.setObject(1, desde);
                ps.setObject(2, hasta);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    salida.add(new com.restaurante.shared.dto.ItemEstadisticaMesoneroDto(
                            rs.getString("nombre"),
                            rs.getInt("es_mesonero") == 1,
                            rs.getInt("cant"),
                            rs.getInt("anuladas"),
                            rs.getBigDecimal("total_usd"),
                            rs.getBigDecimal("total_bs"),
                            rs.getBigDecimal("cortesias_usd")
                    ));
                }
            }
            return List.copyOf(salida);
        } catch (SQLException ex) {
            LOGGER.log(java.util.logging.Level.SEVERE, "Error consultando estadísticas de mesoneros por período", ex);
            throw new DataAccessException("No se pudieron consultar las estadísticas de mesoneros (" + ex.getMessage() + ")", ex);
        }
    }
}
