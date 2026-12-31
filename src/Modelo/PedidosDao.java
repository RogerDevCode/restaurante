package Modelo;

import infraestructura.ProveedorConexionJdbc;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.logging.Level;
import java.util.logging.Logger;
import Servicio.CalculoMonetarioPedido;
import Servicio.CalculoMonetarioPedido.CalculoPedido;

public class PedidosDao implements PedidosRepositorio {
    private static final Logger LOGGER = Logger.getLogger(PedidosDao.class.getName());
    private final ProveedorConexionJdbc conexiones;

    public PedidosDao() {
        this(new ProveedorConexionJdbc());
    }

    public PedidosDao(ProveedorConexionJdbc conexiones) {
        if (conexiones == null) {
            throw ErrorAplicacionException.validacion("El proveedor de conexiones es obligatorio.");
        }
        this.conexiones = conexiones;
    }

    public int verificarStado(int mesa, int id_sala) {
        if (mesa <= 0 || id_sala <= 0) {
            throw ErrorAplicacionException.validacion("La sala y el número de mesa deben ser válidos.");
        }
        int id_pedido = 0;
        String sql = """
            SELECT id
            FROM pedidos
            WHERE num_mesa = ? AND id_sala = ? AND estado = ? AND cerrada_en IS NULL
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, mesa);
            sentencia.setInt(2, id_sala);
            sentencia.setString(3, "PENDIENTE");
            try (ResultSet resultados = sentencia.executeQuery()) {
                if (resultados.next()) {
                    id_pedido = resultados.getInt("id");
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo consultar el estado de la mesa.", ex);
        }
        return id_pedido;
    }

    @Override
    public int registrarPedidoCompleto(Pedidos pedido, List<DetallePedido> detalles) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, true).idPedido();
    }

    @Override
    public ResultadoPedidoComanda registrarPedidoCompletoConMarcha(Pedidos pedido, List<DetallePedido> detalles) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, true);
    }

    @Override
    public ResultadoPedidoComanda registrarPedidoCompletoConMarcha(
            Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda) {
        validarEstructuraPedido(pedido, detalles);

        String sqlPedido = """
            INSERT INTO pedidos (id_sala, num_mesa, tipo_pedido, subtotal, iva_porcentaje, iva_monto, total, usuario, tasa_cambio, subtotal_bs, iva_bs, total_bs, id_mesonero, mesonero_nombre, version_precio)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)
            """;
        String sqlDetalle = """
            INSERT INTO detalle_pedidos (nombre, precio, cantidad, comentario, id_pedido, aplica_iva, id_plato, moneda_base, precio_incluye_iva, iva_porcentaje, variantes, enviar_cocina)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        try (Connection conexion = conexiones.getConnection()) {
            boolean autoCommitPrevio = conexion.getAutoCommit();
            try {
                conexion.setAutoCommit(false);
                if (!pedido.esPedidoRapido()) {
                    MesasUnidasJdbcHelper.verificarMesaNoUnidaFisicamente(
                            conexion, pedido.getId_sala(), pedido.getNum_mesa());
                    MetadatosMesaJdbcHelper.limpiarPorLimpiarAlAbrir(
                            conexion, pedido.getId_sala(), pedido.getNum_mesa());
                }
                calcularYConsolidarSnapshot(conexion, pedido, detalles);
                componerVariantesSiHayIds(conexion, detalles);

                int idPedido;
                try (PreparedStatement sentenciaPedido = conexion.prepareStatement(sqlPedido, Statement.RETURN_GENERATED_KEYS)) {
                    boolean pedidoRapido = pedido.esPedidoRapido();
                    if (pedidoRapido) {
                        sentenciaPedido.setNull(1, java.sql.Types.INTEGER);
                        sentenciaPedido.setNull(2, java.sql.Types.INTEGER);
                    } else {
                        sentenciaPedido.setInt(1, pedido.getId_sala());
                        sentenciaPedido.setInt(2, pedido.getNum_mesa());
                    }
                    sentenciaPedido.setString(3, pedido.getTipoPedido());
                    sentenciaPedido.setBigDecimal(4, importePersistible(pedido.getSubtotal(), "El subtotal del pedido"));
                    sentenciaPedido.setBigDecimal(5, pedido.getIvaPorcentaje() != null ? pedido.getIvaPorcentaje() : BigDecimal.ZERO);
                    sentenciaPedido.setBigDecimal(6, pedido.getIvaMonto() != null ? pedido.getIvaMonto() : BigDecimal.ZERO);
                    sentenciaPedido.setBigDecimal(7, importePersistible(pedido.getTotalDecimal(), "El total del pedido"));
                    sentenciaPedido.setString(8, pedido.getUsuario());
                    sentenciaPedido.setBigDecimal(9, pedido.getTasaCambio());
                    sentenciaPedido.setBigDecimal(10, pedido.getSubtotalBs());
                    sentenciaPedido.setBigDecimal(11, pedido.getIvaBs());
                    sentenciaPedido.setBigDecimal(12, pedido.getTotalBs());
                    if (pedido.getIdMesonero() != null && pedido.getIdMesonero() > 0) {
                        sentenciaPedido.setInt(13, pedido.getIdMesonero());
                    } else {
                        sentenciaPedido.setNull(13, java.sql.Types.INTEGER);
                    }
                    sentenciaPedido.setString(14, pedido.getMesoneroNombre());
                    if (sentenciaPedido.executeUpdate() != 1) {
                        throw new SQLException("No se pudo insertar el encabezado del pedido.");
                    }
                    try (ResultSet claves = sentenciaPedido.getGeneratedKeys()) {
                        if (!claves.next()) {
                            throw new SQLException("La base de datos no devolvió el ID del pedido.");
                        }
                        idPedido = claves.getInt(1);
                        if (idPedido <= 0) {
                            throw new SQLException("La base de datos devolvió un ID de pedido no válido.");
                        }
                    }
                }

                try (PreparedStatement sentenciaDetalle = conexion.prepareStatement(sqlDetalle)) {
                    for (DetallePedido detalle : detalles) {
                        sentenciaDetalle.setString(1, detalle.getNombre());
                        sentenciaDetalle.setBigDecimal(2, importePersistible(
                                detalle.getPrecioDecimal(), "El precio de cada plato"));
                        sentenciaDetalle.setInt(3, detalle.getCantidad());
                        sentenciaDetalle.setString(4, detalle.getComentario() != null ? detalle.getComentario() : "");
                        sentenciaDetalle.setInt(5, idPedido);
                        sentenciaDetalle.setBoolean(6, detalle.getAplicaIva());
                        if (detalle.getIdPlato() != null && detalle.getIdPlato() > 0) {
                            sentenciaDetalle.setInt(7, detalle.getIdPlato());
                        } else {
                            sentenciaDetalle.setNull(7, java.sql.Types.INTEGER);
                        }
                        sentenciaDetalle.setString(8, detalle.getMonedaBase());
                        if (detalle.getPrecioIncluyeIva() != null) {
                            sentenciaDetalle.setInt(9, detalle.getPrecioIncluyeIva() ? 1 : 0);
                        } else {
                            sentenciaDetalle.setNull(9, java.sql.Types.TINYINT);
                        }
                        if (detalle.getIvaPorcentaje() != null) {
                            sentenciaDetalle.setBigDecimal(10, detalle.getIvaPorcentaje());
                        } else {
                            sentenciaDetalle.setNull(10, java.sql.Types.DECIMAL);
                        }
                        sentenciaDetalle.setString(11, detalle.getVariantes());
                        sentenciaDetalle.setBoolean(12, detalle.isEnviarCocina());
                        if (sentenciaDetalle.executeUpdate() != 1) {
                            throw new SQLException("No se pudo insertar uno de los detalles del pedido.");
                        }
                    }
                }

                aplicarSalidaComandaInventario(conexion, idPedido, detalles, pedido.getUsuario());

                ComandaMarcha marcha = null;
                if (imprimirComanda) {
                    List<MovimientoComanda> movimientosIniciales = detalles.stream()
                            .filter(det -> det.isEnviarCocina())
                            .map(det -> MovimientoComanda.desde(MovimientoComanda.Accion.PREPARAR, det, det.getCantidad()))
                            .toList();
                    if (!movimientosIniciales.isEmpty()) {
                        marcha = insertarComandaMarcha(
                                conexion, idPedido, ComandaMarcha.Tipo.INICIAL, pedido.getUsuario(), movimientosIniciales);
                    }
                }
                conexion.commit();
                return new ResultadoPedidoComanda(idPedido, true, marcha);
            } catch (SQLException | RuntimeException error) {
                try {
                    conexion.rollback();
                } catch (SQLException errorRollback) {
                    error.addSuppressed(errorRollback);
                }
                if (error instanceof SQLException errorSql) {
                    String mensaje = errorSql.getMessage();
                    if (errorSql.getErrorCode() == 1062
                            && mensaje != null
                            && mensaje.contains("uq_pedidos_mesa_pendiente")) {
                        throw new PedidoPendienteExistenteException(pedido.getNum_mesa(), errorSql);
                    }
                    if (errorSql.getErrorCode() == 1054 && mensaje != null && mensaje.contains("aplica_iva")) {
                        throw new DataAccessException("La base de datos requiere la migración fiscal de detalles antes de guardar pedidos.", errorSql);
                    }
                    if (errorSql.getErrorCode() == 1054) throw new DataAccessException(
                            "La base de datos requiere aplicar la migración antes de guardar comandas.", errorSql);
                    throw new DataAccessException("No se pudo guardar el pedido completo.", errorSql);
                }
                throw new ErrorAplicacionException("Falló el guardado completo del pedido.", error);
            } finally {
                try {
                    conexion.setAutoCommit(autoCommitPrevio);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo abrir la conexión para guardar el pedido.", ex);
        }
    }

    @Override
    public boolean actualizarPedidoCompleto(int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedidoModificado, detallesNuevos, true).guardado();
    }

    @Override
    public ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedidoModificado, detallesNuevos, true);
    }

    @Override
    public ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos, boolean imprimirComanda) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedidoModificado, detallesNuevos, imprimirComanda, false, null);
    }

    @Override
    public ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos,
            boolean imprimirComanda, boolean imprimirEnCliente,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        validarEstructuraPedido(pedidoModificado, detallesNuevos);
        
        String sqlUpdatePedido = """
            UPDATE pedidos SET subtotal = ?, iva_porcentaje = ?, iva_monto = ?, total = ?, 
            tasa_cambio = ?, subtotal_bs = ?, iva_bs = ?, total_bs = ?, id_mesonero = ?, mesonero_nombre = ?,
            version_precio = version_precio + 1
            WHERE id = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL
            """;
        String sqlDeleteDetalles = "DELETE FROM detalle_pedidos WHERE id_pedido = ?";
        String sqlInsertDetalle = """
            INSERT INTO detalle_pedidos (nombre, precio, cantidad, comentario, id_pedido, aplica_iva, id_plato, moneda_base, precio_incluye_iva, iva_porcentaje, variantes, enviar_cocina)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        
        try (Connection conexion = conexiones.getConnection()) {
            boolean autoCommitPrevio = conexion.getAutoCommit();
            conexion.setAutoCommit(false);
            List<MovimientoComanda> movimientosComanda;
            boolean primeraMarcha;
            try {
                bloquearPedidoPendiente(conexion, idPedido);
                calcularYConsolidarSnapshot(conexion, pedidoModificado, detallesNuevos);
                componerVariantesSiHayIds(conexion, detallesNuevos);
                List<MovimientoComanda> historial = leerMovimientosComanda(conexion, idPedido);
                primeraMarcha = historial.isEmpty();
                List<DetallePedido> enviados = ComandaMarcha.componerEstadoEnviado(historial);
                movimientosComanda = ComandaMarcha.calcularDiferencias(enviados, detallesNuevos);
            } catch (SQLException | RuntimeException ex) {
                try {
                    conexion.rollback();
                } catch (SQLException falloRollback) {
                    ex.addSuppressed(falloRollback);
                }
                try {
                    conexion.setAutoCommit(autoCommitPrevio);
                } catch (SQLException ignored) {
                }
                throw ex;
            }

            ComandaMarcha marchaGenerada = null;
            try (PreparedStatement updatePed = conexion.prepareStatement(sqlUpdatePedido);
                 PreparedStatement delDetalles = conexion.prepareStatement(sqlDeleteDetalles);
                 PreparedStatement insDetalle = conexion.prepareStatement(sqlInsertDetalle)) {
                
                updatePed.setBigDecimal(1, pedidoModificado.getSubtotal());
                updatePed.setBigDecimal(2, pedidoModificado.getIvaPorcentaje());
                updatePed.setBigDecimal(3, pedidoModificado.getIvaMonto());
                updatePed.setBigDecimal(4, pedidoModificado.getTotalDecimal());
                updatePed.setBigDecimal(5, pedidoModificado.getTasaCambio());
                updatePed.setBigDecimal(6, pedidoModificado.getSubtotalBs());
                updatePed.setBigDecimal(7, pedidoModificado.getIvaBs());
                updatePed.setBigDecimal(8, pedidoModificado.getTotalBs());
                if (pedidoModificado.getIdMesonero() != null && pedidoModificado.getIdMesonero() > 0) {
                    updatePed.setInt(9, pedidoModificado.getIdMesonero());
                    updatePed.setString(10, pedidoModificado.getMesoneroNombre());
                } else {
                    updatePed.setNull(9, java.sql.Types.INTEGER);
                    updatePed.setNull(10, java.sql.Types.VARCHAR);
                }
                updatePed.setInt(11, idPedido);
                
                int filasAfectadas = updatePed.executeUpdate();
                if (filasAfectadas == 0) {
                    throw new SQLException("El pedido ya no existe, no está PENDIENTE o ya ha sido cerrado.");
                }

                Map<Integer, Integer> cantidadesPrevias = leerCantidadesPorPlatoPedido(conexion, idPedido);
                String resumenRetiros = detectarRetirosDetalles(leerDetallesPersistidos(conexion, idPedido), detallesNuevos);

                delDetalles.setInt(1, idPedido);
                delDetalles.executeUpdate();
                
                for (DetallePedido det : detallesNuevos) {
                    insDetalle.setString(1, det.getNombre());
                    insDetalle.setBigDecimal(2, det.getPrecioDecimal());
                    insDetalle.setInt(3, det.getCantidad());
                    insDetalle.setString(4, det.getComentario() == null ? "" : det.getComentario());
                    insDetalle.setInt(5, idPedido);
                    insDetalle.setBoolean(6, det.getAplicaIva());
                    if (det.getIdPlato() != null && det.getIdPlato() > 0) {
                        insDetalle.setInt(7, det.getIdPlato());
                    } else {
                        insDetalle.setNull(7, java.sql.Types.INTEGER);
                    }
                    insDetalle.setString(8, det.getMonedaBase());
                    if (det.getPrecioIncluyeIva() != null) {
                        insDetalle.setInt(9, det.getPrecioIncluyeIva() ? 1 : 0);
                    } else {
                        insDetalle.setNull(9, java.sql.Types.TINYINT);
                    }
                    if (det.getIvaPorcentaje() != null) {
                        insDetalle.setBigDecimal(10, det.getIvaPorcentaje());
                    } else {
                        insDetalle.setNull(10, java.sql.Types.DECIMAL);
                    }
                    insDetalle.setString(11, det.getVariantes());
                    insDetalle.setBoolean(12, det.isEnviarCocina());
                    insDetalle.addBatch();
                }
                insDetalle.executeBatch();
                aplicarDeltasModificacionInventario(
                        conexion, idPedido, cantidadesPrevias, detallesNuevos, pedidoModificado.getUsuario());
                if (imprimirComanda && !movimientosComanda.isEmpty()) {
                    boolean tieneRetiro = movimientosComanda.stream()
                            .anyMatch(m -> m.accion() == MovimientoComanda.Accion.RETIRAR);
                    marchaGenerada = insertarComandaMarcha(conexion, idPedido,
                            primeraMarcha ? ComandaMarcha.Tipo.INICIAL
                                    : (tieneRetiro ? ComandaMarcha.Tipo.AJUSTE : ComandaMarcha.Tipo.INCREMENTO),
                            pedidoModificado.getUsuario(), movimientosComanda);
                }
                if (resumenRetiros != null || (supervisor != null && supervisor.tieneSupervisor())) {
                    String motivoAud = supervisor != null && supervisor.tieneSupervisor()
                            ? com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.formatear(
                                    null, supervisor.supervisorNombre(), supervisor.supervisorId(),
                                    supervisor.motivo(), resumenRetiros,
                                    com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS)
                            : com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.truncar(
                                    resumenRetiros != null ? resumenRetiros : "Retiro de ítems",
                                    com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                    String actorAud = pedidoModificado.getUsuario() != null && !pedidoModificado.getUsuario().isBlank()
                            ? pedidoModificado.getUsuario().trim() : "Sistema";
                    try (PreparedStatement psAud = conexion.prepareStatement(
                            "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) VALUES (?, 'RETIRO_ITEM', ?, ?, CURRENT_TIMESTAMP)")) {
                        psAud.setInt(1, idPedido);
                        psAud.setString(2, motivoAud);
                        psAud.setString(3, actorAud);
                        psAud.executeUpdate();
                    }
                }
                conexion.commit();
                return new ResultadoPedidoComanda(idPedido, true, marchaGenerada);
            } catch (SQLException error) {
                conexion.rollback();
                if (error.getErrorCode() == 1054 && error.getMessage() != null && error.getMessage().contains("aplica_iva")) {
                    throw new DataAccessException("La base de datos requiere la migración fiscal de detalles antes de actualizar pedidos.", error);
                }
                if (error.getErrorCode() == 1054) throw new DataAccessException(
                        "La base de datos requiere aplicar la migración antes de actualizar comandas.", error);
                throw error;
            } finally {
                try {
                    conexion.setAutoCommit(autoCommitPrevio);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo actualizar el pedido completo.", ex);
        }
    }

    @Override
    public ResultadoPedidoComanda retirarUltimoItemYCancelarCuenta(
            int idPedido, String motivo, String usuario, boolean imprimirComanda,
            boolean imprimirEnCliente, Servicio.AutorizacionSupervisorContexto supervisor) {
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido.");
        }
        String razonBase = motivo == null ? "" : motivo.trim();
        if (razonBase.isBlank()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo del retiro del último ítem.");
        }
        String actor = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";
        String motivoAuditoria = supervisor != null && supervisor.tieneSupervisor()
                ? com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.formatear(
                        null, supervisor.supervisorNombre(), supervisor.supervisorId(),
                        razonBase, "Retiro último ítem",
                        com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS)
                : com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.truncar(
                        razonBase + " | Retiro último ítem",
                        com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);

        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT estado, cerrada_en FROM pedidos WHERE id = ? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion("Pedido no encontrado: #" + idPedido);
                        }
                        if (!"PENDIENTE".equalsIgnoreCase(rs.getString("estado"))
                                || rs.getTimestamp("cerrada_en") != null) {
                            throw ErrorAplicacionException.validacion(
                                    "Solo se puede retirar el último ítem de una cuenta pendiente abierta.");
                        }
                    }
                }
                try (PreparedStatement psPagos = con.prepareStatement(
                        "SELECT COUNT(*) FROM pedido_pagos WHERE id_pedido = ?")) {
                    psPagos.setInt(1, idPedido);
                    try (ResultSet rs = psPagos.executeQuery()) {
                        rs.next();
                        if (rs.getInt(1) > 0) {
                            throw ErrorAplicacionException.validacion(
                                    "La cuenta ya tiene pagos registrados y requiere anulación formal.");
                        }
                    }
                }

                List<MovimientoComanda> historial = leerMovimientosComanda(con, idPedido);
                List<DetallePedido> enviados = ComandaMarcha.componerEstadoEnviado(historial);
                List<MovimientoComanda> retiros = ComandaMarcha.calcularDiferencias(enviados, List.of());
                ComandaMarcha marchaGenerada = null;
                if (imprimirComanda && !retiros.isEmpty()) {
                    marchaGenerada = insertarComandaMarcha(con, idPedido, ComandaMarcha.Tipo.AJUSTE, actor, retiros);
                }

                restaurarStockPedido(con, idPedido,
                        com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.truncar(
                                "Retiro último ítem #" + idPedido + ": " + motivoAuditoria,
                                com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_INVENTARIO_MOVIMIENTOS),
                        actor);

                try (PreparedStatement psUpd = con.prepareStatement(
                        "UPDATE pedidos SET estado = 'ANULADO', version_precio = version_precio + 1 WHERE id = ? AND estado = 'PENDIENTE'")) {
                    psUpd.setInt(1, idPedido);
                    if (psUpd.executeUpdate() != 1) {
                        throw ErrorAplicacionException.validacion("El pedido cambió durante la cancelación.");
                    }
                }
                try (PreparedStatement psAud = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) VALUES (?, 'ANULACION', ?, ?, CURRENT_TIMESTAMP)")) {
                    psAud.setInt(1, idPedido);
                    psAud.setString(2, motivoAuditoria);
                    psAud.setString(3, actor);
                    psAud.executeUpdate();
                }
                MesasUnidasJdbcHelper.liberarMesasUnidasDePedido(con, idPedido);
                MetadatosMesaJdbcHelper.limpiarMetadatosPedido(con, idPedido);
                con.commit();
                return new ResultadoPedidoComanda(idPedido, true, marchaGenerada);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rb) { ex.addSuppressed(rb); }
                if (ex instanceof RuntimeException r) throw r;
                throw new DataAccessException("No se pudo cancelar la cuenta al retirar el último ítem.", ex);
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo iniciar la cancelación por retiro del último ítem.", ex);
        }
    }

    private List<DetallePedido> leerDetallesPersistidos(Connection con, int idPedido) throws SQLException {
        List<DetallePedido> lista = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id_plato, nombre, cantidad, variantes FROM detalle_pedidos WHERE id_pedido = ? AND cantidad > 0")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DetallePedido d = new DetallePedido();
                    int idP = rs.getInt("id_plato");
                    if (!rs.wasNull()) d.setIdPlato(idP);
                    d.setNombre(rs.getString("nombre"));
                    d.setCantidad(rs.getInt("cantidad"));
                    d.setVariantes(rs.getString("variantes"));
                    lista.add(d);
                }
            }
        }
        return lista;
    }

    private static String detectarRetirosDetalles(List<DetallePedido> actuales, List<DetallePedido> nuevos) {
        Map<String, Integer> antes = new java.util.LinkedHashMap<>();
        Map<String, String> nombres = new java.util.LinkedHashMap<>();
        for (DetallePedido d : actuales) {
            String k = claveProductoVariantes(d);
            antes.merge(k, d.getCantidad(), Integer::sum);
            nombres.putIfAbsent(k, d.getNombre());
        }
        Map<String, Integer> despues = new java.util.LinkedHashMap<>();
        for (DetallePedido d : nuevos) {
            String k = claveProductoVariantes(d);
            despues.merge(k, d.getCantidad(), Integer::sum);
        }
        List<String> ret = new ArrayList<>();
        for (Map.Entry<String, Integer> e : antes.entrySet()) {
            int cantAntes = e.getValue();
            int cantDesp = despues.getOrDefault(e.getKey(), 0);
            if (cantDesp < cantAntes) {
                ret.add((cantAntes - cantDesp) + "x " + nombres.getOrDefault(e.getKey(), "Ítem"));
            }
        }
        return ret.isEmpty() ? null : "RETIRAR: " + String.join(", ", ret);
    }

    private static String claveProductoVariantes(DetallePedido d) {
        String var = d.getVariantes() == null ? "" : d.getVariantes().trim().toLowerCase(java.util.Locale.ROOT);
        String base = d.getIdPlato() != null && d.getIdPlato() > 0
                ? "ID:" + d.getIdPlato()
                : "NOM:" + (d.getNombre() == null ? "" : d.getNombre().trim().toLowerCase(java.util.Locale.ROOT));
        return base + "|" + var;
    }

    /**
     * Regla de negocio: la mesa debe existir en la sala (1..salas.mesas).
     * Si la sala no se puede leer (mocks/tests), no bloquea: el INSERT o la FK decidirán.
     */
    private void validarMesaEnSala(Connection conexion, int idSala, int numMesa) {
        if (conexion != null) {
            try (PreparedStatement st = conexion.prepareStatement("SELECT mesas FROM salas WHERE id = ?")) {
                st.setInt(1, idSala);
                try (ResultSet rs = st.executeQuery()) {
                    if (rs.next()) {
                        int max = rs.getInt(1);
                        if (!rs.wasNull() && (numMesa < 1 || numMesa > max)) {
                            throw ErrorAplicacionException.validacion(
                                    "La mesa " + numMesa + " no existe en la sala seleccionada (1.." + max + ").");
                        }
                    }
                }
            } catch (ErrorAplicacionException ex) {
                throw ex;
            } catch (Exception ex) {
                Logger.getLogger(PedidosDao.class.getName())
                        .log(java.util.logging.Level.FINE, "Sin validar rango de mesa: " + ex.getMessage());
            }
            return;
        }
        try (Connection con = conexiones.getConnection();
             PreparedStatement st = con.prepareStatement("SELECT mesas FROM salas WHERE id = ?")) {
            st.setInt(1, idSala);
            try (ResultSet rs = st.executeQuery()) {
                if (rs.next()) {
                    int max = rs.getInt(1);
                    if (!rs.wasNull() && (numMesa < 1 || numMesa > max)) {
                        throw ErrorAplicacionException.validacion(
                                "La mesa " + numMesa + " no existe en la sala seleccionada (1.." + max + ").");
                    }
                }
            }
        } catch (ErrorAplicacionException ex) {
            throw ex;
        } catch (Exception ex) {
            Logger.getLogger(PedidosDao.class.getName())
                    .log(java.util.logging.Level.FINE, "Sin validar rango de mesa: " + ex.getMessage());
        }
    }

    private void validarMesaEnSala(int idSala, int numMesa) {
        validarMesaEnSala(null, idSala, numMesa);
    }

    private void validarEstructuraPedido(Connection conexion, Pedidos pedido, List<DetallePedido> detalles) {
        if (pedido == null) {
            throw ErrorAplicacionException.validacion("El pedido es obligatorio.");
        }
        boolean rapido = pedido.esPedidoRapido();
        if ((!rapido && (pedido.getId_sala() <= 0 || pedido.getNum_mesa() <= 0))
                || (rapido && (pedido.getId_sala() != 0 || pedido.getNum_mesa() != 0))
                || pedido.getUsuario() == null || pedido.getUsuario().trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("La sala, mesa y usuario del pedido deben ser válidos.");
        }
        if (detalles == null || detalles.isEmpty()) {
            throw ErrorAplicacionException.validacion("El pedido debe incluir al menos un detalle.");
        }
        for (DetallePedido detalle : detalles) {
            if (detalle == null || detalle.getNombre() == null || detalle.getNombre().trim().isEmpty()
                    || detalle.getCantidad() <= 0
                    || detalle.getCantidad() > DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
                throw ErrorAplicacionException.validacion("Cada detalle debe tener nombre y una cantidad entre 1 y "
                        + DetallePedido.CANTIDAD_MAXIMA_POR_PLATO + ".");
            }
            importePersistible(detalle.getPrecioDecimal(), "El precio de cada plato");
        }

        if (pedido.getTasaCambio() == null || pedido.getTasaCambio().signum() <= 0) {
            throw ErrorAplicacionException.validacion("El pedido debe tener una tasa de cambio válida mayor a cero.");
        }
        BigDecimal tasa = pedido.getTasaCambio().setScale(4, RoundingMode.HALF_UP);

        if (pedido.getIvaPorcentaje() == null || pedido.getIvaPorcentaje().compareTo(BigDecimal.ZERO) < 0) {
            throw ErrorAplicacionException.validacion("El pedido debe tener un porcentaje de IVA válido mayor o igual a cero.");
        }
        BigDecimal ivaPedido = pedido.getIvaPorcentaje().setScale(2, RoundingMode.HALF_UP);
        List<DetallePedido> detallesNormalizados = new ArrayList<>(detalles.size());
        for (DetallePedido d : detalles) {
            if (d == null) {
                throw ErrorAplicacionException.validacion("El pedido contiene un detalle nulo.");
            }
            if (d.getMonedaBase() == null || d.getMonedaBase().isBlank()) {
                throw ErrorAplicacionException.validacion("El producto '" + d.getNombre() + "' debe tener asignada su moneda base (USD o VES).");
            }
            if (d.getPrecioIncluyeIva() == null) {
                throw ErrorAplicacionException.validacion("El producto '" + d.getNombre() + "' debe indicar si el precio incluye IVA.");
            }
            DetallePedido clon = new DetallePedido();
            clon.setPrecioDecimal(d.getPrecioDecimal());
            clon.setCantidad(d.getCantidad());
            clon.setMonedaBase(d.getMonedaBase());
            clon.setAplicaIva(d.getAplicaIva());
            clon.setPrecioIncluyeIva(d.getPrecioIncluyeIva());
            clon.setIvaPorcentaje(d.getIvaPorcentaje() != null ? d.getIvaPorcentaje()
                    : (Boolean.TRUE.equals(clon.getAplicaIva()) ? ivaPedido : BigDecimal.ZERO.setScale(2)));
            clon.setEnviarCocina(d.isEnviarCocina());
            detallesNormalizados.add(clon);
        }

        CalculoPedido preliminar = CalculoMonetarioPedido.calcularPedido(detallesNormalizados, tasa);
        BigDecimal subtotalEsperado = preliminar.subtotalUsd();
        if (pedido.getSubtotal() != null) {
            BigDecimal subtotalEnviado = pedido.getSubtotal().setScale(2, RoundingMode.HALF_UP);
            if (subtotalEnviado.compareTo(subtotalEsperado) != 0) {
                throw ErrorAplicacionException.validacion("El subtotal del pedido no coincide con sus detalles.");
            }
        }

        BigDecimal totalEnviado = pedido.getTotalDecimal().setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalEsperado = preliminar.totalUsd();
        if (totalEnviado.compareTo(totalEsperado) != 0) {
            throw ErrorAplicacionException.validacion("El total del pedido no coincide con el subtotal más IVA ni con sus detalles.");
        }

        validarMesaEnSala(conexion, pedido.getId_sala(), pedido.getNum_mesa());
    }

    private void validarEstructuraPedido(Pedidos pedido, List<DetallePedido> detalles) {
        validarEstructuraPedido(null, pedido, detalles);
    }

    private CalculoPedido calcularYConsolidarSnapshot(
            Connection conexion, Pedidos pedido, List<DetallePedido> detalles) throws SQLException {
        validarEstructuraPedido(conexion, pedido, detalles);

        // Si la conexión está disponible y hay id_plato, fijar datos oficiales desde el catálogo
        if (conexion != null) {
            String sqlPlato = """
                SELECT nombre, moneda_base, precio_usd, precio_ves, aplica_iva, precio_incluye_iva, activo, precio_clasificado
                FROM platos WHERE id = ?
                """;
            try (PreparedStatement psPlato = conexion.prepareStatement(sqlPlato)) {
                for (DetallePedido det : detalles) {
                    if (det.getIdPlato() != null && det.getIdPlato() > 0) {
                        psPlato.setInt(1, det.getIdPlato());
                        try (ResultSet rs = psPlato.executeQuery()) {
                            if (!rs.next() || rs.getInt("activo") == 0) {
                                throw ErrorAplicacionException.validacion(
                                        "El producto '" + det.getNombre() + "' ya no está disponible en el catálogo.");
                            }
                            if (rs.getInt("precio_clasificado") == 0) {
                                throw ErrorAplicacionException.validacion(
                                        "El producto '" + det.getNombre() + "' no tiene sus precios clasificados en el catálogo.");
                            }
                            det.setNombre(rs.getString("nombre"));
                            String mb = rs.getString("moneda_base");
                            if (mb == null || mb.isBlank()) {
                                throw ErrorAplicacionException.validacion(
                                        "El producto '" + det.getNombre() + "' no tiene moneda base asignada.");
                            }
                            det.setMonedaBase(mb);
                            det.setAplicaIva(rs.getInt("aplica_iva") != 0);
                            int incIva = rs.getInt("precio_incluye_iva");
                            if (rs.wasNull()) {
                                throw ErrorAplicacionException.validacion(
                                        "El producto '" + det.getNombre() + "' no tiene clasificada la condición de IVA incluido.");
                            }
                            det.setPrecioIncluyeIva(incIva != 0);
                            BigDecimal precioCat = "VES".equalsIgnoreCase(mb) ? rs.getBigDecimal("precio_ves") : rs.getBigDecimal("precio_usd");
                            if (precioCat != null && precioCat.signum() > 0) {
                                det.setPrecioDecimal(precioCat);
                            }
                        }
                    } else {
                        if (det.getMonedaBase() == null || det.getMonedaBase().isBlank()) {
                            throw ErrorAplicacionException.validacion(
                                    "El producto '" + det.getNombre() + "' no tiene moneda base asignada (requiere clasificación).");
                        }
                        if (det.getPrecioIncluyeIva() == null) {
                            throw ErrorAplicacionException.validacion(
                                    "El producto '" + det.getNombre() + "' no tiene clasificada la condición de IVA incluido.");
                        }
                    }
                }
            } catch (SQLException ex) {
                if (ex.getErrorCode() == 1054) {
                    throw new DataAccessException(
                            "El esquema de platos está desactualizado (columna faltante). Ejecute --migrate-db.", ex);
                }
                throw ex;
            }
        }

        if (pedido.getIvaPorcentaje() == null || pedido.getIvaPorcentaje().compareTo(BigDecimal.ZERO) < 0) {
            throw ErrorAplicacionException.validacion("El pedido debe tener un porcentaje de IVA válido mayor o igual a cero.");
        }
        BigDecimal ivaPedido = pedido.getIvaPorcentaje().setScale(2, RoundingMode.HALF_UP);
        for (DetallePedido det : detalles) {
            if (det.getMonedaBase() == null || det.getMonedaBase().isBlank()) {
                throw ErrorAplicacionException.validacion(
                        "El producto '" + det.getNombre() + "' no tiene moneda base asignada.");
            }
            if (det.getPrecioIncluyeIva() == null) {
                throw ErrorAplicacionException.validacion(
                        "El producto '" + det.getNombre() + "' no tiene clasificada la condición de IVA incluido.");
            }
            if (det.getIvaPorcentaje() == null) {
                det.setIvaPorcentaje(det.getAplicaIva() ? ivaPedido : BigDecimal.ZERO.setScale(2));
            }
        }

        if (pedido.getTasaCambio() == null || pedido.getTasaCambio().signum() <= 0) {
            throw ErrorAplicacionException.validacion("La tasa de cambio del pedido es obligatoria y debe ser positiva.");
        }
        BigDecimal tasa = pedido.getTasaCambio().setScale(4, RoundingMode.HALF_UP);

        CalculoPedido resultado = CalculoMonetarioPedido.calcularPedido(detalles, tasa);

        if (pedido.getTotalDecimal() != null && pedido.getTotalDecimal().signum() > 0) {
            BigDecimal totalEnviado = pedido.getTotalDecimal().setScale(2, RoundingMode.HALF_UP);
            BigDecimal totalEsperado = resultado.totalUsd();
            if (totalEnviado.compareTo(totalEsperado) != 0) {
                throw ErrorAplicacionException.validacion("El total del pedido no coincide con el subtotal más IVA ni con sus detalles.");
            }
        }

        pedido.setSubtotal(resultado.subtotalUsd());
        pedido.setIvaMonto(resultado.ivaUsd());
        pedido.setTotalDecimal(resultado.totalUsd());
        pedido.setTasaCambio(tasa);
        pedido.setSubtotalBs(resultado.subtotalVes());
        pedido.setIvaBs(resultado.ivaVes());
        pedido.setTotalBs(resultado.totalVes());

        // Verificación vinculante Red Team: Aditividad estricta con tolerancia CERO (0.00)
        if (pedido.getTotalDecimal().compareTo(pedido.getSubtotal().add(pedido.getIvaMonto())) != 0) {
            throw ErrorAplicacionException.validacion("Discrepancia aditiva en cabecera USD: total != subtotal + iva_monto");
        }
        if (pedido.getTotalBs().compareTo(pedido.getSubtotalBs().add(pedido.getIvaBs())) != 0) {
            throw ErrorAplicacionException.validacion("Discrepancia aditiva en cabecera Bs: total_bs != subtotal_bs + iva_bs");
        }

        return resultado;
    }

    private static void componerVariantesSiHayIds(Connection conexion, List<DetallePedido> detalles)
            throws SQLException {
        for (DetallePedido detalle : detalles) {
            if (detalle.getIdsOpcionesVariantes() == null || detalle.getIdsOpcionesVariantes().isEmpty()) {
                continue;
            }
            if (detalle.getIdPlato() == null || detalle.getIdPlato() <= 0) {
                throw ErrorAplicacionException.validacion("La línea '" + detalle.getNombre()
                        + "' indica opciones de variantes sin plato asociado.");
            }
            detalle.setVariantes(VariantesPlatoDao.componerSnapshot(
                    conexion, detalle.getIdPlato(), detalle.getIdsOpcionesVariantes()));
        }
    }

    private BigDecimal importePersistible(BigDecimal importe, String campo) {
        if (importe == null || importe.signum() < 0 || importe.scale() > 2
                || importe.precision() - importe.scale() > 8) {
            throw ErrorAplicacionException.validacion(campo + " no debe ser negativo y caber en DECIMAL(10,2).");
        }
        try {
            return importe.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw ErrorAplicacionException.validacion(campo + " debe poder representarse con dos decimales.");
        }
    }

    public List<DetallePedido> verPedidoDetalle(int id_pedido) {
        if (id_pedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido.");
        }
        List<DetallePedido> lista = new ArrayList<>();
        String sql = """
            SELECT d.id, d.nombre, d.precio, d.cantidad, d.comentario, d.id_pedido, d.aplica_iva,
                   d.id_plato, d.moneda_base, d.precio_incluye_iva, d.iva_porcentaje,
                   d.precio_congelado, d.congelado_motivo, d.congelado_por, d.congelado_en, d.variantes, d.enviar_cocina
            FROM pedidos p
            INNER JOIN detalle_pedidos d ON p.id = d.id_pedido
            WHERE p.id = ?
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, id_pedido);
            try (ResultSet resultados = sentencia.executeQuery()) {
                while (resultados.next()) {
                    DetallePedido det = new DetallePedido();
                    det.setId(resultados.getInt("id"));
                    det.setNombre(resultados.getString("nombre"));
                    det.setPrecioDecimal(resultados.getBigDecimal("precio"));
                    det.setCantidad(resultados.getInt("cantidad"));
                    det.setComentario(resultados.getString("comentario"));
                    boolean aplicaIva = resultados.getBoolean("aplica_iva");
                    det.setAplicaIva(resultados.wasNull() ? null : aplicaIva);
                    
                    int idPlato = resultados.getInt("id_plato");
                    det.setIdPlato(resultados.wasNull() ? null : idPlato);
                    det.setMonedaBase(resultados.getString("moneda_base"));
                    int incIva = resultados.getInt("precio_incluye_iva");
                    det.setPrecioIncluyeIva(resultados.wasNull() ? null : (incIva != 0));
                    det.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                    det.setPrecioCongelado(resultados.getInt("precio_congelado") != 0);
                    det.setCongeladoMotivo(resultados.getString("congelado_motivo"));
                    det.setCongeladoPor(resultados.getString("congelado_por"));
                    java.sql.Timestamp tsCong = resultados.getTimestamp("congelado_en");
                    if (tsCong != null) {
                        det.setCongeladoEn(tsCong.toLocalDateTime());
                    }
                    det.setVariantes(resultados.getString("variantes"));
                    boolean enviarCocina = resultados.getBoolean("enviar_cocina");
                    det.setEnviarCocina(resultados.wasNull() ? true : enviarCocina);
                    lista.add(det);
                }
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                throw new DataAccessException(
                        "El esquema de detalle_pedidos está desactualizado (columna faltante). Ejecute --migrate-db.", ex);
            }
            throw new DataAccessException("No se pudieron consultar los detalles del pedido.", ex);
        }
        if (lista.isEmpty()) {
            LOGGER.log(Level.INFO, "[CARGA_DATOS] Carga de detalles para el pedido ID {0} retornó 0 items.", id_pedido);
            throw new ErrorAplicacionException(
                    "El pedido " + id_pedido + " no tiene detalles asociados.",
                    new IllegalStateException("Un pedido debe contener al menos un detalle."));
        }
        return lista;
    }

    private static void bloquearPedidoPendiente(Connection conexion, int idPedido) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT id FROM pedidos WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("El pedido ya no existe, no está PENDIENTE o ya fue cerrado.");
            }
        }
    }

    private static List<MovimientoComanda> leerMovimientosComanda(Connection conexion, int idPedido)
            throws SQLException {
        String sql = """
            SELECT md.accion,md.nombre,md.cantidad,md.comentario,md.id_plato,md.moneda_base,md.precio,
                   md.aplica_iva,md.precio_incluye_iva,md.iva_porcentaje,md.variantes
            FROM comandas_marchas m
            JOIN comandas_marchas_detalle md ON md.id_marcha=m.id
            WHERE m.id_pedido=? ORDER BY m.secuencia,md.id
            """;
        List<MovimientoComanda> movimientos = new ArrayList<>();
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int idPlato = rs.getInt("id_plato");
                    Integer plato = rs.wasNull() ? null : idPlato;
                    boolean aplica = rs.getBoolean("aplica_iva");
                    Boolean aplicaIva = rs.wasNull() ? null : aplica;
                    int incluye = rs.getInt("precio_incluye_iva");
                    Boolean precioIncluye = rs.wasNull() ? null : incluye != 0;
                    movimientos.add(new MovimientoComanda(
                            MovimientoComanda.Accion.valueOf(rs.getString("accion")), rs.getString("nombre"),
                            rs.getInt("cantidad"), rs.getString("comentario"), plato,
                            rs.getString("moneda_base"), rs.getBigDecimal("precio"),
                            aplicaIva, precioIncluye, rs.getBigDecimal("iva_porcentaje"), rs.getString("variantes")));
                }
            }
        }
        return movimientos;
    }

    private static ComandaMarcha insertarComandaMarcha(Connection conexion, int idPedido,
            ComandaMarcha.Tipo tipo, String actor, List<MovimientoComanda> movimientos) throws SQLException {
        return insertarComandaMarcha(conexion, idPedido, tipo, actor, movimientos, null, null);
    }

    private static ComandaMarcha insertarComandaMarcha(Connection conexion, int idPedido,
            ComandaMarcha.Tipo tipo, String actor, List<MovimientoComanda> movimientos,
            String claveIdempotencia, String hash) throws SQLException {
        int secuencia;
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT COALESCE(MAX(secuencia),0)+1 FROM comandas_marchas WHERE id_pedido=?")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("No se pudo determinar la secuencia de comanda.");
                secuencia = rs.getInt(1);
            }
        }
        long idMarcha;
        try (PreparedStatement ps = conexion.prepareStatement(
                "INSERT INTO comandas_marchas (id_pedido,secuencia,tipo,actor,idempotency_key,payload_sha256) VALUES (?,?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, idPedido);
            ps.setInt(2, secuencia);
            ps.setString(3, tipo.name());
            ps.setString(4, actor == null || actor.isBlank() ? "Sistema" : actor.trim());
            ps.setString(5, claveIdempotencia);
            ps.setString(6, hash);
            if (ps.executeUpdate() != 1) throw new SQLException("No se pudo registrar la marcha de cocina.");
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (!rs.next()) throw new SQLException("MySQL no devolvió el identificador de la marcha.");
                idMarcha = rs.getLong(1);
            }
        }
        String sql = """
            INSERT INTO comandas_marchas_detalle
                (id_marcha,accion,nombre,cantidad,comentario,id_plato,moneda_base,precio,aplica_iva,precio_incluye_iva,iva_porcentaje,variantes)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            for (MovimientoComanda movimiento : movimientos) {
                ps.setLong(1, idMarcha);
                ps.setString(2, movimiento.accion().name());
                ps.setString(3, movimiento.nombre());
                ps.setInt(4, movimiento.cantidad());
                ps.setString(5, movimiento.comentario());
                if (movimiento.idPlato() == null) ps.setNull(6, Types.INTEGER); else ps.setInt(6, movimiento.idPlato());
                ps.setString(7, movimiento.monedaBase());
                ps.setBigDecimal(8, movimiento.precio());
                if (movimiento.aplicaIva() == null) ps.setNull(9, Types.TINYINT); else ps.setBoolean(9, movimiento.aplicaIva());
                if (movimiento.precioIncluyeIva() == null) ps.setNull(10, Types.TINYINT); else ps.setBoolean(10, movimiento.precioIncluyeIva());
                if (movimiento.ivaPorcentaje() == null) ps.setNull(11, Types.DECIMAL); else ps.setBigDecimal(11, movimiento.ivaPorcentaje());
                ps.setString(12, movimiento.variantes());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        return new ComandaMarcha(idMarcha, idPedido, secuencia, tipo, movimientos);
    }

    @Override
    public ComandaMarcha obtenerComandaMarcha(long idMarcha) {
        if (idMarcha <= 0) throw ErrorAplicacionException.validacion("El identificador de marcha debe ser válido.");
        String sqlCabecera = "SELECT id,id_pedido,secuencia,tipo FROM comandas_marchas WHERE id=?";
        String sqlDetalle = """
            SELECT accion,nombre,cantidad,comentario,id_plato,moneda_base,precio,aplica_iva,precio_incluye_iva,iva_porcentaje,variantes
            FROM comandas_marchas_detalle WHERE id_marcha=? ORDER BY id
            """;
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement cabecera = conexion.prepareStatement(sqlCabecera);
             PreparedStatement detalles = conexion.prepareStatement(sqlDetalle)) {
            cabecera.setLong(1, idMarcha);
            try (ResultSet rs = cabecera.executeQuery()) {
                if (!rs.next()) return null;
                int idPedido = rs.getInt("id_pedido");
                int secuencia = rs.getInt("secuencia");
                ComandaMarcha.Tipo tipo = ComandaMarcha.Tipo.valueOf(rs.getString("tipo"));
                detalles.setLong(1, idMarcha);
                List<MovimientoComanda> movimientos = new ArrayList<>();
                try (ResultSet dr = detalles.executeQuery()) {
                    while (dr.next()) {
                        int idPlato = dr.getInt("id_plato");
                        Integer plato = dr.wasNull() ? null : idPlato;
                        boolean aplica = dr.getBoolean("aplica_iva");
                        Boolean aplicaIva = dr.wasNull() ? null : aplica;
                        boolean incluye = dr.getBoolean("precio_incluye_iva");
                        Boolean precioIncluyeIva = dr.wasNull() ? null : incluye;
                        movimientos.add(new MovimientoComanda(
                                MovimientoComanda.Accion.valueOf(dr.getString("accion")), dr.getString("nombre"),
                                dr.getInt("cantidad"), dr.getString("comentario"), plato,
                                dr.getString("moneda_base"), dr.getBigDecimal("precio"), aplicaIva,
                                precioIncluyeIva, dr.getBigDecimal("iva_porcentaje"), dr.getString("variantes")));
                    }
                }
                return new ComandaMarcha(idMarcha, idPedido, secuencia, tipo, movimientos);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo consultar la marcha de cocina.", ex);
        }
    }

    @Override
    public List<ComandaMarcha> listarComandasMarchas(int idPedido) {
        if (idPedido <= 0) throw ErrorAplicacionException.validacion("El pedido debe ser válido para consultar sus marchas.");
        List<Long> ids = new ArrayList<>();
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement ps = conexion.prepareStatement(
                     "SELECT id FROM comandas_marchas WHERE id_pedido=? AND tipo<>'BASE_LEGADA' ORDER BY secuencia")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getLong(1));
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron consultar las marchas de cocina del pedido.", ex);
        }
        List<ComandaMarcha> marchas = new ArrayList<>(ids.size());
        for (Long id : ids) {
            ComandaMarcha marcha = obtenerComandaMarcha(id);
            if (marcha != null && !marcha.movimientos().isEmpty()) marchas.add(marcha);
        }
        return List.copyOf(marchas);
    }

    private static void registrarAuditoriaComanda(Connection conexion, int idPedido, String accion,
            String motivo, String actor) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)")) {
            ps.setInt(1, idPedido);
            ps.setString(2, accion);
            ps.setString(3, motivo);
            ps.setString(4, actor);
            ps.executeUpdate();
        }
    }

    private static String sha256HexComanda(String texto) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-256")
                    .digest(texto.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(resumen);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private void salaYMesoneroImpresion(Pedidos pedido, String[] salaMesonero) {
        salaMesonero[0] = pedido.getSala() == null || pedido.getSala().isBlank()
                ? "Sala " + pedido.getId_sala() : pedido.getSala();
        salaMesonero[1] = pedido.getMesoneroNombre() == null || pedido.getMesoneroNombre().isBlank()
                ? pedido.getUsuario() : pedido.getMesoneroNombre();
    }

    /**
     * Reimprime el incremento exacto de una marcha persistida: audita y manda al spooler
     * local de cocina, sin tocar la cuenta, el stock ni las marchas.
     */
    @Override
    public ResultadoReimpresionComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        if (idPedido <= 0 || secuencia <= 0) {
            throw ErrorAplicacionException.validacion("El pedido y la comanda deben ser válidos para reimprimir.");
        }
        ComandaMarcha marcha = null;
        for (ComandaMarcha candidata : listarComandasMarchas(idPedido)) {
            if (candidata.secuencia() == secuencia) {
                marcha = candidata;
                break;
            }
        }
        if (marcha == null) {
            throw ErrorAplicacionException.validacion(
                    "Comanda #" + secuencia + " no encontrada en el pedido #" + idPedido + ".");
        }
        if (marcha.movimientos().isEmpty()) {
            throw ErrorAplicacionException.validacion(
                    "La comanda #" + secuencia + " no tiene movimientos imprimibles.");
        }
        String actorLimpio = actor == null || actor.isBlank() ? "Sistema" : actor.trim();
        try (Connection conexion = conexiones.getConnection()) {
            registrarAuditoriaComanda(conexion, idPedido, "REIMPRESION_COMANDA",
                    "Marcha #" + secuencia + " reimpresa desde caja/PWA", actorLimpio);
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo auditar la reimpresión de la comanda.", ex);
        }
        Pedidos pedido = verPedido(idPedido);
        String[] salaMesonero = new String[2];
        salaYMesoneroImpresion(pedido, salaMesonero);
        Servicio.ServicioComandaCocina.imprimirAsync(marcha, salaMesonero[0], pedido.getNum_mesa(), salaMesonero[1]);
        return new ResultadoReimpresionComandaDto(idPedido, secuencia, true);
    }

    /**
     * Reenvía a cocina los ítems preparables de una comanda como marcha nueva, sin tocar
     * la cuenta ni el stock. Anti-duplicado inteligente: solo la última marcha de cocina de
     * un pedido PENDIENTE puede reenviarse, y una sola vez por marcha origen.
     *
     * <p>Precedencia deliberada: la validación de cuenta cerrada ocurre antes del lookup de
     * idempotencia; repetir el reenvío tras cobrar responde VALIDACION, no {@code repetida}.</p>
     */
    @Override
    public ResultadoReenvioComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
        if (idPedido <= 0 || secuencia <= 0) {
            throw ErrorAplicacionException.validacion("El pedido y la comanda deben ser válidos para reenviar.");
        }
        String actorLimpio = actor == null || actor.isBlank() ? "Sistema" : actor.trim();
        String claveReenvio = "reenvio-" + idPedido + "-" + secuencia;
        String hashReenvio = sha256HexComanda("reenvio|" + idPedido + "|" + secuencia);
        ComandaMarcha nueva = null;
        Integer secuenciaRepetida = null;
        try (Connection conexion = conexiones.getConnection()) {
            boolean autoCommitPrevio = conexion.getAutoCommit();
            conexion.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conexion.prepareStatement(
                        "SELECT estado, cerrada_en FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion("Pedido no encontrado: #" + idPedido);
                        }
                        String estado = rs.getString("estado");
                        boolean cerrada = rs.getTimestamp("cerrada_en") != null;
                        if (!"PENDIENTE".equals(estado) || cerrada) {
                            throw ErrorAplicacionException.validacion(
                                    "La cuenta #" + idPedido + " ya está cerrada (" + estado + "); "
                                            + "no se puede reenviar una comanda a cocina.");
                        }
                    }
                }
                try (PreparedStatement ps = conexion.prepareStatement(
                        "SELECT secuencia FROM comandas_marchas WHERE idempotency_key=?")) {
                    ps.setString(1, claveReenvio);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) secuenciaRepetida = rs.getInt(1);
                    }
                }
                if (secuenciaRepetida == null) {
                    long idOrigen = -1;
                    try (PreparedStatement ps = conexion.prepareStatement(
                            "SELECT id FROM comandas_marchas WHERE id_pedido=? AND secuencia=? AND tipo<>'BASE_LEGADA'")) {
                        ps.setInt(1, idPedido);
                        ps.setInt(2, secuencia);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) idOrigen = rs.getLong(1);
                        }
                    }
                    if (idOrigen < 0) {
                        throw ErrorAplicacionException.validacion(
                                "Comanda #" + secuencia + " no encontrada en el pedido #" + idPedido + ".");
                    }
                    int ultimaSecuencia;
                    try (PreparedStatement ps = conexion.prepareStatement(
                            "SELECT COALESCE(MAX(secuencia),0) FROM comandas_marchas WHERE id_pedido=? AND tipo<>'BASE_LEGADA'")) {
                        ps.setInt(1, idPedido);
                        try (ResultSet rs = ps.executeQuery()) {
                            rs.next();
                            ultimaSecuencia = rs.getInt(1);
                        }
                    }
                    if (secuencia != ultimaSecuencia) {
                        throw ErrorAplicacionException.validacion(
                                "La comanda #" + secuencia + " ya fue procesada o reemplazada por la comanda #"
                                        + ultimaSecuencia + "; reenviarla duplicaría los platos en cocina.");
                    }
                    ComandaMarcha origen = obtenerComandaMarcha(idOrigen);
                    List<MovimientoComanda> preparables = origen == null ? List.of()
                            : origen.movimientos().stream()
                                    .filter(m -> m.accion() == MovimientoComanda.Accion.PREPARAR)
                                    .toList();
                    if (preparables.isEmpty()) {
                        throw ErrorAplicacionException.validacion(
                                "La comanda #" + secuencia + " no tiene ítems preparables para reenviar.");
                    }
                    nueva = insertarComandaMarcha(conexion, idPedido, ComandaMarcha.Tipo.INCREMENTO,
                            actorLimpio, preparables, claveReenvio, hashReenvio);
                    registrarAuditoriaComanda(conexion, idPedido, "REENVIO_COMANDA",
                            "Comanda #" + secuencia + " reenviada a cocina como marcha #" + nueva.secuencia(),
                            actorLimpio);
                }
                if (secuenciaRepetida != null) {
                    conexion.rollback();
                } else {
                    conexion.commit();
                }
            } catch (SQLException ex) {
                try { conexion.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex.getErrorCode() == 1062 || "23000".equals(ex.getSQLState())) {
                    Integer previa = buscarSecuenciaPorClaveReenvio(claveReenvio);
                    if (previa != null) {
                        return new ResultadoReenvioComandaDto(idPedido, secuencia, previa, true);
                    }
                }
                throw new DataAccessException("No se pudo reenviar la comanda a cocina.", ex);
            } catch (RuntimeException ex) {
                try { conexion.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            } finally {
                try { conexion.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo iniciar el reenvío de la comanda.", ex);
        }
        if (secuenciaRepetida != null) {
            return new ResultadoReenvioComandaDto(idPedido, secuencia, secuenciaRepetida, true);
        }
        Pedidos pedido = verPedido(idPedido);
        String[] salaMesonero = new String[2];
        salaYMesoneroImpresion(pedido, salaMesonero);
        try {
            Servicio.ServicioComandaCocina.imprimirAsync(nueva, salaMesonero[0], pedido.getNum_mesa(), salaMesonero[1]);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING,
                    "Comanda reenviada #" + nueva.secuencia() + ", pero falló su despacho local de impresión", ex);
        }
        return new ResultadoReenvioComandaDto(idPedido, secuencia, nueva.secuencia(), false);
    }

    private Integer buscarSecuenciaPorClaveReenvio(String claveReenvio) {
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement ps = conexion.prepareStatement(
                     "SELECT secuencia FROM comandas_marchas WHERE idempotency_key=?")) {
            ps.setString(1, claveReenvio);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        } catch (SQLException ex) {
            return null;
        }
    }

    public Pedidos verPedido(int id_pedido) {
        if (id_pedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido.");
        }
        Pedidos ped = null;
        String sql = """
            SELECT p.id, p.id_sala, p.num_mesa, p.tipo_pedido, p.fecha, p.subtotal, p.iva_porcentaje, p.iva_monto, p.total, p.subtotal_bs, p.iva_bs, p.total_bs, p.tasa_cambio, p.tasa_es_estimada, p.usuario, p.estado, COALESCE(s.nombre, 'Pedido rápido') AS nombre_sala,
                   p.cliente_nombre, p.cliente_documento, p.metodo_pago, p.efectivo_bs, p.efectivo_usd, p.id_mesonero, p.mesonero_nombre, p.cerrada_en, p.version_precio
            FROM pedidos p
            LEFT JOIN salas s ON p.id_sala = s.id
            WHERE p.id = ?
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, id_pedido);
            try (ResultSet resultados = sentencia.executeQuery()) {
                if (resultados.next()) {
                    ped = new Pedidos();
                    ped.setId(resultados.getInt("id"));
                    ped.setId_sala(resultados.getInt("id_sala"));
                    ped.setTipoPedido(resultados.getString("tipo_pedido"));
                    ped.setFecha(resultados.getString("fecha"));
                    ped.setSala(resultados.getString("nombre_sala"));
                    ped.setNum_mesa(resultados.getInt("num_mesa"));
                    ped.setSubtotal(resultados.getBigDecimal("subtotal"));
                    ped.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                    ped.setIvaMonto(resultados.getBigDecimal("iva_monto"));
                    ped.setTotalDecimal(resultados.getBigDecimal("total"));
                    ped.setSubtotalBs(resultados.getBigDecimal("subtotal_bs"));
                    ped.setIvaBs(resultados.getBigDecimal("iva_bs"));
                    ped.setTotalBs(resultados.getBigDecimal("total_bs"));
                    ped.setUsuario(resultados.getString("usuario"));
                    ped.setEstado(resultados.getString("estado"));
                    ped.setTasaCambio(resultados.getBigDecimal("tasa_cambio"));
                    try {
                        ped.setTasaEsEstimada(resultados.getInt("tasa_es_estimada") == 1);
                    } catch (SQLException ignored) {}
                    try {
                        ped.setClienteNombre(resultados.getString("cliente_nombre"));
                        ped.setClienteDocumento(resultados.getString("cliente_documento"));
                        ped.setMetodoPago(resultados.getString("metodo_pago"));
                        ped.setEfectivoBs(resultados.getBigDecimal("efectivo_bs"));
                        ped.setEfectivoUsd(resultados.getBigDecimal("efectivo_usd"));
                        int idM = resultados.getInt("id_mesonero");
                        if (!resultados.wasNull()) {
                            ped.setIdMesonero(idM);
                        }
                        ped.setMesoneroNombre(resultados.getString("mesonero_nombre"));
                        java.sql.Timestamp tsCierre = resultados.getTimestamp("cerrada_en");
                        if (tsCierre != null) {
                            ped.setCerradaEn(tsCierre.toLocalDateTime());
                        }
                        ped.setVersionPrecio(resultados.getInt("version_precio"));
                    } catch (Exception ignoreCol) {
                        // Absorbe tanto SQLException (columna ausente en BD legacy) como
                        // ErrorAplicacionException si el metodo_pago guardado no es reconocido.
                        LOGGER.fine(() -> "verPedido #" + id_pedido + ": columna opcional no disponible o valor no reconocido: " + ignoreCol.getMessage());
                    }
                }
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                throw new DataAccessException(
                        "El esquema de pedidos está desactualizado (columna faltante). Ejecute --migrate-db.", ex);
            }
            throw new DataAccessException("No se pudo consultar el pedido.", ex);
        }
        if (ped == null) {
            throw new ErrorAplicacionException(
                    "No existe el pedido " + id_pedido + ".",
                    new IllegalStateException("La consulta no encontró el pedido solicitado."));
        }
        ped.setPagos(obtenerPagosPedido(id_pedido));
        return ped;
    }

    private List<PagoPedido> obtenerPagosPedido(int idPedido) {
        List<PagoPedido> pagos = new ArrayList<>();
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement ps = conexion.prepareStatement(
                     "SELECT metodo_pago, moneda, monto, monto_recibido, monto_aplicado, cambio_devuelto, referencia, cuotas "
                             + "FROM pedido_pagos WHERE id_pedido = ? ORDER BY id")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    pagos.add(new PagoPedido(rs.getString("metodo_pago"), rs.getString("moneda"), rs.getBigDecimal("monto"),
                            rs.getBigDecimal("monto_recibido"), rs.getBigDecimal("monto_aplicado"), rs.getBigDecimal("cambio_devuelto"),
                            rs.getString("referencia"), rs.getInt("cuotas")));
                }
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146 || "42S02".equals(ex.getSQLState())) {
                LOGGER.fine("La BD legacy aún no tiene desglose pedido_pagos.");
                return pagos;
            }
            throw new DataAccessException("No se pudo consultar el desglose del pago.", ex);
        }
        return pagos;
    }

    public List<DetallePedido> finalizarPedido(int id_pedido) {
        return verPedidoDetalle(id_pedido);
    }

    @Override
    public boolean actualizarEstado(int id_pedido) {
        return actualizarEstadoConCliente(id_pedido, "Consumidor Final", "V-00000000");
    }

    @Override
    public boolean actualizarEstadoConCliente(int id_pedido, String clienteNombre, String clienteDocumento) {
        return actualizarEstadoConCliente(id_pedido, clienteNombre, clienteDocumento, "EFECTIVO");
    }

    @Override
    public boolean actualizarEstadoConCliente(int id_pedido, String clienteNombre, String clienteDocumento, String metodoPago) {
        return actualizarEstadoConCliente(id_pedido, clienteNombre, clienteDocumento, metodoPago, null, null);
    }

    @Override
    public boolean actualizarEstadoConCliente(int id_pedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<PagoPedido> pagos) {
        return actualizarEstadoConClienteInterno(id_pedido, clienteNombre, clienteDocumento,
                metodoPago, pagos, null, null);
    }

    private boolean actualizarEstadoConClienteInterno(int id_pedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<PagoPedido> pagos, BigDecimal tasaSecundariaAplicada,
            Servicio.AutorizacionSupervisorContexto supervisorTasa) {
        if (id_pedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido para finalizarlo.");
        }
        if (pagos == null || pagos.isEmpty()) {
            throw ErrorAplicacionException.validacion("Registre al menos un medio de pago para finalizar.");
        }
        String doc = clienteDocumento == null || clienteDocumento.trim().isEmpty() ? "V-00000000" : clienteDocumento.trim();
        String nom = clienteNombre == null || clienteNombre.trim().isEmpty() ? "Consumidor Final" : clienteNombre.trim();
        try (Connection conexion = conexiones.getConnection()) {
            boolean autoCommitOriginal = conexion.getAutoCommit();
            conexion.setAutoCommit(false);
            try {
                BigDecimal totalBs;
                BigDecimal subtotalBs;
                BigDecimal ivaBs;
                BigDecimal tasa;
                BigDecimal ivaPorcentajePed = BigDecimal.ZERO;
                int versionPrecio;
                int idSalaCobro;
                int numMesaCobro;
                String tipoPedidoCobro;
                try (PreparedStatement ps = conexion.prepareStatement(
                        "SELECT total, total_bs, subtotal_bs, iva_bs, iva_porcentaje, tasa_cambio, cerrada_en, version_precio, id_sala, num_mesa, tipo_pedido FROM pedidos WHERE id = ? AND estado = 'PENDIENTE' FOR UPDATE")) {
                    ps.setInt(1, id_pedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            boolean yaFinalizado = validarMotivoNoFinalizado(conexion, id_pedido);
                            conexion.rollback();
                            return yaFinalizado;
                        }
                        tasa = rs.getBigDecimal("tasa_cambio");
                        if (tasa == null || tasa.signum() <= 0) {
                            throw ErrorAplicacionException.validacion(
                                    "No se puede cobrar: el pedido no tiene una tasa de cambio válida guardada en la BD.");
                        }
                        totalBs = rs.getBigDecimal("total_bs");
                        if (totalBs == null) {
                            throw ErrorAplicacionException.validacion(
                                    "No se puede cobrar: el pedido #" + id_pedido + " no tiene total en bolívares (total_bs) guardado en la base de datos.");
                        }
                        subtotalBs = rs.getBigDecimal("subtotal_bs");
                        ivaBs = rs.getBigDecimal("iva_bs");
                        BigDecimal rawIvaPct = rs.getBigDecimal("iva_porcentaje");
                        if (rawIvaPct != null) ivaPorcentajePed = rawIvaPct;
                        versionPrecio = rs.getInt("version_precio");
                        idSalaCobro = rs.getInt("id_sala");
                        numMesaCobro = rs.getInt("num_mesa");
                        tipoPedidoCobro = rs.getString("tipo_pedido");
                    }
                }

                BigDecimal tasaOriginal = tasa;
                BigDecimal subtotalUsdRecalc = null;
                BigDecimal ivaUsdRecalc = null;
                BigDecimal totalUsdRecalc = null;
                boolean aplicoTasaSecundaria = tasaSecundariaAplicada != null && tasaSecundariaAplicada.signum() > 0;
                if (aplicoTasaSecundaria) {
                    BigDecimal tasaSec = tasaSecundariaAplicada.setScale(4, RoundingMode.HALF_UP);
                    var lineas = leerLineasCalculoDao(conexion, id_pedido, ivaPorcentajePed);
                    var calcSec = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.calcularPedido(lineas, tasaSec);
                    tasa = tasaSec;
                    subtotalUsdRecalc = calcSec.subtotalUsd();
                    ivaUsdRecalc = calcSec.ivaUsd();
                    totalUsdRecalc = calcSec.totalUsd();
                    subtotalBs = calcSec.subtotalVes();
                    ivaBs = calcSec.ivaVes();
                    totalBs = calcSec.totalVes();
                }

                BigDecimal recibidoBs = BigDecimal.ZERO.setScale(2);
                BigDecimal efectivoBs = BigDecimal.ZERO.setScale(2);
                BigDecimal efectivoUsd = BigDecimal.ZERO.setScale(2);
                BigDecimal aplicadoVes = BigDecimal.ZERO.setScale(2);
                BigDecimal aplicadoUsd = BigDecimal.ZERO.setScale(2);

                for (PagoPedido pago : pagos) {
                    if (pago == null) {
                        throw ErrorAplicacionException.validacion("Complete cada línea del desglose de pago.");
                    }
                    BigDecimal aplicado = pago.montoAplicado() != null ? pago.montoAplicado() : pago.monto();
                    recibidoBs = recibidoBs.add(pago.equivalenteBs(tasa));
                    if ("VES".equals(pago.moneda())) {
                        aplicadoVes = aplicadoVes.add(aplicado);
                        if ("EFECTIVO".equals(pago.metodo()) || "EFECTIVO_BS".equals(pago.metodo())) {
                            efectivoBs = efectivoBs.add(aplicado);
                        }
                    } else {
                        aplicadoUsd = aplicadoUsd.add(aplicado);
                        if ("EFECTIVO".equals(pago.metodo()) || "EFECTIVO_USD".equals(pago.metodo())) {
                            efectivoUsd = efectivoUsd.add(aplicado);
                        }
                    }
                }
                String metodoResumen = pagos.size() == 1 ? pagos.getFirst().metodo() : "MIXTO";
                if (metodoPago != null && !metodoPago.isBlank()
                        && !"MIXTO".equalsIgnoreCase(metodoPago)
                        && !metodoResumen.equalsIgnoreCase(metodoPago)) {
                    throw ErrorAplicacionException.validacion("El método seleccionado no coincide con el detalle del pago.");
                }
                recibidoBs = recibidoBs.setScale(2, RoundingMode.HALF_UP);
                BigDecimal ajusteCambioBs = totalBs.setScale(2, RoundingMode.HALF_UP).subtract(recibidoBs);

                if (aplicadoUsd.signum() == 0) {
                    if (ajusteCambioBs.signum() != 0) {
                        throw ErrorAplicacionException.validacion("El desglose debe completar exactamente Bs. "
                                + totalBs.setScale(2, RoundingMode.HALF_UP).toPlainString()
                                + "; se registraron Bs. " + recibidoBs.toPlainString() + ".");
                    }
                } else {
                    // Tolerancia de ajuste cambiario por redondeo FX: medio centavo USD (máx ~ 0.005 * tasa) o 0.05 Bs
                    BigDecimal maxTolBs = new BigDecimal("0.005").multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                    if (maxTolBs.compareTo(new BigDecimal("0.05")) < 0) {
                        maxTolBs = new BigDecimal("0.05");
                    }
                    if (ajusteCambioBs.abs().compareTo(maxTolBs) > 0) {
                        throw ErrorAplicacionException.validacion("El desglose debe completar exactamente Bs. "
                                + totalBs.setScale(2, RoundingMode.HALF_UP).toPlainString()
                                + "; se registraron Bs. " + recibidoBs.toPlainString() + ".");
                    }
                }

                if (aplicoTasaSecundaria) {
                    String sqlActualizarSec = """
                        UPDATE pedidos
                        SET estado = 'FINALIZADO', cliente_nombre = ?, cliente_documento = ?, metodo_pago = ?,
                            efectivo_bs = ?, efectivo_usd = ?,
                            tasa_cambio = ?, subtotal = ?, iva_monto = ?, total = ?,
                            subtotal_bs = ?, iva_bs = ?, total_bs = ?,
                            cerrada_en = COALESCE(cerrada_en, CURRENT_TIMESTAMP)
                        WHERE id = ? AND estado = 'PENDIENTE'
                        """;
                    try (PreparedStatement ps = conexion.prepareStatement(sqlActualizarSec)) {
                        ps.setString(1, nom);
                        ps.setString(2, doc);
                        ps.setString(3, metodoResumen);
                        ps.setBigDecimal(4, efectivoBs);
                        ps.setBigDecimal(5, efectivoUsd);
                        ps.setBigDecimal(6, tasa);
                        ps.setBigDecimal(7, subtotalUsdRecalc);
                        ps.setBigDecimal(8, ivaUsdRecalc);
                        ps.setBigDecimal(9, totalUsdRecalc);
                        ps.setBigDecimal(10, subtotalBs);
                        ps.setBigDecimal(11, ivaBs);
                        ps.setBigDecimal(12, totalBs);
                        ps.setInt(13, id_pedido);
                        int filas = ps.executeUpdate();
                        if (filas == 0) {
                            boolean yaFinalizado = validarMotivoNoFinalizado(conexion, id_pedido);
                            conexion.rollback();
                            return yaFinalizado;
                        }
                        ErrorAplicacionException.resultadoUnaFila(filas, "finalizar pedido " + id_pedido);
                    }
                    String audTasa = (supervisorTasa != null && supervisorTasa.tieneSupervisor())
                            ? com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.formatear(
                                    "Tasa secundaria " + tasaOriginal.toPlainString() + " -> " + tasa.toPlainString() + ": ",
                                    supervisorTasa.supervisorNombre(), supervisorTasa.supervisorId(),
                                    supervisorTasa.motivo(), null,
                                    com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS)
                            : com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.truncar(
                                    "Tasa secundaria aplicada: " + tasaOriginal.toPlainString() + " -> " + tasa.toPlainString(),
                                    com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                    try (PreparedStatement psAud = conexion.prepareStatement(
                            "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) VALUES (?, 'TASA_SECUNDARIA', ?, ?, CURRENT_TIMESTAMP)")) {
                        psAud.setInt(1, id_pedido);
                        psAud.setString(2, audTasa);
                        psAud.setString(3, "Caja");
                        psAud.executeUpdate();
                    }
                } else {
                    String sqlActualizar = """
                        UPDATE pedidos
                        SET estado = 'FINALIZADO', cliente_nombre = ?, cliente_documento = ?, metodo_pago = ?,
                            efectivo_bs = ?, efectivo_usd = ?, cerrada_en = COALESCE(cerrada_en, CURRENT_TIMESTAMP)
                        WHERE id = ? AND estado = 'PENDIENTE'
                        """;
                    try (PreparedStatement ps = conexion.prepareStatement(sqlActualizar)) {
                        ps.setString(1, nom);
                        ps.setString(2, doc);
                        ps.setString(3, metodoResumen);
                        ps.setBigDecimal(4, efectivoBs);
                        ps.setBigDecimal(5, efectivoUsd);
                        ps.setInt(6, id_pedido);
                        int filas = ps.executeUpdate();
                        if (filas == 0) {
                            boolean yaFinalizado = validarMotivoNoFinalizado(conexion, id_pedido);
                            conexion.rollback();
                            return yaFinalizado;
                        }
                        ErrorAplicacionException.resultadoUnaFila(filas, "finalizar pedido " + id_pedido);
                    }
                }
                var anexasLiberadas = MesasUnidasJdbcHelper.liberarMesasUnidasDePedidoYRetornar(conexion, id_pedido);
                MetadatosMesaJdbcHelper.limpiarMetadatosPedido(conexion, id_pedido);
                if ("MESA".equalsIgnoreCase(tipoPedidoCobro) && idSalaCobro > 0 && numMesaCobro > 0) {
                    MetadatosMesaJdbcHelper.marcarPorLimpiarSiHabilitado(
                            conexion, id_pedido, idSalaCobro, numMesaCobro, anexasLiberadas, nom);
                }

                long idLiquidacion = 0;
                String idempLiq = "LIQ-" + id_pedido + "-V" + versionPrecio;
                String sqlLiq = """
                    INSERT INTO pedido_liquidaciones
                        (id_pedido, version_precio, saldo_restante_ves, aplicado_ves, aplicado_usd, tasa_cambio,
                         ajuste_cambio_bs, diferencia_usd, version_regla, actor, idempotency_key)
                    VALUES (?, ?, 0.00, ?, ?, ?, ?, 0.00, 'V5_PAGO_CONGELADO', ?, ?)
                    ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)
                    """;
                try (PreparedStatement psLiq = conexion.prepareStatement(sqlLiq, Statement.RETURN_GENERATED_KEYS)) {
                    psLiq.setInt(1, id_pedido);
                    psLiq.setInt(2, versionPrecio);
                    psLiq.setBigDecimal(3, aplicadoVes);
                    psLiq.setBigDecimal(4, aplicadoUsd);
                    psLiq.setBigDecimal(5, tasa);
                    psLiq.setBigDecimal(6, ajusteCambioBs);
                    psLiq.setString(7, nom);
                    psLiq.setString(8, idempLiq);
                    psLiq.executeUpdate();
                    try (ResultSet rsLiq = psLiq.getGeneratedKeys()) {
                        if (rsLiq.next()) {
                            idLiquidacion = rsLiq.getLong(1);
                        }
                    }
                }

                Map<String, Integer> contadorOcurrencias = new HashMap<>();

                String sqlPago = """
                    INSERT INTO pedido_pagos
                        (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd,
                         monto_recibido, monto_aplicado, cambio_devuelto, es_legado, id_liquidacion, idempotency_key,
                         referencia, cuotas)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE id = id
                    """;
                try (PreparedStatement ps = conexion.prepareStatement(sqlPago)) {
                    for (PagoPedido pago : pagos) {
                        BigDecimal montoRec = pago.montoRecibido() != null ? pago.montoRecibido() : pago.monto();
                        BigDecimal montoApl = pago.montoAplicado() != null ? pago.montoAplicado() : pago.monto();
                        BigDecimal cambio = pago.cambioDevuelto() != null ? pago.cambioDevuelto() : BigDecimal.ZERO;
                        String clavePago = pago.metodo() + "-" + pago.moneda() + "-" + montoApl.stripTrailingZeros().toPlainString()
                                + "-" + (pago.referencia() == null ? "" : pago.referencia()) + "-Q" + pago.cuotas();
                        int ocurrencia = contadorOcurrencias.merge(clavePago, 1, Integer::sum);
                        String idempPago = "PAGO-" + id_pedido + "-V" + versionPrecio + "-" + clavePago + "#" + ocurrencia;

                        ps.setInt(1, id_pedido);
                        ps.setString(2, pago.metodo());
                        ps.setString(3, pago.moneda());
                        ps.setBigDecimal(4, montoApl);
                        ps.setBigDecimal(5, tasa);
                        ps.setBigDecimal(6, pago.equivalenteBs(tasa));
                        ps.setBigDecimal(7, pago.equivalenteUsd(tasa));
                        ps.setBigDecimal(8, montoRec);
                        ps.setBigDecimal(9, montoApl);
                        ps.setBigDecimal(10, cambio);
                        if (idLiquidacion > 0) {
                            ps.setLong(11, idLiquidacion);
                        } else {
                            ps.setNull(11, Types.BIGINT);
                        }
                        ps.setString(12, idempPago);
                        ps.setString(13, pago.referencia());
                        ps.setInt(14, pago.cuotas());
                        ps.addBatch();
                    }
                    int[] resultadosBatch = ps.executeBatch();
                    for (int r : resultadosBatch) {
                        if (r == 0) {
                            LOGGER.log(Level.INFO, "Reintento de pago absorbido por idempotencia para el pedido #{0}", id_pedido);
                        }
                    }
                }

                try (PreparedStatement ps = conexion.prepareStatement("""
                        INSERT INTO clientes (documento, nombre) VALUES (?, ?)
                        ON DUPLICATE KEY UPDATE nombre = VALUES(nombre)
                        """)) {
                    ps.setString(1, doc);
                    ps.setString(2, nom);
                    ps.executeUpdate();
                } catch (SQLException ign) {
                    // La factura no se bloquea si la tabla de clientes no existe en una BD legacy.
                }

                try {
                    infraestructura.seguridad.ServicioLedgerFiscal.registrarFactura(
                            conexion, id_pedido, "FAC-" + id_pedido,
                            java.time.LocalDateTime.now(), subtotalBs, ivaBs, totalBs, null);
                } catch (SQLException exLedger) {
                    LOGGER.log(Level.WARNING, "No se pudo registrar en ledger fiscal para pedido #" + id_pedido, exLedger);
                    throw exLedger;
                }
                conexion.commit();
                return true;
            } catch (RuntimeException | SQLException ex) {
                try {
                    conexion.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                if (ex instanceof RuntimeException runtime) throw runtime;
                throw new DataAccessException("No se pudo guardar el detalle del pago.", ex);
            } finally {
                try {
                    conexion.setAutoCommit(autoCommitOriginal);
                } catch (SQLException ex) {
                    LOGGER.warning("No se pudo restaurar autoCommit luego de finalizar pago mixto: " + ex.getMessage());
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo finalizar el pedido con el desglose de pago.", ex);
        }
    }

    @Override
    public boolean actualizarEstadoConCliente(int id_pedido, String clienteNombre, String clienteDocumento,
            String metodoPago, BigDecimal efectivoBs, BigDecimal efectivoUsd) {
        if (id_pedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido para finalizarlo.");
        }
        String doc = clienteDocumento == null || clienteDocumento.trim().isEmpty() ? "V-00000000" : clienteDocumento.trim();
        String nom = clienteNombre == null || clienteNombre.trim().isEmpty() ? "Consumidor Final" : clienteNombre.trim();
        String pago = (metodoPago == null || metodoPago.trim().isEmpty()) ? "EFECTIVO" : metodoPago.trim().toUpperCase();
        Pedidos validacionPago = new Pedidos();
        validacionPago.setMetodoPago(pago);

        BigDecimal efectivoFinalBs = efectivoBs;
        BigDecimal efectivoFinalUsd = efectivoUsd;
        if ("MIXTO".equals(pago)) {
            if (efectivoBs == null || efectivoUsd == null) {
                throw ErrorAplicacionException.validacion("Para un pago mixto debe indicar el efectivo recibido en Bs. y USD (use 0 si no aplica).");
            }
            validacionPago.setEfectivoBs(efectivoBs);
            validacionPago.setEfectivoUsd(efectivoUsd);
            efectivoFinalBs = validacionPago.getEfectivoBs();
            efectivoFinalUsd = validacionPago.getEfectivoUsd();
        } else if (efectivoBs != null || efectivoUsd != null) {
            throw ErrorAplicacionException.validacion("El desglose de efectivo solo se admite para pagos MIXTO.");
        }

        String sql = """
            UPDATE pedidos
            SET estado = ?, cliente_nombre = ?, cliente_documento = ?, metodo_pago = ?,
                efectivo_bs = CASE
                    WHEN ? = 'MIXTO' THEN ?
                    WHEN ? IN ('EFECTIVO', 'EFECTIVO_BS') THEN COALESCE(total_bs, total * NULLIF(tasa_cambio, 0), 0)
                    ELSE 0 END,
                efectivo_usd = CASE
                    WHEN ? = 'MIXTO' THEN ?
                    WHEN ? = 'EFECTIVO_USD' THEN total
                    ELSE 0 END,
                cerrada_en = COALESCE(cerrada_en, CURRENT_TIMESTAMP)
            WHERE id = ? AND estado = 'PENDIENTE'
            """;
        try (Connection conexion = conexiones.getConnection()) {
            boolean exito;
            try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
                sentencia.setString(1, "FINALIZADO");
                sentencia.setString(2, nom);
                sentencia.setString(3, doc);
                sentencia.setString(4, pago);
                if ("MIXTO".equals(pago)) {
                    validarEfectivoMixto(conexion, id_pedido, efectivoFinalBs, efectivoFinalUsd);
                }
                sentencia.setString(5, pago);
                sentencia.setBigDecimal(6, efectivoFinalBs);
                sentencia.setString(7, pago);
                sentencia.setString(8, pago);
                sentencia.setBigDecimal(9, efectivoFinalUsd);
                sentencia.setString(10, pago);
                sentencia.setInt(11, id_pedido);
                int filas = sentencia.executeUpdate();
                if (filas == 0) {
                    return validarMotivoNoFinalizado(conexion, id_pedido);
                }
                exito = ErrorAplicacionException.resultadoUnaFila(
                        filas, "finalizar pedido " + id_pedido);
            }

            if (exito) {
                var anexasLibSimple = MesasUnidasJdbcHelper.liberarMesasUnidasDePedidoYRetornar(conexion, id_pedido);
                MetadatosMesaJdbcHelper.limpiarMetadatosPedido(conexion, id_pedido);
                try {
                    String sqlCliente = """
                        INSERT INTO clientes (documento, nombre)
                        VALUES (?, ?)
                        ON DUPLICATE KEY UPDATE nombre = VALUES(nombre)
                        """;
                    try (PreparedStatement sCli = conexion.prepareStatement(sqlCliente)) {
                        sCli.setString(1, doc);
                        sCli.setString(2, nom);
                        sCli.executeUpdate();
                    }
                } catch (SQLException ign) {
                    // No bloquear si la tabla clientes no está presente
                }

                try (PreparedStatement psPed = conexion.prepareStatement(
                        "SELECT total_bs, subtotal_bs, iva_bs, id_sala, num_mesa, tipo_pedido FROM pedidos WHERE id = ?")) {
                    psPed.setInt(1, id_pedido);
                    try (ResultSet rsPed = psPed.executeQuery()) {
                        if (rsPed.next()) {
                            int sId = rsPed.getInt("id_sala");
                            int nMesa = rsPed.getInt("num_mesa");
                            String tp = rsPed.getString("tipo_pedido");
                            if ("MESA".equalsIgnoreCase(tp) && sId > 0 && nMesa > 0) {
                                MetadatosMesaJdbcHelper.marcarPorLimpiarSiHabilitado(
                                        conexion, id_pedido, sId, nMesa, anexasLibSimple, nom);
                            }
                            BigDecimal totBs = rsPed.getBigDecimal("total_bs");
                            BigDecimal subBs = rsPed.getBigDecimal("subtotal_bs");
                            BigDecimal ivaBs = rsPed.getBigDecimal("iva_bs");
                            infraestructura.seguridad.ServicioLedgerFiscal.registrarFactura(
                                    conexion, id_pedido, "FAC-" + id_pedido,
                                    java.time.LocalDateTime.now(), subBs, ivaBs, totBs, null);
                        }
                    }
                } catch (SQLException exLedger) {
                    LOGGER.log(Level.WARNING, "No se pudo registrar en ledger fiscal para pedido #" + id_pedido, exLedger);
                }
            }
            return exito;
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo finalizar el pedido.", ex);
        }
    }

    private boolean validarMotivoNoFinalizado(Connection conexion, int id_pedido) throws SQLException {
        String sqlCheck = "SELECT estado FROM pedidos WHERE id = ?";
        try (PreparedStatement ps = conexion.prepareStatement(sqlCheck)) {
            ps.setInt(1, id_pedido);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String est = rs.getString("estado");
                    if ("FINALIZADO".equalsIgnoreCase(est)) {
                        return true;
                    }
                } else {
                    throw ErrorAplicacionException.validacion(
                            "No existe el pedido " + id_pedido + " para finalizar.");
                }
            }
        }
        return false;
    }

    private void validarEfectivoMixto(Connection conexion, int idPedido,
            BigDecimal efectivoBs, BigDecimal efectivoUsd) throws SQLException {
        String sql = "SELECT total, total_bs, tasa_cambio FROM pedidos WHERE id = ?";
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw ErrorAplicacionException.validacion("No existe el pedido " + idPedido + " para finalizar.");
                }
                BigDecimal totalUsd = rs.getBigDecimal("total");
                BigDecimal tasa = rs.getBigDecimal("tasa_cambio");
                if (tasa == null || tasa.signum() <= 0) {
                    throw ErrorAplicacionException.validacion("El pedido #" + idPedido + " no tiene tasa de cambio registrada.");
                }
                BigDecimal totalBs = rs.getBigDecimal("total_bs");
                if (totalBs == null) {
                    totalBs = totalUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                }
                BigDecimal equivalenteBs = efectivoBs.add(efectivoUsd.multiply(tasa))
                        .setScale(2, RoundingMode.HALF_UP);
                if (equivalenteBs.compareTo(totalBs) != 0) {
                    throw ErrorAplicacionException.validacion("El desglose del pago mixto debe completar exactamente Bs. "
                            + totalBs.setScale(2, RoundingMode.HALF_UP).toPlainString() + ".");
                }
            }
        }
    }

    @Override
    public boolean anularPedido(int id_pedido) {
        if (id_pedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido para anularlo.");
        }
        String sql = "UPDATE pedidos SET estado = 'ANULADO' WHERE id = ? AND estado != 'ANULADO'";
        try (Connection con = conexiones.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id_pedido);
            int filas = ps.executeUpdate();
            if (filas == 0) {
                // Verificar si no existe o ya estaba anulado
                String sqlVerif = "SELECT estado FROM pedidos WHERE id = ?";
                try (PreparedStatement psVerif = con.prepareStatement(sqlVerif)) {
                    psVerif.setInt(1, id_pedido);
                    try (ResultSet rs = psVerif.executeQuery()) {
                        if (rs.next()) {
                            if ("ANULADO".equalsIgnoreCase(rs.getString("estado"))) {
                                throw ErrorAplicacionException.validacion("El pedido #" + id_pedido + " ya se encuentra anulado.");
                            }
                        } else {
                            throw ErrorAplicacionException.validacion("No existe el pedido #" + id_pedido + " para anular.");
                        }
                    }
                }
            } else {
                MesasUnidasJdbcHelper.liberarMesasUnidasDePedido(con, id_pedido);
                MetadatosMesaJdbcHelper.limpiarMetadatosPedido(con, id_pedido);
            }
            return filas > 0;
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo anular el pedido #" + id_pedido + ".", ex);
        }
    }

    @Override
    public boolean anularPedidoConAuditoria(int id_pedido, String motivo, String usuario) {
        if (id_pedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido para anularlo.");
        }
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la anulación del pedido.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";

        String sqlUpdate = "UPDATE pedidos SET estado = 'ANULADO' WHERE id = ? AND estado != 'ANULADO'";
        String sqlAuditoria = """
            INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora)
            VALUES (?, 'ANULACION', ?, ?, CURRENT_TIMESTAMP)
            """;

        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                // Si tiene pagos registrados, impedir anular a menos que tenga movimientos de devolución/crédito/anulación equivalentes registrados (Invariante F-07)
                BigDecimal pagadoUsd = BigDecimal.ZERO;
                try (PreparedStatement psPagos = con.prepareStatement(
                        "SELECT COALESCE(SUM(COALESCE(monto_usd, CASE WHEN moneda = 'USD' THEN monto_aplicado ELSE ROUND(monto_bs / NULLIF(tasa_cambio, 0), 2) END)), 0) FROM pedido_pagos WHERE id_pedido = ?")) {
                    psPagos.setInt(1, id_pedido);
                    try (ResultSet rs = psPagos.executeQuery()) {
                        if (rs.next()) {
                            pagadoUsd = rs.getBigDecimal(1);
                        }
                    }
                }

                if (pagadoUsd != null && pagadoUsd.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal compensadoUsd = BigDecimal.ZERO;
                    int cantMovimientos = 0;
                    try (PreparedStatement psMov = con.prepareStatement(
                            "SELECT COUNT(*), COALESCE(SUM(CASE WHEN moneda = 'USD' THEN monto_origen ELSE ROUND(equivalente_ves / NULLIF(tasa_cambio, 0), 2) END), 0) FROM pedido_saldos_movimientos WHERE id_pedido = ? AND tipo IN ('DEVOLUCION','CREDITO','ANULACION')")) {
                        psMov.setInt(1, id_pedido);
                        try (ResultSet rsMov = psMov.executeQuery()) {
                            if (rsMov.next()) {
                                cantMovimientos = rsMov.getInt(1);
                                compensadoUsd = rsMov.getBigDecimal(2);
                            }
                        }
                    }

                    // Consultar estado actual del pedido para distinguir anulación de mesa abierta / abono parcial (PENDIENTE) vs anulación de factura cobrada (FINALIZADO)
                    String estadoActual = "PENDIENTE";
                    try (PreparedStatement psEst = con.prepareStatement("SELECT estado FROM pedidos WHERE id = ?")) {
                        psEst.setInt(1, id_pedido);
                        try (ResultSet rsEst = psEst.executeQuery()) {
                            if (rsEst.next()) {
                                estadoActual = rsEst.getString("estado");
                            }
                        }
                    }

                    if ("FINALIZADO".equalsIgnoreCase(estadoActual) && cantMovimientos == 0) {
                        // Venta cobrada sin devolución manual previa (F-57 / AceptacionOperacionesPosYReversionTest):
                        // Generar atómicamente los contra-asientos formales de anulación en pedido_saldos_movimientos
                        List<Object[]> pagosRegistrados = new ArrayList<>();
                        try (PreparedStatement psPagosDet = con.prepareStatement(
                                "SELECT id, id_liquidacion, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd, monto_aplicado " +
                                "FROM pedido_pagos WHERE id_pedido = ?")) {
                            psPagosDet.setInt(1, id_pedido);
                            try (ResultSet rsPagosDet = psPagosDet.executeQuery()) {
                                while (rsPagosDet.next()) {
                                    pagosRegistrados.add(new Object[]{
                                        rsPagosDet.getLong("id"),
                                        rsPagosDet.getObject("id_liquidacion"),
                                        rsPagosDet.getString("metodo_pago"),
                                        rsPagosDet.getString("moneda"),
                                        rsPagosDet.getBigDecimal("monto"),
                                        rsPagosDet.getBigDecimal("tasa_cambio"),
                                        rsPagosDet.getBigDecimal("monto_bs"),
                                        rsPagosDet.getBigDecimal("monto_usd"),
                                        rsPagosDet.getBigDecimal("monto_aplicado")
                                    });
                                }
                            }
                        }
                        restaurarStockPedido(con, id_pedido, "Anulación factura #" + id_pedido + ": " + motivo.trim(), usr);

                if (!pagosRegistrados.isEmpty()) {
                            String sqlContra = """
                                INSERT INTO pedido_saldos_movimientos (
                                    id_pedido, id_liquidacion, tipo, moneda, monto_origen, equivalente_ves, tasa_cambio, actor, motivo, idempotency_key
                                ) VALUES (?, ?, 'ANULACION', ?, ?, ?, ?, ?, ?, ?)
                                ON DUPLICATE KEY UPDATE motivo = VALUES(motivo)
                                """;
                            try (PreparedStatement psContra = con.prepareStatement(sqlContra)) {
                                for (Object[] pago : pagosRegistrados) {
                                    long idPago = (Long) pago[0];
                                    Long idLiq = pago[1] != null ? ((Number) pago[1]).longValue() : null;
                                    String metodoPago = (String) pago[2];
                                    String moneda = (String) pago[3];
                                    BigDecimal monto = pago[8] != null ? (BigDecimal) pago[8] : (BigDecimal) pago[4];
                                    BigDecimal tasa = (BigDecimal) pago[5];
                                    BigDecimal eqVes = pago[6] != null ? (BigDecimal) pago[6] : (BigDecimal) pago[4];

                                    psContra.setInt(1, id_pedido);
                                    if (idLiq != null) {
                                        psContra.setLong(2, idLiq);
                                    } else {
                                        psContra.setNull(2, java.sql.Types.BIGINT);
                                    }
                                    psContra.setString(3, moneda != null ? moneda : "USD");
                                    psContra.setBigDecimal(4, monto != null ? monto : BigDecimal.ZERO);
                                    psContra.setBigDecimal(5, eqVes != null ? eqVes : BigDecimal.ZERO);
                                    psContra.setBigDecimal(6, tasa != null ? tasa : BigDecimal.ONE);
                                    psContra.setString(7, usr);
                                    psContra.setString(8, "Anulación factura #" + id_pedido + " (" + metodoPago + "): " + motivo.trim());
                                    psContra.setString(9, "ANUL-" + id_pedido + "-PAGO-" + idPago);
                                    psContra.executeUpdate();
                                }
                            }
                        }
                    } else if (compensadoUsd == null || compensadoUsd.compareTo(pagadoUsd.subtract(new BigDecimal("0.01"))) < 0) {
                        // Invariante F-07 y D3: Pedido PENDIENTE con abonos o pedido con compensación incompleta
                        throw ErrorAplicacionException.validacion(
                                "El pedido #" + id_pedido + " tiene pagos registrados por $" + pagadoUsd.setScale(2, RoundingMode.HALF_UP)
                                + " y solo se ha compensado/devuelto $" + (compensadoUsd != null ? compensadoUsd.setScale(2, RoundingMode.HALF_UP) : "0.00")
                                + "; se requiere contra-asiento o devolución equivalente antes de anular.");
                    }
                }

                int filas;
                try (PreparedStatement psUpdate = con.prepareStatement(sqlUpdate)) {
                    psUpdate.setInt(1, id_pedido);
                    filas = psUpdate.executeUpdate();
                }
                if (filas > 0) {
                    MesasUnidasJdbcHelper.liberarMesasUnidasDePedido(con, id_pedido);
                    MetadatosMesaJdbcHelper.limpiarMetadatosPedido(con, id_pedido);
                }
                if (filas == 0) {
                    String sqlVerif = "SELECT estado FROM pedidos WHERE id = ?";
                    try (PreparedStatement psVerif = con.prepareStatement(sqlVerif)) {
                        psVerif.setInt(1, id_pedido);
                        try (ResultSet rs = psVerif.executeQuery()) {
                            if (rs.next()) {
                                if ("ANULADO".equalsIgnoreCase(rs.getString("estado"))) {
                                    throw ErrorAplicacionException.validacion("El pedido #" + id_pedido + " ya se encuentra anulado.");
                                }
                            } else {
                                throw ErrorAplicacionException.validacion("No existe el pedido #" + id_pedido + " para anular.");
                            }
                        }
                    }
                }

        restaurarStockPedido(con, id_pedido, "Anulación pedido #" + id_pedido + ": " + motivo.trim(), usr);

                try (PreparedStatement psAud = con.prepareStatement(sqlAuditoria)) {
                    psAud.setInt(1, id_pedido);
                    psAud.setString(2, motivo.trim());
                    psAud.setString(3, usr);
                    psAud.executeUpdate();
                }

                con.commit();
                return true;
            } catch (Exception ex) {
                con.rollback();
                if (ex instanceof ErrorAplicacionException eae) {
                    throw eae;
                }
                throw new DataAccessException("No se pudo anular el pedido de forma atómica: " + ex.getMessage(), ex);
            } finally {
                con.setAutoCommit(autoCommitPrevio);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Error de conexión al anular el pedido: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean actualizarEstadoConCliente(int id_pedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<PagoPedido> pagos, String motivoCortesia,
            BigDecimal tasaSecundariaAplicada, Servicio.AutorizacionSupervisorContexto supervisor) {
        if (tasaSecundariaAplicada != null && tasaSecundariaAplicada.signum() > 0) {
            return actualizarEstadoConClienteInterno(id_pedido, clienteNombre, clienteDocumento,
                    metodoPago, pagos, tasaSecundariaAplicada, supervisor);
        }
        return actualizarEstadoConCliente(id_pedido, clienteNombre, clienteDocumento,
                metodoPago, pagos, motivoCortesia, supervisor);
    }

    @Override
    public boolean actualizarEstadoConCliente(int id_pedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<PagoPedido> pagos, String motivoCortesia,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        boolean ok = actualizarEstadoConCliente(id_pedido, clienteNombre, clienteDocumento, metodoPago, pagos);
        if (ok && ((motivoCortesia != null && !motivoCortesia.isBlank()) || (supervisor != null && supervisor.tieneSupervisor()))) {
            String motivoAud = supervisor != null && supervisor.tieneSupervisor()
                    ? com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.formatear(
                            "CORTESIA: ", supervisor.supervisorNombre(), supervisor.supervisorId(),
                            motivoCortesia, null,
                            com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS)
                    : com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.truncar(
                            "CORTESIA: " + motivoCortesia,
                            com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
            try (Connection conAud = conexiones.getConnection();
                 PreparedStatement psAud = conAud.prepareStatement(
                         "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) VALUES (?, 'COBRO', ?, ?, CURRENT_TIMESTAMP)")) {
                psAud.setInt(1, id_pedido);
                psAud.setString(2, motivoAud);
                psAud.setString(3, "Caja");
                psAud.executeUpdate();
            } catch (SQLException exAud) {
                LOGGER.log(Level.WARNING, "No se pudo registrar auditoría de cortesía en pedido #" + id_pedido, exAud);
            }
        }
        return ok;
    }

    @Override
    public boolean anularPedidoConAuditoria(int id_pedido, String motivo, String usuario,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        String motivoFinal = supervisor != null && supervisor.tieneSupervisor()
                ? com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.formatear(
                        null, supervisor.supervisorNombre(), supervisor.supervisorId(), motivo, null,
                        com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS)
                : com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.truncar(
                        motivo, com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
        return anularPedidoConAuditoria(id_pedido, motivoFinal, usuario);
    }

    @Override
    public boolean anularFacturaCobradaConDevolucion(int id_pedido, String motivo, String usr,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        String motivoFinal = supervisor != null && supervisor.tieneSupervisor()
                ? com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.formatear(
                        null, supervisor.supervisorNombre(), supervisor.supervisorId(), motivo, null,
                        com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS)
                : com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.truncar(
                        motivo, com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
        return anularFacturaCobradaConDevolucion(id_pedido, motivoFinal, usr);
    }

    @Override
    public boolean anularFacturaCobradaConDevolucion(int id_pedido, String motivo, String usr) {
        if (id_pedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido para anular.");
        }
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la anulación de la factura.");
        }

        String sqlUpdate = "UPDATE pedidos SET estado = 'ANULADO', cerrada_en = CURRENT_TIMESTAMP WHERE id = ?";
        String sqlAuditoria = """
            INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora)
            VALUES (?, 'ANULACION', ?, ?, CURRENT_TIMESTAMP)
            """;

        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                // 1. Si tiene pagos registrados, generar atómicamente los contra-asientos contables de anulación/reversión
                List<Object[]> pagosRegistrados = new ArrayList<>();
                try (PreparedStatement psPagos = con.prepareStatement(
                        "SELECT id, id_liquidacion, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd, monto_aplicado " +
                        "FROM pedido_pagos WHERE id_pedido = ?")) {
                    psPagos.setInt(1, id_pedido);
                    try (ResultSet rs = psPagos.executeQuery()) {
                        while (rs.next()) {
                            pagosRegistrados.add(new Object[]{
                                rs.getLong("id"),
                                rs.getObject("id_liquidacion"),
                                rs.getString("metodo_pago"),
                                rs.getString("moneda"),
                                rs.getBigDecimal("monto"),
                                rs.getBigDecimal("tasa_cambio"),
                                rs.getBigDecimal("monto_bs"),
                                rs.getBigDecimal("monto_usd"),
                                rs.getBigDecimal("monto_aplicado")
                            });
                        }
                    }
                }

                restaurarStockPedido(con, id_pedido, "Anulación factura #" + id_pedido + ": " + motivo.trim(), usr);

                if (!pagosRegistrados.isEmpty()) {
                    String sqlContraAsiento = """
                        INSERT INTO pedido_saldos_movimientos (
                            id_pedido, id_liquidacion, tipo, moneda, monto_origen, equivalente_ves, tasa_cambio, actor, motivo, idempotency_key
                        ) VALUES (?, ?, 'ANULACION', ?, ?, ?, ?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE motivo = VALUES(motivo)
                        """;
                    try (PreparedStatement psContra = con.prepareStatement(sqlContraAsiento)) {
                        for (Object[] pago : pagosRegistrados) {
                            long idPago = (Long) pago[0];
                            Long idLiq = pago[1] != null ? ((Number) pago[1]).longValue() : null;
                            String metodoPago = (String) pago[2];
                            String moneda = (String) pago[3];
                            BigDecimal monto = pago[8] != null ? (BigDecimal) pago[8] : (BigDecimal) pago[4];
                            BigDecimal tasa = (BigDecimal) pago[5];
                            BigDecimal eqVes = pago[6] != null ? (BigDecimal) pago[6] : (BigDecimal) pago[4];

                            psContra.setInt(1, id_pedido);
                            if (idLiq != null) {
                                psContra.setLong(2, idLiq);
                            } else {
                                psContra.setNull(2, java.sql.Types.BIGINT);
                            }
                            psContra.setString(3, moneda != null ? moneda : "USD");
                            psContra.setBigDecimal(4, monto != null ? monto : BigDecimal.ZERO);
                            psContra.setBigDecimal(5, eqVes != null ? eqVes : BigDecimal.ZERO);
                            psContra.setBigDecimal(6, tasa != null ? tasa : BigDecimal.ONE);
                            psContra.setString(7, usr);
                            psContra.setString(8, "Anulación factura #" + id_pedido + " (" + metodoPago + "): " + motivo.trim());
                            psContra.setString(9, "ANUL-" + id_pedido + "-PAGO-" + idPago);
                            psContra.executeUpdate();
                        }
                    }
                }

                int filas;
                try (PreparedStatement psUpdate = con.prepareStatement(sqlUpdate)) {
                    psUpdate.setInt(1, id_pedido);
                    filas = psUpdate.executeUpdate();
                }
                if (filas > 0) {
                    MesasUnidasJdbcHelper.liberarMesasUnidasDePedido(con, id_pedido);
                    MetadatosMesaJdbcHelper.limpiarMetadatosPedido(con, id_pedido);
                }
                if (filas == 0) {
                    String sqlVerif = "SELECT estado FROM pedidos WHERE id = ?";
                    try (PreparedStatement psVerif = con.prepareStatement(sqlVerif)) {
                        psVerif.setInt(1, id_pedido);
                        try (ResultSet rs = psVerif.executeQuery()) {
                            if (rs.next()) {
                                if ("ANULADO".equalsIgnoreCase(rs.getString("estado"))) {
                                    throw ErrorAplicacionException.validacion("El pedido #" + id_pedido + " ya se encuentra anulado.");
                                }
                            } else {
                                throw ErrorAplicacionException.validacion("No existe el pedido #" + id_pedido + " para anular.");
                            }
                        }
                    }
                }

                try (PreparedStatement psAud = con.prepareStatement(sqlAuditoria)) {
                    psAud.setInt(1, id_pedido);
                    psAud.setString(2, motivo.trim());
                    psAud.setString(3, usr);
                    psAud.executeUpdate();
                }

                restaurarStockPedido(con, id_pedido, "Anulación factura #" + id_pedido + ": " + motivo.trim(), usr);

                if (!pagosRegistrados.isEmpty()) {
                    BigDecimal totalAnuladoBs = BigDecimal.ZERO;
                    for (Object[] pago : pagosRegistrados) {
                        BigDecimal eqVes = pago[6] != null ? (BigDecimal) pago[6] : (BigDecimal) pago[4];
                        if (eqVes != null) {
                            totalAnuladoBs = totalAnuladoBs.add(eqVes);
                        }
                    }
                    try {
                        infraestructura.seguridad.ServicioLedgerFiscal.registrarAnulacionFactura(
                                con, id_pedido, "ANUL-" + id_pedido,
                                java.time.LocalDateTime.now(), totalAnuladoBs, motivo, null);
                    } catch (SQLException exLedger) {
                        LOGGER.log(Level.WARNING, "No se pudo registrar anulación en ledger fiscal para pedido #" + id_pedido, exLedger);
                        throw exLedger;
                    }
                }

                con.commit();
                return true;
            } catch (Exception ex) {
                con.rollback();
                if (ex instanceof ErrorAplicacionException eae) {
                    throw eae;
                }
                throw new DataAccessException("No se pudo anular la factura con devolución de forma atómica: " + ex.getMessage(), ex);
            } finally {
                con.setAutoCommit(autoCommitPrevio);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Error de conexión al anular la factura con devolución: " + ex.getMessage(), ex);
        }
    }

    @Override
    public int anularPedidosPendientesPorFecha(java.time.LocalDate fecha, String motivo, String usuario) {
        if (fecha == null) {
            throw ErrorAplicacionException.validacion("Debe especificar la fecha para anular pedidos pendientes.");
        }
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la anulación por fecha.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";

        String sqlSelect = "SELECT id FROM pedidos WHERE estado = 'PENDIENTE' AND DATE(fecha) = ? ORDER BY id";
        List<Integer> ids = new ArrayList<>();
        try (Connection con = conexiones.getConnection();
             PreparedStatement ps = con.prepareStatement(sqlSelect)) {
            ps.setDate(1, java.sql.Date.valueOf(fecha));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getInt("id"));
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Error al consultar pedidos pendientes de la fecha: " + ex.getMessage(), ex);
        }

        int anulados = 0;
        for (int id : ids) {
            try {
                if (anularPedidoConAuditoria(id, motivo.trim(), usr)) {
                    anulados++;
                }
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "No se pudo anular pedido pendiente #" + id + " por fecha: " + ex.getMessage(), ex);
            }
        }
        return anulados;
    }

    @Override
    public boolean cerrarMesa(int idPedido, int versionEsperada) {
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido para cerrar la mesa.");
        }
        int maxReintentos = 2;
        for (int intento = 1; intento <= maxReintentos; intento++) {
            try (Connection con = conexiones.getConnection()) {
                boolean autoCommitOriginal = con.getAutoCommit();
                con.setAutoCommit(false);
                try {
                    // 1. Bloquear configuración (tasa e IVA) en orden global config -> pedidos -> detalle -> platos
                    BigDecimal tasaActual = null;
                    BigDecimal ivaPorcentaje = null;
                    try (PreparedStatement psConf = con.prepareStatement(
                            "SELECT tasa_dolar, iva_porcentaje FROM config WHERE id = 1 FOR UPDATE")) {
                        try (ResultSet rsConf = psConf.executeQuery()) {
                            if (rsConf.next()) {
                                tasaActual = rsConf.getBigDecimal("tasa_dolar");
                                ivaPorcentaje = rsConf.getBigDecimal("iva_porcentaje");
                            }
                        }
                    }
                    // SSOT: tras bloquear config (orden canónico), el KV manda si es positivo.
                    try (PreparedStatement psKv = con.prepareStatement(
                            "SELECT valor FROM configuracion_sistema WHERE clave = 'tasa_dolar' FOR UPDATE")) {
                        try (ResultSet rsKv = psKv.executeQuery()) {
                            if (rsKv.next()) {
                                BigDecimal tasaSsot = com.restaurante.shared.config.CatalogoConfiguracionOperativa
                                        .resolverTasaDolar(
                                                com.restaurante.shared.config.CatalogoConfiguracionOperativa
                                                        .parsearTasaDolar(rsKv.getString("valor")),
                                                tasaActual);
                                if (tasaSsot != null) {
                                    tasaActual = tasaSsot;
                                }
                            }
                        }
                    }
                    if (tasaActual == null || tasaActual.signum() <= 0) {
                        throw ErrorAplicacionException.validacion("La tasa de cambio configurada en el sistema es inválida o no ha sido establecida.");
                    }
                    BigDecimal tasaNormalizada = tasaActual.setScale(4, RoundingMode.HALF_UP);
                    if (ivaPorcentaje == null || ivaPorcentaje.compareTo(BigDecimal.ZERO) < 0) {
                        throw ErrorAplicacionException.validacion("El porcentaje de IVA configurado en el sistema es inválido o no ha sido establecido.");
                    }
                    BigDecimal ivaNormalizado = ivaPorcentaje.setScale(2, RoundingMode.HALF_UP);

                    // 2. Bloquear pedido
                    int versionActual;
                    java.sql.Timestamp cerradaEn;
                    String estado;
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id, estado, cerrada_en, version_precio FROM pedidos WHERE id = ? FOR UPDATE")) {
                        ps.setInt(1, idPedido);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw ErrorAplicacionException.validacion("No existe el pedido #" + idPedido + ".");
                            }
                            estado = rs.getString("estado");
                            cerradaEn = rs.getTimestamp("cerrada_en");
                            versionActual = rs.getInt("version_precio");
                        }
                    }

                    if (!"PENDIENTE".equalsIgnoreCase(estado)) {
                        throw ErrorAplicacionException.validacion("El pedido #" + idPedido + " no está pendiente (estado actual: " + estado + ").");
                    }

                    if (cerradaEn != null) {
                        if (versionEsperada > 0 && versionActual != versionEsperada && versionActual != versionEsperada + 1) {
                            throw ErrorAplicacionException.validacion("La mesa ya fue cerrada con una cotización distinta (versión " + versionActual + ").");
                        }
                        con.rollback();
                        return true;
                    }

                    if (versionEsperada > 0 && versionActual != versionEsperada) {
                        throw ErrorAplicacionException.validacion("La comanda fue modificada recientemente; recargue antes de cerrar (versión actual: "
                                + versionActual + ", esperada: " + versionEsperada + ").");
                    }

                    // 3. Bloquear líneas del pedido
                    List<DetallePedido> detalles = new ArrayList<>();
                    try (PreparedStatement psDet = con.prepareStatement(
                            "SELECT id, id_plato, nombre, cantidad, precio, moneda_base, aplica_iva, precio_incluye_iva, " +
                            "iva_porcentaje, precio_congelado, variantes, enviar_cocina FROM detalle_pedidos WHERE id_pedido = ? ORDER BY id ASC FOR UPDATE")) {
                        psDet.setInt(1, idPedido);
                        try (ResultSet rsDet = psDet.executeQuery()) {
                            while (rsDet.next()) {
                                DetallePedido d = new DetallePedido();
                                d.setId(rsDet.getInt("id"));
                                int idP = rsDet.getInt("id_plato");
                                d.setIdPlato(rsDet.wasNull() ? null : idP);
                                d.setNombre(rsDet.getString("nombre"));
                                d.setCantidad(rsDet.getInt("cantidad"));
                                d.setPrecioDecimal(rsDet.getBigDecimal("precio"));
                                d.setMonedaBase(rsDet.getString("moneda_base"));
                                boolean aplica = rsDet.getBoolean("aplica_iva");
                                d.setAplicaIva(rsDet.wasNull() ? null : aplica);
                                int inc = rsDet.getInt("precio_incluye_iva");
                                d.setPrecioIncluyeIva(rsDet.wasNull() ? null : (inc != 0));
                                d.setIvaPorcentaje(rsDet.getBigDecimal("iva_porcentaje"));
                                d.setPrecioCongelado(rsDet.getInt("precio_congelado") != 0);
                                d.setVariantes(rsDet.getString("variantes"));
                                boolean enviarCocina = rsDet.getBoolean("enviar_cocina");
                                d.setEnviarCocina(rsDet.wasNull() ? true : enviarCocina);
                                detalles.add(d);
                            }
                        }
                    }

                    if (detalles.isEmpty()) {
                        throw ErrorAplicacionException.validacion("El pedido #" + idPedido + " no tiene detalles asociados.");
                    }

                    // 4. Bloquear y releer platos del catálogo para las líneas no congeladas
                    for (DetallePedido d : detalles) {
                        if (d.getMonedaBase() == null || d.getMonedaBase().isBlank()) {
                            throw ErrorAplicacionException.validacion("La comanda #" + idPedido
                                    + " contiene productos heredados sin clasificar; asígneles moneda base antes de cerrar.");
                        }
                        if (d.getPrecioIncluyeIva() == null) {
                            throw ErrorAplicacionException.validacion("La comanda #" + idPedido
                                    + " contiene productos sin condición de precio con IVA incluido definida antes de cerrar.");
                        }

                        if (!d.isPrecioCongelado() && d.getIdPlato() != null && d.getIdPlato() > 0) {
                            try (PreparedStatement psPla = con.prepareStatement(
                                    "SELECT nombre, moneda_base, precio_usd, precio_ves, aplica_iva, precio_incluye_iva, activo, precio_clasificado " +
                                    "FROM platos WHERE id = ? FOR UPDATE")) {
                                psPla.setInt(1, d.getIdPlato());
                                try (ResultSet rsPla = psPla.executeQuery()) {
                                    if (!rsPla.next() || rsPla.getInt("activo") == 0) {
                                        throw ErrorAplicacionException.validacion("El producto '" + d.getNombre() + "' ya no está activo en el catálogo.");
                                    }
                                    if (rsPla.getInt("precio_clasificado") == 0) {
                                        throw ErrorAplicacionException.validacion("El producto '" + d.getNombre() + "' no tiene sus precios clasificados en el catálogo.");
                                    }
                                    String mb = rsPla.getString("moneda_base");
                                    d.setMonedaBase(mb);
                                    boolean gravado = rsPla.getInt("aplica_iva") != 0;
                                    d.setAplicaIva(gravado);
                                    int incIva = rsPla.getInt("precio_incluye_iva");
                                    boolean wasNull = rsPla.wasNull();
                                    if (gravado && wasNull) {
                                        throw ErrorAplicacionException.validacion("El producto '" + d.getNombre() + "' no tiene clasificada la condición de IVA incluido en el catálogo.");
                                    }
                                    d.setPrecioIncluyeIva(!wasNull && incIva != 0);
                                    BigDecimal precioCat = "VES".equalsIgnoreCase(mb) ? rsPla.getBigDecimal("precio_ves") : rsPla.getBigDecimal("precio_usd");
                                    if (precioCat != null && precioCat.signum() > 0) {
                                        d.setPrecioDecimal(precioCat);
                                    }
                                }
                            }
                        }
                        d.setIvaPorcentaje(Boolean.TRUE.equals(d.getAplicaIva()) ? ivaNormalizado : BigDecimal.ZERO.setScale(2));
                    }

                    // 5. Cálculo exacto sin inferencias mediante CalculoMonetarioPedido
                    CalculoPedido calculo = CalculoMonetarioPedido.calcularPedido(detalles, tasaNormalizada);

                    // 6. Actualizar y congelar líneas de detalle
                    String sqlUpdDetalle = """
                        UPDATE detalle_pedidos
                        SET precio = ?, moneda_base = ?, aplica_iva = ?, precio_incluye_iva = ?, iva_porcentaje = ?,
                            precio_congelado = 1, congelado_en = CURRENT_TIMESTAMP, congelado_motivo = 'CIERRE_MESA'
                        WHERE id = ?
                        """;
                    try (PreparedStatement psUpdDet = con.prepareStatement(sqlUpdDetalle)) {
                        for (DetallePedido d : detalles) {
                            psUpdDet.setBigDecimal(1, d.getPrecioDecimal());
                            psUpdDet.setString(2, d.getMonedaBase());
                            psUpdDet.setBoolean(3, Boolean.TRUE.equals(d.getAplicaIva()));
                            psUpdDet.setBoolean(4, Boolean.TRUE.equals(d.getPrecioIncluyeIva()));
                            psUpdDet.setBigDecimal(5, d.getIvaPorcentaje());
                            psUpdDet.setInt(6, d.getId());
                            psUpdDet.addBatch();
                        }
                        psUpdDet.executeBatch();
                    }

                    // 7. Actualizar cabecera del pedido e incrementar version_precio + 1 y marcar cerrada_en
                    String sqlUpdPedido = """
                        UPDATE pedidos
                        SET subtotal = ?, iva_porcentaje = ?, iva_monto = ?, total = ?,
                            tasa_cambio = ?, subtotal_bs = ?, iva_bs = ?, total_bs = ?,
                            version_precio = version_precio + 1, cerrada_en = CURRENT_TIMESTAMP
                        WHERE id = ? AND cerrada_en IS NULL
                        """;
                    try (PreparedStatement psUpdPed = con.prepareStatement(sqlUpdPedido)) {
                        psUpdPed.setBigDecimal(1, calculo.subtotalUsd());
                        psUpdPed.setBigDecimal(2, ivaNormalizado);
                        psUpdPed.setBigDecimal(3, calculo.ivaUsd());
                        psUpdPed.setBigDecimal(4, calculo.totalUsd());
                        psUpdPed.setBigDecimal(5, tasaNormalizada);
                        psUpdPed.setBigDecimal(6, calculo.subtotalVes());
                        psUpdPed.setBigDecimal(7, calculo.ivaVes());
                        psUpdPed.setBigDecimal(8, calculo.totalVes());
                        psUpdPed.setInt(9, idPedido);
                        int filas = psUpdPed.executeUpdate();
                        if (filas == 0) {
                            con.rollback();
                            return true;
                        }
                    }

                    con.commit();
                    return true;
                } catch (SQLException exSql) {
                    try { con.rollback(); } catch (SQLException rEx) { exSql.addSuppressed(rEx); }
                    if (esDeadlock(exSql) && intento < maxReintentos) {
                        try { Thread.sleep(50L * intento); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                        continue;
                    }
                    throw exSql;
                } catch (Exception ex) {
                    try { con.rollback(); } catch (SQLException rEx) { ex.addSuppressed(rEx); }
                    if (ex instanceof RuntimeException re) throw re;
                    throw new DataAccessException("Error al cerrar la mesa del pedido #" + idPedido, ex);
                } finally {
                    try { con.setAutoCommit(autoCommitOriginal); } catch (SQLException ignored) {}
                }
            } catch (SQLException ex) {
                throw new DataAccessException("No se pudo conectar a la base de datos para cerrar la mesa.", ex);
            }
        }
        return false;
    }

    private static boolean esDeadlock(SQLException ex) {
        if ("40001".equals(ex.getSQLState()) || ex.getErrorCode() == 1213) {
            return true;
        }
        Throwable causa = ex.getCause();
        if (causa instanceof SQLException subEx) {
            return esDeadlock(subEx);
        }
        return false;
    }

    @Override
    public ResumenConciliacionPedido resumenConciliacion(int idPedido) {
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido.");
        }
        try (Connection con = conexiones.getConnection()) {
            boolean cerrado = false;
            int versionPrecio = 1;
            BigDecimal tasa = BigDecimal.ZERO;
            BigDecimal totalUsd = BigDecimal.ZERO;
            BigDecimal totalBs = BigDecimal.ZERO;

            String estado = "PENDIENTE";
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT estado, total, total_bs, tasa_cambio, cerrada_en, version_precio FROM pedidos WHERE id = ?")) {
                ps.setInt(1, idPedido);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw ErrorAplicacionException.validacion("No existe el pedido #" + idPedido + ".");
                    }
                    estado = rs.getString("estado");
                    totalUsd = rs.getBigDecimal("total");
                    tasa = rs.getBigDecimal("tasa_cambio");
                    totalBs = rs.getBigDecimal("total_bs");
                    if (tasa == null || tasa.signum() <= 0) {
                        throw ErrorAplicacionException.validacion("El pedido #" + idPedido + " no tiene tasa de cambio registrada.");
                    }
                    if (totalBs == null) {
                        throw ErrorAplicacionException.validacion("El pedido #" + idPedido + " no tiene total en bolívares registrado.");
                    }
                    cerrado = rs.getTimestamp("cerrada_en") != null;
                    versionPrecio = rs.getInt("version_precio");
                }
            }

            // Si el pedido está anulado, no hay cobranza activa exigible ni deuda pendiente
            if ("ANULADO".equalsIgnoreCase(estado)) {
                return new ResumenConciliacionPedido(
                        idPedido, cerrado, versionPrecio, tasa,
                        totalUsd != null ? totalUsd.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2),
                        totalBs != null ? totalBs.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2),
                        BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                        BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                        BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2));
            }

            // P2-D: montos aplicados por moneda de origen con redondeo exacto individual por abono.
            // monto_bs / monto_usd guardan el equivalente aplicado a tasa del pago.
            // Legado: sin monto_aplicado se usa monto_bs (importe aplicado histórico).
            BigDecimal pagadoBsAplicado = BigDecimal.ZERO.setScale(2);
            BigDecimal pagadoUsdAplicado = BigDecimal.ZERO.setScale(2);
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT moneda, monto_aplicado, monto_bs, monto_usd, tasa_cambio FROM pedido_pagos WHERE id_pedido = ?")) {
                ps.setInt(1, idPedido);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String mon = rs.getString("moneda");
                        BigDecimal mAplicado = rs.getBigDecimal("monto_aplicado");
                        BigDecimal mBs = rs.getBigDecimal("monto_bs");
                        BigDecimal mUsd = rs.getBigDecimal("monto_usd");
                        BigDecimal tCam = rs.getBigDecimal("tasa_cambio");

                        // Bolívares aplicados
                        BigDecimal bsFila = mBs != null ? mBs : (mAplicado != null ? mAplicado : BigDecimal.ZERO);
                        pagadoBsAplicado = pagadoBsAplicado.add(bsFila.setScale(2, RoundingMode.HALF_UP));

                        // USD aplicados con redondeo individual por abono (idéntico a PagoPedido.equivalenteUsd)
                        BigDecimal usdFila;
                        if (mUsd != null) {
                            usdFila = mUsd.setScale(2, RoundingMode.HALF_UP);
                        } else if ("USD".equalsIgnoreCase(mon)) {
                            usdFila = (mAplicado != null ? mAplicado : bsFila).setScale(2, RoundingMode.HALF_UP);
                        } else if (tCam != null && tCam.signum() > 0) {
                            usdFila = bsFila.divide(tCam, 2, RoundingMode.HALF_UP);
                        } else {
                            usdFila = BigDecimal.ZERO.setScale(2);
                        }
                        pagadoUsdAplicado = pagadoUsdAplicado.add(usdFila);
                    }
                }
            }

            // Deducir movimientos de compensación / devolución registrados en pedido_saldos_movimientos
            try (PreparedStatement psMov = con.prepareStatement(
                    "SELECT tipo, moneda, monto_origen, equivalente_ves, tasa_cambio FROM pedido_saldos_movimientos WHERE id_pedido = ? AND tipo IN ('DEVOLUCION','CREDITO','ANULACION')")) {
                psMov.setInt(1, idPedido);
                try (ResultSet rsMov = psMov.executeQuery()) {
                    while (rsMov.next()) {
                        String mon = rsMov.getString("moneda");
                        BigDecimal eqVes = rsMov.getBigDecimal("equivalente_ves");
                        BigDecimal mOrigen = rsMov.getBigDecimal("monto_origen");
                        BigDecimal tCam = rsMov.getBigDecimal("tasa_cambio");

                        BigDecimal devBs = eqVes != null ? eqVes : BigDecimal.ZERO;
                        BigDecimal devUsd;
                        if ("USD".equalsIgnoreCase(mon)) {
                            devUsd = mOrigen != null ? mOrigen : BigDecimal.ZERO;
                        } else if (tCam != null && tCam.signum() > 0) {
                            devUsd = devBs.divide(tCam, 2, RoundingMode.HALF_UP);
                        } else {
                            devUsd = BigDecimal.ZERO;
                        }

                        pagadoBsAplicado = pagadoBsAplicado.subtract(devBs.setScale(2, RoundingMode.HALF_UP)).max(BigDecimal.ZERO);
                        pagadoUsdAplicado = pagadoUsdAplicado.subtract(devUsd.setScale(2, RoundingMode.HALF_UP)).max(BigDecimal.ZERO);
                    }
                }
            } catch (SQLException exMov) {
                LOGGER.log(Level.FINE, "No se pudieron deducir movimientos de compensación para pedido #" + idPedido, exMov);
            }

            try (PreparedStatement psCheck = con.prepareStatement(
                    "SELECT COUNT(*) FROM pedido_pagos WHERE id_pedido = ? AND monto_aplicado IS NULL")) {
                psCheck.setInt(1, idPedido);
                try (ResultSet rsCheck = psCheck.executeQuery()) {
                    if (rsCheck.next() && rsCheck.getInt(1) > 0) {
                        LOGGER.log(Level.WARNING, "resumenConciliacion: El pedido #{0} contiene {1} pagos legados con monto_aplicado nulo; se utilizó monto_bs como fallback.", new Object[]{idPedido, rsCheck.getInt(1)});
                    }
                }
            } catch (SQLException exCheck) {
                LOGGER.log(Level.FINE, "No se pudo auditar pagos legados: " + exCheck.getMessage());
            }

            boolean esFinalizado = "FINALIZADO".equalsIgnoreCase(estado);
            if (esFinalizado) {
                // Consultar ajuste cambiario de liquidación para que los pagos aplicados cuadren exactamente al total
                try (PreparedStatement psLiq = con.prepareStatement(
                        "SELECT ajuste_cambio_bs FROM pedido_liquidaciones WHERE id_pedido = ? ORDER BY id DESC LIMIT 1")) {
                    psLiq.setInt(1, idPedido);
                    try (ResultSet rsLiq = psLiq.executeQuery()) {
                        if (rsLiq.next()) {
                            BigDecimal aj = rsLiq.getBigDecimal("ajuste_cambio_bs");
                            if (aj != null && aj.signum() != 0) {
                                pagadoBsAplicado = pagadoBsAplicado.add(aj);
                            }
                        }
                    }
                } catch (SQLException ign) {
                }
            }

            BigDecimal saldoBs = totalBs.subtract(pagadoBsAplicado).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal excedenteBs = pagadoBsAplicado.subtract(totalBs).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

            BigDecimal saldoUsd = totalUsd.subtract(pagadoUsdAplicado).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal excedenteUsd = pagadoUsdAplicado.subtract(totalUsd).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

            if (esFinalizado) {
                BigDecimal tolBs = new BigDecimal("0.05");
                if (tasa != null && tasa.signum() > 0) {
                    BigDecimal tolCalculada = new BigDecimal("0.005").multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                    if (tolCalculada.compareTo(tolBs) > 0) {
                        tolBs = tolCalculada;
                    }
                }
                if (saldoBs.compareTo(tolBs) <= 0) {
                    saldoBs = BigDecimal.ZERO.setScale(2);
                    saldoUsd = BigDecimal.ZERO.setScale(2);
                }
                if (excedenteBs.compareTo(tolBs) <= 0) {
                    excedenteBs = BigDecimal.ZERO.setScale(2);
                    excedenteUsd = BigDecimal.ZERO.setScale(2);
                }
            }

            return new ResumenConciliacionPedido(
                    idPedido, cerrado, versionPrecio, tasa, totalUsd, totalBs,
                    pagadoBsAplicado, pagadoUsdAplicado, saldoBs, saldoUsd, excedenteBs, excedenteUsd);
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo obtener el resumen de conciliación del pedido #" + idPedido, ex);
        }
    }

    public List<Pedidos> listarPedidos() {
        List<Pedidos> lista = new ArrayList<>();
        String sql = """
            SELECT p.id, p.id_sala, p.num_mesa, p.tipo_pedido, p.fecha, p.subtotal, p.iva_porcentaje, p.iva_monto, p.total, p.subtotal_bs, p.iva_bs, p.total_bs, p.tasa_cambio, p.usuario, p.estado, COALESCE(s.nombre, 'Pedido rápido') AS nombre_sala,
                   p.cliente_nombre, p.cliente_documento, p.metodo_pago, p.efectivo_bs, p.efectivo_usd, p.id_mesonero, p.mesonero_nombre
            FROM pedidos p
            LEFT JOIN salas s ON p.id_sala = s.id
            ORDER BY p.fecha DESC
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            while (resultados.next()) {
                Pedidos ped = new Pedidos();
                ped.setId(resultados.getInt("id"));
                ped.setId_sala(resultados.getInt("id_sala"));
                ped.setTipoPedido(resultados.getString("tipo_pedido"));
                ped.setSala(resultados.getString("nombre_sala"));
                ped.setNum_mesa(resultados.getInt("num_mesa"));
                ped.setFecha(resultados.getString("fecha"));
                ped.setSubtotal(resultados.getBigDecimal("subtotal"));
                ped.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                ped.setIvaMonto(resultados.getBigDecimal("iva_monto"));
                ped.setTotalDecimal(resultados.getBigDecimal("total"));
                ped.setSubtotalBs(resultados.getBigDecimal("subtotal_bs"));
                ped.setIvaBs(resultados.getBigDecimal("iva_bs"));
                ped.setTotalBs(resultados.getBigDecimal("total_bs"));
                ped.setTasaCambio(resultados.getBigDecimal("tasa_cambio"));
                ped.setUsuario(resultados.getString("usuario"));
                ped.setEstado(resultados.getString("estado"));
                try {
                    ped.setClienteNombre(resultados.getString("cliente_nombre"));
                    ped.setClienteDocumento(resultados.getString("cliente_documento"));
                    ped.setMetodoPago(resultados.getString("metodo_pago"));
                    ped.setEfectivoBs(resultados.getBigDecimal("efectivo_bs"));
                    ped.setEfectivoUsd(resultados.getBigDecimal("efectivo_usd"));
                    int idM = resultados.getInt("id_mesonero");
                    if (!resultados.wasNull()) {
                        ped.setIdMesonero(idM);
                    }
                    ped.setMesoneroNombre(resultados.getString("mesonero_nombre"));
                } catch (Exception ignoreCol) {
                    // Absorbe tanto SQLException (columna ausente en BD legacy) como
                    // ErrorAplicacionException si el metodo_pago guardado no es reconocido.
                    LOGGER.fine(() -> "listarPedidos: columna opcional no disponible o valor no reconocido: " + ignoreCol.getMessage());
                }
                lista.add(ped);
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                throw new DataAccessException(
                        "El esquema de pedidos está desactualizado (columna faltante). Ejecute --migrate-db.", ex);
            }
            throw new DataAccessException("No se pudieron listar los pedidos.", ex);
        }
        if (lista.isEmpty()) {
            LOGGER.log(Level.INFO, "[CARGA_DATOS] Carga general de pedidos retornó 0 items.");
        }
        return lista;
    }


    @Override
    public Map<Integer, Integer> contarMesasOcupadasPorSala() {
        Map<Integer, Integer> ocupadasPorSala = new HashMap<>();
        String sql = """
            SELECT id_sala, COUNT(DISTINCT num_mesa) AS ocupadas
            FROM pedidos
            WHERE estado = 'PENDIENTE' AND cerrada_en IS NULL
            GROUP BY id_sala
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            while (resultados.next()) {
                ocupadasPorSala.put(resultados.getInt("id_sala"), resultados.getInt("ocupadas"));
            }
            Map<Integer, Map<Integer, com.restaurante.shared.dto.MesaUnidaDto>> unidas =
                    MesasUnidasJdbcHelper.consultarActivas(conexion, null);
            for (Map.Entry<Integer, Map<Integer, com.restaurante.shared.dto.MesaUnidaDto>> e : unidas.entrySet()) {
                ocupadasPorSala.merge(e.getKey(), e.getValue().size(), Integer::sum);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron contar las mesas ocupadas por sala.", ex);
        }
        return Collections.unmodifiableMap(ocupadasPorSala);
    }

    @Override
    public Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> consultarMesasUnidasEnSala(int idSala) {
        if (idSala <= 0) return Collections.emptyMap();
        try (Connection con = conexiones.getConnection()) {
            Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> enSala =
                    MesasUnidasJdbcHelper.consultarActivas(con, idSala).get(idSala);
            return enSala != null ? Collections.unmodifiableMap(enSala) : Collections.emptyMap();
        } catch (SQLException ex) {
            LOGGER.warning("Aviso consultando mesas unidas en sala #" + idSala + ": " + ex.getMessage());
            return Collections.emptyMap();
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String actor) {
        if (idSala <= 0 || numMesa <= 0) {
            throw ErrorAplicacionException.validacion("La sala y el número de mesa deben ser positivos.");
        }
        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                var res = MesasUnidasJdbcHelper.desvincularMesa(con, idSala, numMesa, actor);
                con.commit();
                return res;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rb) { ex.addSuppressed(rb); }
                if (ex instanceof ErrorAplicacionException e) throw e;
                throw new DataAccessException("No se pudo desvincular la mesa.", ex);
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) {}
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo conectar para desvincular la mesa.", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
        if (idPedidoPrincipal <= 0 || solicitud == null) {
            throw ErrorAplicacionException.validacion("El pedido principal y la solicitud son obligatorios.");
        }
        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                var res = MesasUnidasJdbcHelper.anexarMesaLibre(
                        con, idPedidoPrincipal, solicitud.idSalaSecundaria(), solicitud.numMesaSecundaria(),
                        solicitud.motivo(), actor);
                con.commit();
                return res;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rb) { ex.addSuppressed(rb); }
                if (ex instanceof ErrorAplicacionException e) throw e;
                throw new DataAccessException("No se pudo anexar la mesa libre.", ex);
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) {}
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo conectar para anexar la mesa libre.", ex);
        }
    }

    @Override
    public List<com.restaurante.shared.dto.MesaUnidaDto> consultarAnexasDePedido(int idPedidoPrincipal) {
        if (idPedidoPrincipal <= 0) return Collections.emptyList();
        try (Connection con = conexiones.getConnection()) {
            return Collections.unmodifiableList(MesasUnidasJdbcHelper.consultarAnexasDePedido(con, idPedidoPrincipal));
        } catch (SQLException ex) {
            LOGGER.warning("Aviso consultando mesas anexas del pedido #" + idPedidoPrincipal + ": " + ex.getMessage());
            return Collections.emptyList();
        }
    }

    @Override
    public boolean marcarMesaLista(int idSala, int numMesa, String actor) {
        if (idSala <= 0 || numMesa <= 0) {
            throw ErrorAplicacionException.validacion("La sala y el número de mesa deben ser positivos.");
        }
        try (Connection con = conexiones.getConnection()) {
            return MetadatosMesaJdbcHelper.marcarMesaLista(con, idSala, numMesa);
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo marcar la mesa como lista.", ex);
        }
    }

    @Override
    public java.util.Set<Integer> consultarMesasPorLimpiarEnSala(int idSala) {
        if (idSala <= 0) return Collections.emptySet();
        try (Connection con = conexiones.getConnection()) {
            var porSala = MetadatosMesaJdbcHelper.consultarPorLimpiar(con, idSala).get(idSala);
            return porSala != null ? Collections.unmodifiableSet(porSala.keySet()) : Collections.emptySet();
        } catch (SQLException ex) {
            LOGGER.warning("Aviso consultando mesas por limpiar en sala #" + idSala + ": " + ex.getMessage());
            return Collections.emptySet();
        }
    }

    @Override
    public long marcarPreFacturaPersistida(int idPedido) {
        if (idPedido <= 0) return 0L;
        try (Connection con = conexiones.getConnection()) {
            return MetadatosMesaJdbcHelper.marcarPreFacturaPrimeraVez(con, idPedido);
        } catch (SQLException ex) {
            LOGGER.warning("Aviso persistiendo pre-factura para pedido #" + idPedido + ": " + ex.getMessage());
            return System.currentTimeMillis();
        }
    }

    @Override
    public java.util.Map<Integer, Long> consultarPreFacturasActivas() {
        try (Connection con = conexiones.getConnection()) {
            return Collections.unmodifiableMap(MetadatosMesaJdbcHelper.consultarPreFacturasActivas(con));
        } catch (SQLException ex) {
            LOGGER.warning("Aviso consultando pre-facturas activas: " + ex.getMessage());
            return Collections.emptyMap();
        }
    }

    @Override
    public String actualizarAliasPedido(int idPedido, String alias, String actor) {
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El pedido debe ser válido.");
        }
        try (Connection con = conexiones.getConnection()) {
            return MetadatosMesaJdbcHelper.guardarAlias(con, idPedido, alias);
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo guardar el alias de grupo.", ex);
        }
    }

    @Override
    public java.util.Map<Integer, String> consultarAliasActivos() {
        try (Connection con = conexiones.getConnection()) {
            return Collections.unmodifiableMap(MetadatosMesaJdbcHelper.consultarAliasActivos(con));
        } catch (SQLException ex) {
            LOGGER.warning("Aviso consultando alias activos: " + ex.getMessage());
            return Collections.emptyMap();
        }
    }

    @Override
    public Map<Integer, String> consultarMesonerosMesasPendientes(int idSala) {
        if (idSala <= 0) return Collections.emptyMap();
        Map<Integer, String> resultado = new HashMap<>();
        String sql = """
            SELECT num_mesa, mesonero_nombre
            FROM pedidos
            WHERE id_sala = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idSala);
            try (ResultSet rs = sentencia.executeQuery()) {
                while (rs.next()) {
                    int numMesa = rs.getInt("num_mesa");
                    String nombre = rs.getString("mesonero_nombre");
                    resultado.put(numMesa, nombre);
                }
            }
        } catch (SQLException ex) {
            // Si la columna aún no existiera por migración pendiente, retornar mapa vacío de forma segura
            if (ex.getErrorCode() != 1054) {
                LOGGER.warning("Aviso consultando mesoneros de mesas pendientes: " + ex.getMessage());
            }
        }
        return Collections.unmodifiableMap(resultado);
    }

    @Override
    public Map<Integer, InfoMesaResumen> consultarDetalleMesasPendientes(int idSala) {
        if (idSala <= 0) return Collections.emptyMap();
        Map<Integer, InfoMesaResumen> resultado = new HashMap<>();
        String sql = """
            SELECT num_mesa, id, mesonero_nombre, total, total_bs, fecha
            FROM pedidos
            WHERE id_sala = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idSala);
            try (ResultSet rs = sentencia.executeQuery()) {
                while (rs.next()) {
                    int numMesa = rs.getInt("num_mesa");
                    int id = rs.getInt("id");
                    String nombre = rs.getString("mesonero_nombre");
                    BigDecimal total = rs.getBigDecimal("total");
                    BigDecimal totalBs = rs.getBigDecimal("total_bs");
                    java.sql.Timestamp ts = rs.getTimestamp("fecha");
                    String fechaStr = ts != null ? ts.toString() : null;
                    resultado.put(numMesa, new InfoMesaResumen(
                            numMesa, id, nombre,
                            total != null ? total : BigDecimal.ZERO,
                            totalBs != null ? totalBs : BigDecimal.ZERO,
                            fechaStr));
                }
            }
        } catch (SQLException ex) {
            LOGGER.warning("Aviso consultando detalle de mesas pendientes: " + ex.getMessage());
        }
        return Collections.unmodifiableMap(resultado);
    }

    @Override
    public int purgarPedidosFinalizados(int mesesAnteriores) {
        if (mesesAnteriores < 1) {
            throw ErrorAplicacionException.validacion("El período de retención debe ser al menos 1 mes.");
        }
        String sqlDetallesMarcha = """
            DELETE md FROM comandas_marchas_detalle md
            INNER JOIN comandas_marchas m ON md.id_marcha = m.id
            INNER JOIN pedidos p ON m.id_pedido = p.id
            WHERE p.estado = 'FINALIZADO'
              AND p.fecha < DATE_SUB(NOW(), INTERVAL ? MONTH)
            """;
        String sqlMarchas = """
            DELETE m FROM comandas_marchas m
            INNER JOIN pedidos p ON m.id_pedido = p.id
            WHERE p.estado = 'FINALIZADO'
              AND p.fecha < DATE_SUB(NOW(), INTERVAL ? MONTH)
            """;
        String sqlDetalles = """
            DELETE d FROM detalle_pedidos d
            INNER JOIN pedidos p ON d.id_pedido = p.id
            WHERE p.estado = 'FINALIZADO'
              AND p.fecha < DATE_SUB(NOW(), INTERVAL ? MONTH)
            """;
        String sqlPedidos = """
            DELETE FROM pedidos
            WHERE estado = 'FINALIZADO'
              AND fecha < DATE_SUB(NOW(), INTERVAL ? MONTH)
            """;
        try (Connection conexion = conexiones.getConnection()) {
            boolean autoCommitOriginal = conexion.getAutoCommit();
            conexion.setAutoCommit(false);
            try {
                // La purga explícita cumple la política de retención también para el diario de cocina.
                try (PreparedStatement ps = conexion.prepareStatement(sqlDetallesMarcha)) {
                    ps.setInt(1, mesesAnteriores);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conexion.prepareStatement(sqlMarchas)) {
                    ps.setInt(1, mesesAnteriores);
                    ps.executeUpdate();
                }
                try (PreparedStatement psDetalles = conexion.prepareStatement(sqlDetalles)) {
                    psDetalles.setInt(1, mesesAnteriores);
                    psDetalles.executeUpdate();
                }
                int eliminados;
                try (PreparedStatement psPedidos = conexion.prepareStatement(sqlPedidos)) {
                    psPedidos.setInt(1, mesesAnteriores);
                    eliminados = psPedidos.executeUpdate();
                }
                conexion.commit();
                return eliminados;
            } catch (SQLException ex) {
                conexion.rollback();
                throw ex;
            } finally {
                conexion.setAutoCommit(autoCommitOriginal);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron purgar los pedidos finalizados.", ex);
        }
    }

    @Override
    public boolean congelarLinea(int idDetalle, String motivo, String actor, String idempotencyKey) {
        if (idDetalle <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del detalle de pedido es inválido.");
        }
        if (actor == null || actor.isBlank()) {
            actor = "Administrador";
        }
        if (motivo == null || motivo.isBlank()) {
            motivo = "Línea excluida de recálculo por producto descontinuado";
        }

        String sqlCheckIdempotencia = "SELECT id FROM auditoria_cambios_precio WHERE idempotency_key = ?";
        String sqlSelectDetalle = """
            SELECT d.id, d.id_pedido, d.id_plato, d.nombre, d.precio, d.moneda_base, d.precio_congelado, p.estado, p.cerrada_en
            FROM detalle_pedidos d
            INNER JOIN pedidos p ON p.id = d.id_pedido
            WHERE d.id = ?
            FOR UPDATE
            """;
        String sqlUpdateDetalle = """
            UPDATE detalle_pedidos
            SET precio_congelado = 1, congelado_motivo = ?, congelado_por = ?, congelado_en = NOW()
            WHERE id = ?
            """;

        try (Connection con = conexiones.getConnection()) {
            con.setAutoCommit(false);
            try {
                if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                    try (PreparedStatement ps = con.prepareStatement(sqlCheckIdempotencia)) {
                        ps.setString(1, idempotencyKey);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                con.commit();
                                return true;
                            }
                        }
                    }
                }

                int idPedido;
                Integer idPlato;
                String monedaBase;
                BigDecimal precio;
                boolean yaCongelado;

                try (PreparedStatement ps = con.prepareStatement(sqlSelectDetalle)) {
                    ps.setInt(1, idDetalle);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion("La línea del pedido no existe.");
                        }
                        String estado = rs.getString("estado");
                        Timestamp cerradaEn = rs.getTimestamp("cerrada_en");
                        if (!"PENDIENTE".equalsIgnoreCase(estado) || cerradaEn != null) {
                            throw ErrorAplicacionException.validacion("Solo se pueden congelar líneas de pedidos pendientes abiertos.");
                        }
                        idPedido = rs.getInt("id_pedido");
                        int pl = rs.getInt("id_plato");
                        idPlato = rs.wasNull() ? null : pl;
                        monedaBase = rs.getString("moneda_base");
                        precio = rs.getBigDecimal("precio");
                        yaCongelado = rs.getInt("precio_congelado") != 0;
                    }
                }

                if (!yaCongelado) {
                    try (PreparedStatement ps = con.prepareStatement(sqlUpdateDetalle)) {
                        ps.setString(1, motivo);
                        ps.setString(2, actor);
                        ps.setInt(3, idDetalle);
                        if (ps.executeUpdate() != 1) {
                            throw new SQLException("No se pudo marcar la línea como congelada.");
                        }
                    }
                }

                AuditoriaPreciosDao.CambioPrecio cambio = new AuditoriaPreciosDao.CambioPrecio(
                        "CONGELAR_LINEA",
                        idPlato,
                        idPedido,
                        idDetalle,
                        monedaBase != null ? monedaBase : "USD",
                        precio,
                        precio,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        actor,
                        motivo,
                        idempotencyKey
                );
                new AuditoriaPreciosDao().insertar(con, cambio);

                con.commit();
                return true;
            } catch (SQLException | RuntimeException ex) {
                con.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Error al congelar la línea del pedido: " + ex.getMessage(), ex);
        }
    }

    private Map<Integer, Integer> leerCantidadesPorPlatoPedido(Connection con, int idPedido) throws SQLException {
        Map<Integer, Integer> cantidades = new TreeMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id_plato, cantidad FROM detalle_pedidos WHERE id_pedido = ? AND id_plato IS NOT NULL AND id_plato > 0")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int idPlato = rs.getInt("id_plato");
                    int cantidad = rs.getInt("cantidad");
                    if (idPlato > 0 && cantidad > 0) {
                        cantidades.merge(idPlato, cantidad, Integer::sum);
                    }
                }
            }
        }
        return cantidades;
    }

    private void aplicarSalidaComandaInventario(
            Connection con, int idPedido, List<DetallePedido> detalles, String actor) throws SQLException {
        if (detalles == null || detalles.isEmpty()) {
            return;
        }
        Map<Integer, Integer> salidas = new TreeMap<>();
        for (DetallePedido det : detalles) {
            if (det.getIdPlato() != null && det.getIdPlato() > 0 && det.getCantidad() > 0) {
                salidas.merge(det.getIdPlato(), det.getCantidad(), Integer::sum);
            }
        }
        for (Map.Entry<Integer, Integer> entry : salidas.entrySet()) {
            aplicarDeltaInventario(
                    con, entry.getKey(), -entry.getValue(), "SALIDA_COMANDA", idPedido, "Comanda #" + idPedido, actor);
        }
    }

    private void aplicarDeltasModificacionInventario(
            Connection con,
            int idPedido,
            Map<Integer, Integer> cantidadesPrevias,
            List<DetallePedido> detallesNuevos,
            String actor) throws SQLException {
        Map<Integer, Integer> deltas = new TreeMap<>();
        if (cantidadesPrevias != null) {
            for (Map.Entry<Integer, Integer> entry : cantidadesPrevias.entrySet()) {
                if (entry.getKey() > 0 && entry.getValue() > 0) {
                    deltas.merge(entry.getKey(), entry.getValue(), Integer::sum);
                }
            }
        }
        if (detallesNuevos != null) {
            for (DetallePedido det : detallesNuevos) {
                if (det.getIdPlato() != null && det.getIdPlato() > 0 && det.getCantidad() > 0) {
                    deltas.merge(det.getIdPlato(), -det.getCantidad(), Integer::sum);
                }
            }
        }
        String motivo = "Ajuste comanda #" + idPedido;
        for (Map.Entry<Integer, Integer> entry : deltas.entrySet()) {
            int delta = entry.getValue();
            if (delta != 0) {
                String tipo = delta < 0 ? "SALIDA_COMANDA" : "REVERSION_ANULACION";
                aplicarDeltaInventario(con, entry.getKey(), delta, tipo, idPedido, motivo, actor);
            }
        }
    }

    private void restaurarStockPedido(Connection con, int idPedido, String motivo, String actor) throws SQLException {
        Map<Integer, Integer> cantidades = leerCantidadesPorPlatoPedido(con, idPedido);
        for (Map.Entry<Integer, Integer> entry : cantidades.entrySet()) {
            aplicarDeltaInventario(
                    con, entry.getKey(), entry.getValue(), "REVERSION_ANULACION", idPedido, motivo, actor);
        }
    }

    private void aplicarDeltaInventario(
            Connection con,
            int idPlato,
            int delta,
            String tipo,
            Integer idPedido,
            String motivo,
            String actor) throws SQLException {
        if (idPlato <= 0 || delta == 0) {
            return;
        }
        int stockAnterior;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT controla_stock, stock_actual FROM platos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getInt("controla_stock") == 0) {
                    return;
                }
                stockAnterior = rs.getInt("stock_actual");
            }
        }
        int stockNuevo = stockAnterior + delta;
        try (PreparedStatement ps = con.prepareStatement("UPDATE platos SET stock_actual = ? WHERE id = ?")) {
            ps.setInt(1, stockNuevo);
            ps.setInt(2, idPlato);
            ps.executeUpdate();
        }
        String motivoSeguro = motivo == null ? "" : motivo.trim();
        if (motivoSeguro.length() > 255) {
            motivoSeguro = motivoSeguro.substring(0, 255);
        }
        String actorSeguro = actor == null || actor.isBlank() ? "sistema" : actor.trim();
        if (actorSeguro.length() > 100) {
            actorSeguro = actorSeguro.substring(0, 100);
        }
        try (PreparedStatement ps = con.prepareStatement("""
                INSERT INTO inventario_movimientos
                    (id_plato, tipo, cantidad_delta, stock_anterior, stock_nuevo, referencia_pedido_id, motivo, usuario)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            ps.setInt(1, idPlato);
            ps.setString(2, tipo);
            ps.setInt(3, delta);
            ps.setInt(4, stockAnterior);
            ps.setInt(5, stockNuevo);
            if (idPedido != null) {
                ps.setInt(6, idPedido);
            } else {
                ps.setNull(6, Types.INTEGER);
            }
            ps.setString(7, motivoSeguro);
            ps.setString(8, actorSeguro);
            ps.executeUpdate();
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            int idPedido, com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud, String actor) {
        if (idPedido <= 0 || solicitud == null) {
            throw ErrorAplicacionException.validacion("El pedido y la solicitud de cambio de mesa son obligatorios.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                int idSalaOrigen;
                int numMesaOrigen;
                String tipoPedido;
                String estado;
                int version;
                boolean cerrada;
                String nombreMesonero;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, mesonero_nombre "
                                + "FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion("Pedido no encontrado: #" + idPedido);
                        }
                        idSalaOrigen = rs.getInt("id_sala");
                        numMesaOrigen = rs.getInt("num_mesa");
                        tipoPedido = rs.getString("tipo_pedido");
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                        nombreMesonero = rs.getString("mesonero_nombre");
                    }
                }
                if (!"MESA".equalsIgnoreCase(tipoPedido)) {
                    throw ErrorAplicacionException.validacion(
                            "Solo se pueden cambiar de mesa pedidos de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw ErrorAplicacionException.validacion(
                            "Solo se pueden cambiar de mesa cuentas pendientes abiertas.");
                }
                if (version != solicitud.versionEsperada()) {
                    throw ErrorAplicacionException.validacion(
                            "La cuenta cambió en otra estación; actualiza antes de cambiar de mesa.");
                }
                if (idSalaOrigen == solicitud.idSalaDestino() && numMesaOrigen == solicitud.numeroMesaDestino()) {
                    throw ErrorAplicacionException.validacion(
                            "La mesa destino debe ser distinta a la mesa actual.");
                }
                verificarSinBloqueoCobroActivoDao(con, idPedido);

                String nombreSalaOrigen = consultarNombreSalaDao(con, idSalaOrigen);
                String nombreSalaDestino;
                int capacidadDestino;
                try (PreparedStatement ps = con.prepareStatement("SELECT nombre, mesas FROM salas WHERE id=?")) {
                    ps.setInt(1, solicitud.idSalaDestino());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion(
                                    "La sala destino no existe: #" + solicitud.idSalaDestino());
                        }
                        nombreSalaDestino = rs.getString("nombre");
                        capacidadDestino = rs.getInt("mesas");
                    }
                }
                if (solicitud.numeroMesaDestino() < 1 || solicitud.numeroMesaDestino() > capacidadDestino) {
                    throw ErrorAplicacionException.validacion(
                            "La mesa destino #" + solicitud.numeroMesaDestino()
                                    + " está fuera del rango de la sala '" + nombreSalaDestino
                                    + "' (1-" + capacidadDestino + ").");
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id FROM pedidos WHERE id_sala=? AND num_mesa=? "
                                + "AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
                    ps.setInt(1, solicitud.idSalaDestino());
                    ps.setInt(2, solicitud.numeroMesaDestino());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            throw ErrorAplicacionException.validacion(
                                    "La mesa destino ya está ocupada por otra cuenta abierta.");
                        }
                    }
                }
                MesasUnidasJdbcHelper.verificarMesaNoUnidaFisicamente(
                        con, solicitud.idSalaDestino(), solicitud.numeroMesaDestino());

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET id_sala=?, num_mesa=?, version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setInt(1, solicitud.idSalaDestino());
                    ps.setInt(2, solicitud.numeroMesaDestino());
                    ps.setInt(3, idPedido);
                    ps.setInt(4, solicitud.versionEsperada());
                    if (ps.executeUpdate() != 1) {
                        throw ErrorAplicacionException.validacion("El pedido cambió durante el traslado de mesa.");
                    }
                } catch (java.sql.SQLIntegrityConstraintViolationException dup) {
                    throw ErrorAplicacionException.validacion(
                            "La mesa destino ya está ocupada por otra cuenta abierta.");
                }
                MesasUnidasJdbcHelper.liberarMesasUnidasDePedido(con, idPedido);

                String resumenAuditoria = nombreSalaOrigen + " M-" + numMesaOrigen
                        + " -> " + nombreSalaDestino + " M-" + solicitud.numeroMesaDestino();
                if (!solicitud.motivo().isBlank()) {
                    resumenAuditoria = resumenAuditoria + " | " + solicitud.motivo();
                }
                if (resumenAuditoria.length() > 255) {
                    resumenAuditoria = resumenAuditoria.substring(0, 255);
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) "
                                + "VALUES (?, 'CAMBIO_MESA', ?, ?, CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedido);
                    ps.setString(2, resumenAuditoria);
                    ps.setString(3, usr);
                    ps.executeUpdate();
                }

                boolean tieneComandas = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT 1 FROM comandas_marchas WHERE id_pedido=? LIMIT 1")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        tieneComandas = rs.next();
                    }
                }
                boolean tieneCocina = false;
                boolean tieneBarra = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT enviar_cocina FROM detalle_pedidos WHERE id_pedido=? AND cantidad > 0")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            if (rs.getInt(1) == 1) {
                                tieneCocina = true;
                            } else {
                                tieneBarra = true;
                            }
                        }
                    }
                }
                if (tieneCocina) {
                    tieneComandas = true;
                }
                List<String> destinos = new ArrayList<>();
                if (tieneComandas) {
                    if (tieneCocina) destinos.add("COCINA");
                    if (tieneBarra) destinos.add("BARRA");
                    if (destinos.isEmpty()) destinos.add("COCINA");
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoCambiarMesaDto(
                        idPedido,
                        idSalaOrigen, nombreSalaOrigen, numMesaOrigen,
                        solicitud.idSalaDestino(), nombreSalaDestino, solicitud.numeroMesaDestino(),
                        version + 1,
                        nombreMesonero,
                        solicitud.motivo(),
                        tieneComandas,
                        destinos);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ErrorAplicacionException app) throw app;
                if (ex instanceof SQLException sql) {
                    throw new ErrorAplicacionException("No se pudo cambiar de mesa el pedido #" + idPedido + ".", sql);
                }
                throw ex;
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw new ErrorAplicacionException("No se pudo iniciar el cambio de mesa para el pedido #" + idPedido + ".", ex);
        }
    }

    private static void verificarSinBloqueoCobroActivoDao(Connection con, int idPedido) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave=? FOR UPDATE")) {
            ps.setString(1, Servicio.GestorBloqueoCobro.PREFIJO_CLAVE + idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                String valor = rs.getString(1);
                if (valor == null || valor.isBlank()) return;
                String[] partes = valor.split("\\|");
                if (partes.length < 4) return;
                try {
                    long ts = Long.parseLong(partes[3].trim());
                    if ((System.currentTimeMillis() - ts) < Servicio.GestorBloqueoCobro.TTL_MS) {
                        String ocupante = partes[2] != null && !partes[2].isBlank() ? partes[2].trim() : "otro usuario";
                        throw ErrorAplicacionException.validacion(
                                "La mesa está en proceso de cobro por " + ocupante + ".");
                    }
                } catch (NumberFormatException ignored) {
                    // Lease malformado no debe bloquear indefinidamente
                }
            }
        }
    }

    private static String consultarNombreSalaDao(Connection con, int idSala) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT nombre FROM salas WHERE id=?")) {
            ps.setInt(1, idSala);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getString(1) != null ? rs.getString(1) : ("Sala " + idSala);
            }
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud, String actor) {
        if (idPedidoOrigen <= 0 || solicitud == null || idPedidoOrigen == solicitud.idPedidoDestino()) {
            throw ErrorAplicacionException.validacion(
                    "Los pedidos origen y destino deben ser válidos y distintos.");
        }
        int idPedidoDestino = solicitud.idPedidoDestino();
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        record FilaFusion(int id, int idSala, int numMesa, String tipoPedido, String estado, int version,
                boolean cerrada, BigDecimal tasaCambio, BigDecimal ivaPorcentaje,
                String clienteNombre, String clienteDocumento, Integer idMesonero, String mesoneroNombre) {}

        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                int primero = Math.min(idPedidoOrigen, idPedidoDestino);
                int segundo = Math.max(idPedidoOrigen, idPedidoDestino);
                Map<Integer, FilaFusion> filas = new java.util.LinkedHashMap<>();
                for (int idLock : new int[]{primero, segundo}) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id, id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                    + "tasa_cambio, iva_porcentaje, cliente_nombre, cliente_documento, "
                                    + "id_mesonero, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                        ps.setInt(1, idLock);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw ErrorAplicacionException.validacion("Pedido no encontrado: #" + idLock);
                            }
                            int rawMes = rs.getInt("id_mesonero");
                            Integer idMes = rs.wasNull() ? null : rawMes;
                            filas.put(idLock, new FilaFusion(
                                    rs.getInt("id"), rs.getInt("id_sala"), rs.getInt("num_mesa"),
                                    rs.getString("tipo_pedido"), rs.getString("estado"),
                                    rs.getInt("version_precio"), rs.getTimestamp("cerrada_en") != null,
                                    rs.getBigDecimal("tasa_cambio"), rs.getBigDecimal("iva_porcentaje"),
                                    rs.getString("cliente_nombre"), rs.getString("cliente_documento"),
                                    idMes, rs.getString("mesonero_nombre")));
                        }
                    }
                }
                FilaFusion orig = filas.get(idPedidoOrigen);
                FilaFusion dest = filas.get(idPedidoDestino);

                if (!"MESA".equalsIgnoreCase(orig.tipoPedido()) || !"MESA".equalsIgnoreCase(dest.tipoPedido())) {
                    throw ErrorAplicacionException.validacion("Solo se pueden unir pedidos de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(orig.estado()) || orig.cerrada()) {
                    throw ErrorAplicacionException.validacion(
                            "La cuenta origen (#" + idPedidoOrigen + ") ya no está pendiente abierta.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(dest.estado()) || dest.cerrada()) {
                    throw ErrorAplicacionException.validacion(
                            "La cuenta destino (#" + idPedidoDestino + ") ya no está pendiente abierta.");
                }
                if (orig.version() != solicitud.versionEsperadaOrigen()) {
                    throw ErrorAplicacionException.validacion(
                            "La cuenta origen cambió en otra estación; actualiza antes de unir mesas.");
                }
                if (dest.version() != solicitud.versionEsperadaDestino()) {
                    throw ErrorAplicacionException.validacion(
                            "La cuenta destino cambió en otra estación; actualiza antes de unir mesas.");
                }

                verificarSinBloqueoCobroActivoDao(con, primero);
                verificarSinBloqueoCobroActivoDao(con, segundo);

                for (int idCheck : new int[]{primero, segundo}) {
                    for (String tablaFin : new String[]{"pedido_pagos", "pedido_liquidaciones", "pedido_saldos_movimientos"}) {
                        try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM " + tablaFin + " WHERE id_pedido=?")) {
                            ps.setInt(1, idCheck);
                            try (ResultSet rs = ps.executeQuery()) {
                                rs.next();
                                if (rs.getInt(1) > 0) {
                                    throw ErrorAplicacionException.validacion(
                                            "No se puede unir la cuenta #" + idCheck + " porque ya tiene movimientos financieros registrados.");
                                }
                            }
                        }
                    }
                }

                String nombreSalaOrigen = consultarNombreSalaDao(con, orig.idSala());
                String nombreSalaDestino = consultarNombreSalaDao(con, dest.idSala());

                int itemsTransferidos;
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE detalle_pedidos SET id_pedido=? WHERE id_pedido=?")) {
                    ps.setInt(1, idPedidoDestino);
                    ps.setInt(2, idPedidoOrigen);
                    itemsTransferidos = ps.executeUpdate();
                }

                BigDecimal tasaDestino = dest.tasaCambio() != null && dest.tasaCambio().signum() > 0
                        ? dest.tasaCambio()
                        : (orig.tasaCambio() != null && orig.tasaCambio().signum() > 0 ? orig.tasaCambio() : BigDecimal.ONE);
                BigDecimal ivaDefault = dest.ivaPorcentaje() != null ? dest.ivaPorcentaje() : BigDecimal.ZERO;
                List<com.restaurante.shared.finanzas.LineaPedidoCalculo> lineasCalculo = new ArrayList<>();
                boolean tieneCocina = false;
                boolean tieneBarra = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT precio, cantidad, moneda_base, aplica_iva, precio_incluye_iva, iva_porcentaje, enviar_cocina "
                                + "FROM detalle_pedidos WHERE id_pedido=? AND cantidad > 0")) {
                    ps.setInt(1, idPedidoDestino);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            BigDecimal precio = rs.getBigDecimal("precio");
                            int cant = rs.getInt("cantidad");
                            String moneda = rs.getString("moneda_base");
                            if (moneda == null || moneda.isBlank()) moneda = "USD";
                            boolean aplicaIva = rs.getInt("aplica_iva") == 1;
                            int incRaw = rs.getInt("precio_incluye_iva");
                            boolean incluyeIva = !rs.wasNull() && incRaw == 1;
                            BigDecimal ivaLinea = rs.getBigDecimal("iva_porcentaje");
                            if (ivaLinea == null) ivaLinea = aplicaIva ? ivaDefault : BigDecimal.ZERO;
                            lineasCalculo.add(new com.restaurante.shared.finanzas.LineaPedidoCalculo(
                                    precio, cant, moneda, aplicaIva, incluyeIva, ivaLinea));
                            if (rs.getInt("enviar_cocina") == 1) tieneCocina = true;
                            else tieneBarra = true;
                        }
                    }
                }
                var calculo = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.calcularPedido(lineasCalculo, tasaDestino);

                String clienteNombreFinal = dest.clienteNombre();
                String clienteDocFinal = dest.clienteDocumento();
                boolean destClienteGenerico = clienteNombreFinal == null || clienteNombreFinal.isBlank()
                        || "Consumidor Final".equalsIgnoreCase(clienteNombreFinal.trim());
                boolean origTieneCliente = orig.clienteNombre() != null && !orig.clienteNombre().isBlank()
                        && !"Consumidor Final".equalsIgnoreCase(orig.clienteNombre().trim());
                if (destClienteGenerico && origTieneCliente) {
                    clienteNombreFinal = orig.clienteNombre();
                    clienteDocFinal = orig.clienteDocumento();
                }
                Integer idMesoneroFinal = dest.idMesonero();
                String mesoneroNombreFinal = dest.mesoneroNombre();
                if (idMesoneroFinal == null && orig.idMesonero() != null) {
                    idMesoneroFinal = orig.idMesonero();
                    mesoneroNombreFinal = orig.mesoneroNombre();
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                + "cliente_nombre=?, cliente_documento=?, id_mesonero=?, mesonero_nombre=?, "
                                + "version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setBigDecimal(1, calculo.subtotalUsd());
                    ps.setBigDecimal(2, calculo.ivaUsd());
                    ps.setBigDecimal(3, calculo.totalUsd());
                    ps.setBigDecimal(4, calculo.subtotalVes());
                    ps.setBigDecimal(5, calculo.ivaVes());
                    ps.setBigDecimal(6, calculo.totalVes());
                    ps.setString(7, clienteNombreFinal != null ? clienteNombreFinal : "Consumidor Final");
                    ps.setString(8, clienteDocFinal != null ? clienteDocFinal : "V-00000000");
                    if (idMesoneroFinal == null) ps.setNull(9, Types.INTEGER); else ps.setInt(9, idMesoneroFinal);
                    if (mesoneroNombreFinal == null) ps.setNull(10, Types.VARCHAR); else ps.setString(10, mesoneroNombreFinal);
                    ps.setInt(11, idPedidoDestino);
                    ps.setInt(12, solicitud.versionEsperadaDestino());
                    if (ps.executeUpdate() != 1) {
                        throw ErrorAplicacionException.validacion("La cuenta destino cambió durante la fusión.");
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET estado='ANULADO', subtotal=0.00, iva_monto=0.00, total=0.00, "
                                + "subtotal_bs=0.00, iva_bs=0.00, total_bs=0.00, version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setInt(1, idPedidoOrigen);
                    ps.setInt(2, solicitud.versionEsperadaOrigen());
                    if (ps.executeUpdate() != 1) {
                        throw ErrorAplicacionException.validacion("La cuenta origen cambió durante la fusión.");
                    }
                }

                String sufijoMotivo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String audDestino = "Absorbió cuenta #" + idPedidoOrigen + " (" + nombreSalaOrigen + " M-" + orig.numMesa()
                        + ") -> " + nombreSalaDestino + " M-" + dest.numMesa() + " (+" + itemsTransferidos + " líneas)" + sufijoMotivo;
                if (audDestino.length() > 255) audDestino = audDestino.substring(0, 255);
                String audOrigen = "Fusionada en cuenta #" + idPedidoDestino + " (" + nombreSalaDestino + " M-" + dest.numMesa() + ")" + sufijoMotivo;
                if (audOrigen.length() > 255) audOrigen = audOrigen.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) "
                                + "VALUES (?, 'FUSION_MESA', ?, ?, CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedidoDestino);
                    ps.setString(2, audDestino);
                    ps.setString(3, usr);
                    ps.executeUpdate();

                    ps.setInt(1, idPedidoOrigen);
                    ps.setString(2, audOrigen);
                    ps.setString(3, usr);
                    ps.executeUpdate();
                }

                boolean tieneComandas = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT 1 FROM comandas_marchas WHERE id_pedido IN (?,?) LIMIT 1")) {
                    ps.setInt(1, idPedidoOrigen);
                    ps.setInt(2, idPedidoDestino);
                    try (ResultSet rs = ps.executeQuery()) {
                        tieneComandas = rs.next();
                    }
                }
                if (tieneCocina) tieneComandas = true;
                List<String> destinosCocina = new ArrayList<>();
                if (tieneComandas) {
                    if (tieneCocina) destinosCocina.add("COCINA");
                    if (tieneBarra) destinosCocina.add("BARRA");
                    if (destinosCocina.isEmpty()) destinosCocina.add("COCINA");
                }

                MesasUnidasJdbcHelper.vincularYTransferirEnFusion(
                        con,
                        idPedidoOrigen, orig.idSala(), orig.numMesa(),
                        idPedidoDestino, dest.idSala(), dest.numMesa(),
                        solicitud.mantenerMesaOrigenOcupada());
                MetadatosMesaJdbcHelper.heredarAliasYLimpiarOrigenEnFusion(con, idPedidoOrigen, idPedidoDestino);

                con.commit();
                return new com.restaurante.shared.dto.ResultadoUnirMesasDto(
                        idPedidoOrigen, orig.idSala(), nombreSalaOrigen, orig.numMesa(),
                        idPedidoDestino, dest.idSala(), nombreSalaDestino, dest.numMesa(),
                        dest.version() + 1,
                        itemsTransferidos,
                        calculo.totalUsd(),
                        calculo.totalVes(),
                        mesoneroNombreFinal,
                        solicitud.motivo(),
                        tieneComandas,
                        destinosCocina,
                        solicitud.mantenerMesaOrigenOcupada());
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ErrorAplicacionException app) throw app;
                if (ex instanceof SQLException sql) {
                    throw new ErrorAplicacionException("No se pudieron unir las mesas #" + idPedidoOrigen + " y #" + idPedidoDestino + ".", sql);
                }
                throw ex;
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw new ErrorAplicacionException("No se pudo iniciar la unión de mesas.", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud, String actor) {
        if (idPedidoOrigen <= 0 || solicitud == null || idPedidoOrigen == solicitud.idPedidoDestino()) {
            throw ErrorAplicacionException.validacion("Los pedidos origen y destino deben ser válidos y distintos.");
        }
        int idPedidoDestino = solicitud.idPedidoDestino();
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        record FilaTrf(int id, int idSala, int numMesa, String tipoPedido, String estado, int version,
                boolean cerrada, BigDecimal tasaCambio, BigDecimal ivaPorcentaje, String mesoneroNombre) {}

        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                int primero = Math.min(idPedidoOrigen, idPedidoDestino);
                int segundo = Math.max(idPedidoOrigen, idPedidoDestino);
                Map<Integer, FilaTrf> filas = new java.util.LinkedHashMap<>();
                for (int idLock : new int[]{primero, segundo}) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id, id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                    + "tasa_cambio, iva_porcentaje, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                        ps.setInt(1, idLock);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw ErrorAplicacionException.validacion("Pedido no encontrado: #" + idLock);
                            }
                            filas.put(idLock, new FilaTrf(
                                    rs.getInt("id"), rs.getInt("id_sala"), rs.getInt("num_mesa"),
                                    rs.getString("tipo_pedido"), rs.getString("estado"),
                                    rs.getInt("version_precio"), rs.getTimestamp("cerrada_en") != null,
                                    rs.getBigDecimal("tasa_cambio"), rs.getBigDecimal("iva_porcentaje"),
                                    rs.getString("mesonero_nombre")));
                        }
                    }
                }
                FilaTrf orig = filas.get(idPedidoOrigen);
                FilaTrf dest = filas.get(idPedidoDestino);

                if (!"MESA".equalsIgnoreCase(orig.tipoPedido()) || !"MESA".equalsIgnoreCase(dest.tipoPedido())) {
                    throw ErrorAplicacionException.validacion("Solo se pueden transferir ítems entre mesas.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(orig.estado()) || orig.cerrada()) {
                    throw ErrorAplicacionException.validacion("La cuenta origen ya no está pendiente abierta.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(dest.estado()) || dest.cerrada()) {
                    throw ErrorAplicacionException.validacion("La cuenta destino ya no está pendiente abierta.");
                }
                if (orig.version() != solicitud.versionEsperadaOrigen()) {
                    throw ErrorAplicacionException.validacion("La cuenta origen cambió; actualiza antes de transferir.");
                }
                if (dest.version() != solicitud.versionEsperadaDestino()) {
                    throw ErrorAplicacionException.validacion("La cuenta destino cambió; actualiza antes de transferir.");
                }

                verificarSinBloqueoCobroActivoDao(con, primero);
                verificarSinBloqueoCobroActivoDao(con, segundo);

                for (int idCheck : new int[]{primero, segundo}) {
                    for (String tablaFin : new String[]{"pedido_pagos", "pedido_liquidaciones", "pedido_saldos_movimientos"}) {
                        try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM " + tablaFin + " WHERE id_pedido=?")) {
                            ps.setInt(1, idCheck);
                            try (ResultSet rs = ps.executeQuery()) {
                                rs.next();
                                if (rs.getInt(1) > 0) {
                                    throw ErrorAplicacionException.validacion(
                                            "La cuenta #" + idCheck + " tiene movimientos financieros y no permite transferir ítems.");
                                }
                            }
                        }
                    }
                }

                String nombreSalaOrigen = consultarNombreSalaDao(con, orig.idSala());
                String nombreSalaDestino = consultarNombreSalaDao(con, dest.idSala());

                List<com.restaurante.shared.dto.ItemTransferidoResumenDto> transferidos = new ArrayList<>();
                boolean tieneCocina = false;
                boolean tieneBarra = false;

                for (var item : solicitud.items()) {
                    String nombre;
                    int cantActual;
                    String variantes;
                    String comentario;
                    int enviarCocina;
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT nombre, cantidad, variantes, comentario, enviar_cocina "
                                    + "FROM detalle_pedidos WHERE id=? AND id_pedido=? FOR UPDATE")) {
                        ps.setInt(1, item.idDetalle());
                        ps.setInt(2, idPedidoOrigen);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw ErrorAplicacionException.validacion(
                                        "El detalle #" + item.idDetalle() + " no pertenece al pedido origen.");
                            }
                            nombre = rs.getString("nombre");
                            cantActual = rs.getInt("cantidad");
                            variantes = rs.getString("variantes");
                            comentario = rs.getString("comentario");
                            enviarCocina = rs.getInt("enviar_cocina");
                        }
                    }
                    if (item.cantidad() > cantActual) {
                        throw ErrorAplicacionException.validacion(
                                "Cantidad solicitada (" + item.cantidad() + ") supera la disponible ("
                                        + cantActual + ") para '" + nombre + "'.");
                    }
                    if (item.cantidad() == cantActual) {
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET id_pedido=? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, idPedidoDestino);
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw ErrorAplicacionException.validacion("La línea cambió durante la transferencia.");
                            }
                        }
                    } else {
                        try (PreparedStatement ps = con.prepareStatement(
                                "INSERT INTO detalle_pedidos (nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "cantidad, comentario, variantes, enviar_cocina, id_pedido, aplica_iva) "
                                        + "SELECT nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "?, comentario, variantes, enviar_cocina, ?, aplica_iva "
                                        + "FROM detalle_pedidos WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, idPedidoDestino);
                            ps.setInt(3, item.idDetalle());
                            ps.setInt(4, idPedidoOrigen);
                            ps.executeUpdate();
                        }
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET cantidad=cantidad-? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw ErrorAplicacionException.validacion("La línea cambió durante la transferencia.");
                            }
                        }
                    }
                    if (enviarCocina == 1) tieneCocina = true; else tieneBarra = true;
                    transferidos.add(new com.restaurante.shared.dto.ItemTransferidoResumenDto(
                            nombre, item.cantidad(), variantes, comentario));
                }

                BigDecimal tasaDest = dest.tasaCambio() != null && dest.tasaCambio().signum() > 0
                        ? dest.tasaCambio() : BigDecimal.ONE;
                BigDecimal ivaDest = dest.ivaPorcentaje() != null ? dest.ivaPorcentaje() : BigDecimal.ZERO;
                var lineasDest = leerLineasCalculoDao(con, idPedidoDestino, ivaDest);
                var calcDest = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.calcularPedido(lineasDest, tasaDest);
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                + "version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                    ps.setBigDecimal(1, calcDest.subtotalUsd());
                    ps.setBigDecimal(2, calcDest.ivaUsd());
                    ps.setBigDecimal(3, calcDest.totalUsd());
                    ps.setBigDecimal(4, calcDest.subtotalVes());
                    ps.setBigDecimal(5, calcDest.ivaVes());
                    ps.setBigDecimal(6, calcDest.totalVes());
                    ps.setInt(7, idPedidoDestino);
                    ps.setInt(8, solicitud.versionEsperadaDestino());
                    if (ps.executeUpdate() != 1) {
                        throw ErrorAplicacionException.validacion("La cuenta destino cambió durante la transferencia.");
                    }
                }

                BigDecimal tasaOrig = orig.tasaCambio() != null && orig.tasaCambio().signum() > 0
                        ? orig.tasaCambio() : tasaDest;
                BigDecimal ivaOrig = orig.ivaPorcentaje() != null ? orig.ivaPorcentaje() : BigDecimal.ZERO;
                var lineasOrig = leerLineasCalculoDao(con, idPedidoOrigen, ivaOrig);
                boolean origenCerradoPorVacio = lineasOrig.isEmpty();
                BigDecimal nuevoTotalOrigUsd;
                if (origenCerradoPorVacio) {
                    nuevoTotalOrigUsd = BigDecimal.ZERO.setScale(2);
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE pedidos SET estado='ANULADO', subtotal=0.00, iva_monto=0.00, total=0.00, "
                                    + "subtotal_bs=0.00, iva_bs=0.00, total_bs=0.00, version_precio=version_precio+1 "
                                    + "WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                        ps.setInt(1, idPedidoOrigen);
                        ps.setInt(2, solicitud.versionEsperadaOrigen());
                        if (ps.executeUpdate() != 1) {
                            throw ErrorAplicacionException.validacion("La cuenta origen cambió durante la transferencia.");
                        }
                    }
                    MesasUnidasJdbcHelper.liberarMesasUnidasDePedido(con, idPedidoOrigen);
                } else {
                    var calcOrig = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.calcularPedido(lineasOrig, tasaOrig);
                    nuevoTotalOrigUsd = calcOrig.totalUsd();
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                    + "version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                        ps.setBigDecimal(1, calcOrig.subtotalUsd());
                        ps.setBigDecimal(2, calcOrig.ivaUsd());
                        ps.setBigDecimal(3, calcOrig.totalUsd());
                        ps.setBigDecimal(4, calcOrig.subtotalVes());
                        ps.setBigDecimal(5, calcOrig.ivaVes());
                        ps.setBigDecimal(6, calcOrig.totalVes());
                        ps.setInt(7, idPedidoOrigen);
                        ps.setInt(8, solicitud.versionEsperadaOrigen());
                        if (ps.executeUpdate() != 1) {
                            throw ErrorAplicacionException.validacion("La cuenta origen cambió durante la transferencia.");
                        }
                    }
                }

                int totalUnidades = transferidos.stream().mapToInt(com.restaurante.shared.dto.ItemTransferidoResumenDto::cantidad).sum();
                String sufijo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String audOrig = "Transfirió " + totalUnidades + " ítem(s) a #" + idPedidoDestino
                        + " (" + nombreSalaDestino + " M-" + dest.numMesa() + ")" + sufijo;
                if (audOrig.length() > 255) audOrig = audOrig.substring(0, 255);
                String audDest = "Recibió " + totalUnidades + " ítem(s) desde #" + idPedidoOrigen
                        + " (" + nombreSalaOrigen + " M-" + orig.numMesa() + ")" + sufijo;
                if (audDest.length() > 255) audDest = audDest.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) "
                                + "VALUES (?, 'TRANSFERENCIA_ITEMS', ?, ?, CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedidoOrigen); ps.setString(2, audOrig); ps.setString(3, usr); ps.executeUpdate();
                    ps.setInt(1, idPedidoDestino); ps.setString(2, audDest); ps.setString(3, usr); ps.executeUpdate();
                }

                boolean tieneComandas = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT 1 FROM comandas_marchas WHERE id_pedido IN (?,?) LIMIT 1")) {
                    ps.setInt(1, idPedidoOrigen);
                    ps.setInt(2, idPedidoDestino);
                    try (ResultSet rs = ps.executeQuery()) { tieneComandas = rs.next(); }
                }
                if (tieneCocina) tieneComandas = true;
                List<String> destinosCocina = new ArrayList<>();
                if (tieneComandas) {
                    if (tieneCocina) destinosCocina.add("COCINA");
                    if (tieneBarra) destinosCocina.add("BARRA");
                    if (destinosCocina.isEmpty()) destinosCocina.add("COCINA");
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoTransferirItemsDto(
                        idPedidoOrigen, orig.idSala(), nombreSalaOrigen, orig.numMesa(),
                        origenCerradoPorVacio, orig.version() + 1, nuevoTotalOrigUsd,
                        idPedidoDestino, dest.idSala(), nombreSalaDestino, dest.numMesa(),
                        dest.version() + 1, calcDest.totalUsd(), calcDest.totalVes(),
                        transferidos, dest.mesoneroNombre(), solicitud.motivo(),
                        tieneComandas, destinosCocina);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ErrorAplicacionException app) throw app;
                if (ex instanceof SQLException sql) {
                    throw new ErrorAplicacionException("No se pudieron transferir los ítems.", sql);
                }
                throw ex;
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw new ErrorAplicacionException("No se pudo iniciar la transferencia de ítems.", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud, String actor) {
        if (idPedidoOrigen <= 0 || solicitud == null) {
            throw ErrorAplicacionException.validacion("El pedido origen y la solicitud son obligatorios.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                int idSalaOrig;
                int numMesaOrig;
                String tipoPedido;
                String estado;
                int version;
                boolean cerrada;
                BigDecimal tasaCambio;
                BigDecimal ivaPorcentaje;
                Integer idMesonero;
                String mesoneroNombre;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                + "tasa_cambio, iva_porcentaje, id_mesonero, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedidoOrigen);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion("Pedido no encontrado: #" + idPedidoOrigen);
                        }
                        idSalaOrig = rs.getInt("id_sala");
                        numMesaOrig = rs.getInt("num_mesa");
                        tipoPedido = rs.getString("tipo_pedido");
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                        tasaCambio = rs.getBigDecimal("tasa_cambio");
                        ivaPorcentaje = rs.getBigDecimal("iva_porcentaje");
                        int rawMes = rs.getInt("id_mesonero");
                        idMesonero = rs.wasNull() ? null : rawMes;
                        mesoneroNombre = rs.getString("mesonero_nombre");
                    }
                }
                if (!"MESA".equalsIgnoreCase(tipoPedido)) {
                    throw ErrorAplicacionException.validacion("Solo se pueden dividir cuentas de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw ErrorAplicacionException.validacion("La cuenta origen ya no está pendiente abierta.");
                }
                if (version != solicitud.versionEsperada()) {
                    throw ErrorAplicacionException.validacion("La cuenta cambió en otra estación; actualiza antes de dividir.");
                }
                verificarSinBloqueoCobroActivoDao(con, idPedidoOrigen);

                for (String tablaFin : new String[]{"pedido_pagos", "pedido_liquidaciones", "pedido_saldos_movimientos"}) {
                    try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM " + tablaFin + " WHERE id_pedido=?")) {
                        ps.setInt(1, idPedidoOrigen);
                        try (ResultSet rs = ps.executeQuery()) {
                            rs.next();
                            if (rs.getInt(1) > 0) {
                                throw ErrorAplicacionException.validacion(
                                        "La cuenta ya tiene movimientos financieros registrados y no puede dividirse.");
                            }
                        }
                    }
                }

                String nombreSalaOrigen = consultarNombreSalaDao(con, idSalaOrig);
                String tipoNuevo = solicitud.esDestinoMesaLibre() ? "MESA" : "RAPIDO";
                String nombreSalaDestino = "";
                if (solicitud.esDestinoMesaLibre()) {
                    int capacidad;
                    try (PreparedStatement ps = con.prepareStatement("SELECT nombre, mesas FROM salas WHERE id=?")) {
                        ps.setInt(1, solicitud.idSalaDestino());
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw ErrorAplicacionException.validacion("La sala destino no existe.");
                            }
                            nombreSalaDestino = rs.getString("nombre");
                            capacidad = rs.getInt("mesas");
                        }
                    }
                    if (solicitud.numeroMesaDestino() < 1 || solicitud.numeroMesaDestino() > capacidad) {
                        throw ErrorAplicacionException.validacion(
                                "La mesa destino está fuera del rango de la sala '" + nombreSalaDestino + "'.");
                    }
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id FROM pedidos WHERE id_sala=? AND num_mesa=? AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
                        ps.setInt(1, solicitud.idSalaDestino());
                        ps.setInt(2, solicitud.numeroMesaDestino());
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                throw ErrorAplicacionException.validacion("La mesa destino ya está ocupada.");
                            }
                        }
                    }
                    MesasUnidasJdbcHelper.verificarMesaNoUnidaFisicamente(
                            con, solicitud.idSalaDestino(), solicitud.numeroMesaDestino());
                }

                BigDecimal tasaSegura = tasaCambio != null && tasaCambio.signum() > 0 ? tasaCambio : BigDecimal.ONE;
                BigDecimal ivaSeguro = ivaPorcentaje != null ? ivaPorcentaje : BigDecimal.ZERO;

                int idPedidoNuevo;
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO pedidos(id_sala, num_mesa, tipo_pedido, total, estado, usuario, version_precio, "
                                + "subtotal, iva_porcentaje, iva_monto, tasa_cambio, subtotal_bs, iva_bs, total_bs, "
                                + "id_mesonero, mesonero_nombre) "
                                + "VALUES(?, ?, ?, 0.00, 'PENDIENTE', ?, 1, 0.00, ?, 0.00, ?, 0.00, 0.00, 0.00, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    if (solicitud.esDestinoMesaLibre()) {
                        ps.setInt(1, solicitud.idSalaDestino());
                        ps.setInt(2, solicitud.numeroMesaDestino());
                    } else {
                        ps.setNull(1, Types.INTEGER);
                        ps.setNull(2, Types.INTEGER);
                    }
                    ps.setString(3, tipoNuevo);
                    ps.setString(4, usr);
                    ps.setBigDecimal(5, ivaSeguro);
                    ps.setBigDecimal(6, tasaSegura);
                    if (idMesonero == null) ps.setNull(7, Types.INTEGER); else ps.setInt(7, idMesonero);
                    if (mesoneroNombre == null) ps.setNull(8, Types.VARCHAR); else ps.setString(8, mesoneroNombre);
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        if (!rs.next()) throw new SQLException("No se generó ID para el pedido dividido.");
                        idPedidoNuevo = rs.getInt(1);
                    }
                } catch (java.sql.SQLIntegrityConstraintViolationException dup) {
                    throw ErrorAplicacionException.validacion("La mesa destino ya está ocupada.");
                }

                List<com.restaurante.shared.dto.ItemTransferidoResumenDto> separados = new ArrayList<>();
                for (var item : solicitud.items()) {
                    String nombre;
                    int cantActual;
                    String variantes;
                    String comentario;
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT nombre, cantidad, variantes, comentario FROM detalle_pedidos WHERE id=? AND id_pedido=? FOR UPDATE")) {
                        ps.setInt(1, item.idDetalle());
                        ps.setInt(2, idPedidoOrigen);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw ErrorAplicacionException.validacion(
                                        "El detalle #" + item.idDetalle() + " no pertenece al pedido origen.");
                            }
                            nombre = rs.getString("nombre");
                            cantActual = rs.getInt("cantidad");
                            variantes = rs.getString("variantes");
                            comentario = rs.getString("comentario");
                        }
                    }
                    if (item.cantidad() > cantActual) {
                        throw ErrorAplicacionException.validacion(
                                "Cantidad solicitada (" + item.cantidad() + ") supera la disponible (" + cantActual + ") para '" + nombre + "'.");
                    }
                    if (item.cantidad() == cantActual) {
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET id_pedido=? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, idPedidoNuevo);
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw ErrorAplicacionException.validacion("La línea cambió durante la división.");
                            }
                        }
                    } else {
                        try (PreparedStatement ps = con.prepareStatement(
                                "INSERT INTO detalle_pedidos (nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "cantidad, comentario, variantes, enviar_cocina, id_pedido, aplica_iva) "
                                        + "SELECT nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "?, comentario, variantes, enviar_cocina, ?, aplica_iva "
                                        + "FROM detalle_pedidos WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, idPedidoNuevo);
                            ps.setInt(3, item.idDetalle());
                            ps.setInt(4, idPedidoOrigen);
                            ps.executeUpdate();
                        }
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET cantidad=cantidad-? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw ErrorAplicacionException.validacion("La línea cambió durante la división.");
                            }
                        }
                    }
                    separados.add(new com.restaurante.shared.dto.ItemTransferidoResumenDto(
                            nombre, item.cantidad(), variantes, comentario));
                }

                var lineasOrig = leerLineasCalculoDao(con, idPedidoOrigen, ivaSeguro);
                if (lineasOrig.isEmpty()) {
                    throw ErrorAplicacionException.validacion(
                            "La cuenta original debe conservar al menos un ítem; para mover toda la cuenta use Cambiar de mesa.");
                }
                var lineasNuevo = leerLineasCalculoDao(con, idPedidoNuevo, ivaSeguro);
                var calcOrig = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.calcularPedido(lineasOrig, tasaSegura);
                var calcNuevo = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.calcularPedido(lineasNuevo, tasaSegura);

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                + "version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                    ps.setBigDecimal(1, calcOrig.subtotalUsd());
                    ps.setBigDecimal(2, calcOrig.ivaUsd());
                    ps.setBigDecimal(3, calcOrig.totalUsd());
                    ps.setBigDecimal(4, calcOrig.subtotalVes());
                    ps.setBigDecimal(5, calcOrig.ivaVes());
                    ps.setBigDecimal(6, calcOrig.totalVes());
                    ps.setInt(7, idPedidoOrigen);
                    ps.setInt(8, solicitud.versionEsperada());
                    if (ps.executeUpdate() != 1) {
                        throw ErrorAplicacionException.validacion("La cuenta origen cambió durante la división.");
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=? WHERE id=?")) {
                    ps.setBigDecimal(1, calcNuevo.subtotalUsd());
                    ps.setBigDecimal(2, calcNuevo.ivaUsd());
                    ps.setBigDecimal(3, calcNuevo.totalUsd());
                    ps.setBigDecimal(4, calcNuevo.subtotalVes());
                    ps.setBigDecimal(5, calcNuevo.ivaVes());
                    ps.setBigDecimal(6, calcNuevo.totalVes());
                    ps.setInt(7, idPedidoNuevo);
                    ps.executeUpdate();
                }

                String destDesc = solicitud.esDestinoMesaLibre()
                        ? (nombreSalaDestino + " M-" + solicitud.numeroMesaDestino())
                        : "Cuenta independiente (cobro directo)";
                String sufijo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String audOrig = "Dividió cuenta hacia #" + idPedidoNuevo + " (" + destDesc + ")" + sufijo;
                if (audOrig.length() > 255) audOrig = audOrig.substring(0, 255);
                String audNuevo = "Creada por división desde #" + idPedidoOrigen + " (" + nombreSalaOrigen + " M-" + numMesaOrig + ")" + sufijo;
                if (audNuevo.length() > 255) audNuevo = audNuevo.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) "
                                + "VALUES (?, 'DIVISION_CUENTA', ?, ?, CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedidoOrigen); ps.setString(2, audOrig); ps.setString(3, usr); ps.executeUpdate();
                    ps.setInt(1, idPedidoNuevo); ps.setString(2, audNuevo); ps.setString(3, usr); ps.executeUpdate();
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoDividirCuentaDto(
                        idPedidoOrigen, idSalaOrig, nombreSalaOrigen, numMesaOrig,
                        version + 1, calcOrig.totalUsd(),
                        idPedidoNuevo, tipoNuevo,
                        solicitud.idSalaDestino(), nombreSalaDestino, solicitud.numeroMesaDestino(),
                        calcNuevo.totalUsd(), calcNuevo.totalVes(),
                        separados, solicitud.motivo());
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ErrorAplicacionException app) throw app;
                if (ex instanceof SQLException sql) {
                    throw new ErrorAplicacionException("No se pudo dividir la cuenta #" + idPedidoOrigen + ".", sql);
                }
                throw ex;
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw new ErrorAplicacionException("No se pudo iniciar la división de cuenta.", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud, String actor) {
        if (idPedido <= 0 || solicitud == null) {
            throw ErrorAplicacionException.validacion("El pedido y la solicitud son obligatorios.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        try (Connection con = conexiones.getConnection()) {
            boolean autoCommitPrevio = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                int idSala;
                int numMesa;
                String tipoPedido;
                String estado;
                int version;
                boolean cerrada;
                Integer idMesAnterior;
                String nombreMesAnterior;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                + "id_mesonero, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion("Pedido no encontrado: #" + idPedido);
                        }
                        idSala = rs.getInt("id_sala");
                        numMesa = rs.getInt("num_mesa");
                        tipoPedido = rs.getString("tipo_pedido");
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                        int rawMes = rs.getInt("id_mesonero");
                        idMesAnterior = rs.wasNull() ? null : rawMes;
                        nombreMesAnterior = rs.getString("mesonero_nombre");
                    }
                }
                if (!"MESA".equalsIgnoreCase(tipoPedido)) {
                    throw ErrorAplicacionException.validacion("Solo se puede reasignar mesonero en pedidos de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw ErrorAplicacionException.validacion("Solo se puede reasignar mesonero en cuentas pendientes abiertas.");
                }
                if (version != solicitud.versionEsperada()) {
                    throw ErrorAplicacionException.validacion("La cuenta cambió en otra estación; actualiza antes de reasignar.");
                }
                verificarSinBloqueoCobroActivoDao(con, idPedido);

                if (idMesAnterior != null && idMesAnterior == solicitud.idMesoneroDestino()) {
                    throw ErrorAplicacionException.validacion("El mesonero seleccionado ya está asignado a esta mesa.");
                }

                String nombreMesNuevo;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT nombre_completo FROM mesoneros WHERE id=? AND activo=1 AND eliminado=0 FOR SHARE")) {
                    ps.setInt(1, solicitud.idMesoneroDestino());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ErrorAplicacionException.validacion(
                                    "El mesonero destino (#" + solicitud.idMesoneroDestino() + ") no existe o está inactivo.");
                        }
                        nombreMesNuevo = rs.getString("nombre_completo");
                    }
                }

                String nombreSala = consultarNombreSalaDao(con, idSala);
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET id_mesonero=?, mesonero_nombre=?, version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setInt(1, solicitud.idMesoneroDestino());
                    ps.setString(2, nombreMesNuevo);
                    ps.setInt(3, idPedido);
                    ps.setInt(4, solicitud.versionEsperada());
                    if (ps.executeUpdate() != 1) {
                        throw ErrorAplicacionException.validacion("El pedido cambió durante la reasignación.");
                    }
                }

                String antTxt = (nombreMesAnterior != null && !nombreMesAnterior.isBlank()) ? nombreMesAnterior.trim() : "Sin asignar";
                String sufijo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String resumenAud = antTxt + " -> " + nombreMesNuevo + sufijo;
                if (resumenAud.length() > 255) resumenAud = resumenAud.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) "
                                + "VALUES (?, 'REASIGNACION_MESONERO', ?, ?, CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedido);
                    ps.setString(2, resumenAud);
                    ps.setString(3, usr);
                    ps.executeUpdate();
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoReasignarMesoneroDto(
                        idPedido, idSala, nombreSala, numMesa,
                        idMesAnterior, nombreMesAnterior,
                        solicitud.idMesoneroDestino(), nombreMesNuevo,
                        version + 1, solicitud.motivo());
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ErrorAplicacionException app) throw app;
                if (ex instanceof SQLException sql) {
                    throw new ErrorAplicacionException("No se pudo reasignar el mesonero del pedido #" + idPedido + ".", sql);
                }
                throw ex;
            } finally {
                try { con.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw new ErrorAplicacionException("No se pudo iniciar la reasignación de mesonero.", ex);
        }
    }

    private static List<com.restaurante.shared.finanzas.LineaPedidoCalculo> leerLineasCalculoDao(
            Connection con, int idPedido, BigDecimal ivaDefault) throws SQLException {
        List<com.restaurante.shared.finanzas.LineaPedidoCalculo> lineas = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT precio, cantidad, moneda_base, aplica_iva, precio_incluye_iva, iva_porcentaje "
                        + "FROM detalle_pedidos WHERE id_pedido=? AND cantidad > 0")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal precio = rs.getBigDecimal("precio");
                    int cant = rs.getInt("cantidad");
                    String moneda = rs.getString("moneda_base");
                    if (moneda == null || moneda.isBlank()) moneda = "USD";
                    boolean aplicaIva = rs.getInt("aplica_iva") == 1;
                    int incRaw = rs.getInt("precio_incluye_iva");
                    boolean incluyeIva = !rs.wasNull() && incRaw == 1;
                    BigDecimal ivaLinea = rs.getBigDecimal("iva_porcentaje");
                    if (ivaLinea == null) ivaLinea = aplicaIva ? ivaDefault : BigDecimal.ZERO;
                    lineas.add(new com.restaurante.shared.finanzas.LineaPedidoCalculo(
                            precio, cant, moneda, aplicaIva, incluyeIva, ivaLinea));
                }
            }
        }
        return lineas;
    }
}

