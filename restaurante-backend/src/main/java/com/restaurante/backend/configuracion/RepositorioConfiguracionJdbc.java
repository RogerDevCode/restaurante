package com.restaurante.backend.configuracion;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.finanzas.LineaPedidoCalculo;
import com.restaurante.shared.finanzas.ResultadoContraparteCatalogo;
import com.restaurante.shared.seguridad.SoporteCifradoLicencia;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Implementación JDBC transaccional para empresa, ajustes clave-valor y propagación atómica de tasa.
 * Respeta el orden canónico de bloqueo: {@code config -> configuracion_sistema (claves ordenadas)}
 * y en recálculo de tasa: {@code config -> configuracion_sistema -> pedidos -> detalle_pedidos -> platos}.
 */
public final class RepositorioConfiguracionJdbc implements RepositorioConfiguracionBackend {

    private static final Logger LOGGER = LoggerFactory.getLogger(RepositorioConfiguracionJdbc.class);
    private static final int MAX_INTENTOS_DEADLOCK = 3;

    private static final List<String> CLAVES_OPERATIVAS_SQL = CatalogoConfiguracionOperativa.CLAVES_OPERATIVAS_PERMITIDAS
            .stream()
            .sorted()
            .toList();

    private static final List<String> CLAVES_EMPRESA_Y_OPERATIVAS_SQL;
    static {
        List<String> todas = new ArrayList<>(CLAVES_OPERATIVAS_SQL);
        todas.add(CatalogoConfiguracionOperativa.TASA_DOLAR);
        todas.add(CatalogoConfiguracionOperativa.IVA_PORCENTAJE);
        Collections.sort(todas);
        CLAVES_EMPRESA_Y_OPERATIVAS_SQL = Collections.unmodifiableList(todas);
    }

    private static final String SQL_KV_OPERATIVAS =
            "SELECT clave, valor, actualizado_en FROM configuracion_sistema WHERE clave IN ("
                    + placeholders(CLAVES_OPERATIVAS_SQL.size()) + ") ORDER BY clave ASC";

    private static final String SQL_KV_EMPRESA =
            "SELECT clave, valor FROM configuracion_sistema WHERE clave IN ("
                    + placeholders(CLAVES_EMPRESA_Y_OPERATIVAS_SQL.size()) + ") ORDER BY clave ASC";

    private final DataSource dataSource;
    private final SoporteCifradoLicencia cifrado;

    @FunctionalInterface
    private interface SqlTransaccion<T> {
        T ejecutar(Connection con) throws SQLException;
    }

    public RepositorioConfiguracionJdbc(DataSource dataSource) {
        this(dataSource, SoporteCifradoLicencia.getInstancia());
    }

    public RepositorioConfiguracionJdbc(DataSource dataSource, SoporteCifradoLicencia cifrado) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
        this.cifrado = Objects.requireNonNull(cifrado, "cifrado es obligatorio");
    }

    @Override
    public Optional<EmpresaConfigDto> consultarEmpresa() {
        String sqlEmpresa = """
                SELECT id, ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje, logo_path,
                       cliente_predeterminado_nombre, cliente_predeterminado_documento, meses_retencion_pedidos,
                       imprimir_logo_ticket, impresora_tickets, modo_salida_tickets
                FROM config
                ORDER BY id ASC
                LIMIT 1
                """;
        try (Connection con = dataSource.getConnection()) {
            EmpresaConfigDto base = null;
            try (PreparedStatement ps = con.prepareStatement(sqlEmpresa);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    base = mapearEmpresaBase(rs);
                }
            }
            if (base == null) {
                return Optional.empty();
            }
            Map<String, String> kv = new LinkedHashMap<>();
            try (PreparedStatement psKv = con.prepareStatement(SQL_KV_EMPRESA)) {
                asignarParametros(psKv, CLAVES_EMPRESA_Y_OPERATIVAS_SQL);
                try (ResultSet rsKv = psKv.executeQuery()) {
                    while (rsKv.next()) {
                        String k = rsKv.getString("clave");
                        String v = rsKv.getString("valor");
                        if (k != null && v != null) {
                            kv.put(k, v);
                        }
                    }
                }
            }
            return Optional.of(aplicarOverridesKv(base, kv));
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando configuración de empresa", ex);
        }
    }

    @Override
    public EmpresaConfigDto actualizarEmpresa(SolicitudActualizarEmpresaDto sol) {
        boolean idExplicito = sol.id() > 0;
        String sqlLock = idExplicito
                ? "SELECT id, tasa_dolar, ruc, nombre, telefono, direccion FROM config WHERE id = ? FOR UPDATE"
                : "SELECT id, tasa_dolar, ruc, nombre, telefono, direccion FROM config ORDER BY id ASC LIMIT 1 FOR UPDATE";
        String sqlUpdateConfig = """
                UPDATE config
                SET ruc = ?, nombre = ?, telefono = ?, direccion = ?, mensaje = ?,
                    iva_porcentaje = ?, logo_path = ?, cliente_predeterminado_nombre = ?,
                    cliente_predeterminado_documento = ?, meses_retencion_pedidos = ?,
                    imprimir_logo_ticket = ?, impresora_tickets = ?, modo_salida_tickets = ?
                WHERE id = ?
                """;
        String sqlTasaKv = "SELECT valor FROM configuracion_sistema WHERE clave = 'tasa_dolar' FOR UPDATE";

        return ejecutarConReintentoDeadlock("Error actualizando empresa", con -> {
            int idObjetivo;
            BigDecimal tasaConfig;
            try (PreparedStatement psLock = con.prepareStatement(sqlLock)) {
                if (idExplicito) {
                    psLock.setInt(1, sol.id());
                }
                try (ResultSet rs = psLock.executeQuery()) {
                    if (!rs.next()) {
                        throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                                idExplicito
                                        ? "No existe la configuración de empresa #" + sol.id()
                                        : "No existe la configuración de empresa");
                    }
                    idObjetivo = rs.getInt("id");
                    tasaConfig = rs.getBigDecimal("tasa_dolar");
                    if (!cifrado.isActiva() && (cifrado.isDatoCifrado(rs.getString("ruc"))
                            || cifrado.isDatoCifrado(rs.getString("nombre"))
                            || cifrado.isDatoCifrado(rs.getString("telefono"))
                            || cifrado.isDatoCifrado(rs.getString("direccion")))) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "No se pueden sobrescribir en texto plano datos empresariales cifrados sin una licencia comercial activa.");
                    }
                }
            }

            try (PreparedStatement ps = con.prepareStatement(sqlUpdateConfig)) {
                ps.setString(1, cifrado.cifrarDato(sol.rif()));
                ps.setString(2, cifrado.cifrarDato(sol.nombre()));
                ps.setString(3, cifrado.cifrarDato(sol.telefono()));
                ps.setString(4, cifrado.cifrarDato(sol.direccion()));
                ps.setString(5, sol.mensaje());
                ps.setBigDecimal(6, sol.ivaPorcentaje());
                ps.setString(7, sol.logoPath());
                ps.setString(8, sol.clienteDefaultNombre());
                ps.setString(9, sol.clienteDefaultDocumento());
                ps.setInt(10, sol.mesesRetencionPedidos());
                ps.setInt(11, sol.imprimirLogoTicket() ? 1 : 0);
                ps.setString(12, sol.impresoraTickets());
                ps.setString(13, sol.modoSalidaTickets());
                ps.setInt(14, idObjetivo);
                if (ps.executeUpdate() != 1) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                            "No existe la configuración de empresa #" + idObjetivo);
                }
            }

            BigDecimal tasaKv = null;
            try (PreparedStatement psTasaKv = con.prepareStatement(sqlTasaKv);
                 ResultSet rsTasaKv = psTasaKv.executeQuery()) {
                if (rsTasaKv.next()) {
                    tasaKv = parsearDecimalPositivo(rsTasaKv.getString("valor"));
                }
            }
            BigDecimal tasaVigente = CatalogoConfiguracionOperativa.resolverTasaDolar(tasaKv, tasaConfig);

            Map<String, String> pares = new TreeMap<>();
            pares.put(CatalogoConfiguracionOperativa.IVA_PORCENTAJE, sol.ivaPorcentaje().toPlainString());
            pares.put(CatalogoConfiguracionOperativa.IMPRESORA_TICKETS, sol.impresoraTickets());
            pares.put(CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS, sol.modoSalidaTickets());
            pares.put(CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET, String.valueOf(sol.imprimirLogoTicket()));
            pares.put(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_NOMBRE, sol.clienteDefaultNombre());
            pares.put(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_DOCUMENTO, sol.clienteDefaultDocumento());
            pares.put(CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS, String.valueOf(sol.mesesRetencionPedidos()));
            pares.put(CatalogoConfiguracionOperativa.MODO_ATENCION, sol.modoAtencion());
            upsertParesKv(con, pares);

            con.commit();
            return new EmpresaConfigDto(
                    idObjetivo,
                    sol.rif(),
                    sol.nombre(),
                    sol.telefono(),
                    sol.direccion(),
                    sol.mensaje(),
                    tasaVigente,
                    sol.ivaPorcentaje(),
                    sol.logoPath(),
                    sol.clienteDefaultNombre(),
                    sol.clienteDefaultDocumento(),
                    sol.mesesRetencionPedidos(),
                    sol.imprimirLogoTicket(),
                    sol.impresoraTickets(),
                    sol.modoSalidaTickets(),
                    sol.modoAtencion()
            );
        });
    }

    @Override
    public void actualizarLogoPath(String logoPath) {
        ejecutarConReintentoDeadlock("Error actualizando ruta de logo de empresa", con -> {
            int idObjetivo;
            try (PreparedStatement psLock = con.prepareStatement("SELECT id FROM config ORDER BY id ASC LIMIT 1 FOR UPDATE");
                 ResultSet rs = psLock.executeQuery()) {
                if (!rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                            "No existe la configuración de empresa");
                }
                idObjetivo = rs.getInt("id");
            }
            try (PreparedStatement psUpdate = con.prepareStatement("UPDATE config SET logo_path = ? WHERE id = ?")) {
                psUpdate.setString(1, logoPath);
                psUpdate.setInt(2, idObjetivo);
                psUpdate.executeUpdate();
            }
            con.commit();
            return null;
        });
    }

    @Override
    public ConfiguracionOperativaDto consultarConfiguracionOperativa() {
        Map<String, String> valores = new LinkedHashMap<>();
        Map<String, Instant> actualizadoEn = new LinkedHashMap<>();
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(SQL_KV_OPERATIVAS)) {
            asignarParametros(ps, CLAVES_OPERATIVAS_SQL);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String clave = rs.getString("clave");
                    String valor = rs.getString("valor");
                    if (CatalogoConfiguracionOperativa.esClaveVisible(clave) && valor != null) {
                        String k = clave.trim();
                        valores.put(k, valor);
                        Timestamp ts = rs.getTimestamp("actualizado_en");
                        if (ts != null) {
                            actualizadoEn.put(k, ts.toInstant());
                        }
                    }
                }
            }
            return new ConfiguracionOperativaDto(valores, actualizadoEn);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando configuración operativa", ex);
        }
    }

    @Override
    public ConfiguracionOperativaDto actualizarConfiguracionOperativa(SolicitudActualizarConfiguracionDto solicitud) {
        ejecutarConReintentoDeadlock("Error actualizando configuración operativa", con -> {
            // Orden canónico idéntico a actualizarEmpresa: config primero, configuracion_sistema después.
            sincronizarColumnasConfigSiAplica(con, solicitud.valores());
            upsertParesKv(con, solicitud.valores());
            con.commit();
            return null;
        });
        return consultarConfiguracionOperativa();
    }

    @Override
    public TasaCambioCruda consultarTasaCambioCruda() {
        return consultarTasaCambioCruda(java.time.LocalDate.now());
    }

    @Override
    public TasaCambioCruda consultarTasaCambioCruda(java.time.LocalDate hoy) {
        java.time.LocalDate fechaRef = hoy != null ? hoy : java.time.LocalDate.now();
        revertirSiT2ExpiradaFueraDeTx(fechaRef);
        String sqlPedidos = "SELECT COUNT(*) FROM pedidos WHERE estado = 'PENDIENTE' AND cerrada_en IS NULL";
        try (Connection con = dataSource.getConnection()) {
            TasaDolarVigente.Lectura lectura = TasaDolarVigente.leer(con, false);
            BigDecimal tasaFinal = lectura.tasa();
            Instant actualizadoEn = lectura.actualizadoEnKv();
            if (tasaFinal == null) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                        "No hay una tasa de cambio oficial configurada.");
            }
            int abiertos = 0;
            try (PreparedStatement ps = con.prepareStatement(sqlPedidos);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    abiertos = rs.getInt(1);
                }
            }
            EstadoSwitchT2 sw = leerEstadoSwitchT2(con, false);
            boolean t2Activa = sw.esT2VigenteEn(fechaRef);
            return new TasaCambioCruda(tasaFinal, actualizadoEn, abiertos, t2Activa);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando tasa de cambio oficial", ex);
        }
    }

    @Override
    public ResultadoTasaCambioDto actualizarTasaYRecalcularPendientes(SolicitudActualizarTasaDto solicitud, String actor) {
        BigDecimal tasaNueva = CalculadoraMonetariaPedido.validarTasa(solicitud.tasaNueva());
        String idempotencyKey = solicitud.idempotencyKey();
        String claveBase = CatalogoConfiguracionOperativa.claveBaseIdempotenciaTasa(idempotencyKey);

        return ejecutarConReintentoDeadlock("Error actualizando tasa de cambio", con -> {
            ConfigLock configActual = bloquearConfigCanonical(con);
            if (claveBase != null) {
                ResultadoTasaCambioDto previo = buscarPorIdempotencia(con, claveBase, tasaNueva);
                if (previo != null) {
                    con.commit();
                    return previo;
                }
            }
            if (configActual.sinVariacion(tasaNueva)) {
                upsertParesKv(con, Map.of(CatalogoConfiguracionOperativa.TASA_DOLAR, tasaNueva.toPlainString()));
                if (claveBase != null) {
                    String sqlAudit = """
                            INSERT INTO auditoria_cambios_precio (
                                accion, producto_id, pedido_id, detalle_pedido_id, moneda_base,
                                precio_usd_anterior, precio_usd_nuevo, precio_ves_anterior, precio_ves_nuevo,
                                tasa_anterior, tasa_nueva, total_anterior_ves, total_nuevo_ves,
                                actor, motivo, idempotency_key
                            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """;
                    try (PreparedStatement psAudit = con.prepareStatement(sqlAudit)) {
                        insertarAuditCambioTasa(psAudit, null, configActual.tasaAnterior(), tasaNueva,
                                BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                                actor, "Confirmación de tasa oficial sin variación", claveBase);
                    }
                }
                con.commit();
                return new ResultadoTasaCambioDto(
                        configActual.tasaAnterior(), tasaNueva, 0,
                        BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                        List.of(), false);
            }

            // ORDEN CANÓNICO DE BLOQUEO: config -> configuracion_sistema -> pedidos -> detalle_pedidos -> platos
            RecalculoPedidosResultado recalculo = recalcularPedidosAbiertos(
                    con, configActual.tasaAnterior(), tasaNueva, actor, claveBase);
            recalcularCatalogoPlatos(con, tasaNueva);

            String sqlUpConfig = "UPDATE config SET tasa_dolar = ? WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(sqlUpConfig)) {
                ps.setBigDecimal(1, tasaNueva);
                ps.setInt(2, configActual.id());
                ps.executeUpdate();
            }

            upsertParesKv(con, Map.of(
                    CatalogoConfiguracionOperativa.TASA_DOLAR, tasaNueva.toPlainString(),
                    CatalogoConfiguracionOperativa.TASA_DOLAR_PRINCIPAL_RESPALDO, tasaNueva.toPlainString(),
                    CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL));
            eliminarClaveKv(con, CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA);

            con.commit();
            return new ResultadoTasaCambioDto(
                    configActual.tasaAnterior(),
                    tasaNueva,
                    recalculo.pedidosAfectados().size(),
                    recalculo.totalAnteriorVes(),
                    recalculo.totalNuevoVes(),
                    recalculo.pedidosAfectados(),
                    false
            );
        });
    }

    private <T> T ejecutarConReintentoDeadlock(String operacion, SqlTransaccion<T> accion) {
        int intentos = 0;
        while (true) {
            intentos++;
            try (Connection con = dataSource.getConnection()) {
                boolean autoCommitPrevio = con.getAutoCommit();
                con.setAutoCommit(false);
                try {
                    return accion.ejecutar(con);
                } catch (SQLException | RuntimeException ex) {
                    rollbackSeguro(con, ex);
                    throw ex;
                } finally {
                    restaurarAutoCommitSeguro(con, autoCommitPrevio);
                }
            } catch (SQLException ex) {
                if (ErroresJdbcBackend.esDeadlock(ex) && intentos < MAX_INTENTOS_DEADLOCK) {
                    LOGGER.warn("Deadlock detectado en '{}'; reintento {}/{}", operacion, intentos, MAX_INTENTOS_DEADLOCK);
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                                "Operación interrumpida durante reintento", Map.of(), ie);
                    }
                    continue;
                }
                throw ErroresJdbcBackend.traducirErrorSql(operacion, ex);
            }
        }
    }

    private ConfigLock bloquearConfigCanonical(Connection con) throws SQLException {
        String sqlLockConfig = "SELECT id, tasa_dolar FROM config ORDER BY id ASC LIMIT 1 FOR UPDATE";
        int id;
        BigDecimal tasaConfig;
        try (PreparedStatement ps = con.prepareStatement(sqlLockConfig);
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                        "No existe la configuración de la empresa para actualizar la tasa.");
            }
            id = rs.getInt("id");
            tasaConfig = rs.getBigDecimal("tasa_dolar");
            if (tasaConfig == null) {
                tasaConfig = BigDecimal.ZERO.setScale(4);
            }
        }
        BigDecimal tasaKv = null;
        String sqlLockKv = "SELECT valor FROM configuracion_sistema WHERE clave = 'tasa_dolar' FOR UPDATE";
        try (PreparedStatement psKv = con.prepareStatement(sqlLockKv);
             ResultSet rsKv = psKv.executeQuery()) {
            if (rsKv.next()) {
                tasaKv = parsearDecimalPositivo(rsKv.getString("valor"));
            }
        }
        BigDecimal tasaVigente = CatalogoConfiguracionOperativa.resolverTasaDolar(tasaKv, tasaConfig);
        return new ConfigLock(id, tasaConfig, tasaKv, tasaVigente);
    }

    private ResultadoTasaCambioDto buscarPorIdempotencia(
            Connection con, String claveBase, BigDecimal tasaSolicitada) throws SQLException {
        String sql = """
                SELECT accion, pedido_id, tasa_anterior, tasa_nueva, total_anterior_ves, total_nuevo_ves
                FROM auditoria_cambios_precio
                WHERE idempotency_key = ?
                   OR idempotency_key LIKE ? ESCAPE '!'
                ORDER BY id ASC
                """;
        List<Integer> pedidos = new ArrayList<>();
        BigDecimal tasaAnt = null;
        BigDecimal totalAnt = BigDecimal.ZERO.setScale(2);
        BigDecimal totalNuevo = BigDecimal.ZERO.setScale(2);
        boolean encontrado = false;

        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, claveBase);
            ps.setString(2, CatalogoConfiguracionOperativa.escaparLikeSql(claveBase) + "-ped-%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String accion = rs.getString("accion");
                    BigDecimal tasaRegistrada = rs.getBigDecimal("tasa_nueva");
                    if (!"CAMBIO_TASA".equals(accion)
                            || tasaRegistrada == null
                            || tasaRegistrada.compareTo(tasaSolicitada) != 0) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "La clave de idempotencia ya fue utilizada con una tasa o acción diferente.");
                    }
                    encontrado = true;
                    if (tasaAnt == null) {
                        tasaAnt = rs.getBigDecimal("tasa_anterior");
                    }
                    int idPedido = rs.getInt("pedido_id");
                    if (!rs.wasNull() && idPedido > 0) {
                        pedidos.add(idPedido);
                    }
                    BigDecimal totA = rs.getBigDecimal("total_anterior_ves");
                    BigDecimal totN = rs.getBigDecimal("total_nuevo_ves");
                    if (totA != null) {
                        totalAnt = totalAnt.add(totA);
                    }
                    if (totN != null) {
                        totalNuevo = totalNuevo.add(totN);
                    }
                }
            }
        }
        if (!encontrado) {
            return null;
        }
        return new ResultadoTasaCambioDto(
                tasaAnt,
                tasaSolicitada,
                pedidos.size(),
                totalAnt,
                totalNuevo,
                pedidos,
                true
        );
    }

    private void recalcularCatalogoPlatos(Connection con, BigDecimal tasaNueva) throws SQLException {
        String sqlLockPlatos = """
                SELECT id, moneda_base, precio_usd, precio_ves
                FROM platos
                ORDER BY id ASC
                FOR UPDATE
                """;
        String sqlUpdatePlatoRef = """
                UPDATE platos
                SET precio_usd = ?, precio_ves = ?, precio = ?
                WHERE id = ?
                """;
        try (PreparedStatement psLock = con.prepareStatement(sqlLockPlatos);
             PreparedStatement psUpdate = con.prepareStatement(sqlUpdatePlatoRef);
             ResultSet rs = psLock.executeQuery()) {
            while (rs.next()) {
                int idPlato = rs.getInt("id");
                String mb = rs.getString("moneda_base");
                BigDecimal usd = rs.getBigDecimal("precio_usd");
                BigDecimal ves = rs.getBigDecimal("precio_ves");

                ResultadoContraparteCatalogo rec = CalculadoraMonetariaPedido
                        .recalcularContraparteCatalogo(mb, usd, ves, tasaNueva);

                psUpdate.setBigDecimal(1, rec.precioUsd());
                psUpdate.setBigDecimal(2, rec.precioVes());
                psUpdate.setBigDecimal(3, rec.precioReferencia());
                psUpdate.setInt(4, idPlato);
                psUpdate.executeUpdate();
            }
        }
    }

    private RecalculoPedidosResultado recalcularPedidosAbiertos(
            Connection con,
            BigDecimal tasaAnterior,
            BigDecimal tasaNueva,
            String actor,
            String claveBase) throws SQLException {
        String sqlPedidosAbiertos = """
                SELECT id, iva_porcentaje, total_bs
                FROM pedidos
                WHERE estado = 'PENDIENTE' AND cerrada_en IS NULL
                ORDER BY id ASC
                FOR UPDATE
                """;
        List<Integer> pedidosAfectados = new ArrayList<>();
        List<BigDecimal> totalesAnteriores = new ArrayList<>();
        List<BigDecimal> ivasPorcentaje = new ArrayList<>();

        try (PreparedStatement ps = con.prepareStatement(sqlPedidosAbiertos);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                pedidosAfectados.add(rs.getInt("id"));
                totalesAnteriores.add(rs.getBigDecimal("total_bs"));
                ivasPorcentaje.add(rs.getBigDecimal("iva_porcentaje"));
            }
        }

        String sqlDetalles = """
                SELECT id, nombre, precio, cantidad, aplica_iva,
                       moneda_base, precio_incluye_iva, iva_porcentaje
                FROM detalle_pedidos
                WHERE id_pedido = ?
                ORDER BY id ASC
                FOR UPDATE
                """;
        String sqlUpdateCabecera = """
                UPDATE pedidos
                SET tasa_cambio = ?, subtotal = ?, iva_porcentaje = ?, iva_monto = ?, total = ?,
                    subtotal_bs = ?, iva_bs = ?, total_bs = ?,
                    version_precio = version_precio + 1
                WHERE id = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL
                """;
        String sqlAudit = """
                INSERT INTO auditoria_cambios_precio (
                    accion, producto_id, pedido_id, detalle_pedido_id, moneda_base,
                    precio_usd_anterior, precio_usd_nuevo, precio_ves_anterior, precio_ves_nuevo,
                    tasa_anterior, tasa_nueva, total_anterior_ves, total_nuevo_ves,
                    actor, motivo, idempotency_key
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        BigDecimal totalAnteriorGlobal = BigDecimal.ZERO.setScale(2);
        BigDecimal totalNuevoGlobal = BigDecimal.ZERO.setScale(2);

        if (pedidosAfectados.isEmpty()) {
            try (PreparedStatement psAudit = con.prepareStatement(sqlAudit)) {
                insertarAuditCambioTasa(psAudit, null, tasaAnterior, tasaNueva,
                        BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                        actor, "Actualización de tasa oficial sin pedidos abiertos pendientes", claveBase);
            }
            return new RecalculoPedidosResultado(pedidosAfectados, totalAnteriorGlobal, totalNuevoGlobal);
        }

        try (PreparedStatement psDet = con.prepareStatement(sqlDetalles);
             PreparedStatement psUp = con.prepareStatement(sqlUpdateCabecera);
             PreparedStatement psAudit = con.prepareStatement(sqlAudit)) {
            for (int i = 0; i < pedidosAfectados.size(); i++) {
                int idPed = pedidosAfectados.get(i);
                BigDecimal totalBsAnt = totalesAnteriores.get(i);
                BigDecimal ivaPorc = ivasPorcentaje.get(i);
                if (ivaPorc == null || ivaPorc.signum() < 0) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "No se puede actualizar la tasa: el pedido #" + idPed
                                    + " no tiene un porcentaje de IVA válido registrado.");
                }
                if (totalBsAnt != null) {
                    totalAnteriorGlobal = totalAnteriorGlobal.add(totalBsAnt);
                }

                List<LineaPedidoCalculo> lineas = leerLineasPedidoParaRecalculo(psDet, idPed, ivaPorc);
                CalculadoraMonetariaPedido.CalculoPedido calc;
                try {
                    calc = CalculadoraMonetariaPedido.calcularPedido(lineas, tasaNueva);
                } catch (ExcepcionApi ex) {
                    if (ex.getCodigo() == CodigoErrorApi.VALIDACION) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "El pedido #" + idPed + " contiene datos monetarios o fiscales inconsistentes: "
                                        + ex.getMessage(), ex.getDetalles(), ex);
                    }
                    throw ex;
                }
                totalNuevoGlobal = totalNuevoGlobal.add(calc.totalVes());

                psUp.setBigDecimal(1, tasaNueva);
                psUp.setBigDecimal(2, calc.subtotalUsd());
                psUp.setBigDecimal(3, ivaPorc);
                psUp.setBigDecimal(4, calc.ivaUsd());
                psUp.setBigDecimal(5, calc.totalUsd());
                psUp.setBigDecimal(6, calc.subtotalVes());
                psUp.setBigDecimal(7, calc.ivaVes());
                psUp.setBigDecimal(8, calc.totalVes());
                psUp.setInt(9, idPed);
                if (psUp.executeUpdate() != 1) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "El pedido #" + idPed + " cambió de estado concurrentemente durante el recálculo.");
                }

                String keyDet = claveBase == null
                        ? null
                        : (pedidosAfectados.size() == 1 ? claveBase : claveBase + "-ped-" + idPed);
                insertarAuditCambioTasa(psAudit, idPed, tasaAnterior, tasaNueva,
                        totalBsAnt, calc.totalVes(), actor,
                        "Recálculo de mesa abierta #" + idPed + " por cambio de tasa oficial", keyDet);
            }
        }

        return new RecalculoPedidosResultado(pedidosAfectados, totalAnteriorGlobal, totalNuevoGlobal);
    }

    private List<LineaPedidoCalculo> leerLineasPedidoParaRecalculo(
            PreparedStatement psDet, int idPed, BigDecimal ivaCabecera) throws SQLException {
        List<LineaPedidoCalculo> lineas = new ArrayList<>();
        psDet.setInt(1, idPed);
        try (ResultSet rs = psDet.executeQuery()) {
            while (rs.next()) {
                int idDet = rs.getInt("id");
                String nombre = rs.getString("nombre");
                BigDecimal precio = rs.getBigDecimal("precio");
                int cantidad = rs.getInt("cantidad");
                boolean aplIvaRaw = rs.getBoolean("aplica_iva");
                Boolean aplicaIva = rs.wasNull() ? null : aplIvaRaw;
                String monedaBase = rs.getString("moneda_base");
                int incIvaRaw = rs.getInt("precio_incluye_iva");
                Boolean precioIncluyeIva = rs.wasNull() ? null : (incIvaRaw != 0);
                BigDecimal ivaLinea = rs.getBigDecimal("iva_porcentaje");

                if (precio == null || precio.signum() <= 0 || cantidad < 1
                        || monedaBase == null || monedaBase.isBlank()
                        || aplicaIva == null || precioIncluyeIva == null) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "No se puede actualizar la tasa: el pedido #" + idPed
                                    + " contiene ítems sin clasificación o importe válido (detalle #" + idDet
                                    + ": '" + nombre + "').");
                }
                if (ivaLinea == null) {
                    ivaLinea = Boolean.TRUE.equals(aplicaIva) ? ivaCabecera : BigDecimal.ZERO.setScale(2);
                }
                lineas.add(new LineaPedidoCalculo(
                        precio, cantidad, monedaBase, aplicaIva, precioIncluyeIva, ivaLinea));
            }
        }
        return lineas;
    }

    private static void insertarAuditCambioTasa(
            PreparedStatement ps,
            Integer pedidoId,
            BigDecimal tasaAnterior,
            BigDecimal tasaNueva,
            BigDecimal totalAnteriorVes,
            BigDecimal totalNuevoVes,
            String actor,
            String motivo,
            String idempotencyKey) throws SQLException {
        ps.setString(1, "CAMBIO_TASA");
        ps.setNull(2, Types.INTEGER);
        if (pedidoId != null) {
            ps.setInt(3, pedidoId);
        } else {
            ps.setNull(3, Types.INTEGER);
        }
        ps.setNull(4, Types.INTEGER);
        ps.setNull(5, Types.CHAR);
        ps.setNull(6, Types.DECIMAL);
        ps.setNull(7, Types.DECIMAL);
        ps.setNull(8, Types.DECIMAL);
        ps.setNull(9, Types.DECIMAL);
        ps.setBigDecimal(10, tasaAnterior);
        ps.setBigDecimal(11, tasaNueva);
        if (totalAnteriorVes != null) {
            ps.setBigDecimal(12, totalAnteriorVes);
        } else {
            ps.setNull(12, Types.DECIMAL);
        }
        if (totalNuevoVes != null) {
            ps.setBigDecimal(13, totalNuevoVes);
        } else {
            ps.setNull(13, Types.DECIMAL);
        }
        ps.setString(14, limitar(actor, 100));
        ps.setString(15, limitar(motivo, 500));
        if (idempotencyKey != null) {
            ps.setString(16, limitar(idempotencyKey, 100));
        } else {
            ps.setNull(16, Types.VARCHAR);
        }
        ps.executeUpdate();
    }

    private EmpresaConfigDto mapearEmpresaBase(ResultSet rs) throws SQLException {
        int id = rs.getInt("id");
        String rif = cifrado.descifrarDato(rs.getString("ruc"));
        String nombre = cifrado.descifrarDato(rs.getString("nombre"));
        String telefono = cifrado.descifrarDato(rs.getString("telefono"));
        String direccion = cifrado.descifrarDato(rs.getString("direccion"));
        String mensaje = rs.getString("mensaje");
        BigDecimal tasaDolar = rs.getBigDecimal("tasa_dolar");
        BigDecimal ivaPorcentaje = rs.getBigDecimal("iva_porcentaje");
        String logoPath = rs.getString("logo_path");
        String clienteNombre = rs.getString("cliente_predeterminado_nombre");
        String clienteDoc = rs.getString("cliente_predeterminado_documento");
        int meses = rs.getInt("meses_retencion_pedidos");
        boolean imprimirLogo = rs.getInt("imprimir_logo_ticket") != 0;
        String impresora = rs.getString("impresora_tickets");
        String modoSalida = CatalogoConfiguracionOperativa.normalizarModoSalida(rs.getString("modo_salida_tickets"), false);

        return new EmpresaConfigDto(
                id,
                rif,
                nombre,
                telefono,
                direccion,
                mensaje,
                tasaDolar,
                ivaPorcentaje,
                logoPath,
                (clienteNombre == null || clienteNombre.isBlank()) ? "Consumidor Final" : clienteNombre.trim(),
                (clienteDoc == null || clienteDoc.isBlank()) ? "V-00000000" : clienteDoc.trim(),
                meses > 0 ? meses : 24,
                imprimirLogo,
                (impresora == null || impresora.isBlank()) ? "DEFAULT" : impresora.trim(),
                modoSalida,
                "OPCION_B"
        );
    }

    private static EmpresaConfigDto aplicarOverridesKv(EmpresaConfigDto base, Map<String, String> kv) {
        if (kv == null || kv.isEmpty()) {
            return base;
        }
        BigDecimal tasa = base.tasaDolar();
        if (kv.containsKey(CatalogoConfiguracionOperativa.TASA_DOLAR)) {
            BigDecimal resuelta = CatalogoConfiguracionOperativa.resolverTasaDolar(
                    CatalogoConfiguracionOperativa.parsearTasaDolar(kv.get(CatalogoConfiguracionOperativa.TASA_DOLAR)),
                    tasa);
            if (resuelta != null) {
                tasa = resuelta;
            }
        }
        BigDecimal iva = base.ivaPorcentaje();
        if (kv.containsKey(CatalogoConfiguracionOperativa.IVA_PORCENTAJE)) {
            BigDecimal candidata = parsearIvaSeguro(kv.get(CatalogoConfiguracionOperativa.IVA_PORCENTAJE));
            if (candidata != null) {
                iva = candidata;
            }
        }
        String impresora = kv.getOrDefault(CatalogoConfiguracionOperativa.IMPRESORA_TICKETS, base.impresoraTickets());
        if (impresora == null || impresora.isBlank()) {
            impresora = base.impresoraTickets();
        }
        String modoSalida = kv.containsKey(CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS)
                ? CatalogoConfiguracionOperativa.normalizarModoSalida(kv.get(CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS), false)
                : base.modoSalidaTickets();
        boolean imprimirLogo = kv.containsKey(CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET)
                ? parsearBooleanoSeguro(kv.get(CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET), base.imprimirLogoTicket())
                : base.imprimirLogoTicket();
        String cliNombre = kv.getOrDefault(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_NOMBRE, base.clienteDefaultNombre());
        if (cliNombre == null || cliNombre.isBlank()) {
            cliNombre = base.clienteDefaultNombre();
        }
        String cliDoc = kv.getOrDefault(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_DOCUMENTO, base.clienteDefaultDocumento());
        if (cliDoc == null || cliDoc.isBlank()) {
            cliDoc = base.clienteDefaultDocumento();
        }
        int meses = base.mesesRetencionPedidos();
        if (kv.containsKey(CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS)) {
            try {
                int m = Integer.parseInt(kv.get(CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS).trim());
                if (m >= 1) {
                    meses = m;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        String modoAtencion = kv.containsKey(CatalogoConfiguracionOperativa.MODO_ATENCION)
                ? CatalogoConfiguracionOperativa.normalizarModoAtencion(kv.get(CatalogoConfiguracionOperativa.MODO_ATENCION), false)
                : base.modoAtencion();

        return new EmpresaConfigDto(
                base.id(),
                base.rif(),
                base.nombre(),
                base.telefono(),
                base.direccion(),
                base.mensaje(),
                tasa,
                iva,
                base.logoPath(),
                cliNombre.trim(),
                cliDoc.trim(),
                meses,
                imprimirLogo,
                impresora.trim(),
                modoSalida,
                modoAtencion
        );
    }

    private static void upsertParesKv(Connection con, Map<String, String> pares) throws SQLException {
        if (pares == null || pares.isEmpty()) {
            return;
        }
        Map<String, String> ordenados = new TreeMap<>(pares);
        String sql = """
                INSERT INTO configuracion_sistema (clave, valor)
                VALUES (?, ?)
                ON DUPLICATE KEY UPDATE valor = VALUES(valor), actualizado_en = CURRENT_TIMESTAMP
                """;
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (Map.Entry<String, String> entry : ordenados.entrySet()) {
                ps.setString(1, entry.getKey());
                ps.setString(2, entry.getValue());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void sincronizarColumnasConfigSiAplica(Connection con, Map<String, String> valores) throws SQLException {
        List<String> columnas = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (valores.containsKey(CatalogoConfiguracionOperativa.IMPRESORA_TICKETS)) {
            columnas.add("impresora_tickets = ?");
            params.add(valores.get(CatalogoConfiguracionOperativa.IMPRESORA_TICKETS));
        }
        if (valores.containsKey(CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS)) {
            columnas.add("modo_salida_tickets = ?");
            params.add(valores.get(CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS));
        }
        if (valores.containsKey(CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET)) {
            columnas.add("imprimir_logo_ticket = ?");
            params.add(CatalogoConfiguracionOperativa.parsearBooleano(
                    valores.get(CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET),
                    CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET) ? 1 : 0);
        }
        if (valores.containsKey(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_NOMBRE)) {
            columnas.add("cliente_predeterminado_nombre = ?");
            params.add(valores.get(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_NOMBRE));
        }
        if (valores.containsKey(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_DOCUMENTO)) {
            columnas.add("cliente_predeterminado_documento = ?");
            params.add(valores.get(CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_DOCUMENTO));
        }
        if (valores.containsKey(CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS)) {
            columnas.add("meses_retencion_pedidos = ?");
            params.add(Integer.parseInt(valores.get(CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS)));
        }
        Integer idCanonical = obtenerIdConfigCanonicalParaSync(con);
        if (columnas.isEmpty() || idCanonical == null) {
            return;
        }
        String sql = "UPDATE config SET " + String.join(", ", columnas) + " WHERE id = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            int i = 0;
            for (; i < params.size(); i++) {
                Object val = params.get(i);
                if (val instanceof Integer n) {
                    ps.setInt(i + 1, n);
                } else {
                    ps.setString(i + 1, String.valueOf(val));
                }
            }
            ps.setInt(i + 1, idCanonical);
            ps.executeUpdate();
        }
    }

    private Integer obtenerIdConfigCanonicalParaSync(Connection con) throws SQLException {
        String sql = "SELECT id FROM config ORDER BY id ASC LIMIT 1 FOR UPDATE";
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt("id") : null;
        }
    }

    private static void asignarParametros(PreparedStatement ps, List<String> valores) throws SQLException {
        for (int i = 0; i < valores.size(); i++) {
            ps.setString(i + 1, valores.get(i));
        }
    }

    private static String placeholders(int count) {
        return String.join(", ", Collections.nCopies(count, "?"));
    }

    private static void rollbackSeguro(Connection con, Exception exPrincipal) {
        try {
            con.rollback();
        } catch (SQLException rollbackEx) {
            exPrincipal.addSuppressed(rollbackEx);
        }
    }

    private static void restaurarAutoCommitSeguro(Connection con, boolean autoCommitPrevio) {
        try {
            con.setAutoCommit(autoCommitPrevio);
        } catch (SQLException ignored) {
        }
    }

    private static BigDecimal parsearDecimalPositivo(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            BigDecimal dec = new BigDecimal(valor.trim());
            return dec.signum() > 0 ? dec : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static BigDecimal parsearIvaSeguro(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            BigDecimal dec = new BigDecimal(valor.trim());
            return (dec.signum() >= 0 && dec.compareTo(CalculadoraMonetariaPedido.IVA_MAXIMO) <= 0) ? dec : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean parsearBooleanoSeguro(String valor, boolean respaldo) {
        if (valor == null) {
            return respaldo;
        }
        try {
            return CatalogoConfiguracionOperativa.parsearBooleano(valor, "kv");
        } catch (ExcepcionApi ignored) {
            return respaldo;
        }
    }

    private static String limitar(String texto, int max) {
        if (texto == null) {
            return null;
        }
        return texto.length() <= max ? texto : texto.substring(0, max);
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria() {
        return consultarTasaSecundaria(java.time.LocalDate.now());
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria(java.time.LocalDate hoy) {
        java.time.LocalDate fechaRef = hoy != null ? hoy : java.time.LocalDate.now();
        revertirSiT2ExpiradaFueraDeTx(fechaRef);
        try (Connection con = dataSource.getConnection()) {
            BigDecimal vigente = TasaDolarVigente.leer(con, false).tasa();
            EstadoSwitchT2 sw = leerEstadoSwitchT2(con, false);
            boolean t2Activa = sw.esT2VigenteEn(fechaRef);
            BigDecimal principal = t2Activa
                    ? (sw.tasaPrincipalRespaldo() != null ? sw.tasaPrincipalRespaldo() : vigente)
                    : vigente;
            return com.restaurante.shared.dto.TasaSecundariaDto.estado(
                    sw.tasaSecundaria(), principal, vigente, t2Activa, t2Activa ? sw.fechaT2() : null, 0);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando tasa secundaria", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(BigDecimal tasa) {
        return guardarTasaSecundaria(tasa, "Sistema", java.time.LocalDate.now());
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(
            BigDecimal tasa, String actor, java.time.LocalDate hoy) {
        com.restaurante.shared.dto.TasaSecundariaDto normalizada =
                com.restaurante.shared.dto.TasaSecundariaDto.activa(tasa);
        java.time.LocalDate fechaRef = hoy != null ? hoy : java.time.LocalDate.now();
        String actorSeguro = (actor == null || actor.isBlank()) ? "Sistema" : actor.trim();
        return ejecutarConReintentoDeadlock("Error guardando tasa secundaria", con -> {
            ConfigLock configActual = bloquearConfigCanonical(con);
            EstadoSwitchT2 sw = leerEstadoSwitchT2(con, true);
            upsertParesKv(con, Map.of(
                    CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA, normalizada.tasa().toPlainString()));
            boolean t2Activa = sw.esT2VigenteEn(fechaRef);
            int recalculados = 0;
            BigDecimal vigente = configActual.tasaAnterior();
            BigDecimal principal = t2Activa
                    ? (sw.tasaPrincipalRespaldo() != null ? sw.tasaPrincipalRespaldo() : vigente)
                    : vigente;
            if (t2Activa && (vigente == null || vigente.compareTo(normalizada.tasa()) != 0)) {
                RecalculoPedidosResultado rec = recalcularPedidosAbiertos(
                        con, vigente != null ? vigente : normalizada.tasa(), normalizada.tasa(), actorSeguro, null);
                recalcularCatalogoPlatos(con, normalizada.tasa());
                actualizarTasaEfectivaEnTablas(con, configActual.id(), normalizada.tasa());
                vigente = normalizada.tasa();
                recalculados = rec.pedidosAfectados().size();
            }
            con.commit();
            return com.restaurante.shared.dto.TasaSecundariaDto.estado(
                    normalizada.tasa(), principal, vigente, t2Activa, t2Activa ? sw.fechaT2() : null, recalculados);
        });
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria() {
        java.time.LocalDate hoy = java.time.LocalDate.now();
        return ejecutarConReintentoDeadlock("Error eliminando tasa secundaria", con -> {
            ConfigLock configActual = bloquearConfigCanonical(con);
            EstadoSwitchT2 sw = leerEstadoSwitchT2(con, true);
            if (sw.esT2VigenteEn(hoy)) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "No se puede eliminar la Tasa 2 mientras está activa. Cambie primero a Tasa 1.");
            }
            eliminarClaveKv(con, CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA);
            eliminarClaveKv(con, CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA);
            upsertParesKv(con, Map.of(
                    CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL));
            con.commit();
            return com.restaurante.shared.dto.TasaSecundariaDto.estado(
                    null, configActual.tasaAnterior(), configActual.tasaAnterior(), false, null, 0);
        });
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto cambiarModoTasa(
            boolean activarTasaSecundaria, String actor, java.time.LocalDate hoy) {
        java.time.LocalDate fechaRef = hoy != null ? hoy : java.time.LocalDate.now();
        String actorSeguro = (actor == null || actor.isBlank()) ? "Sistema" : actor.trim();
        return ejecutarConReintentoDeadlock("Error conmutando modo de tasa", con -> {
            ConfigLock configActual = bloquearConfigCanonical(con);
            EstadoSwitchT2 sw = leerEstadoSwitchT2(con, true);
            BigDecimal tasaActual = configActual.tasaAnterior();
            if (activarTasaSecundaria) {
                if (sw.tasaSecundaria() == null || sw.tasaSecundaria().signum() <= 0) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "Configure primero un valor válido para la Tasa 2 antes de activarla.");
                }
                BigDecimal tasaPrincipal = sw.esModoT2() && sw.tasaPrincipalRespaldo() != null
                        ? sw.tasaPrincipalRespaldo()
                        : tasaActual;
                BigDecimal tasaNueva = sw.tasaSecundaria();
                int recalculados = 0;
                if (tasaActual == null || tasaActual.compareTo(tasaNueva) != 0) {
                    RecalculoPedidosResultado rec = recalcularPedidosAbiertos(
                            con, tasaActual != null ? tasaActual : tasaNueva, tasaNueva, actorSeguro, null);
                    recalcularCatalogoPlatos(con, tasaNueva);
                    actualizarTasaEfectivaEnTablas(con, configActual.id(), tasaNueva);
                    recalculados = rec.pedidosAfectados().size();
                }
                Map<String, String> pares = new LinkedHashMap<>();
                if (tasaPrincipal != null && tasaPrincipal.signum() > 0) {
                    pares.put(CatalogoConfiguracionOperativa.TASA_DOLAR_PRINCIPAL_RESPALDO, tasaPrincipal.toPlainString());
                }
                pares.put(CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_SECUNDARIA);
                pares.put(CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA, fechaRef.toString());
                upsertParesKv(con, pares);
                con.commit();
                return com.restaurante.shared.dto.TasaSecundariaDto.estado(
                        tasaNueva, tasaPrincipal, tasaNueva, true, fechaRef.toString(), recalculados);
            } else {
                BigDecimal tasaPrincipal = sw.esModoT2() && sw.tasaPrincipalRespaldo() != null
                        ? sw.tasaPrincipalRespaldo()
                        : tasaActual;
                int recalculados = 0;
                if (tasaPrincipal != null && tasaPrincipal.signum() > 0
                        && (tasaActual == null || tasaActual.compareTo(tasaPrincipal) != 0)) {
                    RecalculoPedidosResultado rec = recalcularPedidosAbiertos(
                            con, tasaActual != null ? tasaActual : tasaPrincipal, tasaPrincipal, actorSeguro, null);
                    recalcularCatalogoPlatos(con, tasaPrincipal);
                    actualizarTasaEfectivaEnTablas(con, configActual.id(), tasaPrincipal);
                    recalculados = rec.pedidosAfectados().size();
                }
                upsertParesKv(con, Map.of(
                        CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL));
                eliminarClaveKv(con, CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA);
                con.commit();
                return com.restaurante.shared.dto.TasaSecundariaDto.estado(
                        sw.tasaSecundaria(), tasaPrincipal, tasaPrincipal, false, null, recalculados);
            }
        });
    }

    @Override
    public boolean revertirATasaPrincipalSiActiva(String actor, String motivo) {
        String actorSeguro = (actor == null || actor.isBlank()) ? "Sistema" : actor.trim();
        return ejecutarConReintentoDeadlock("Error revirtiendo tasa secundaria a principal", con -> {
            ConfigLock configActual = bloquearConfigCanonical(con);
            EstadoSwitchT2 sw = leerEstadoSwitchT2(con, true);
            if (!sw.esModoT2()) {
                con.commit();
                return false;
            }
            BigDecimal tasaPrincipal = sw.tasaPrincipalRespaldo();
            BigDecimal tasaActual = configActual.tasaAnterior();
            if (tasaPrincipal != null && tasaPrincipal.signum() > 0
                    && (tasaActual == null || tasaActual.compareTo(tasaPrincipal) != 0)) {
                recalcularPedidosAbiertos(
                        con, tasaActual != null ? tasaActual : tasaPrincipal, tasaPrincipal, actorSeguro, null);
                recalcularCatalogoPlatos(con, tasaPrincipal);
                actualizarTasaEfectivaEnTablas(con, configActual.id(), tasaPrincipal);
            }
            upsertParesKv(con, Map.of(
                    CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL));
            eliminarClaveKv(con, CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA);
            con.commit();
            LOGGER.info("Switch tasa revertido automáticamente a Tasa 1 ({}): {} -> {}", motivo, tasaActual, tasaPrincipal);
            return true;
        });
    }

    /**
     * Helper reutilizable dentro de una transacción JDBC ya abierta (ej. Cierre Z) para restaurar
     * Tasa 1 de forma atómica si Tasa 2 estaba activa.
     */
    public static boolean revertirSwitchTasa2EnConexion(Connection con, String actor) throws SQLException {
        EstadoSwitchT2 sw = leerEstadoSwitchT2(con, true);
        if (!sw.esModoT2()) {
            return false;
        }
        BigDecimal tasaPrincipal = sw.tasaPrincipalRespaldo();
        if (tasaPrincipal != null && tasaPrincipal.signum() > 0) {
            try (PreparedStatement ps = con.prepareStatement("UPDATE config SET tasa_dolar = ?")) {
                ps.setBigDecimal(1, tasaPrincipal);
                ps.executeUpdate();
            }
            upsertParesKv(con, Map.of(
                    CatalogoConfiguracionOperativa.TASA_DOLAR, tasaPrincipal.toPlainString(),
                    CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL));
        } else {
            upsertParesKv(con, Map.of(
                    CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL));
        }
        eliminarClaveKv(con, CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA);
        return true;
    }

    private void revertirSiT2ExpiradaFueraDeTx(java.time.LocalDate hoy) {
        try (Connection con = dataSource.getConnection()) {
            EstadoSwitchT2 sw = leerEstadoSwitchT2(con, false);
            if (sw.esModoT2() && !CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente(sw.fechaT2(), hoy)) {
                revertirATasaPrincipalSiActiva("Sistema", "cambio de día (" + sw.fechaT2() + " -> " + hoy + ")");
            }
        } catch (SQLException ex) {
            LOGGER.warn("No se pudo verificar expiración diaria de Tasa 2: {}", ex.getMessage());
        }
    }

    private static void actualizarTasaEfectivaEnTablas(Connection con, int idConfig, BigDecimal tasaNueva) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("UPDATE config SET tasa_dolar = ? WHERE id = ?")) {
            ps.setBigDecimal(1, tasaNueva);
            ps.setInt(2, idConfig);
            ps.executeUpdate();
        }
        upsertParesKv(con, Map.of(CatalogoConfiguracionOperativa.TASA_DOLAR, tasaNueva.toPlainString()));
    }

    private static void eliminarClaveKv(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM configuracion_sistema WHERE clave = ?")) {
            ps.setString(1, clave);
            ps.executeUpdate();
        }
    }

    private static EstadoSwitchT2 leerEstadoSwitchT2(Connection con, boolean bloquear) throws SQLException {
        BigDecimal tasaSec = null;
        BigDecimal tasaPrinc = null;
        String modo = CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL;
        String fecha = null;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clave, valor FROM configuracion_sistema WHERE clave IN (?, ?, ?, ?)"
                        + (bloquear ? " FOR UPDATE" : ""))) {
            ps.setString(1, CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA);
            ps.setString(2, CatalogoConfiguracionOperativa.TASA_DOLAR_PRINCIPAL_RESPALDO);
            ps.setString(3, CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO);
            ps.setString(4, CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String k = rs.getString("clave");
                    String v = rs.getString("valor");
                    if (CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA.equals(k)) {
                        tasaSec = parsearDecimalPositivo(v);
                    } else if (CatalogoConfiguracionOperativa.TASA_DOLAR_PRINCIPAL_RESPALDO.equals(k)) {
                        tasaPrinc = parsearDecimalPositivo(v);
                    } else if (CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO.equals(k) && v != null && !v.isBlank()) {
                        modo = v.trim();
                    } else if (CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA.equals(k) && v != null && !v.isBlank()) {
                        fecha = v.trim();
                    }
                }
            }
        }
        return new EstadoSwitchT2(tasaSec, tasaPrinc, modo, fecha);
    }

    private record EstadoSwitchT2(
            BigDecimal tasaSecundaria,
            BigDecimal tasaPrincipalRespaldo,
            String modoActivo,
            String fechaT2) {
        boolean esModoT2() {
            return CatalogoConfiguracionOperativa.MODO_TASA_SECUNDARIA.equalsIgnoreCase(modoActivo);
        }

        boolean esT2VigenteEn(java.time.LocalDate hoy) {
            return esModoT2()
                    && tasaSecundaria != null
                    && tasaSecundaria.signum() > 0
                    && CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente(fechaT2, hoy);
        }
    }

    private record ConfigLock(int id, BigDecimal tasaConfig, BigDecimal tasaKv, BigDecimal tasaAnterior) {
        boolean sinVariacion(BigDecimal tasaNueva) {
            return tasaConfig.compareTo(tasaNueva) == 0
                    && (tasaKv == null || tasaKv.compareTo(tasaNueva) == 0);
        }
    }

    private record RecalculoPedidosResultado(
            List<Integer> pedidosAfectados,
            BigDecimal totalAnteriorVes,
            BigDecimal totalNuevoVes) {
    }
}
