package com.restaurante.backend.catalogo;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;
import com.restaurante.backend.configuracion.TasaDolarVigente;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.finanzas.LineaPedidoCalculo;
import com.restaurante.shared.finanzas.ResultadoContraparteCatalogo;
import com.restaurante.shared.variantes.ValidadorVariantesPlato;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Implementación JDBC transaccional del catálogo del restaurante en el backend HTTP.
 * Preserva el orden canónico de bloqueo ({@code config -> configuracion_sistema -> pedidos -> detalle_pedidos -> platos})
 * y migra {@code plato_categoria}/{@code plato_favorito} atómicamente al renombrar platos.
 */
public final class RepositorioCatalogoJdbc implements RepositorioCatalogoBackend {

    private static final Logger LOGGER = LoggerFactory.getLogger(RepositorioCatalogoJdbc.class);
    private static final int MAX_INTENTOS_DEADLOCK = 3;

    private static final String SQL_PLATOS_SELECT_ENRIQUECIDO = """
            SELECT p.id, p.nombre, p.precio, p.fecha, p.aplica_iva,
                   p.moneda_base, p.precio_usd, p.precio_ves, p.precio_clasificado,
                   p.precio_incluye_iva, p.activo, p.desactivado_en,
                   p.controla_stock, p.stock_actual, p.stock_minimo, p.enviar_cocina,
                   COALESCE(c.va_a_cocina, 1) AS categoria_va_a_cocina,
                   COALESCE(pc.id_categoria, 0) AS id_categoria,
                   c.nombre AS categoria_nombre, c.color AS categoria_color,
                   CASE WHEN pf.nombre_clave IS NULL THEN 0 ELSE 1 END AS favorito,
                   r.total AS rango_total
            FROM platos p
            LEFT JOIN plato_categoria pc ON pc.nombre_clave = p.nombre_clave
            LEFT JOIN categorias c ON c.id = pc.id_categoria
            LEFT JOIN plato_favorito pf ON pf.nombre_clave = p.nombre_clave
            LEFT JOIN (
                SELECT d.nombre_clave, SUM(d.cantidad) AS total
                FROM detalle_pedidos d
                JOIN pedidos o ON d.id_pedido = o.id
                WHERE o.estado = 'FINALIZADO'
                  AND o.fecha >= CURDATE() - INTERVAL 7 DAY
                  AND o.fecha < CURDATE()
                GROUP BY d.nombre_clave
                ORDER BY total DESC
                LIMIT 10
            ) r ON r.nombre_clave = p.nombre_clave
            """;

    private static final String SQL_CATEGORIAS_SELECT = """
            SELECT c.id, c.nombre, c.color, c.orden, c.activo, c.va_a_cocina, COUNT(pc.nombre_clave) AS platos_asociados
            FROM categorias c
            LEFT JOIN plato_categoria pc ON pc.id_categoria = c.id
            """;

    private final DataSource dataSource;

    @FunctionalInterface
    private interface SqlTransaccion<T> {
        T ejecutar(Connection con) throws SQLException;
    }

    private record DetalleBloqueado(
            int id,
            Integer idPlato,
            String nombre,
            BigDecimal precio,
            int cantidad,
            Boolean aplicaIva,
            String monedaBase,
            Boolean precioIncluyeIva,
            BigDecimal ivaPorcentaje,
            boolean precioCongelado
    ) {
    }

    private record PedidoBloqueado(
            int id,
            BigDecimal tasaCambio,
            BigDecimal ivaPorcentaje,
            BigDecimal totalBsAnterior,
            List<DetalleBloqueado> detalles
    ) {
    }

    public RepositorioCatalogoJdbc(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
    }

    @Override
    public List<SalaDto> listarSalas() {
        String sql = "SELECT id, nombre, mesas, COALESCE(tipo, 'SALON') AS tipo FROM salas ORDER BY id ASC";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<SalaDto> salas = new ArrayList<>();
            while (rs.next()) {
                salas.add(mapearSala(rs));
            }
            return List.copyOf(salas);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando salas", ex);
        }
    }

    @Override
    public SalaDto registrarSala(SolicitudGuardarSalaDto solicitud) {
        String sql = "INSERT INTO salas (nombre, mesas, tipo) VALUES (?, ?, ?)";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, solicitud.nombre());
            ps.setInt(2, solicitud.mesas());
            ps.setString(3, solicitud.tipo());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new IllegalStateException("MySQL no devolvió ID al registrar la sala");
                }
                return new SalaDto(keys.getInt(1), solicitud.nombre(), solicitud.mesas(), solicitud.tipo());
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error registrando sala", ex);
        }
    }

    @Override
    public SalaDto modificarSala(int id, SolicitudGuardarSalaDto solicitud) {
        return ejecutarTxConReintentoDeadlock("Error modificando sala #" + id, con -> {
            int maxMesaOcupada = 0;
            String sqlPend = """
                    SELECT id, num_mesa
                    FROM pedidos
                    WHERE id_sala = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL
                    ORDER BY id ASC
                    FOR UPDATE
                    """;
            try (PreparedStatement psPend = con.prepareStatement(sqlPend)) {
                psPend.setInt(1, id);
                try (ResultSet rs = psPend.executeQuery()) {
                    while (rs.next()) {
                        maxMesaOcupada = Math.max(maxMesaOcupada, rs.getInt("num_mesa"));
                    }
                }
            }
            maxMesaOcupada = Math.max(maxMesaOcupada,
                    com.restaurante.backend.pedidos.MesasUnidasBackendJdbc.maxMesaUnidaActivaEnSala(con, id));
            try (PreparedStatement psLock = con.prepareStatement("SELECT id FROM salas WHERE id = ? FOR UPDATE")) {
                psLock.setInt(1, id);
                try (ResultSet rs = psLock.executeQuery()) {
                    if (!rs.next()) {
                        throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala no encontrada: #" + id);
                    }
                }
            }
            if (maxMesaOcupada > solicitud.mesas()) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "No se puede reducir la cantidad de mesas a " + solicitud.mesas()
                                + " porque existe un pedido pendiente en la mesa #" + maxMesaOcupada + ".");
            }
            String sql = "UPDATE salas SET nombre = ?, mesas = ?, tipo = ? WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, solicitud.nombre());
                ps.setInt(2, solicitud.mesas());
                ps.setString(3, solicitud.tipo());
                ps.setInt(4, id);
                ps.executeUpdate();
            }
            return new SalaDto(id, solicitud.nombre(), solicitud.mesas(), solicitud.tipo());
        });
    }

    @Override
    public void eliminarSala(int id) {
        String sql = "DELETE FROM salas WHERE id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() == 0) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala no encontrada: #" + id);
            }
        } catch (SQLException ex) {
            if (ErroresJdbcBackend.esReferenciaExtranjeraEnUso(ex)) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "No se puede eliminar la sala porque tiene pedidos registrados.");
            }
            throw ErroresJdbcBackend.traducirErrorSql("Error eliminando sala #" + id, ex);
        }
    }

    @Override
    public List<MesaDto> listarMesas(Integer idSala) {
        String sqlSalas = "SELECT id, nombre, mesas, COALESCE(tipo, 'SALON') AS tipo FROM salas ORDER BY id ASC";
        try (Connection con = dataSource.getConnection()) {
            List<SalaDto> todas = new ArrayList<>();
            try (PreparedStatement ps = con.prepareStatement(sqlSalas);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    todas.add(mapearSala(rs));
                }
            }
            List<SalaDto> objetivo;
            if (idSala != null) {
                objetivo = todas.stream().filter(s -> s.id() == idSala).toList();
                if (objetivo.isEmpty()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala no encontrada: #" + idSala);
                }
            } else {
                objetivo = todas;
            }
            Map<Integer, String> prefijos = ReglasCatalogo.generarPrefijosSalas(todas);

            Map<Integer, Map<Integer, Object[]>> ocupadas = new LinkedHashMap<>();
            StringBuilder sqlPend = new StringBuilder(
                    "SELECT id, id_sala, num_mesa, mesonero_nombre, fecha FROM pedidos WHERE estado = 'PENDIENTE' AND cerrada_en IS NULL");
            if (idSala != null) {
                sqlPend.append(" AND id_sala = ?");
            }
            try (PreparedStatement ps = con.prepareStatement(sqlPend.toString())) {
                if (idSala != null) {
                    ps.setInt(1, idSala);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int sId = rs.getInt("id_sala");
                        int nMesa = rs.getInt("num_mesa");
                        Timestamp tsFecha = rs.getTimestamp("fecha");
                        ocupadas.computeIfAbsent(sId, k -> new LinkedHashMap<>())
                                .put(nMesa, new Object[]{rs.getInt("id"), rs.getString("mesonero_nombre"), tsFecha});
                    }
                }
            }

            Map<Integer, Map<Integer, com.restaurante.shared.dto.MesaUnidaDto>> unidasTodas =
                    com.restaurante.backend.pedidos.MesasUnidasBackendJdbc.consultarActivas(con, null);
            Map<Integer, Map<Integer, com.restaurante.shared.catalogo.MetadatosMesaCodec.DatosPorLimpiar>> porLimpiarTodas =
                    com.restaurante.backend.pedidos.MetadatosMesaBackendJdbc.consultarPorLimpiar(con, idSala);
            Map<Integer, Long> preFacturasActivas =
                    com.restaurante.backend.pedidos.MetadatosMesaBackendJdbc.consultarPreFacturasActivas(con);
            Map<Integer, String> aliasActivos =
                    com.restaurante.backend.pedidos.MetadatosMesaBackendJdbc.consultarAliasActivos(con);
            int umbralEsperaMin = com.restaurante.backend.pedidos.MetadatosMesaBackendJdbc.leerUmbralEsperaMin(con);
            int umbralCuentaMin = com.restaurante.backend.pedidos.MetadatosMesaBackendJdbc.leerUmbralCuentaMin(con);
            long ahoraMs = System.currentTimeMillis();
            Map<Integer, List<String>> anexasPorPedido = new LinkedHashMap<>();
            for (var entrySala : unidasTodas.entrySet()) {
                String prefSec = prefijos.getOrDefault(entrySala.getKey(), "S" + entrySala.getKey());
                for (var u : entrySala.getValue().values()) {
                    anexasPorPedido.computeIfAbsent(u.idPedidoPrincipal(), k -> new ArrayList<>())
                            .add(ReglasCatalogo.formatearCodigoMesa(prefSec, u.numMesaSecundaria()));
                }
            }

            List<MesaDto> mesas = new ArrayList<>();
            for (SalaDto sala : objetivo) {
                boolean esBarra = ReglasCatalogo.TIPO_SALA_BARRA.equalsIgnoreCase(sala.tipo());
                String prefijo = prefijos.getOrDefault(sala.id(), ReglasCatalogo.sugerirPrefijoSala(sala.nombre(), esBarra));
                Map<Integer, Object[]> ocupadasSala = ocupadas.getOrDefault(sala.id(), Map.of());
                Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> unidasSala = unidasTodas.getOrDefault(sala.id(), Map.of());
                Map<Integer, com.restaurante.shared.catalogo.MetadatosMesaCodec.DatosPorLimpiar> limpiarSala =
                        porLimpiarTodas.getOrDefault(sala.id(), Map.of());
                for (int num = 1; num <= sala.mesas(); num++) {
                    Object[] info = ocupadasSala.get(num);
                    com.restaurante.shared.dto.MesaUnidaDto vinculo = (info == null) ? unidasSala.get(num) : null;
                    boolean ocupada = info != null || vinculo != null;
                    boolean porLimpiar = !ocupada && limpiarSala.containsKey(num);
                    Integer idPed = info != null ? (Integer) info[0] : null;
                    String mesonero = info != null ? (String) info[1] : null;
                    Timestamp tsApertura = info != null ? (Timestamp) info[2] : null;
                    List<String> anexas = idPed != null ? anexasPorPedido.getOrDefault(idPed, List.of()) : List.of();
                    Integer minutosActiva = null;
                    Integer minutosPreFactura = null;
                    com.restaurante.shared.catalogo.AlertaRotacionMesa alerta =
                            com.restaurante.shared.catalogo.AlertaRotacionMesa.NONE;
                    if (idPed != null) {
                        long minAct = tsApertura != null
                                ? Math.max(0L, (ahoraMs - tsApertura.getTime()) / 60_000L)
                                : 0L;
                        minutosActiva = (int) Math.min(Integer.MAX_VALUE, minAct);
                        Long tsPre = preFacturasActivas.get(idPed);
                        Long minPreLong = null;
                        if (tsPre != null) {
                            minPreLong = Math.max(0L, (ahoraMs - tsPre) / 60_000L);
                            minutosPreFactura = (int) Math.min(Integer.MAX_VALUE, minPreLong);
                        }
                        alerta = com.restaurante.shared.catalogo.MetadatosMesaCodec.evaluarAlertaRotacion(
                                minAct, minPreLong, umbralEsperaMin, umbralCuentaMin);
                    }
                    mesas.add(new MesaDto(
                            sala.id(),
                            sala.nombre(),
                            prefijo,
                            num,
                            ReglasCatalogo.formatearCodigoMesa(prefijo, num),
                            sala.tipo(),
                            esBarra,
                            ocupada,
                            idPed,
                            mesonero,
                            vinculo != null ? vinculo.idPedidoPrincipal() : null,
                            vinculo != null ? vinculo.idSalaPrincipal() : null,
                            vinculo != null ? vinculo.numMesaPrincipal() : null,
                            porLimpiar,
                            idPed != null ? aliasActivos.getOrDefault(idPed, "") : "",
                            anexas,
                            minutosActiva,
                            minutosPreFactura,
                            alerta
                    ));
                }
            }
            return List.copyOf(mesas);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando mesas", ex);
        }
    }

    @Override
    public List<CategoriaDto> listarCategorias(boolean incluirInactivas) {
        String filtro = incluirInactivas ? "" : "WHERE c.activo = 1\n";
        String sql = SQL_CATEGORIAS_SELECT + filtro
                + "GROUP BY c.id, c.nombre, c.color, c.orden, c.activo\n"
                + "ORDER BY c.orden ASC, c.nombre ASC";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<CategoriaDto> salida = new ArrayList<>();
            while (rs.next()) {
                salida.add(mapearCategoria(rs));
            }
            return List.copyOf(salida);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando categorías", ex);
        }
    }

    @Override
    public Optional<CategoriaDto> buscarCategoria(int id) {
        String sql = SQL_CATEGORIAS_SELECT
                + "WHERE c.id = ?\n"
                + "GROUP BY c.id, c.nombre, c.color, c.orden, c.activo";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearCategoria(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error buscando categoría #" + id, ex);
        }
    }

    @Override
    public Optional<CategoriaDto> buscarCategoriaPorNombre(String nombre) {
        String sql = SQL_CATEGORIAS_SELECT
                + "WHERE LOWER(TRIM(c.nombre)) = LOWER(TRIM(?))\n"
                + "GROUP BY c.id, c.nombre, c.color, c.orden, c.activo LIMIT 1";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearCategoria(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error buscando categoría por nombre", ex);
        }
    }

    @Override
    public CategoriaDto obtenerCategoriaGeneral() {
        return ejecutarTxConReintentoDeadlock("Error asegurando categoría General", con -> {
            Optional<CategoriaDto> existente = buscarCategoriaPorNombreTx(con, ReglasCatalogo.NOMBRE_CATEGORIA_GENERAL);
            if (existente.isPresent()) {
                CategoriaDto cat = existente.get();
                if (!cat.activo()) {
                    try (PreparedStatement ps = con.prepareStatement("UPDATE categorias SET activo = 1 WHERE id = ?")) {
                        ps.setInt(1, cat.id());
                        ps.executeUpdate();
                    }
                    return buscarCategoriaTx(con, cat.id()).orElseThrow();
                }
                return cat;
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT IGNORE INTO categorias (nombre, color, orden, activo) VALUES (?, ?, 0, 1)")) {
                ps.setString(1, ReglasCatalogo.NOMBRE_CATEGORIA_GENERAL);
                ps.setString(2, ReglasCatalogo.COLOR_CATEGORIA_GENERAL);
                ps.executeUpdate();
            }
            return buscarCategoriaPorNombreTx(con, ReglasCatalogo.NOMBRE_CATEGORIA_GENERAL)
                    .orElseThrow(() -> new IllegalStateException("No se pudo asegurar la categoría 'General'"));
        });
    }

    @Override
    public CategoriaDto registrarCategoria(SolicitudGuardarCategoriaDto solicitud) {
        return ejecutarTxConReintentoDeadlock("Error registrando categoría", con -> {
            verificarColorUnicoTx(con, solicitud.color(), -1);
            String sql = "INSERT INTO categorias (nombre, color, orden, activo, va_a_cocina) VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, solicitud.nombre());
                ps.setString(2, solicitud.color());
                ps.setInt(3, solicitud.orden());
                ps.setInt(4, solicitud.activo() ? 1 : 0);
                ps.setInt(5, Boolean.TRUE.equals(solicitud.vaACocina()) ? 1 : 0);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new IllegalStateException("MySQL no devolvió ID al crear la categoría");
                    }
                    int idGenerado = keys.getInt(1);
                    return buscarCategoriaTx(con, idGenerado)
                            .orElse(new CategoriaDto(idGenerado, solicitud.nombre(), solicitud.color(),
                                    solicitud.orden(), solicitud.activo(), 0, solicitud.vaACocina()));
                }
            } catch (SQLException ex) {
                if (ErroresJdbcBackend.esDuplicadoUnique(ex)) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "Ya existe una categoría con el nombre '" + solicitud.nombre() + "'.");
                }
                throw ex;
            }
        });
    }

    @Override
    public CategoriaDto modificarCategoria(int id, SolicitudGuardarCategoriaDto solicitud) {
        return ejecutarTxConReintentoDeadlock("Error modificando categoría #" + id, con -> {
            CategoriaDto actual = bloquearYLeerCategoriaTx(con, id)
                    .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Categoría no encontrada: #" + id));
            if (ReglasCatalogo.esCategoriaGeneral(actual.nombre())) {
                if (!ReglasCatalogo.esCategoriaGeneral(solicitud.nombre())) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La categoría 'General' es la categoría canónica del sistema y no se puede renombrar.");
                }
                if (!solicitud.activo()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La categoría 'General' es obligatoria y no se puede desactivar.");
                }
            }
            verificarColorUnicoTx(con, solicitud.color(), id);
            String sql = "UPDATE categorias SET nombre = ?, color = ?, orden = ?, activo = ?, va_a_cocina = ? WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, solicitud.nombre());
                ps.setString(2, solicitud.color());
                ps.setInt(3, solicitud.orden());
                ps.setInt(4, solicitud.activo() ? 1 : 0);
                ps.setInt(5, Boolean.TRUE.equals(solicitud.vaACocina()) ? 1 : 0);
                ps.setInt(6, id);
                ps.executeUpdate();
            } catch (SQLException ex) {
                if (ErroresJdbcBackend.esDuplicadoUnique(ex)) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "Ya existe una categoría con el nombre '" + solicitud.nombre() + "'.");
                }
                throw ex;
            }
            return buscarCategoriaTx(con, id).orElseThrow();
        });
    }

    @Override
    public void eliminarCategoria(int id) {
        ejecutarTxConReintentoDeadlock("Error eliminando categoría #" + id, con -> {
            CategoriaDto actual = bloquearYLeerCategoriaTx(con, id)
                    .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Categoría no encontrada: #" + id));
            if (ReglasCatalogo.esCategoriaGeneral(actual.nombre())) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "La categoría 'General' no se puede eliminar ni dar de baja.");
            }
            if (actual.platosAsociados() > 0) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "No se puede eliminar una categoría que ya tiene platos asignados. Reasigna los platos primero.");
            }
            try (PreparedStatement ps = con.prepareStatement("UPDATE categorias SET activo = 0 WHERE id = ?")) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public boolean cambiarEstadoCategoria(int id, boolean activo) {
        return ejecutarTxConReintentoDeadlock("Error cambiando estado de categoría #" + id, con -> {
            CategoriaDto actual = bloquearYLeerCategoriaTx(con, id)
                    .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Categoría no encontrada: #" + id));
            if (!activo && ReglasCatalogo.esCategoriaGeneral(actual.nombre())) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "La categoría 'General' no se puede desactivar.");
            }
            try (PreparedStatement ps = con.prepareStatement("UPDATE categorias SET activo = ? WHERE id = ?")) {
                ps.setInt(1, activo ? 1 : 0);
                ps.setInt(2, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    @Override
    public boolean desactivarCategoriaConReasignacion(int idOrigen, int idDestino) {
        return ejecutarTxConReintentoDeadlock("Error reasignando categoría #" + idOrigen, con -> {
            int menor = Math.min(idOrigen, idDestino);
            int mayor = Math.max(idOrigen, idDestino);
            bloquearYLeerCategoriaTx(con, menor);
            bloquearYLeerCategoriaTx(con, mayor);

            CategoriaDto origen = buscarCategoriaTx(con, idOrigen)
                    .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Categoría origen no encontrada: #" + idOrigen));
            if (ReglasCatalogo.esCategoriaGeneral(origen.nombre())) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "La categoría 'General' es canónica y no se puede dar de baja.");
            }
            CategoriaDto destino = buscarCategoriaTx(con, idDestino)
                    .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Categoría destino no encontrada: #" + idDestino));
            if (!destino.activo()) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La categoría destino debe existir y estar activa.");
            }
            try (PreparedStatement psRe = con.prepareStatement(
                    "UPDATE plato_categoria SET id_categoria = ? WHERE id_categoria = ?")) {
                psRe.setInt(1, idDestino);
                psRe.setInt(2, idOrigen);
                psRe.executeUpdate();
            }
            try (PreparedStatement psBaja = con.prepareStatement("UPDATE categorias SET activo = 0 WHERE id = ?")) {
                psBaja.setInt(1, idOrigen);
                psBaja.executeUpdate();
            }
            return true;
        });
    }

    @Override
    public boolean asignarCategoriaPlato(String nombrePlato, Integer idCategoria) {
        if (idCategoria == null || idCategoria <= 0) {
            try (Connection con = dataSource.getConnection();
                 PreparedStatement ps = con.prepareStatement("DELETE FROM plato_categoria WHERE nombre_clave = ?")) {
                ps.setString(1, ReglasCatalogo.clavePlato(nombrePlato));
                ps.executeUpdate();
                return true;
            } catch (SQLException ex) {
                throw ErroresJdbcBackend.traducirErrorSql("Error quitando categoría del plato", ex);
            }
        }
        return ejecutarTxConReintentoDeadlock("Error asignando categoría al plato", con -> {
            String clave = ReglasCatalogo.clavePlato(nombrePlato);
            exigirPlatoRegistradoTx(con, clave);
            CategoriaDto cat = bloquearYLeerCategoriaTx(con, idCategoria)
                    .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Categoría no encontrada: #" + idCategoria));
            if (!cat.activo()) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "No se puede asignar una categoría inactiva.");
            }
            String sql = """
                    INSERT INTO plato_categoria (nombre_clave, id_categoria)
                    VALUES (?, ?)
                    ON DUPLICATE KEY UPDATE id_categoria = VALUES(id_categoria)
                    """;
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, clave);
                ps.setInt(2, idCategoria);
                return ps.executeUpdate() > 0;
            }
        });
    }

    @Override
    public List<PlatoDto> listarPlatos(String nombre, String fecha, boolean soloVenta) {
        boolean filtrarNombre = nombre != null && !nombre.trim().isEmpty();
        StringBuilder sql = new StringBuilder(SQL_PLATOS_SELECT_ENRIQUECIDO)
                .append("WHERE p.activo = 1\n");
        if (soloVenta) {
            sql.append("  AND p.precio_clasificado = 1\n");
        }
        if (filtrarNombre) {
            sql.append("  AND (p.nombre LIKE ? ESCAPE '!' OR c.nombre LIKE ? ESCAPE '!')\n");
        }
        sql.append("ORDER BY favorito DESC, COALESCE(r.total, 0) DESC, c.nombre IS NULL ASC, c.nombre ASC, p.nombre ASC");

        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {
            if (filtrarNombre) {
                String filtro = "%" + CatalogoConfiguracionOperativa.escaparLikeSql(nombre.trim()) + "%";
                ps.setString(1, filtro);
                ps.setString(2, filtro);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<PlatoDto> platos = new ArrayList<>();
                while (rs.next()) {
                    PlatoDto plato = mapearPlato(rs);
                    if (!soloVenta || esAptoParaVenta(plato)) {
                        platos.add(plato);
                    }
                }
                return List.copyOf(platos);
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando platos", ex);
        }
    }

    @Override
    public List<PlatoDto> listarPlatosInactivos() {
        String sql = SQL_PLATOS_SELECT_ENRIQUECIDO
                + "WHERE p.activo = 0\n"
                + "ORDER BY p.desactivado_en DESC, p.nombre ASC";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<PlatoDto> salida = new ArrayList<>();
            while (rs.next()) {
                salida.add(mapearPlato(rs));
            }
            return List.copyOf(salida);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando platos inactivos", ex);
        }
    }

    @Override
    public Optional<PlatoDto> buscarPlatoActivoPorNombre(String nombre) {
        String sql = SQL_PLATOS_SELECT_ENRIQUECIDO
                + "WHERE p.activo = 1 AND p.nombre_clave = ?\n"
                + "ORDER BY p.id DESC LIMIT 1";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ReglasCatalogo.clavePlato(nombre));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearPlato(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error buscando plato por nombre", ex);
        }
    }

    @Override
    public PlatoDto registrarPlato(SolicitudGuardarPlatoDto solicitud) {
        return ejecutarTxConReintentoDeadlock("Error registrando plato", con -> {
            BigDecimal tasaVigente = leerTasaVigenteTx(con, true);
            verificarNombrePlatoActivoUnicoTx(con, solicitud.nombre(), -1);
            ResultadoContraparteCatalogo precios = calcularPreciosConTasa(solicitud, tasaVigente);

            String sql = """
                    INSERT INTO platos (
                        nombre, precio, fecha, aplica_iva, moneda_base,
                        precio_usd, precio_ves, precio_clasificado, precio_incluye_iva,
                        controla_stock, stock_actual, stock_minimo, enviar_cocina
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?)
                    """;
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, solicitud.nombre());
                ps.setBigDecimal(2, precios.precioReferencia());
                ps.setString(3, solicitud.fecha());
                ps.setInt(4, solicitud.aplicaIva() ? 1 : 0);
                ps.setString(5, solicitud.monedaBase());
                ps.setBigDecimal(6, precios.precioUsd());
                ps.setBigDecimal(7, precios.precioVes());
                ps.setInt(8, Boolean.TRUE.equals(solicitud.precioIncluyeIva()) ? 1 : 0);
                ps.setInt(9, solicitud.controlaStock() ? 1 : 0);
                ps.setInt(10, solicitud.controlaStock() ? solicitud.stockActual() : 0);
                ps.setInt(11, solicitud.controlaStock() ? solicitud.stockMinimo() : 0);
                if (solicitud.enviarCocina() == null) {
                    ps.setNull(12, java.sql.Types.TINYINT);
                } else {
                    ps.setInt(12, solicitud.enviarCocina() ? 1 : 0);
                }
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new IllegalStateException("MySQL no devolvió ID al registrar el plato");
                    }
                    int id = keys.getInt(1);
                    return buscarPlatoPorIdTx(con, id).orElseThrow();
                }
            }
        });
    }

    @Override
    public PlatoDto modificarPlato(int id, SolicitudGuardarPlatoDto solicitud) {
        return ejecutarTxConReintentoDeadlock("Error modificando plato #" + id, con -> {
            BigDecimal tasaVigente = leerTasaVigenteTx(con, true);
            String claveAnterior = bloquearPlatoYValidarUnicidadTx(con, id, solicitud.nombre());
            ResultadoContraparteCatalogo precios = calcularPreciosConTasa(solicitud, tasaVigente);
            actualizarFilaPlatoTx(con, id, solicitud, precios);
            String claveNueva = leerClavePlatoTx(con, id);
            migrarClaveIdentidadTx(con, claveAnterior, claveNueva);
            return buscarPlatoPorIdTx(con, id).orElseThrow();
        });
    }

    @Override
    public ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
            int id,
            SolicitudGuardarPlatoDto solicitud,
            String actor
    ) {
        String claveBase = solicitud.idempotencyKey() != null
                ? claveIdempotenciaCatalogo(solicitud.idempotencyKey())
                : null;
        try {
            return ejecutarTxConReintentoDeadlock("Error propagando cambio de precio de plato #" + id,
                    con -> ejecutarModificacionYRecalculoTx(con, id, solicitud, actor, claveBase));
        } catch (ExcepcionApi ex) {
            throw ex;
        } catch (RuntimeException ex) {
            if (claveBase != null && ex.getCause() instanceof SQLException sqlEx
                    && ErroresJdbcBackend.esDuplicadoUnique(sqlEx)) {
                ResultadoActualizacionPreciosPlatoDto previo = ejecutarTxConReintentoDeadlock(
                        "Error verificando idempotencia concurrente de plato #" + id,
                        con -> buscarPorIdempotencia(con, id, solicitud, claveBase));
                if (previo != null) {
                    return previo;
                }
            }
            throw ex;
        }
    }

    private ResultadoActualizacionPreciosPlatoDto ejecutarModificacionYRecalculoTx(
            Connection con,
            int id,
            SolicitudGuardarPlatoDto solicitud,
            String actor,
            String claveBase
    ) throws SQLException {
        if (claveBase != null) {
            ResultadoActualizacionPreciosPlatoDto previo = buscarPorIdempotencia(con, id, solicitud, claveBase);
            if (previo != null) {
                return previo;
            }
        }

        // Orden canónico global: config -> configuracion_sistema -> pedidos -> detalle_pedidos -> platos
        BigDecimal tasaVigente = leerTasaVigenteTx(con, true);
        List<PedidoBloqueado> pedidos = bloquearPedidosYDetallesAfectadosTx(con, id);

        String claveAnterior = null;
        BigDecimal precioUsdAnt;
        BigDecimal precioVesAnt;
        try (PreparedStatement psLock = con.prepareStatement(
                "SELECT activo, nombre_clave, precio_usd, precio_ves FROM platos WHERE id = ? FOR UPDATE")) {
            psLock.setInt(1, id);
            try (ResultSet rs = psLock.executeQuery()) {
                if (!rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "El producto no existe en el catálogo: #" + id);
                }
                if (rs.getInt("activo") == 0) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "No se puede modificar un plato desactivado. Reactívelo primero.");
                }
                claveAnterior = rs.getString("nombre_clave");
                precioUsdAnt = rs.getBigDecimal("precio_usd");
                precioVesAnt = rs.getBigDecimal("precio_ves");
            }
        }
        verificarNombrePlatoActivoUnicoTx(con, solicitud.nombre(), id);

        ResultadoContraparteCatalogo precios = calcularPreciosConTasa(solicitud, tasaVigente);
        actualizarFilaPlatoTx(con, id, solicitud, precios);
        String claveNueva = leerClavePlatoTx(con, id);
        migrarClaveIdentidadTx(con, claveAnterior, claveNueva);

        int lineasNoEnlazadas = contarLineasNoEnlazadasTx(con, solicitud.nombre());
        BigDecimal nuevoPrecioLinea = precios.precioReferencia();
        BigDecimal totalAnteriorGlobal = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal totalNuevoGlobal = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        List<Integer> pedidosAfectadosIds = new ArrayList<>();

        String sqlUpDet = """
                UPDATE detalle_pedidos
                SET nombre = ?, precio = ?, moneda_base = ?, aplica_iva = ?, precio_incluye_iva = ?, iva_porcentaje = ?
                WHERE id = ?
                """;
        String sqlUpCab = """
                UPDATE pedidos
                SET subtotal = ?, iva_porcentaje = ?, iva_monto = ?, total = ?,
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

        try (PreparedStatement psUpDet = con.prepareStatement(sqlUpDet);
             PreparedStatement psUpCab = con.prepareStatement(sqlUpCab);
             PreparedStatement psAudit = con.prepareStatement(sqlAudit)) {

            for (PedidoBloqueado ped : pedidos) {
                if (ped.tasaCambio() == null || ped.tasaCambio().signum() <= 0) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "El pedido #" + ped.id() + " no tiene una tasa de cambio válida registrada.");
                }
                if (ped.ivaPorcentaje() == null || ped.ivaPorcentaje().signum() < 0) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "El pedido #" + ped.id() + " no tiene un porcentaje de IVA válido registrado.");
                }
                pedidosAfectadosIds.add(ped.id());
                if (ped.totalBsAnterior() != null) {
                    totalAnteriorGlobal = totalAnteriorGlobal.add(ped.totalBsAnterior());
                }

                List<LineaPedidoCalculo> lineasCalculo = new ArrayList<>();
                for (DetalleBloqueado det : ped.detalles()) {
                    if (det.idPlato() != null && det.idPlato() == id && !det.precioCongelado()) {
                        BigDecimal ivaLinea = solicitud.aplicaIva() ? ped.ivaPorcentaje() : BigDecimal.ZERO.setScale(2);
                        psUpDet.setString(1, solicitud.nombre());
                        psUpDet.setBigDecimal(2, nuevoPrecioLinea);
                        psUpDet.setString(3, solicitud.monedaBase());
                        psUpDet.setInt(4, solicitud.aplicaIva() ? 1 : 0);
                        psUpDet.setInt(5, Boolean.TRUE.equals(solicitud.precioIncluyeIva()) ? 1 : 0);
                        psUpDet.setBigDecimal(6, ivaLinea);
                        psUpDet.setInt(7, det.id());
                        psUpDet.executeUpdate();
                        lineasCalculo.add(new LineaPedidoCalculo(
                                nuevoPrecioLinea,
                                det.cantidad(),
                                solicitud.monedaBase(),
                                solicitud.aplicaIva(),
                                solicitud.precioIncluyeIva(),
                                ivaLinea
                        ));
                    } else {
                        lineasCalculo.add(prepararOtraLineaPedidoTx(con, ped, det, actor));
                    }
                }

                CalculadoraMonetariaPedido.CalculoPedido calc;
                try {
                    calc = CalculadoraMonetariaPedido.calcularPedido(lineasCalculo, ped.tasaCambio());
                } catch (ExcepcionApi ex) {
                    if (ex.getCodigo() == CodigoErrorApi.VALIDACION) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "El pedido #" + ped.id() + " contiene datos monetarios o fiscales inconsistentes: "
                                        + ex.getMessage(), ex.getDetalles(), ex);
                    }
                    throw ex;
                }
                totalNuevoGlobal = totalNuevoGlobal.add(calc.totalVes());

                psUpCab.setBigDecimal(1, calc.subtotalUsd());
                psUpCab.setBigDecimal(2, ped.ivaPorcentaje());
                psUpCab.setBigDecimal(3, calc.ivaUsd());
                psUpCab.setBigDecimal(4, calc.totalUsd());
                psUpCab.setBigDecimal(5, calc.subtotalVes());
                psUpCab.setBigDecimal(6, calc.ivaVes());
                psUpCab.setBigDecimal(7, calc.totalVes());
                psUpCab.setInt(8, ped.id());
                if (psUpCab.executeUpdate() != 1) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "El pedido #" + ped.id() + " cambió de estado concurrentemente.");
                }

                String keyDet = claveBase == null
                        ? null
                        : (pedidos.size() == 1 ? claveBase : claveBase + "-ped-" + ped.id());
                String motivoAudit = construirMotivoAuditoria(solicitud, lineasNoEnlazadas,
                        "Propagación de catálogo a pedido #" + ped.id());
                insertarAuditCambioCatalogo(psAudit, id, ped.id(), solicitud.monedaBase(),
                        precioUsdAnt, precios.precioUsd(), precioVesAnt, precios.precioVes(),
                        ped.tasaCambio(), ped.tasaCambio(), ped.totalBsAnterior(), calc.totalVes(),
                        actor, motivoAudit, keyDet);
            }

            if (pedidos.isEmpty()) {
                String motivoAudit = construirMotivoAuditoria(solicitud, lineasNoEnlazadas,
                        "Modificación de producto en catálogo");
                insertarAuditCambioCatalogo(psAudit, id, null, solicitud.monedaBase(),
                        precioUsdAnt, precios.precioUsd(), precioVesAnt, precios.precioVes(),
                        null, null, BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                        actor, motivoAudit, claveBase);
            }
        }

        PlatoDto productoActualizado = buscarPlatoPorIdTx(con, id).orElseThrow();
        return new ResultadoActualizacionPreciosPlatoDto(
                productoActualizado,
                pedidosAfectadosIds.size(),
                totalAnteriorGlobal,
                totalNuevoGlobal,
                pedidosAfectadosIds,
                lineasNoEnlazadas,
                false
        );
    }

    @Override
    public boolean desactivarPlato(int id) {
        String sql = "UPDATE platos SET activo = 0, desactivado_en = NOW() WHERE id = ?";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error desactivando plato #" + id, ex);
        }
    }

    @Override
    public boolean reactivarPlato(int id) {
        return ejecutarTxConReintentoDeadlock("Error reactivando plato #" + id, con -> {
            String nombre;
            try (PreparedStatement ps = con.prepareStatement("SELECT nombre FROM platos WHERE id = ? FOR UPDATE")) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return false;
                    }
                    nombre = rs.getString("nombre");
                }
            }
            verificarNombrePlatoActivoUnicoTx(con, nombre, id);
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE platos SET activo = 1, desactivado_en = NULL, fecha = CURRENT_DATE() WHERE id = ?")) {
                ps.setInt(1, id);
                return ps.executeUpdate() == 1;
            }
        });
    }

    @Override
    public int contarPedidosAbiertosConPlato(int idPlato) {
        String sql = """
                SELECT COUNT(DISTINCT p.id)
                FROM pedidos p
                INNER JOIN detalle_pedidos d ON p.id = d.id_pedido
                WHERE p.estado = 'PENDIENTE'
                  AND p.cerrada_en IS NULL
                  AND d.id_plato = ?
                  AND (d.precio_congelado = 0 OR d.precio_congelado IS NULL)
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error contando pedidos abiertos para plato #" + idPlato, ex);
        }
    }

    @Override
    public boolean marcarFavorito(String nombrePlato, boolean favorito) {
        String clave = ReglasCatalogo.clavePlato(nombrePlato);
        if (!favorito) {
            try (Connection con = dataSource.getConnection();
                 PreparedStatement ps = con.prepareStatement("DELETE FROM plato_favorito WHERE nombre_clave = ?")) {
                ps.setString(1, clave);
                ps.executeUpdate();
                return true;
            } catch (SQLException ex) {
                throw ErroresJdbcBackend.traducirErrorSql("Error quitando favorito", ex);
            }
        }
        return ejecutarTxConReintentoDeadlock("Error marcando favorito", con -> {
            exigirPlatoRegistradoTx(con, clave);
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT IGNORE INTO plato_favorito (nombre_clave) VALUES (?)")) {
                ps.setString(1, clave);
                ps.executeUpdate();
                return true;
            }
        });
    }

    private LineaPedidoCalculo prepararOtraLineaPedidoTx(
            Connection con, PedidoBloqueado ped, DetalleBloqueado det, String actor) throws SQLException {
        String moneda = det.monedaBase();
        Boolean aplicaIva = det.aplicaIva();
        Boolean incluyeIva = det.precioIncluyeIva();
        BigDecimal ivaLinea = det.ivaPorcentaje();

        if (!det.precioCongelado() && (moneda == null || moneda.isBlank() || aplicaIva == null || incluyeIva == null)) {
            if (det.idPlato() != null && det.idPlato() > 0) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "No se puede actualizar el catálogo: el pedido #" + ped.id()
                                + " contiene productos heredados sin clasificar (detalle #" + det.id()
                                + ": '" + det.nombre() + "'). Clasifíquelos o márquelos como congelados.");
            }
            moneda = (moneda == null || moneda.isBlank()) ? "VES" : moneda;
            aplicaIva = aplicaIva != null ? aplicaIva : Boolean.FALSE;
            incluyeIva = incluyeIva != null ? incluyeIva : Boolean.FALSE;
            ivaLinea = Boolean.TRUE.equals(aplicaIva) ? ped.ivaPorcentaje() : BigDecimal.ZERO.setScale(2);

            String sqlCong = """
                    UPDATE detalle_pedidos
                    SET precio_congelado = 1,
                        congelado_motivo = 'Auto-congelado por ítem legado sin clasificación en catálogo',
                        congelado_por = ?,
                        congelado_en = CURRENT_TIMESTAMP,
                        moneda_base = ?,
                        precio_incluye_iva = ?,
                        aplica_iva = ?,
                        iva_porcentaje = ?
                    WHERE id = ?
                    """;
            try (PreparedStatement psCong = con.prepareStatement(sqlCong)) {
                psCong.setString(1, actor);
                psCong.setString(2, moneda);
                psCong.setInt(3, Boolean.TRUE.equals(incluyeIva) ? 1 : 0);
                psCong.setInt(4, Boolean.TRUE.equals(aplicaIva) ? 1 : 0);
                psCong.setBigDecimal(5, ivaLinea);
                psCong.setInt(6, det.id());
                psCong.executeUpdate();
            }
        } else if (ivaLinea == null) {
            ivaLinea = Boolean.TRUE.equals(aplicaIva) ? ped.ivaPorcentaje() : BigDecimal.ZERO.setScale(2);
            try (PreparedStatement psIva = con.prepareStatement("UPDATE detalle_pedidos SET iva_porcentaje = ? WHERE id = ?")) {
                psIva.setBigDecimal(1, ivaLinea);
                psIva.setInt(2, det.id());
                psIva.executeUpdate();
            }
        }

        if (det.precio() == null || det.precio().signum() <= 0 || det.cantidad() < 1
                || moneda == null || moneda.isBlank() || aplicaIva == null || incluyeIva == null) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "El pedido #" + ped.id() + " contiene un detalle con datos monetarios incompletos (#" + det.id() + ").");
        }
        return new LineaPedidoCalculo(det.precio(), det.cantidad(), moneda, aplicaIva, incluyeIva, ivaLinea);
    }

    private List<PedidoBloqueado> bloquearPedidosYDetallesAfectadosTx(Connection con, int idPlato) throws SQLException {
        String sqlPedidos = """
                SELECT id, tasa_cambio, iva_porcentaje, total_bs
                FROM pedidos
                WHERE id IN (
                    SELECT DISTINCT d.id_pedido
                    FROM detalle_pedidos d
                    INNER JOIN pedidos p ON p.id = d.id_pedido
                    WHERE p.estado = 'PENDIENTE'
                      AND p.cerrada_en IS NULL
                      AND d.id_plato = ?
                      AND (d.precio_congelado = 0 OR d.precio_congelado IS NULL)
                )
                ORDER BY id ASC
                FOR UPDATE
                """;
        List<Integer> ids = new ArrayList<>();
        Map<Integer, BigDecimal[]> cabeceras = new LinkedHashMap<>();
        try (PreparedStatement ps = con.prepareStatement(sqlPedidos)) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int idPed = rs.getInt("id");
                    ids.add(idPed);
                    cabeceras.put(idPed, new BigDecimal[]{
                            rs.getBigDecimal("tasa_cambio"),
                            rs.getBigDecimal("iva_porcentaje"),
                            rs.getBigDecimal("total_bs")
                    });
                }
            }
        }

        String sqlDetalles = """
                SELECT id, id_plato, nombre, precio, cantidad, aplica_iva,
                       moneda_base, precio_incluye_iva, iva_porcentaje, precio_congelado
                FROM detalle_pedidos
                WHERE id_pedido = ?
                ORDER BY id ASC
                FOR UPDATE
                """;
        List<PedidoBloqueado> resultado = new ArrayList<>(ids.size());
        try (PreparedStatement psDet = con.prepareStatement(sqlDetalles)) {
            for (int idPed : ids) {
                List<DetalleBloqueado> detalles = new ArrayList<>();
                psDet.setInt(1, idPed);
                try (ResultSet rs = psDet.executeQuery()) {
                    while (rs.next()) {
                        int rawPlato = rs.getInt("id_plato");
                        Integer detIdPlato = rs.wasNull() ? null : rawPlato;
                        int rawApl = rs.getInt("aplica_iva");
                        Boolean aplIva = rs.wasNull() ? null : (rawApl != 0);
                        int rawInc = rs.getInt("precio_incluye_iva");
                        Boolean incIva = rs.wasNull() ? null : (rawInc != 0);
                        detalles.add(new DetalleBloqueado(
                                rs.getInt("id"),
                                detIdPlato,
                                rs.getString("nombre"),
                                rs.getBigDecimal("precio"),
                                rs.getInt("cantidad"),
                                aplIva,
                                rs.getString("moneda_base"),
                                incIva,
                                rs.getBigDecimal("iva_porcentaje"),
                                rs.getInt("precio_congelado") != 0
                        ));
                    }
                }
                BigDecimal[] cab = cabeceras.get(idPed);
                resultado.add(new PedidoBloqueado(idPed, cab[0], cab[1], cab[2], detalles));
            }
        }
        return resultado;
    }

    private ResultadoActualizacionPreciosPlatoDto buscarPorIdempotencia(
            Connection con,
            int idPlato,
            SolicitudGuardarPlatoDto solicitud,
            String claveBase
    ) throws SQLException {
        String sql = """
                SELECT accion, producto_id, pedido_id, moneda_base,
                       precio_usd_nuevo, precio_ves_nuevo, total_anterior_ves, total_nuevo_ves, motivo
                FROM auditoria_cambios_precio
                WHERE idempotency_key = ?
                   OR idempotency_key LIKE ? ESCAPE '!'
                ORDER BY id ASC
                """;
        List<Integer> pedidos = new ArrayList<>();
        BigDecimal totalAnt = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal totalNuevo = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        String prefijoFp = "[fp:" + huellaSolicitudPlato(solicitud) + "|";
        int lineasNoEnlazadas = 0;
        boolean encontrado = false;

        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, claveBase);
            ps.setString(2, CatalogoConfiguracionOperativa.escaparLikeSql(claveBase) + "-ped-%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String accion = rs.getString("accion");
                    int prodId = rs.getInt("producto_id");
                    String monedaReg = rs.getString("moneda_base");
                    BigDecimal precioReg = "VES".equals(monedaReg)
                            ? rs.getBigDecimal("precio_ves_nuevo")
                            : rs.getBigDecimal("precio_usd_nuevo");
                    String motivoReg = rs.getString("motivo");
                    if (!"CAMBIO_CATALOGO".equals(accion)
                            || prodId != idPlato
                            || !solicitud.monedaBase().equals(monedaReg)
                            || precioReg == null
                            || precioReg.compareTo(solicitud.precio()) != 0
                            || motivoReg == null
                            || !motivoReg.startsWith(prefijoFp)) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "La clave de idempotencia ya fue utilizada con un plato o parámetros distintos.");
                    }
                    if (!encontrado) {
                        lineasNoEnlazadas = extraerLineasNoEnlazadas(motivoReg);
                    }
                    encontrado = true;
                    int pedId = rs.getInt("pedido_id");
                    if (!rs.wasNull() && pedId > 0) {
                        pedidos.add(pedId);
                    }
                    BigDecimal tAnt = rs.getBigDecimal("total_anterior_ves");
                    BigDecimal tNvo = rs.getBigDecimal("total_nuevo_ves");
                    if (tAnt != null) totalAnt = totalAnt.add(tAnt);
                    if (tNvo != null) totalNuevo = totalNuevo.add(tNvo);
                }
            }
        }
        if (!encontrado) {
            return null;
        }
        PlatoDto plato = buscarPlatoPorIdTx(con, idPlato)
                .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "El producto no existe en el catálogo: #" + idPlato));
        return new ResultadoActualizacionPreciosPlatoDto(
                plato, pedidos.size(), totalAnt, totalNuevo, pedidos, lineasNoEnlazadas, true);
    }

    private BigDecimal leerTasaVigenteTx(Connection con, boolean bloquear) throws SQLException {
        BigDecimal efectiva = TasaDolarVigente.leer(con, bloquear).tasa();
        if (efectiva == null) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "No existe una tasa de cambio oficial válida configurada en el sistema.");
        }
        return CalculadoraMonetariaPedido.validarTasa(efectiva);
    }

    private static ResultadoContraparteCatalogo calcularPreciosConTasa(
            SolicitudGuardarPlatoDto sol, BigDecimal tasa) {
        boolean esVes = "VES".equals(sol.monedaBase());
        return CalculadoraMonetariaPedido.recalcularContraparteCatalogo(
                sol.monedaBase(),
                esVes ? null : sol.precio(),
                esVes ? sol.precio() : null,
                tasa
        );
    }

    private void exigirPlatoRegistradoTx(Connection con, String clavePlato) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM platos WHERE nombre_clave = ? LIMIT 1")) {
            ps.setString(1, clavePlato);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                            "No existe ningún plato registrado con ese nombre.");
                }
            }
        }
    }

    private static String claveIdempotenciaCatalogo(String rawKey) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(rawKey.getBytes(StandardCharsets.UTF_8));
            return "p:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private static String huellaSolicitudPlato(SolicitudGuardarPlatoDto sol) {
        String payload = sol.nombre() + "|" + sol.fecha() + "|" + sol.aplicaIva() + "|" + Boolean.TRUE.equals(sol.precioIncluyeIva()) + "|cocina=" + sol.enviarCocina();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private static String construirMotivoAuditoria(
            SolicitudGuardarPlatoDto sol, int lineasNoEnlazadas, String descripcionBase) {
        String prefijo = "[fp:" + huellaSolicitudPlato(sol) + "|noEnl:" + Math.max(0, lineasNoEnlazadas) + "] ";
        return limitarLongitud(prefijo + descripcionBase, 500);
    }

    private static int extraerLineasNoEnlazadas(String motivo) {
        int inicio = motivo.indexOf("|noEnl:");
        int fin = motivo.indexOf(']');
        if (inicio >= 0 && fin > inicio + 7) {
            try {
                return Integer.parseInt(motivo.substring(inicio + 7, fin).trim());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static String limitarLongitud(String valor, int max) {
        if (valor == null) {
            return null;
        }
        return valor.length() <= max ? valor : valor.substring(0, max);
    }

    private String bloquearPlatoYValidarUnicidadTx(Connection con, int id, String nombre) throws SQLException {
        String claveAnterior;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT activo, nombre_clave FROM platos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Plato no encontrado: #" + id);
                }
                if (rs.getInt("activo") == 0) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "No se puede modificar un plato desactivado. Reactívelo primero.");
                }
                claveAnterior = rs.getString("nombre_clave");
            }
        }
        verificarNombrePlatoActivoUnicoTx(con, nombre, id);
        return claveAnterior;
    }

    private void verificarNombrePlatoActivoUnicoTx(Connection con, String nombre, int idIgnorar) throws SQLException {
        String sql = "SELECT id FROM platos WHERE activo = 1 AND nombre_clave = ? AND id <> ? LIMIT 1 FOR UPDATE";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, ReglasCatalogo.clavePlato(nombre));
            ps.setInt(2, idIgnorar);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "Ya existe el plato activo '" + nombre + "'. Selecciónelo en la tabla y use Editar para modificarlo.");
                }
            }
        }
    }

    private void actualizarFilaPlatoTx(
            Connection con, int id, SolicitudGuardarPlatoDto sol, ResultadoContraparteCatalogo precios) throws SQLException {
        String sql = """
                UPDATE platos
                SET nombre = ?, precio = ?, fecha = ?, aplica_iva = ?, moneda_base = ?,
                    precio_usd = ?, precio_ves = ?, precio_clasificado = 1, precio_incluye_iva = ?,
                    stock_actual = CASE WHEN ? = 0 THEN 0 WHEN controla_stock = 0 THEN ? ELSE stock_actual END,
                    stock_minimo = ?,
                    controla_stock = ?,
                    enviar_cocina = ?
                WHERE id = ?
                """;
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, sol.nombre());
            ps.setBigDecimal(2, precios.precioReferencia());
            ps.setString(3, sol.fecha());
            ps.setInt(4, sol.aplicaIva() ? 1 : 0);
            ps.setString(5, sol.monedaBase());
            ps.setBigDecimal(6, precios.precioUsd());
            ps.setBigDecimal(7, precios.precioVes());
            ps.setInt(8, Boolean.TRUE.equals(sol.precioIncluyeIva()) ? 1 : 0);
            int controla = sol.controlaStock() ? 1 : 0;
            ps.setInt(9, controla);
            ps.setInt(10, sol.controlaStock() ? sol.stockActual() : 0);
            ps.setInt(11, sol.controlaStock() ? sol.stockMinimo() : 0);
            ps.setInt(12, controla);
            if (sol.enviarCocina() == null) {
                ps.setNull(13, java.sql.Types.TINYINT);
            } else {
                ps.setInt(13, sol.enviarCocina() ? 1 : 0);
            }
            ps.setInt(14, id);
            if (ps.executeUpdate() != 1) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Plato no encontrado: #" + id);
            }
        }
    }

    private String leerClavePlatoTx(Connection con, int idPlato) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT nombre_clave FROM platos WHERE id = ?")) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private void migrarClaveIdentidadTx(Connection con, String claveAnterior, String claveNueva) throws SQLException {
        if (claveAnterior == null || claveNueva == null || claveAnterior.equals(claveNueva)) {
            return;
        }
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO plato_categoria (nombre_clave, id_categoria) "
                        + "SELECT ?, id_categoria FROM plato_categoria WHERE nombre_clave = ? "
                        + "ON DUPLICATE KEY UPDATE id_categoria = VALUES(id_categoria)")) {
            ps.setString(1, claveNueva);
            ps.setString(2, claveAnterior);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM plato_categoria WHERE nombre_clave = ?")) {
            ps.setString(1, claveAnterior);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT IGNORE INTO plato_favorito (nombre_clave) SELECT ? FROM plato_favorito WHERE nombre_clave = ?")) {
            ps.setString(1, claveNueva);
            ps.setString(2, claveAnterior);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM plato_favorito WHERE nombre_clave = ?")) {
            ps.setString(1, claveAnterior);
            ps.executeUpdate();
        }
    }

    private int contarLineasNoEnlazadasTx(Connection con, String nombrePlato) throws SQLException {
        String sql = """
                SELECT COUNT(*)
                FROM detalle_pedidos d
                INNER JOIN pedidos p ON p.id = d.id_pedido
                WHERE p.estado = 'PENDIENTE'
                  AND p.cerrada_en IS NULL
                  AND d.id_plato IS NULL
                  AND LOWER(TRIM(d.nombre)) = LOWER(TRIM(?))
                """;
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, nombrePlato);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private void insertarAuditCambioCatalogo(
            PreparedStatement ps,
            int idPlato,
            Integer idPedido,
            String monedaBase,
            BigDecimal precioUsdAnt,
            BigDecimal precioUsdNvo,
            BigDecimal precioVesAnt,
            BigDecimal precioVesNvo,
            BigDecimal tasaAnt,
            BigDecimal tasaNvo,
            BigDecimal totalAntVes,
            BigDecimal totalNvoVes,
            String actor,
            String motivo,
            String idempotencyKey
    ) throws SQLException {
        ps.setString(1, "CAMBIO_CATALOGO");
        ps.setInt(2, idPlato);
        if (idPedido != null) ps.setInt(3, idPedido); else ps.setNull(3, Types.INTEGER);
        ps.setNull(4, Types.INTEGER);
        ps.setString(5, monedaBase);
        ps.setBigDecimal(6, precioUsdAnt);
        ps.setBigDecimal(7, precioUsdNvo);
        ps.setBigDecimal(8, precioVesAnt);
        ps.setBigDecimal(9, precioVesNvo);
        ps.setBigDecimal(10, tasaAnt);
        ps.setBigDecimal(11, tasaNvo);
        ps.setBigDecimal(12, totalAntVes);
        ps.setBigDecimal(13, totalNvoVes);
        ps.setString(14, limitarLongitud(actor, 100));
        ps.setString(15, limitarLongitud(motivo, 500));
        if (idempotencyKey != null) ps.setString(16, idempotencyKey); else ps.setNull(16, Types.VARCHAR);
        ps.executeUpdate();
    }

    private Optional<PlatoDto> buscarPlatoPorIdTx(Connection con, int id) throws SQLException {
        String sql = SQL_PLATOS_SELECT_ENRIQUECIDO + "WHERE p.id = ? LIMIT 1";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearPlato(rs)) : Optional.empty();
            }
        }
    }

    private Optional<CategoriaDto> bloquearYLeerCategoriaTx(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT id FROM categorias WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
            }
        }
        return buscarCategoriaTx(con, id);
    }

    private Optional<CategoriaDto> buscarCategoriaTx(Connection con, int id) throws SQLException {
        String sql = SQL_CATEGORIAS_SELECT
                + "WHERE c.id = ?\n"
                + "GROUP BY c.id, c.nombre, c.color, c.orden, c.activo";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearCategoria(rs)) : Optional.empty();
            }
        }
    }

    private Optional<CategoriaDto> buscarCategoriaPorNombreTx(Connection con, String nombre) throws SQLException {
        String sql = SQL_CATEGORIAS_SELECT
                + "WHERE LOWER(TRIM(c.nombre)) = LOWER(TRIM(?))\n"
                + "GROUP BY c.id, c.nombre, c.color, c.orden, c.activo LIMIT 1";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapearCategoria(rs)) : Optional.empty();
            }
        }
    }

    private void verificarColorUnicoTx(Connection con, String colorHex, int idIgnorar) throws SQLException {
        String sql = "SELECT id, nombre FROM categorias WHERE UPPER(TRIM(color)) = ? AND id <> ? FOR UPDATE";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, colorHex);
            ps.setInt(2, idIgnorar);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "El color " + colorHex + " ya está usado por la categoría '" + rs.getString("nombre") + "'.");
                }
            }
        }
    }

    private <T> T ejecutarTxConReintentoDeadlock(String operacion, SqlTransaccion<T> tx) {
        int intentos = 0;
        while (true) {
            intentos++;
            try (Connection con = dataSource.getConnection()) {
                boolean autoCommitPrevio = con.getAutoCommit();
                con.setAutoCommit(false);
                try {
                    T res = tx.ejecutar(con);
                    con.commit();
                    return res;
                } catch (ExcepcionApi apiEx) {
                    rollbackSeguro(con, apiEx);
                    throw apiEx;
                } catch (SQLException | RuntimeException ex) {
                    rollbackSeguro(con, ex);
                    throw ex;
                } finally {
                    try {
                        con.setAutoCommit(autoCommitPrevio);
                    } catch (SQLException ignored) {
                    }
                }
            } catch (ExcepcionApi apiEx) {
                throw apiEx;
            } catch (SQLException ex) {
                if (ErroresJdbcBackend.esDeadlock(ex) && intentos < MAX_INTENTOS_DEADLOCK) {
                    LOGGER.warn("Deadlock en {} (intento {}/{}); reintentando", operacion, intentos, MAX_INTENTOS_DEADLOCK);
                    try {
                        Thread.sleep(40L * intentos);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Operación interrumpida durante reintento", ie);
                    }
                    continue;
                }
                throw ErroresJdbcBackend.traducirErrorSql(operacion, ex);
            }
        }
    }

    private static void rollbackSeguro(Connection con, Throwable original) {
        try {
            con.rollback();
        } catch (SQLException rbEx) {
            original.addSuppressed(rbEx);
        }
    }

    private static SalaDto mapearSala(ResultSet rs) throws SQLException {
        return new SalaDto(
                rs.getInt("id"),
                rs.getString("nombre"),
                rs.getInt("mesas"),
                ReglasCatalogo.normalizarTipoSala(rs.getString("tipo"))
        );
    }

    private static CategoriaDto mapearCategoria(ResultSet rs) throws SQLException {
        return new CategoriaDto(
                rs.getInt("id"),
                rs.getString("nombre"),
                rs.getString("color"),
                rs.getInt("orden"),
                rs.getInt("activo") != 0,
                rs.getInt("platos_asociados"),
                rs.getInt("va_a_cocina") != 0
        );
    }

    private static PlatoDto mapearPlato(ResultSet rs) throws SQLException {
        String moneda = rs.getString("moneda_base");
        BigDecimal precioUsd = rs.getBigDecimal("precio_usd");
        BigDecimal precioVes = rs.getBigDecimal("precio_ves");
        BigDecimal precioLegacy = rs.getBigDecimal("precio");
        BigDecimal precioPrimario = "VES".equalsIgnoreCase(moneda) && precioVes != null
                ? precioVes
                : (precioUsd != null ? precioUsd : precioLegacy);

        int rawIncluye = rs.getInt("precio_incluye_iva");
        Boolean incluyeIva = rs.wasNull() ? null : (rawIncluye != 0);

        Timestamp tsDesac = rs.getTimestamp("desactivado_en");
        LocalDateTime desactivadoEn = tsDesac != null ? tsDesac.toLocalDateTime() : null;

        java.sql.Date sqlFecha = rs.getDate("fecha");
        String fecha = sqlFecha != null ? sqlFecha.toString() : null;

        return new PlatoDto(
                rs.getInt("id"),
                rs.getString("nombre"),
                fecha,
                moneda,
                precioPrimario,
                precioUsd,
                precioVes,
                rs.getInt("aplica_iva") != 0,
                incluyeIva,
                rs.getInt("precio_clasificado") != 0,
                rs.getInt("activo") != 0,
                desactivadoEn,
                rs.getInt("id_categoria"),
                rs.getString("categoria_nombre"),
                rs.getString("categoria_color"),
                rs.getInt("favorito") != 0,
                rs.getBigDecimal("rango_total"),
                rs.getInt("controla_stock") != 0,
                rs.getInt("stock_actual"),
                rs.getInt("stock_minimo"),
                leerEnviarCocina(rs),
                rs.getInt("categoria_va_a_cocina") != 0
        );
    }

    private static Boolean leerEnviarCocina(ResultSet rs) throws SQLException {
        int raw = rs.getInt("enviar_cocina");
        return rs.wasNull() ? null : (raw != 0);
    }

    private static boolean esAptoParaVenta(PlatoDto plato) {
        if (plato == null || !plato.precioClasificado()) {
            return false;
        }
        String moneda = plato.monedaBase();
        if (!"USD".equalsIgnoreCase(moneda) && !"VES".equalsIgnoreCase(moneda)) {
            return false;
        }
        BigDecimal primario = "VES".equalsIgnoreCase(moneda) ? plato.precioVes() : plato.precioUsd();
        if (primario == null || primario.signum() <= 0 || primario.scale() > 2) {
            return false;
        }
        if (plato.precioIncluyeIva() == null) {
            return false;
        }
        return plato.aplicaIva() || !Boolean.TRUE.equals(plato.precioIncluyeIva());
    }

    @Override
    public List<GrupoVarianteDto> listarGruposVariantesDePlato(int idPlato, boolean soloActivos) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, id_plato, nombre, seleccion, orden, activo
                FROM plato_grupo_variantes
                WHERE id_plato = ?
                """);
        if (soloActivos) {
            sql.append("  AND activo = 1\n");
        }
        sql.append("ORDER BY orden ASC, id ASC");

        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                List<GrupoVarianteDto> grupos = new ArrayList<>();
                while (rs.next()) {
                    int idGrupo = rs.getInt("id");
                    List<OpcionVarianteDto> opciones = obtenerOpcionesDeGrupo(con, idGrupo, soloActivos);
                    grupos.add(mapearGrupoVariante(rs, opciones));
                }
                return List.copyOf(grupos);
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando grupos de variantes del plato #" + idPlato, ex);
        }
    }

    private List<OpcionVarianteDto> obtenerOpcionesDeGrupo(Connection con, int idGrupo, boolean soloActivos) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT id, id_grupo, nombre, orden, activo
                FROM plato_variante_opcion
                WHERE id_grupo = ?
                """);
        if (soloActivos) {
            sql.append("  AND activo = 1\n");
        }
        sql.append("ORDER BY orden ASC, id ASC");

        try (PreparedStatement ps = con.prepareStatement(sql.toString())) {
            ps.setInt(1, idGrupo);
            try (ResultSet rs = ps.executeQuery()) {
                List<OpcionVarianteDto> opciones = new ArrayList<>();
                while (rs.next()) {
                    opciones.add(mapearOpcionVariante(rs));
                }
                return List.copyOf(opciones);
            }
        }
    }

    @Override
    public GrupoVarianteDto guardarGrupoVariante(SolicitudGuardarGrupoVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de grupo de variantes es obligatoria");
        String nombre = ValidadorVariantesPlato.validarNombre(solicitud.nombre());
        GrupoVarianteDto.Seleccion seleccion = Objects.requireNonNull(solicitud.seleccion(), "selección es obligatoria");

        if (solicitud.id() == null || solicitud.id() <= 0) {
            return insertarGrupoVariante(solicitud.idPlato(), nombre, seleccion, solicitud.orden(), solicitud.activo());
        } else {
            return actualizarGrupoVariante(solicitud.id(), solicitud.idPlato(), nombre, seleccion, solicitud.orden(), solicitud.activo());
        }
    }

    private GrupoVarianteDto insertarGrupoVariante(int idPlato, String nombre, GrupoVarianteDto.Seleccion seleccion, int orden, boolean activo) {
        String sqlUniq = "SELECT 1 FROM plato_grupo_variantes WHERE id_plato = ? AND activo = 1 AND nombre_clave = ?";
        String sqlInsert = "INSERT INTO plato_grupo_variantes (id_plato, nombre, seleccion, orden, activo) VALUES (?, ?, ?, ?, ?)";

        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement psUniq = con.prepareStatement(sqlUniq)) {
                    psUniq.setInt(1, idPlato);
                    psUniq.setString(2, nombre.toLowerCase().trim());
                    try (ResultSet rs = psUniq.executeQuery()) {
                        if (rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "Ya existe un grupo de variantes con el nombre '" + nombre + "' para este plato.");
                        }
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(sqlInsert, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, idPlato);
                    ps.setString(2, nombre);
                    ps.setString(3, seleccion.name());
                    ps.setInt(4, orden);
                    ps.setInt(5, activo ? 1 : 0);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new IllegalStateException("MySQL no devolvió ID al insertar grupo de variantes");
                        }
                        int id = keys.getInt(1);
                        con.commit();
                        return buscarGrupoVariantePorId(id);
                    }
                } catch (SQLException ex) {
                    if (ErroresJdbcBackend.esDuplicadoUnique(ex)) {
                        Integer idReactivado = reactivarGrupoInactivoTx(con, idPlato, nombre, seleccion, orden, activo);
                        if (idReactivado != null) {
                            con.commit();
                            return buscarGrupoVariantePorId(idReactivado);
                        }
                    }
                    throw ex;
                }
            } catch (SQLException | RuntimeException ex) {
                rollbackSeguro(con, ex);
                throw ex;
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error insertando grupo de variantes para plato #" + idPlato, ex);
        }
    }

    private Integer reactivarGrupoInactivoTx(
            Connection con, int idPlato, String nombre, GrupoVarianteDto.Seleccion seleccion, int orden, boolean activo)
            throws SQLException {
        String sqlBuscar = "SELECT id FROM plato_grupo_variantes WHERE id_plato = ? AND nombre_clave = ? AND activo = 0 LIMIT 1";
        String sqlReactivar = "UPDATE plato_grupo_variantes SET nombre = ?, seleccion = ?, orden = ?, activo = ? WHERE id = ?";
        try (PreparedStatement psBuscar = con.prepareStatement(sqlBuscar)) {
            psBuscar.setInt(1, idPlato);
            psBuscar.setString(2, nombre.toLowerCase().trim());
            try (ResultSet rs = psBuscar.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int idExistente = rs.getInt("id");
                try (PreparedStatement psAct = con.prepareStatement(sqlReactivar)) {
                    psAct.setString(1, nombre);
                    psAct.setString(2, seleccion.name());
                    psAct.setInt(3, orden);
                    psAct.setInt(4, activo ? 1 : 0);
                    psAct.setInt(5, idExistente);
                    return psAct.executeUpdate() == 1 ? idExistente : null;
                }
            }
        }
    }

    private GrupoVarianteDto actualizarGrupoVariante(int id, int idPlato, String nombre, GrupoVarianteDto.Seleccion seleccion, int orden, boolean activo) {
        String sqlUniq = "SELECT 1 FROM plato_grupo_variantes WHERE id_plato = ? AND activo = 1 AND nombre_clave = ? AND id <> ?";
        String sqlUpdate = "UPDATE plato_grupo_variantes SET nombre = ?, seleccion = ?, orden = ?, activo = ? WHERE id = ?";

        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement psUniq = con.prepareStatement(sqlUniq)) {
                    psUniq.setInt(1, idPlato);
                    psUniq.setString(2, nombre.toLowerCase().trim());
                    psUniq.setInt(3, id);
                    try (ResultSet rs = psUniq.executeQuery()) {
                        if (rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "Ya existe otro grupo de variantes con el nombre '" + nombre + "' para este plato.");
                        }
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(sqlUpdate)) {
                    ps.setString(1, nombre);
                    ps.setString(2, seleccion.name());
                    ps.setInt(3, orden);
                    ps.setInt(4, activo ? 1 : 0);
                    ps.setInt(5, id);
                    if (ps.executeUpdate() == 0) {
                        throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Grupo de variantes no encontrado: #" + id);
                    }
                    con.commit();
                    return buscarGrupoVariantePorId(id);
                }
            } catch (SQLException | RuntimeException ex) {
                rollbackSeguro(con, ex);
                throw ex;
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error actualizando grupo de variantes #" + id, ex);
        }
    }

    private GrupoVarianteDto buscarGrupoVariantePorId(int id) {
        String sql = """
                SELECT id, id_plato, nombre, seleccion, orden, activo
                FROM plato_grupo_variantes
                WHERE id = ?
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("Grupo de variantes insertado no encontrado: #" + id);
                }
                List<OpcionVarianteDto> opciones = obtenerOpcionesDeGrupo(con, id, false);
                return mapearGrupoVariante(rs, opciones);
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error buscando grupo de variantes #" + id, ex);
        }
    }

    @Override
    public OpcionVarianteDto guardarOpcionVariante(SolicitudGuardarOpcionVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de opción de variante es obligatoria");
        String nombre = ValidadorVariantesPlato.validarNombre(solicitud.nombre());

        if (solicitud.id() == null || solicitud.id() <= 0) {
            return insertarOpcionVariante(solicitud.idGrupo(), nombre, solicitud.orden(), solicitud.activo());
        } else {
            return actualizarOpcionVariante(solicitud.id(), solicitud.idGrupo(), nombre, solicitud.orden(), solicitud.activo());
        }
    }

    private OpcionVarianteDto insertarOpcionVariante(int idGrupo, String nombre, int orden, boolean activo) {
        String sqlUniq = "SELECT 1 FROM plato_variante_opcion WHERE id_grupo = ? AND activo = 1 AND nombre_clave = ?";
        String sqlInsert = "INSERT INTO plato_variante_opcion (id_grupo, nombre, orden, activo) VALUES (?, ?, ?, ?)";

        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement psUniq = con.prepareStatement(sqlUniq)) {
                    psUniq.setInt(1, idGrupo);
                    psUniq.setString(2, nombre.toLowerCase().trim());
                    try (ResultSet rs = psUniq.executeQuery()) {
                        if (rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "Ya existe una opción con el nombre '" + nombre + "' en este grupo de variantes.");
                        }
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(sqlInsert, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, idGrupo);
                    ps.setString(2, nombre);
                    ps.setInt(3, orden);
                    ps.setInt(4, activo ? 1 : 0);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new IllegalStateException("MySQL no devolvió ID al insertar opción de variante");
                        }
                        int id = keys.getInt(1);
                        con.commit();
                        return buscarOpcionVariantePorId(id);
                    }
                } catch (SQLException ex) {
                    if (ErroresJdbcBackend.esDuplicadoUnique(ex)) {
                        Integer idReactivado = reactivarOpcionInactivaTx(con, idGrupo, nombre, orden, activo);
                        if (idReactivado != null) {
                            con.commit();
                            return buscarOpcionVariantePorId(idReactivado);
                        }
                    }
                    throw ex;
                }
            } catch (SQLException | RuntimeException ex) {
                rollbackSeguro(con, ex);
                throw ex;
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error insertando opción de variante para grupo #" + idGrupo, ex);
        }
    }

    private Integer reactivarOpcionInactivaTx(
            Connection con, int idGrupo, String nombre, int orden, boolean activo) throws SQLException {
        String sqlBuscar = "SELECT id FROM plato_variante_opcion WHERE id_grupo = ? AND nombre_clave = ? AND activo = 0 LIMIT 1";
        String sqlReactivar = "UPDATE plato_variante_opcion SET nombre = ?, orden = ?, activo = ? WHERE id = ?";
        try (PreparedStatement psBuscar = con.prepareStatement(sqlBuscar)) {
            psBuscar.setInt(1, idGrupo);
            psBuscar.setString(2, nombre.toLowerCase().trim());
            try (ResultSet rs = psBuscar.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int idExistente = rs.getInt("id");
                try (PreparedStatement psAct = con.prepareStatement(sqlReactivar)) {
                    psAct.setString(1, nombre);
                    psAct.setInt(2, orden);
                    psAct.setInt(3, activo ? 1 : 0);
                    psAct.setInt(4, idExistente);
                    return psAct.executeUpdate() == 1 ? idExistente : null;
                }
            }
        }
    }

    private OpcionVarianteDto actualizarOpcionVariante(int id, int idGrupo, String nombre, int orden, boolean activo) {
        String sqlUniq = "SELECT 1 FROM plato_variante_opcion WHERE id_grupo = ? AND activo = 1 AND nombre_clave = ? AND id <> ?";
        String sqlUpdate = "UPDATE plato_variante_opcion SET nombre = ?, orden = ?, activo = ? WHERE id = ?";

        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement psUniq = con.prepareStatement(sqlUniq)) {
                    psUniq.setInt(1, idGrupo);
                    psUniq.setString(2, nombre.toLowerCase().trim());
                    psUniq.setInt(3, id);
                    try (ResultSet rs = psUniq.executeQuery()) {
                        if (rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "Ya existe otra opción con el nombre '" + nombre + "' en este grupo de variantes.");
                        }
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(sqlUpdate)) {
                    ps.setString(1, nombre);
                    ps.setInt(2, orden);
                    ps.setInt(3, activo ? 1 : 0);
                    ps.setInt(4, id);
                    if (ps.executeUpdate() == 0) {
                        throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Opción de variante no encontrada: #" + id);
                    }
                    con.commit();
                    return buscarOpcionVariantePorId(id);
                }
            } catch (SQLException | RuntimeException ex) {
                rollbackSeguro(con, ex);
                throw ex;
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error actualizando opción de variante #" + id, ex);
        }
    }

    private OpcionVarianteDto buscarOpcionVariantePorId(int id) {
        String sql = """
                SELECT id, id_grupo, nombre, orden, activo
                FROM plato_variante_opcion
                WHERE id = ?
                """;
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("Opción de variante insertada no encontrada: #" + id);
                }
                return mapearOpcionVariante(rs);
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error buscando opción de variante #" + id, ex);
        }
    }

    @Override
    public void eliminarGrupoVariante(int id) {
        String sql = "UPDATE plato_grupo_variantes SET activo = 0 WHERE id = ? AND activo = 1";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() == 0) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Grupo de variantes no encontrado: #" + id);
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error eliminando grupo de variantes #" + id, ex);
        }
    }

    @Override
    public void eliminarOpcionVariante(int id) {
        String sql = "UPDATE plato_variante_opcion SET activo = 0 WHERE id = ? AND activo = 1";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() == 0) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Opción de variante no encontrada: #" + id);
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error eliminando opción de variante #" + id, ex);
        }
    }

    private static GrupoVarianteDto mapearGrupoVariante(ResultSet rs, List<OpcionVarianteDto> opciones) throws SQLException {
        return new GrupoVarianteDto(
                rs.getInt("id"),
                rs.getInt("id_plato"),
                rs.getString("nombre"),
                GrupoVarianteDto.Seleccion.valueOf(rs.getString("seleccion")),
                rs.getInt("orden"),
                rs.getInt("activo") != 0,
                opciones
        );
    }

    private static OpcionVarianteDto mapearOpcionVariante(ResultSet rs) throws SQLException {
        return new OpcionVarianteDto(
                rs.getInt("id"),
                rs.getInt("id_grupo"),
                rs.getString("nombre"),
                rs.getInt("orden"),
                rs.getInt("activo") != 0
        );
    }
}
