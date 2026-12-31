package com.restaurante.backend.operacion;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;
import com.restaurante.shared.dto.AuditoriaPedidoDto;
import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.FacturaClienteDto;
import com.restaurante.shared.dto.ItemCocinaDto;
import com.restaurante.shared.dto.ItemEstadisticaDto;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.MesoneroDetalleDto;
import com.restaurante.shared.dto.MesoneroResumenDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.PreferenciaTablaDto;
import com.restaurante.shared.dto.RegistroLibroVentaDto;
import com.restaurante.shared.dto.ResumenMetodoPagoDto;
import com.restaurante.shared.dto.ResumenVentasDto;
import com.restaurante.shared.dto.SolicitudMesoneroDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Implementación JDBC en el backend para clientes, usuarios, roles, dashboard, libro de ventas, auditoría y KDS. */
public final class RepositorioOperacionJdbc implements RepositorioOperacionBackend {

    private static final BigDecimal TASA_SEGURIDAD = new BigDecimal("44.8000");
    private static final BigDecimal IVA_DEFECTO = new BigDecimal("16.00");

    private final DataSource dataSource;

    public RepositorioOperacionJdbc(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
    }

    @Override
    public List<ClienteResumenDto> buscarClientes(String criterio) {
        String filtroLike = (criterio != null && !criterio.trim().isEmpty())
                ? "%" + criterio.trim() + "%"
                : "%";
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
        List<ClienteResumenDto> lista = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, filtroLike);
            ps.setString(2, filtroLike);
            ps.setString(3, filtroLike);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ClienteResumenDto(
                            rs.getInt("id"),
                            rs.getString("documento"),
                            rs.getString("nombre"),
                            rs.getString("telefono"),
                            rs.getString("direccion"),
                            rs.getString("creado_en"),
                            rs.getInt("total_facturas"),
                            rs.getBigDecimal("total_gastado_usd"),
                            rs.getBigDecimal("total_gastado_bs")
                    ));
                }
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando clientes en BD.", ex);
        }
    }

    @Override
    public List<FacturaClienteDto> listarFacturasCliente(String criterio) {
        if (criterio == null || criterio.trim().isEmpty()) {
            return List.of();
        }
        String texto = criterio.trim();
        String like = "%" + texto + "%";
        String sql = """
                SELECT p.id, p.fecha, COALESCE(s.nombre, 'Pedido rápido') AS nombre_sala,
                       p.num_mesa, p.tipo_pedido, p.total, p.total_bs, p.usuario, p.estado,
                       p.numero_control
                FROM pedidos p
                LEFT JOIN salas s ON p.id_sala = s.id
                WHERE (p.cliente_documento = ? OR p.cliente_nombre LIKE ?)
                  AND p.estado = 'FINALIZADO'
                ORDER BY p.fecha DESC
                """;
        List<FacturaClienteDto> lista = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, texto);
            ps.setString(2, like);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(mapearFactura(rs));
                }
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error listando facturas del cliente.", ex);
        }
    }

    @Override
    public List<FacturaClienteDto> listarFacturasRecientesDelDia() {
        String sqlHoy = """
                SELECT p.id, p.fecha, COALESCE(s.nombre, 'Pedido rápido') AS nombre_sala,
                       p.num_mesa, p.tipo_pedido, p.total, p.total_bs, p.usuario, p.estado,
                       p.numero_control
                FROM pedidos p
                LEFT JOIN salas s ON p.id_sala = s.id
                WHERE p.estado = 'FINALIZADO'
                  AND p.fecha >= CURRENT_DATE() AND p.fecha < DATE_ADD(CURRENT_DATE(), INTERVAL 1 DAY)
                ORDER BY p.id DESC
                LIMIT 100
                """;
        String sqlFallback = """
                SELECT p.id, p.fecha, COALESCE(s.nombre, 'Pedido rápido') AS nombre_sala,
                       p.num_mesa, p.tipo_pedido, p.total, p.total_bs, p.usuario, p.estado,
                       p.numero_control
                FROM pedidos p
                LEFT JOIN salas s ON p.id_sala = s.id
                WHERE p.estado = 'FINALIZADO'
                ORDER BY p.id DESC
                LIMIT 50
                """;
        try (Connection con = dataSource.getConnection()) {
            List<FacturaClienteDto> lista = ejecutarListaFacturas(con, sqlHoy);
            if (lista.isEmpty()) {
                lista = ejecutarListaFacturas(con, sqlFallback);
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error listando facturas recientes del día.", ex);
        }
    }

    private static List<FacturaClienteDto> ejecutarListaFacturas(Connection con, String sql) throws SQLException {
        List<FacturaClienteDto> lista = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lista.add(mapearFactura(rs));
            }
        }
        return lista;
    }

    private static FacturaClienteDto mapearFactura(ResultSet rs) throws SQLException {
        int id = rs.getInt("id");
        int numMesa = rs.getInt("num_mesa");
        String tipo = rs.getString("tipo_pedido");
        boolean rapido = "RAPIDO".equalsIgnoreCase(tipo) || numMesa <= 0;
        return new FacturaClienteDto(
                id,
                rs.getString("fecha"),
                rs.getString("nombre_sala"),
                numMesa,
                rapido,
                rs.getBigDecimal("total"),
                rs.getBigDecimal("total_bs"),
                rs.getString("usuario"),
                rs.getString("estado"),
                String.format("%08d", id),
                rs.getString("numero_control"),
                "USD"
        );
    }

    @Override
    public List<UsuarioResumenDto> listarUsuarios() {
        String sql = "SELECT id, nombre, correo, rol, COALESCE(activo, 1) AS activo FROM usuarios ORDER BY id ASC";
        List<UsuarioResumenDto> lista = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lista.add(new UsuarioResumenDto(
                        rs.getInt("id"),
                        rs.getString("nombre"),
                        rs.getString("correo"),
                        rs.getString("rol"),
                        rs.getInt("activo") == 1
                ));
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error listando usuarios.", ex);
        }
    }

    @Override
    public boolean existeCorreoUsuario(String correoNormalizado) {
        String sql = "SELECT 1 FROM usuarios WHERE LOWER(correo) = LOWER(?) LIMIT 1";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, correoNormalizado);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Error verificando unicidad de correo.", ex);
        }
    }

    @Override
    public int crearUsuario(String nombre, String correoNormalizado, String hashContrasena, String rol) {
        String sql = "INSERT INTO usuarios (nombre, correo, pass, rol, activo) VALUES (?, ?, ?, ?, 1)";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nombre);
            ps.setString(2, correoNormalizado);
            ps.setString(3, hashContrasena);
            ps.setString(4, rol);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
            throw new IllegalStateException("No se obtuvo id generado al crear usuario.");
        } catch (SQLException ex) {
            throw new IllegalStateException("Error creando usuario.", ex);
        }
    }

    @Override
    public boolean cambiarContrasenaUsuario(int idUsuario, String nuevoHash) {
        String sql = "UPDATE usuarios SET pass = ? WHERE id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, nuevoHash);
            ps.setInt(2, idUsuario);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error cambiando contraseña de usuario.", ex);
        }
    }

    @Override
    public boolean cambiarEstadoUsuario(int idUsuario, boolean activo) {
        String sql = "UPDATE usuarios SET activo = ? WHERE id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, activo ? 1 : 0);
            ps.setInt(2, idUsuario);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error actualizando estado del usuario.", ex);
        }
    }

    @Override
    public boolean eliminarUsuario(int idUsuario) {
        String sql = "DELETE FROM usuarios WHERE id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idUsuario);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error eliminando usuario.", ex);
        }
    }

    @Override
    public boolean esAdministradorPrimario(int idUsuario) {
        String sql = "SELECT correo, nombre, rol FROM usuarios WHERE id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                String correo = rs.getString("correo");
                String nombre = rs.getString("nombre");
                String rol = rs.getString("rol");
                return CatalogoRolesPermisos.ROL_ADMINISTRADOR.equalsIgnoreCase(rol != null ? rol.trim() : "")
                        && ("admin".equalsIgnoreCase(correo != null ? correo.trim() : "")
                        || "admin".equalsIgnoreCase(nombre != null ? nombre.trim() : "")
                        || idUsuario == 1);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Error verificando usuario administrador primario.", ex);
        }
    }

    @Override
    public Map<String, String> obtenerMatrizPermisosConfig() {
        String sql = "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE ?";
        Map<String, String> mapa = new LinkedHashMap<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, CatalogoRolesPermisos.PREFIJO_CONFIG + "%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    mapa.put(rs.getString("clave"), rs.getString("valor"));
                }
            }
            return mapa;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando matriz de permisos.", ex);
        }
    }

    @Override
    public void guardarPermisosRol(Map<String, String> clavesValores) {
        String sql = """
                INSERT INTO configuracion_sistema (clave, valor) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE valor = VALUES(valor)
                """;
        try (Connection con = dataSource.getConnection()) {
            boolean autoCommitOriginal = con.getAutoCommit();
            con.setAutoCommit(false);
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                for (Map.Entry<String, String> entry : clavesValores.entrySet()) {
                    ps.setString(1, entry.getKey());
                    ps.setString(2, entry.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
                con.commit();
            } catch (SQLException ex) {
                con.rollback();
                throw ex;
            } finally {
                con.setAutoCommit(autoCommitOriginal);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Error guardando matriz de permisos.", ex);
        }
    }

    @Override
    public DashboardGerencialDto obtenerDashboardGerencial() {
        try (Connection con = dataSource.getConnection()) {
            BigDecimal ventasHoyUsd = BigDecimal.ZERO;
            BigDecimal ventasHoyBs = BigDecimal.ZERO;
            BigDecimal cortesiasHoyUsd = BigDecimal.ZERO;
            BigDecimal cortesiasHoyBs = BigDecimal.ZERO;
            int pedidosHoy = 0;
            String sqlHoy = """
                    SELECT COALESCE(SUM(total), 0) AS total_usd,
                           COALESCE(SUM(COALESCE(NULLIF(total_bs, 0),
                               CASE WHEN tasa_cambio IS NOT NULL AND tasa_cambio > 0
                                    THEN ROUND(total * tasa_cambio, 2) ELSE 0.00 END)), 0) AS total_bs,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_usd), 0) FROM pedido_pagos pg
                               WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_usd,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_bs), 0) FROM pedido_pagos pg
                               WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_bs,
                           COUNT(id) AS cant
                    FROM pedidos
                    WHERE estado = 'FINALIZADO'
                      AND fecha >= CURRENT_DATE()
                      AND fecha < DATE_ADD(CURRENT_DATE(), INTERVAL 1 DAY)
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlHoy);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ventasHoyUsd = rs.getBigDecimal("total_usd");
                    ventasHoyBs = rs.getBigDecimal("total_bs");
                    cortesiasHoyUsd = rs.getBigDecimal("cortesia_usd");
                    cortesiasHoyBs = rs.getBigDecimal("cortesia_bs");
                    pedidosHoy = rs.getInt("cant");
                }
            }

            BigDecimal ventasHistUsd = BigDecimal.ZERO;
            BigDecimal ventasHistBs = BigDecimal.ZERO;
            BigDecimal cortesiasHistUsd = BigDecimal.ZERO;
            BigDecimal cortesiasHistBs = BigDecimal.ZERO;
            int pedidosHist = 0;
            String sqlHist = """
                    SELECT COALESCE(SUM(total), 0) AS total_usd,
                           COALESCE(SUM(COALESCE(NULLIF(total_bs, 0),
                               CASE WHEN tasa_cambio IS NOT NULL AND tasa_cambio > 0
                                    THEN ROUND(total * tasa_cambio, 2) ELSE 0.00 END)), 0) AS total_bs,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_usd), 0) FROM pedido_pagos pg
                               WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_usd,
                           COALESCE(SUM((SELECT COALESCE(SUM(pg.monto_bs), 0) FROM pedido_pagos pg
                               WHERE pg.id_pedido = pedidos.id AND pg.metodo_pago = 'CORTESIA')), 0) AS cortesia_bs,
                           COUNT(id) AS cant
                    FROM pedidos
                    WHERE estado = 'FINALIZADO'
                    """;
            try (PreparedStatement ps = con.prepareStatement(sqlHist);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ventasHistUsd = rs.getBigDecimal("total_usd");
                    ventasHistBs = rs.getBigDecimal("total_bs");
                    cortesiasHistUsd = rs.getBigDecimal("cortesia_usd");
                    cortesiasHistBs = rs.getBigDecimal("cortesia_bs");
                    pedidosHist = rs.getInt("cant");
                }
            }

            int totalClientes = scalarInt(con, "SELECT COUNT(*) FROM clientes");
            int mesasOcupadas = scalarInt(con, "SELECT COUNT(*) FROM pedidos WHERE estado = 'PENDIENTE'");

            List<ItemEstadisticaDto> topPlatos = consultarItemsEstadistica(con, """
                    SELECT dp.nombre AS nombre,
                           COALESCE(SUM(dp.cantidad), 0) AS cant,
                           COALESCE(SUM(ROUND(dp.precio * dp.cantidad, 2)), 0) AS total_usd,
                           COALESCE(SUM(ROUND(dp.precio * dp.cantidad * COALESCE(NULLIF(p.tasa_cambio, 0), 0), 2)), 0) AS total_bs
                    FROM detalle_pedidos dp
                    INNER JOIN pedidos p ON p.id = dp.id_pedido
                    WHERE p.estado = 'FINALIZADO'
                    GROUP BY dp.nombre
                    ORDER BY cant DESC, total_usd DESC
                    LIMIT 10
                    """);

            List<ItemEstadisticaDto> topSalas = consultarItemsEstadistica(con, """
                    SELECT COALESCE(s.nombre, 'Pedido rápido') AS nombre,
                           COUNT(p.id) AS cant,
                           COALESCE(SUM(p.total), 0) AS total_usd,
                           COALESCE(SUM(p.total_bs), 0) AS total_bs
                    FROM pedidos p
                    LEFT JOIN salas s ON s.id = p.id_sala
                    WHERE p.estado = 'FINALIZADO'
                    GROUP BY COALESCE(s.nombre, 'Pedido rápido')
                    ORDER BY total_usd DESC
                    LIMIT 10
                    """);

            List<ItemEstadisticaDto> mesoneros = consultarItemsEstadistica(con, """
                    SELECT COALESCE(NULLIF(TRIM(p.mesonero_nombre), ''), NULLIF(TRIM(p.usuario), ''), 'Caja') AS nombre,
                           COUNT(p.id) AS cant,
                           COALESCE(SUM(p.total), 0) AS total_usd,
                           COALESCE(SUM(p.total_bs), 0) AS total_bs
                    FROM pedidos p
                    WHERE p.estado = 'FINALIZADO'
                    GROUP BY COALESCE(NULLIF(TRIM(p.mesonero_nombre), ''), NULLIF(TRIM(p.usuario), ''), 'Caja')
                    ORDER BY total_usd DESC
                    LIMIT 15
                    """);

            List<ItemEstadisticaDto> pagosHoy = consultarItemsEstadistica(con, """
                    SELECT pg.metodo_pago AS nombre,
                           COUNT(pg.id) AS cant,
                           COALESCE(SUM(pg.monto_usd), 0) AS total_usd,
                           COALESCE(SUM(pg.monto_bs), 0) AS total_bs
                    FROM pedido_pagos pg
                    INNER JOIN pedidos p ON p.id = pg.id_pedido
                    WHERE p.estado = 'FINALIZADO'
                      AND p.fecha >= CURRENT_DATE()
                      AND p.fecha < DATE_ADD(CURRENT_DATE(), INTERVAL 1 DAY)
                    GROUP BY pg.metodo_pago
                    ORDER BY total_usd DESC
                    """);

            return new DashboardGerencialDto(
                    ventasHoyUsd, ventasHoyBs, cortesiasHoyUsd, cortesiasHoyBs, pedidosHoy,
                    ventasHistUsd, ventasHistBs, cortesiasHistUsd, cortesiasHistBs, pedidosHist,
                    totalClientes, mesasOcupadas,
                    topPlatos, topSalas, mesoneros, pagosHoy
            );
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando dashboard gerencial.", ex);
        }
    }

    private static int scalarInt(Connection con, String sql) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static List<ItemEstadisticaDto> consultarItemsEstadistica(Connection con, String sql) throws SQLException {
        List<ItemEstadisticaDto> lista = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lista.add(new ItemEstadisticaDto(
                        rs.getString("nombre"),
                        rs.getInt("cant"),
                        rs.getBigDecimal("total_usd"),
                        rs.getBigDecimal("total_bs")
                ));
            }
        }
        return lista;
    }

    @Override
    public ResumenVentasDto obtenerResumenVentas(LocalDate desde, LocalDate hasta, String usuarioEmisor) {
        String sqlTotales = """
                SELECT COUNT(id) AS pedidos,
                       COALESCE(SUM(total), 0) AS total_usd,
                       COALESCE(SUM(total_bs), 0) AS total_bs,
                       COALESCE(AVG(NULLIF(tasa_cambio, 0)), 0) AS tasa_prom
                FROM pedidos
                WHERE estado = 'FINALIZADO'
                  AND DATE(COALESCE(cerrada_en, fecha)) BETWEEN ? AND ?
                """;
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
        try (Connection con = dataSource.getConnection()) {
            BigDecimal totalUsd = BigDecimal.ZERO;
            BigDecimal totalBs = BigDecimal.ZERO;
            int pedidos = 0;
            BigDecimal tasaRef = BigDecimal.ZERO;
            try (PreparedStatement ps = con.prepareStatement(sqlTotales)) {
                ps.setDate(1, Date.valueOf(desde));
                ps.setDate(2, Date.valueOf(hasta));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        pedidos = rs.getInt("pedidos");
                        totalUsd = rs.getBigDecimal("total_usd");
                        totalBs = rs.getBigDecimal("total_bs");
                        tasaRef = rs.getBigDecimal("tasa_prom");
                    }
                }
            }
            List<ResumenMetodoPagoDto> metodos = new ArrayList<>();
            try (PreparedStatement ps = con.prepareStatement(sqlMetodos)) {
                ps.setDate(1, Date.valueOf(desde));
                ps.setDate(2, Date.valueOf(hasta));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        metodos.add(new ResumenMetodoPagoDto(
                                rs.getString("metodo"),
                                rs.getInt("cantidad"),
                                rs.getBigDecimal("total_usd"),
                                rs.getBigDecimal("total_bs")
                        ));
                    }
                }
            }
            return new ResumenVentasDto(
                    desde.toString(),
                    hasta.toString(),
                    totalUsd,
                    totalBs,
                    pedidos,
                    tasaRef,
                    metodos
            );
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando resumen de ventas.", ex);
        }
    }

    @Override
    public List<RegistroLibroVentaDto> consultarLibroVentas(LocalDate desde, LocalDate hasta) {
        String sql = """
                SELECT
                    p.id,
                    DATE(COALESCE(p.cerrada_en, p.fecha)) AS fecha_operacion,
                    p.cliente_documento,
                    p.cliente_nombre,
                    p.numero_control,
                    p.nc_numero_control,
                    p.estado,
                    p.total_bs,
                    p.subtotal_bs,
                    p.iva_bs,
                    p.iva_porcentaje,
                    p.tasa_cambio,
                    p.total AS total_usd,
                    p.subtotal AS subtotal_usd,
                    p.iva_monto AS iva_usd,
                    p.igtf_total_bs,
                    COALESCE(ex.total_exento_usd, 0.00) AS total_exento_usd
                FROM pedidos p
                LEFT JOIN (
                    SELECT id_pedido, SUM(precio * cantidad) AS total_exento_usd
                    FROM detalle_pedidos
                    WHERE aplica_iva = 0
                    GROUP BY id_pedido
                ) ex ON ex.id_pedido = p.id
                WHERE p.estado IN ('FINALIZADO', 'ANULADO')
                  AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                ORDER BY p.id ASC
                """;
        List<RegistroLibroVentaDto> registros = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(desde));
            ps.setDate(2, Date.valueOf(hasta));
            try (ResultSet rs = ps.executeQuery()) {
                int numOp = 1;
                while (rs.next()) {
                    registros.add(mapearRegistroLibroVenta(rs, numOp++, desde));
                }
            }
            return registros;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando libro de ventas SENIAT.", ex);
        }
    }

    private static RegistroLibroVentaDto mapearRegistroLibroVenta(ResultSet rs, int numOp, LocalDate fallbackFecha)
            throws SQLException {
        int idPedido = rs.getInt("id");
        Date fechaSql = rs.getDate("fecha_operacion");
        LocalDate fechaOperacion = fechaSql != null ? fechaSql.toLocalDate() : fallbackFecha;
        String docCliente = rs.getString("cliente_documento");
        String nombreCliente = rs.getString("cliente_nombre");
        String numControl = rs.getString("numero_control");
        String ncControl = rs.getString("nc_numero_control");
        String estado = rs.getString("estado");

        BigDecimal totalBs = rs.getBigDecimal("total_bs");
        BigDecimal subtotalBs = rs.getBigDecimal("subtotal_bs");
        BigDecimal ivaBs = rs.getBigDecimal("iva_bs");
        BigDecimal ivaPct = rs.getBigDecimal("iva_porcentaje");
        BigDecimal tasa = rs.getBigDecimal("tasa_cambio");
        BigDecimal totalUsd = rs.getBigDecimal("total_usd");
        BigDecimal subtotalUsd = rs.getBigDecimal("subtotal_usd");
        BigDecimal ivaUsd = rs.getBigDecimal("iva_usd");
        BigDecimal igtfBs = rs.getBigDecimal("igtf_total_bs");
        BigDecimal exentoUsd = rs.getBigDecimal("total_exento_usd");

        if (tasa == null || tasa.compareTo(BigDecimal.ZERO) <= 0) {
            tasa = TASA_SEGURIDAD;
        }
        if (ivaPct == null || ivaPct.compareTo(BigDecimal.ZERO) < 0) {
            ivaPct = IVA_DEFECTO;
        }

        boolean anulado = "ANULADO".equalsIgnoreCase(estado);
        String tipoTransaccion = anulado ? "03-ANU" : "01-REG";
        String nroFactura = String.format("%08d", idPedido);
        String facturaAfectada = anulado ? nroFactura : "";
        String nroNotaCredito = (ncControl != null && !ncControl.isBlank())
                ? ncControl.trim()
                : (anulado ? "NC-" + nroFactura : "");

        BigDecimal totalFinalBs;
        BigDecimal exentoFinalBs;
        BigDecimal baseFinalBs;
        BigDecimal ivaFinalBs;
        BigDecimal igtfFinalBs;

        if (anulado) {
            totalFinalBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            exentoFinalBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            baseFinalBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            ivaFinalBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            igtfFinalBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            nombreCliente = (nombreCliente != null && !nombreCliente.isBlank())
                    ? nombreCliente.trim() + " (ANULADA)"
                    : "ANULADA";
        } else {
            totalFinalBs = montoBs(totalBs, totalUsd, tasa);
            exentoFinalBs = (exentoUsd != null && exentoUsd.compareTo(BigDecimal.ZERO) > 0)
                    ? exentoUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            ivaFinalBs = (ivaBs != null && ivaBs.compareTo(BigDecimal.ZERO) >= 0)
                    ? ivaBs.setScale(2, RoundingMode.HALF_UP)
                    : (ivaUsd != null
                            ? ivaUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            if (subtotalBs != null && subtotalBs.compareTo(BigDecimal.ZERO) > 0) {
                baseFinalBs = subtotalBs.setScale(2, RoundingMode.HALF_UP)
                        .subtract(exentoFinalBs).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            } else if (subtotalUsd != null) {
                baseFinalBs = subtotalUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP)
                        .subtract(exentoFinalBs).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            } else {
                baseFinalBs = totalFinalBs.subtract(ivaFinalBs).subtract(exentoFinalBs)
                        .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            }
            igtfFinalBs = igtfBs != null
                    ? igtfBs.setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        return new RegistroLibroVentaDto(
                numOp,
                fechaOperacion.toString(),
                docCliente,
                nombreCliente,
                nroFactura,
                numControl != null ? numControl : "",
                "",
                nroNotaCredito,
                facturaAfectada,
                tipoTransaccion,
                totalFinalBs,
                exentoFinalBs,
                baseFinalBs,
                ivaPct,
                ivaFinalBs,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                "",
                igtfFinalBs
        );
    }

    private static BigDecimal montoBs(BigDecimal bs, BigDecimal usd, BigDecimal tasa) {
        if (bs != null && bs.compareTo(BigDecimal.ZERO) > 0) {
            return bs.setScale(2, RoundingMode.HALF_UP);
        }
        if (usd != null) {
            return usd.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public List<TicketAnuladoReporteDto> consultarTicketsAnulados(
            LocalDate desde, LocalDate hasta, Integer numMesa, String usuario, String tipo, String textoBusqueda) {
        StringBuilder sql = new StringBuilder("""
                SELECT p.id,
                       COALESCE(s.nombre, CASE WHEN p.tipo_pedido = 'RAPIDO' THEN 'Pedido rápido' ELSE 'General' END) AS sala,
                       p.num_mesa,
                       p.tipo_pedido,
                       p.usuario AS atendido_por,
                       p.fecha AS fecha_emision,
                       COALESCE(a.fecha_hora, p.cerrada_en, p.fecha) AS fecha_anulacion,
                       p.total,
                       p.total_bs,
                       p.tasa_cambio,
                       p.cliente_nombre,
                       p.cliente_documento,
                       COALESCE(a.usuario, 'Sistema') AS anulado_por,
                       COALESCE(a.motivo, 'Sin justificación registrada') AS motivo,
                       COALESCE(a.accion, 'ANULACION') AS accion_auditoria,
                       (SELECT COUNT(*) FROM pedido_pagos pg WHERE pg.id_pedido = p.id) AS cant_pagos
                FROM pedidos p
                LEFT JOIN salas s ON s.id = p.id_sala
                LEFT JOIN (
                    SELECT a1.id_pedido, a1.usuario, a1.motivo, a1.fecha_hora, a1.accion
                    FROM auditoria_pedidos a1
                    INNER JOIN (
                        SELECT id_pedido, MAX(id) AS max_id
                        FROM auditoria_pedidos
                        WHERE accion LIKE 'ANULACION%'
                        GROUP BY id_pedido
                    ) a2 ON a1.id = a2.max_id
                ) a ON p.id = a.id_pedido
                WHERE p.estado = 'ANULADO'
                """);
        List<Object> params = new ArrayList<>();
        if (desde != null) {
            sql.append(" AND DATE(COALESCE(a.fecha_hora, p.cerrada_en, p.fecha)) >= ?");
            params.add(Date.valueOf(desde));
        }
        if (hasta != null) {
            sql.append(" AND DATE(COALESCE(a.fecha_hora, p.cerrada_en, p.fecha)) <= ?");
            params.add(Date.valueOf(hasta));
        }
        if (numMesa != null) {
            if (numMesa <= 0) {
                sql.append(" AND (p.num_mesa <= 0 OR p.tipo_pedido = 'RAPIDO')");
            } else {
                sql.append(" AND p.num_mesa = ?");
                params.add(numMesa);
            }
        }
        if (usuario != null && !usuario.isBlank()) {
            sql.append(" AND (LOWER(COALESCE(a.usuario, '')) = LOWER(?) OR LOWER(COALESCE(p.usuario, '')) = LOWER(?))");
            params.add(usuario.trim());
            params.add(usuario.trim());
        }
        if ("SOLO_PENDIENTES_FUGAS".equalsIgnoreCase(tipo)) {
            sql.append(" AND (SELECT COUNT(*) FROM pedido_pagos pg WHERE pg.id_pedido = p.id) = 0");
        } else if ("SOLO_FACTURAS_COBRADAS".equalsIgnoreCase(tipo)) {
            sql.append(" AND (SELECT COUNT(*) FROM pedido_pagos pg WHERE pg.id_pedido = p.id) > 0");
        }
        if (textoBusqueda != null && !textoBusqueda.isBlank()) {
            String pattern = "%" + textoBusqueda.trim().toLowerCase(java.util.Locale.ROOT) + "%";
            sql.append(" AND (CAST(p.id AS CHAR) LIKE ? OR LOWER(COALESCE(a.motivo, '')) LIKE ? OR LOWER(COALESCE(p.cliente_nombre, '')) LIKE ? OR LOWER(COALESCE(p.cliente_documento, '')) LIKE ?)");
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        sql.append(" ORDER BY fecha_anulacion DESC, p.id DESC");

        List<TicketAnuladoReporteDto> lista = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp("fecha_anulacion");
                    lista.add(new TicketAnuladoReporteDto(
                            rs.getInt("id"),
                            rs.getString("sala"),
                            rs.getInt("num_mesa"),
                            rs.getString("tipo_pedido"),
                            rs.getString("atendido_por"),
                            rs.getString("fecha_emision"),
                            ts != null ? ts.getTime() : 0L,
                            rs.getBigDecimal("total"),
                            rs.getBigDecimal("total_bs"),
                            rs.getBigDecimal("tasa_cambio"),
                            rs.getString("cliente_nombre"),
                            rs.getString("cliente_documento"),
                            rs.getString("anulado_por"),
                            rs.getString("motivo"),
                            rs.getString("accion_auditoria"),
                            rs.getInt("cant_pagos") > 0
                    ));
                }
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando reporte de tickets anulados.", ex);
        }
    }

    @Override
    public List<String> listarUsuariosInvolucradosAnulados() {
        String sql = """
                SELECT DISTINCT usuario FROM (
                    SELECT usuario FROM auditoria_pedidos WHERE usuario IS NOT NULL AND usuario != ''
                    UNION
                    SELECT usuario FROM pedidos WHERE estado = 'ANULADO' AND usuario IS NOT NULL AND usuario != ''
                ) u ORDER BY usuario ASC
                """;
        List<String> usuarios = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                usuarios.add(rs.getString("usuario"));
            }
            return usuarios;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error listando usuarios involucrados en anulaciones.", ex);
        }
    }

    @Override
    public List<AuditoriaPedidoDto> listarAuditoriaPedidos(Integer idPedido, int limite) {
        int tope = Math.max(1, Math.min(500, limite));
        String sql = idPedido != null && idPedido > 0
                ? "SELECT id, id_pedido, accion, usuario, motivo, fecha_hora FROM auditoria_pedidos WHERE id_pedido = ? ORDER BY id DESC LIMIT ?"
                : "SELECT id, id_pedido, accion, usuario, motivo, fecha_hora FROM auditoria_pedidos ORDER BY id DESC LIMIT ?";
        List<AuditoriaPedidoDto> lista = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            if (idPedido != null && idPedido > 0) {
                ps.setInt(1, idPedido);
                ps.setInt(2, tope);
            } else {
                ps.setInt(1, tope);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new AuditoriaPedidoDto(
                            rs.getInt("id"),
                            rs.getInt("id_pedido"),
                            rs.getString("accion"),
                            rs.getString("usuario"),
                            rs.getString("motivo"),
                            "",
                            rs.getString("fecha_hora")
                    ));
                }
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando auditoría de pedidos.", ex);
        }
    }

    @Override
    public boolean registrarAuditoriaPedido(int idPedido, String accion, String motivo, String usuario) {
        if (idPedido <= 0) {
            return false;
        }
        String acc = sanitizarUtf8YTruncar(accion != null && !accion.isBlank() ? accion.trim().toUpperCase() : "ACCION", 50);
        String mot = sanitizarUtf8YTruncar(motivo != null ? motivo.trim() : "", 255);
        String usr = sanitizarUtf8YTruncar(usuario != null && !usuario.isBlank() ? usuario.trim() : "Sistema", 100);
        String sql = "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idPedido);
            ps.setString(2, acc);
            ps.setString(3, mot);
            ps.setString(4, usr);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error registrando auditoría de pedido #" + idPedido + ".", ex);
        }
    }

    private static String sanitizarUtf8YTruncar(String valor, int maxLen) {
        if (valor == null) return "";
        StringBuilder sb = new StringBuilder(valor.length());
        for (int i = 0; i < valor.length(); ) {
            int cp = valor.codePointAt(i);
            i += Character.charCount(cp);
            if (cp <= 0xFFFF) {
                sb.append((char) cp);
            }
        }
        String limpio = sb.toString().trim();
        return limpio.length() <= maxLen ? limpio : limpio.substring(0, maxLen);
    }

    @Override
    public List<MesoneroResumenDto> listarMesonerosActivos() {
        String sql = "SELECT id, cedula, nombre_completo, activo FROM mesoneros WHERE activo = 1 AND eliminado = 0 ORDER BY nombre_completo ASC";
        List<MesoneroResumenDto> lista = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lista.add(new MesoneroResumenDto(
                        rs.getInt("id"),
                        "",
                        rs.getString("nombre_completo"),
                        rs.getInt("activo") == 1
                ));
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error listando mesoneros activos.", ex);
        }
    }

    @Override
    public List<MesoneroDetalleDto> listarMesonerosTodos() {
        String sql = "SELECT id, nombre_completo, cedula, telefono, activo FROM mesoneros WHERE eliminado = 0 ORDER BY nombre_completo ASC";
        List<MesoneroDetalleDto> lista = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lista.add(new MesoneroDetalleDto(
                        rs.getInt("id"),
                        rs.getString("nombre_completo"),
                        rs.getString("cedula"),
                        rs.getString("telefono"),
                        rs.getInt("activo") == 1
                ));
            }
            return lista;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error listando mesoneros.", ex);
        }
    }

    @Override
    public MesoneroDetalleDto registrarMesonero(SolicitudMesoneroDto solicitud) {
        String sql = "INSERT INTO mesoneros (nombre_completo, cedula, telefono, activo, eliminado) VALUES (?, ?, ?, ?, 0)";
        try (Connection con = dataSource.getConnection()) {
            if (!solicitud.pin().isBlank()) {
                asegurarPinUnico(con, 0, solicitud.pin());
            }
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, solicitud.nombreCompleto());
                ps.setString(2, solicitud.cedula());
                ps.setString(3, solicitud.telefono());
                ps.setBoolean(4, solicitud.activo());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        int nuevoId = rs.getInt(1);
                        if (!solicitud.pin().isBlank()) {
                            guardarPinMesonero(con, nuevoId, solicitud.pin());
                        }
                        return new MesoneroDetalleDto(
                                nuevoId,
                                solicitud.nombreCompleto(),
                                solicitud.cedula(),
                                solicitud.telefono(),
                                solicitud.activo());
                    }
                }
            }
            throw new IllegalStateException("No se obtuvo el ID del mesonero registrado.");
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "Ya existe un mesonero con la cédula '" + solicitud.cedula() + "'.");
            }
            throw new IllegalStateException("No se pudo registrar el mesonero: " + ex.getMessage(), ex);
        }
    }

    @Override
    public MesoneroDetalleDto modificarMesonero(int id, SolicitudMesoneroDto solicitud) {
        String sql = "UPDATE mesoneros SET nombre_completo = ?, cedula = ?, telefono = ?, activo = ? WHERE id = ? AND eliminado = 0";
        try (Connection con = dataSource.getConnection()) {
            if (!solicitud.pin().isBlank()) {
                asegurarPinUnico(con, id, solicitud.pin());
            }
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, solicitud.nombreCompleto());
                ps.setString(2, solicitud.cedula());
                ps.setString(3, solicitud.telefono());
                ps.setBoolean(4, solicitud.activo());
                ps.setInt(5, id);
                if (ps.executeUpdate() == 0) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Mesonero no encontrado.");
                }
                if (!solicitud.pin().isBlank()) {
                    guardarPinMesonero(con, id, solicitud.pin());
                }
                return new MesoneroDetalleDto(
                        id, solicitud.nombreCompleto(), solicitud.cedula(), solicitud.telefono(), solicitud.activo());
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "Ya existe otro mesonero con la cédula '" + solicitud.cedula() + "'.");
            }
            throw new IllegalStateException("No se pudo actualizar el mesonero: " + ex.getMessage(), ex);
        }
    }

    private static void asegurarPinUnico(Connection con, int idExcluir, String pin) throws SQLException {
        String sql = "SELECT m.id, cs.valor AS pin_hash "
                + "FROM mesoneros m "
                + "INNER JOIN configuracion_sistema cs ON cs.clave = CONCAT('seguridad.mesonero.pin.', m.id) "
                + "WHERE m.eliminado = 0 AND m.id <> ?";
        char[] chars = pin.trim().toCharArray();
        CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idExcluir);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String hash = rs.getString("pin_hash");
                    if (hash != null && codificador.esHashSoportado(hash) && codificador.verificar(chars, hash)) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "El PIN ya está asignado a otro mesonero.");
                    }
                }
            }
        } finally {
            java.util.Arrays.fill(chars, '\0');
        }
    }

    private static void guardarPinMesonero(Connection con, int idMesonero, String pin) throws SQLException {
        char[] chars = pin.trim().toCharArray();
        try {
            String hash = new CodificadorContrasenaPbkdf2().hash(chars);
            String sqlPin = "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE valor = VALUES(valor)";
            try (PreparedStatement ps = con.prepareStatement(sqlPin)) {
                ps.setString(1, "seguridad.mesonero.pin." + idMesonero);
                ps.setString(2, hash);
                ps.setString(3, "PIN PBKDF2 de acceso PWA para mesonero #" + idMesonero);
                ps.executeUpdate();
            }
        } finally {
            java.util.Arrays.fill(chars, '\0');
        }
    }

    @Override
    public void cambiarEstadoMesonero(int id, boolean activo) {
        String sql = "UPDATE mesoneros SET activo = ? WHERE id = ? AND eliminado = 0";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setBoolean(1, activo);
            ps.setInt(2, id);
            if (ps.executeUpdate() == 0) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Mesonero no encontrado.");
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo cambiar el estado del mesonero: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void eliminarMesonero(int id) {
        String sql = "UPDATE mesoneros SET eliminado = 1 WHERE id = ? AND eliminado = 0";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() == 0) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Mesonero no encontrado.");
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo eliminar el mesonero: " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<ComandaCocinaRow> listarComandasPendientesCocina() {
        String sqlPedidos = """
                SELECT p.id, p.num_mesa, p.tipo_pedido, p.usuario, p.mesonero_nombre,
                       s.nombre AS sala_nombre,
                       TIMESTAMPDIFF(MINUTE, p.fecha, NOW()) AS minutos_transcurridos
                FROM pedidos p
                LEFT JOIN salas s ON p.id_sala = s.id
                WHERE p.estado = 'PENDIENTE' AND p.cerrada_en IS NULL
                ORDER BY p.id ASC
                """;
        String sqlItems = """
                SELECT d.id, d.nombre, d.cantidad, d.comentario, COALESCE(d.variantes, '') AS variantes
                FROM detalle_pedidos d
                WHERE d.id_pedido = ? AND COALESCE(d.enviar_cocina, 1) = 1
                ORDER BY d.id ASC
                """;
        List<ComandaCocinaRow> filas = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement psPed = con.prepareStatement(sqlPedidos);
             PreparedStatement psIt = con.prepareStatement(sqlItems);
             ResultSet rsPed = psPed.executeQuery()) {
            while (rsPed.next()) {
                int idPedido = rsPed.getInt("id");
                psIt.setInt(1, idPedido);
                List<ItemCocinaDto> items = new ArrayList<>();
                try (ResultSet rsIt = psIt.executeQuery()) {
                    while (rsIt.next()) {
                        items.add(new ItemCocinaDto(
                                rsIt.getInt("id"),
                                rsIt.getString("nombre"),
                                rsIt.getInt("cantidad"),
                                rsIt.getString("comentario"),
                                rsIt.getString("variantes"),
                                false
                        ));
                    }
                }
                if (!items.isEmpty()) {
                    long minutos = Math.max(0L, rsPed.getLong("minutos_transcurridos"));
                    String mesonero = rsPed.getString("mesonero_nombre");
                    String usuario = rsPed.getString("usuario");
                    filas.add(new ComandaCocinaRow(
                            idPedido,
                            rsPed.getInt("num_mesa"),
                            rsPed.getString("tipo_pedido"),
                            rsPed.getString("sala_nombre"),
                            (mesonero != null && !mesonero.isBlank()) ? mesonero : (usuario != null ? usuario : "Caja"),
                            minutos,
                            items
                    ));
                }
            }
            return filas;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error consultando comandas de cocina.", ex);
        }
    }

    @Override
    public Optional<PreferenciaTablaDto> cargarPreferenciaTabla(int usuarioId, String tablaClave) {
        String sql = "SELECT layout_json FROM preferencias_tabla WHERE usuario_id = ? AND tabla_clave = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, usuarioId);
            ps.setString(2, tablaClave);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new PreferenciaTablaDto(tablaClave, rs.getString("layout_json")));
                }
            }
            return Optional.empty();
        } catch (SQLException ex) {
            throw new IllegalStateException("Error cargando preferencia de tabla.", ex);
        }
    }

    @Override
    public void guardarPreferenciaTabla(int usuarioId, String tablaClave, String layoutJson) {
        String sql = """
                INSERT INTO preferencias_tabla (usuario_id, tabla_clave, layout_json)
                VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE layout_json = VALUES(layout_json), actualizado_en = CURRENT_TIMESTAMP
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, usuarioId);
            ps.setString(2, tablaClave);
            ps.setString(3, layoutJson);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Error guardando preferencia de tabla.", ex);
        }
    }

    @Override
    public Map<String, String> cargarClavesPrefijo(String prefijo) {
        String sql = "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE ?";
        Map<String, String> mapa = new LinkedHashMap<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, prefijo + "%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    mapa.put(rs.getString("clave"), rs.getString("valor"));
                }
            }
            return mapa;
        } catch (SQLException ex) {
            throw new IllegalStateException("Error cargando claves de configuración.", ex);
        }
    }

    @Override
    public void guardarClaveSistema(String clave, String valor) {
        String sql = """
                INSERT INTO configuracion_sistema (clave, valor) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE valor = VALUES(valor)
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, clave);
            ps.setString(2, valor);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Error guardando clave de configuración.", ex);
        }
    }

    @Override
    public List<ItemInventarioDto> listarInventario() {
        String sql = """
                SELECT p.id, p.nombre, COALESCE(c.nombre, 'Sin categoría') AS categoria_nombre,
                       p.stock_actual, p.stock_minimo,
                       COALESCE(v.total_vendido, 0) AS total_vendido,
                       COALESCE(m.entradas_mov, 0) AS entradas_mov,
                       COALESCE(m.delta_total, 0) AS delta_total
                FROM platos p
                LEFT JOIN plato_categoria pc ON pc.nombre_clave = p.nombre_clave
                LEFT JOIN categorias c ON c.id = pc.id_categoria
                LEFT JOIN (
                    SELECT dp.id_plato, SUM(dp.cantidad) AS total_vendido
                    FROM detalle_pedidos dp
                    INNER JOIN pedidos ped ON ped.id = dp.id_pedido
                    WHERE ped.estado = 'FINALIZADO' AND dp.id_plato IS NOT NULL
                    GROUP BY dp.id_plato
                ) v ON v.id_plato = p.id
                LEFT JOIN (
                    SELECT id_plato,
                           COALESCE(SUM(CASE WHEN tipo = 'ENTRADA' THEN cantidad_delta ELSE 0 END), 0) AS entradas_mov,
                           COALESCE(SUM(cantidad_delta), 0) AS delta_total
                    FROM inventario_movimientos
                    GROUP BY id_plato
                ) m ON m.id_plato = p.id
                WHERE p.activo = 1 AND p.controla_stock = 1
                ORDER BY (p.stock_actual <= p.stock_minimo) DESC, p.stock_actual ASC, p.nombre ASC
                """;
        List<ItemInventarioDto> salida = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int stockActual = rs.getInt("stock_actual");
                int stockMinimo = rs.getInt("stock_minimo");
                int entradasMov = rs.getInt("entradas_mov");
                int deltaTotal = rs.getInt("delta_total");
                int stockInicial = stockActual - deltaTotal;
                int totalEntradas = Math.max(0, stockInicial) + entradasMov;
                salida.add(new ItemInventarioDto(
                        rs.getInt("id"),
                        rs.getString("nombre"),
                        rs.getString("categoria_nombre"),
                        stockActual,
                        stockMinimo,
                        stockActual <= stockMinimo,
                        stockActual < 0,
                        rs.getInt("total_vendido"),
                        totalEntradas
                ));
            }
            return salida;
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando inventario de productos.", ex);
        }
    }

    @Override
    public List<ItemVentaProductoDto> listarVentasPorProducto(
            LocalDate desde, LocalDate hasta, boolean soloControlStock) {
        String filtroStock = soloControlStock ? "  AND COALESCE(pl.controla_stock, 0) = 1\n" : "";
        String sql = """
                SELECT dp.nombre AS nombre,
                       COALESCE(cat.nombre, 'Sin categoría') AS categoria_nombre,
                       COALESCE(SUM(dp.cantidad), 0) AS cantidad,
                       COALESCE(SUM(ROUND(dp.precio * dp.cantidad, 2)), 0) AS total_usd,
                       COALESCE(SUM(ROUND(dp.precio * dp.cantidad * COALESCE(NULLIF(p.tasa_cambio, 0), 0), 2)), 0) AS total_bs,
                       COALESCE(MAX(pl.controla_stock), 0) AS controla_stock
                FROM detalle_pedidos dp
                INNER JOIN pedidos p ON p.id = dp.id_pedido
                LEFT JOIN platos pl ON pl.id = dp.id_plato
                LEFT JOIN (
                    SELECT pc.nombre_clave, MIN(c.nombre) AS nombre
                    FROM plato_categoria pc
                    INNER JOIN categorias c ON c.id = pc.id_categoria
                    GROUP BY pc.nombre_clave
                ) cat ON cat.nombre_clave = dp.nombre_clave
                WHERE p.estado = 'FINALIZADO'
                  AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                """ + filtroStock + """
                GROUP BY dp.nombre, cat.nombre
                ORDER BY cantidad DESC, total_usd DESC, dp.nombre ASC
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(desde));
            ps.setDate(2, Date.valueOf(hasta));
            List<ItemVentaProductoDto> salida = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    salida.add(new ItemVentaProductoDto(
                            rs.getString("nombre"),
                            rs.getString("categoria_nombre"),
                            rs.getInt("cantidad"),
                            rs.getBigDecimal("total_usd"),
                            rs.getBigDecimal("total_bs"),
                            rs.getInt("controla_stock") == 1
                    ));
                }
            }
            return salida;
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consolidando ventas por producto.", ex);
        }
    }

    @Override
    public List<ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(LocalDate desde, LocalDate hasta) {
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
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            if (filtrarFechas) {
                ps.setObject(1, desde);
                ps.setObject(2, hasta);
            }
            List<ItemEstadisticaMesoneroDto> salida = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    salida.add(new ItemEstadisticaMesoneroDto(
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
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando estadísticas de mesoneros.", ex);
        }
    }

    @Override
    public MovimientoInventarioDto registrarMovimientoInventario(
            SolicitudMovimientoInventarioDto solicitud, String usuario) {
        String actor = (usuario == null || usuario.isBlank()) ? "sistema" : usuario.trim();
        if (actor.length() > 100) {
            actor = actor.substring(0, 100);
        }
        String motivo = solicitud.motivo() == null ? "" : solicitud.motivo().trim();
        if (motivo.length() > 255) {
            motivo = motivo.substring(0, 255);
        }
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                String nombrePlato;
                int stockAnterior;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT nombre, controla_stock, stock_actual FROM platos WHERE id = ? FOR UPDATE")) {
                    ps.setInt(1, solicitud.idPlato());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Producto no encontrado: #" + solicitud.idPlato());
                        }
                        if (rs.getInt("controla_stock") == 0) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "El plato \"" + rs.getString("nombre") + "\" no tiene control de inventario activo.");
                        }
                        nombrePlato = rs.getString("nombre");
                        stockAnterior = rs.getInt("stock_actual");
                    }
                }
                int stockNuevo = stockAnterior + solicitud.cantidad();
                try (PreparedStatement ps = con.prepareStatement("UPDATE platos SET stock_actual = ? WHERE id = ?")) {
                    ps.setInt(1, stockNuevo);
                    ps.setInt(2, solicitud.idPlato());
                    ps.executeUpdate();
                }
                long idMovimiento;
                try (PreparedStatement ps = con.prepareStatement("""
                        INSERT INTO inventario_movimientos
                            (id_plato, tipo, cantidad_delta, stock_anterior, stock_nuevo, referencia_pedido_id, motivo, usuario)
                        VALUES (?, ?, ?, ?, ?, NULL, ?, ?)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, solicitud.idPlato());
                    ps.setString(2, solicitud.tipo());
                    ps.setInt(3, solicitud.cantidad());
                    ps.setInt(4, stockAnterior);
                    ps.setInt(5, stockNuevo);
                    ps.setString(6, motivo);
                    ps.setString(7, actor);
                    ps.executeUpdate();
                    try (ResultSet rsKeys = ps.getGeneratedKeys()) {
                        if (!rsKeys.next()) {
                            throw new SQLException("No se generó ID para el movimiento de inventario.");
                        }
                        idMovimiento = rsKeys.getLong(1);
                    }
                }
                String creadoEn = "";
                try (PreparedStatement ps = con.prepareStatement("SELECT creado_en FROM inventario_movimientos WHERE id = ?")) {
                    ps.setLong(1, idMovimiento);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            Timestamp ts = rs.getTimestamp("creado_en");
                            if (ts != null) {
                                creadoEn = ts.toLocalDateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                            }
                        }
                    }
                }
                con.commit();
                return new MovimientoInventarioDto(
                        idMovimiento,
                        solicitud.idPlato(),
                        nombrePlato,
                        solicitud.tipo(),
                        solicitud.cantidad(),
                        stockAnterior,
                        stockNuevo,
                        null,
                        motivo,
                        actor,
                        creadoEn
                );
            } catch (SQLException | RuntimeException ex) {
                try {
                    con.rollback();
                } catch (SQLException rollback) {
                    ex.addSuppressed(rollback);
                }
                if (ex instanceof ExcepcionApi api) {
                    throw api;
                }
                if (ex instanceof SQLException sqlEx) {
                    throw ErroresJdbcBackend.traducirErrorSql("Error registrando movimiento de inventario.", sqlEx);
                }
                throw ex;
            } finally {
                try {
                    con.setAutoCommit(true);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error conectando para registrar movimiento de inventario.", ex);
        }
    }

    @Override
    public List<MovimientoInventarioDto> listarMovimientosInventario(Integer idPlato, int limite) {
        int maxFilas = Math.max(1, Math.min(limite, 500));
        String sql = """
                SELECT m.id, m.id_plato, p.nombre AS nombre_plato, m.tipo,
                       m.cantidad_delta, m.stock_anterior, m.stock_nuevo,
                       m.referencia_pedido_id, m.motivo, m.usuario, m.creado_en
                FROM inventario_movimientos m
                JOIN platos p ON p.id = m.id_plato
                WHERE (? IS NULL OR m.id_plato = ?)
                ORDER BY m.id DESC
                LIMIT ?
                """;
        List<MovimientoInventarioDto> salida = new ArrayList<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            if (idPlato == null || idPlato <= 0) {
                ps.setNull(1, Types.INTEGER);
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(1, idPlato);
                ps.setInt(2, idPlato);
            }
            ps.setInt(3, maxFilas);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp("creado_en");
                    int refPedidoRaw = rs.getInt("referencia_pedido_id");
                    Integer refPedido = rs.wasNull() ? null : refPedidoRaw;
                    salida.add(new MovimientoInventarioDto(
                            rs.getLong("id"),
                            rs.getInt("id_plato"),
                            rs.getString("nombre_plato"),
                            rs.getString("tipo"),
                            rs.getInt("cantidad_delta"),
                            rs.getInt("stock_anterior"),
                            rs.getInt("stock_nuevo"),
                            refPedido,
                            rs.getString("motivo"),
                            rs.getString("usuario"),
                            ts == null ? "" : ts.toLocalDateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    ));
                }
            }
            return salida;
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando historial de inventario.", ex);
        }
    }
}
