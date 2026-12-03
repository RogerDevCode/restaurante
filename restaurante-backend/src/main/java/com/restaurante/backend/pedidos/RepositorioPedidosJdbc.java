package com.restaurante.backend.pedidos;

import com.restaurante.backend.persistencia.ErroresJdbcBackend;
import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.finanzas.LineaPedidoCalculo;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** Persistencia transaccional de pedidos de mesa y marchas incrementales. */
public final class RepositorioPedidosJdbc implements RepositorioPedidosBackend {
    private final DataSource dataSource;

    private record Linea(
            int idPlato,
            String nombre,
            BigDecimal precio,
            int cantidad,
            String comentario,
            String moneda,
            Boolean aplicaIva,
            Boolean incluyeIva,
            BigDecimal iva
    ) { }
    private record ClaveEncontrada(String hash, ResultadoComandaDto resultado) { }
    private record PedidoMesa(int id, int version) { }

    public RepositorioPedidosJdbc(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
    }

    @Override
    public List<PedidoDto> listarPendientes(Integer idSala) {
        String sql = "SELECT id FROM pedidos WHERE estado='PENDIENTE' AND cerrada_en IS NULL"
                + (idSala == null ? "" : " AND id_sala=?") + " ORDER BY id_sala,num_mesa,id";
        try (Connection con=dataSource.getConnection()) {
            con.setAutoCommit(false);
            try (PreparedStatement ps=con.prepareStatement(sql)) {
                if (idSala != null) ps.setInt(1,idSala);
                List<PedidoDto> pedidos=new ArrayList<>();
                try(ResultSet rs=ps.executeQuery()) { while(rs.next()) pedidos.add(leerPedido(con,rs.getInt(1))); }
                con.commit();
                return List.copyOf(pedidos);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch(SQLException ex) { throw ErroresJdbcBackend.traducirErrorSql("Error listando pedidos pendientes",ex); }
    }

    @Override
    public PedidoDto obtenerPendiente(int idPedido) {
        try(Connection con=dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                PedidoDto pedido = leerPedido(con,idPedido);
                con.commit();
                return pedido;
            } catch(SQLException | RuntimeException ex) {
                try { con.rollback(); } catch(SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch(SQLException ignored) { }
            }
        } catch(SQLException ex) { throw ErroresJdbcBackend.traducirErrorSql("Error consultando pedido pendiente",ex); }
    }

    private PedidoDto leerPedido(Connection con,int idPedido) throws SQLException {
        String sql="SELECT id,id_sala,num_mesa,tipo_pedido,estado,version_precio,iva_porcentaje,subtotal,iva_monto,total,tasa_cambio,subtotal_bs,iva_bs,total_bs,usuario,fecha FROM pedidos WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL";
        try(PreparedStatement ps=con.prepareStatement(sql)) {
            ps.setInt(1,idPedido);
            try(ResultSet rs=ps.executeQuery()) {
                if(!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,"Pedido pendiente no encontrado: #"+idPedido);
                List<DetallePedidoDto> detalles=new ArrayList<>();
                try(PreparedStatement pd=con.prepareStatement("SELECT id,id_plato,nombre,precio,cantidad,comentario,moneda_base,aplica_iva,precio_incluye_iva,iva_porcentaje,precio_congelado FROM detalle_pedidos WHERE id_pedido=? ORDER BY id")) {
                    pd.setInt(1,idPedido);
                    try(ResultSet rd=pd.executeQuery()) {
                        while(rd.next()) {
                            int rawIdPlato=rd.getInt("id_plato"); Integer idPlato=rd.wasNull()?null:rawIdPlato;
                            boolean rawAplica=rd.getBoolean("aplica_iva"); Boolean aplica=rd.wasNull()?null:rawAplica;
                            boolean rawIncluye=rd.getBoolean("precio_incluye_iva"); Boolean incluye=rd.wasNull()?null:rawIncluye;
                            detalles.add(new DetallePedidoDto(rd.getInt("id"),idPlato,rd.getString("nombre"),rd.getBigDecimal("precio"),
                                    rd.getInt("cantidad"),rd.getString("comentario"),rd.getString("moneda_base"),aplica,incluye,
                                    rd.getBigDecimal("iva_porcentaje"),rd.getBoolean("precio_congelado")));
                        }
                    }
                }
                BigDecimal tasa=rs.getBigDecimal("tasa_cambio"); if(tasa==null)tasa=BigDecimal.ONE;
                return new PedidoDto(rs.getInt("id"),rs.getInt("id_sala"),rs.getInt("num_mesa"),rs.getString("tipo_pedido"),
                        rs.getString("estado"),rs.getInt("version_precio"),rs.getBigDecimal("iva_porcentaje"),rs.getBigDecimal("subtotal"),
                        rs.getBigDecimal("iva_monto"),rs.getBigDecimal("total"),tasa,rs.getBigDecimal("subtotal_bs"),
                        rs.getBigDecimal("iva_bs"),rs.getBigDecimal("total_bs"),rs.getString("usuario"),
                        rs.getTimestamp("fecha")==null?null:rs.getTimestamp("fecha").toLocalDateTime().toString(),detalles);
            }
        }
    }

    @Override
    public ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia, String actor,
            Integer idMesonero) {
        String hash = hashSolicitud(solicitud);
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                ClaveEncontrada previa = buscarIdempotencia(con, claveIdempotencia);
                if (previa != null) {
                    validarMismoPayload(previa.hash(), hash);
                    con.commit();
                    return marcarRepetida(previa.resultado());
                }

                BigDecimal tasa = leerConfiguracion(con, "tasa_dolar", "tasa_dolar");
                BigDecimal iva = leerConfiguracion(con, "iva_porcentaje", "iva_porcentaje");
                PedidoMesa pedidoExistente = buscarPedidoMesa(con, solicitud.idSala(), solicitud.numeroMesa());
                bloquearSala(con, solicitud.idSala(), solicitud.numeroMesa());
                if (pedidoExistente == null) {
                    // El bloqueo de sala serializa la creación de la primera cuenta para esa mesa.
                    pedidoExistente = buscarPedidoMesa(con, solicitud.idSala(), solicitud.numeroMesa());
                }
                Integer idPedido = pedidoExistente == null ? null : pedidoExistente.id();
                validarVersionEsperada(solicitud, pedidoExistente);
                List<Linea> existentes = idPedido == null ? new ArrayList<>() : leerDetalles(con, idPedido, iva);
                List<Linea> nuevas = resolverPlatos(con, solicitud.items(), iva);

                int pedido = idPedido == null
                        ? crearPedido(con, solicitud, actor, idMesonero, tasa, iva)
                        : idPedido;
                if (idPedido == null) existentes = new ArrayList<>();
                insertarDetalles(con, pedido, nuevas);
                List<Linea> todas = new ArrayList<>(existentes);
                todas.addAll(nuevas);
                actualizarTotales(con, pedido, actor, idMesonero, tasa, iva, todas);
                long idMarcha = insertarMarcha(con, pedido, actor, nuevas, hash, claveIdempotencia);
                int secuencia = consultarSecuencia(con, idMarcha);
                ResultadoComandaDto resultado = resultadoComanda(con, pedido, solicitud.idSala(),
                        solicitud.numeroMesa(), idMarcha, secuencia,
                        pedidoExistente == null ? 1 : pedidoExistente.version() + 1, false);
                con.commit();
                return resultado;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (esClaveDuplicada(ex)) {
                    ResultadoComandaDto repetida = resolverDuplicado(claveIdempotencia, hash);
                    if (repetida != null) return repetida;
                }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sqlEx) {
                    throw ErroresJdbcBackend.traducirErrorSql("Error registrando comanda", sqlEx);
                }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (ExcepcionApi ex) {
            throw ex;
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error abriendo transacción de comanda", ex);
        }
    }

    private ClaveEncontrada buscarIdempotencia(Connection con, String key) throws SQLException {
        String sql = """
                SELECT m.payload_sha256,m.id,m.id_pedido,m.secuencia,p.id_sala,p.num_mesa,p.version_precio
                FROM comandas_marchas m JOIN pedidos p ON p.id=m.id_pedido
                WHERE m.idempotency_key=? FOR UPDATE
                """;
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                long idMarcha = rs.getLong("id");
                ResultadoComandaDto resultado = resultadoComanda(con, rs.getInt("id_pedido"), rs.getInt("id_sala"),
                        rs.getInt("num_mesa"), idMarcha, rs.getInt("secuencia"), rs.getInt("version_precio"), true);
                return new ClaveEncontrada(rs.getString("payload_sha256"), resultado);
            }
        }
    }

    private BigDecimal leerConfiguracion(Connection con, String claveSistema, String columnaConfig) throws SQLException {
        BigDecimal valor = null;
        try (PreparedStatement ps = con.prepareStatement("SELECT " + columnaConfig + " FROM config ORDER BY id LIMIT 1 FOR UPDATE");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) valor = rs.getBigDecimal(1);
        }
        try (PreparedStatement ps = con.prepareStatement("SELECT valor FROM configuracion_sistema WHERE clave=? FOR UPDATE")) {
            ps.setString(1, claveSistema);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getString(1) != null && !rs.getString(1).isBlank()) {
                    valor = new BigDecimal(rs.getString(1).trim());
                }
            }
        }
        if (valor == null) throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La configuración de " + claveSistema + " no está disponible.");
        return valor;
    }

    private void bloquearSala(Connection con, int sala, int mesa) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT mesas FROM salas WHERE id=? FOR UPDATE")) {
            ps.setInt(1, sala);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala no encontrada: #" + sala);
                if (mesa > rs.getInt(1)) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La mesa solicitada no existe en la sala.");
            }
        }
    }

    private PedidoMesa buscarPedidoMesa(Connection con, int sala, int mesa) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT id,version_precio FROM pedidos WHERE id_sala=? AND num_mesa=? AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
            ps.setInt(1, sala); ps.setInt(2, mesa);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? new PedidoMesa(rs.getInt(1), rs.getInt(2)) : null; }
        }
    }

    private static void validarVersionEsperada(SolicitudComandaDto solicitud, PedidoMesa actual) {
        Integer esperada = solicitud.versionEsperada();
        if (esperada == null) return;
        if (actual == null && esperada != 0) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La mesa está libre y la versión esperada debe ser 0.");
        }
        if (actual != null && esperada != actual.version()) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "La cuenta cambió desde que se consultó. Actualiza los datos antes de enviar la comanda.");
        }
    }

    private List<Linea> resolverPlatos(Connection con, List<ItemComandaDto> items, BigDecimal iva) throws SQLException {
        List<Linea> lineas = new ArrayList<>();
        String sql = "SELECT id,nombre,moneda_base,precio_usd,precio_ves,precio_clasificado,aplica_iva,precio_incluye_iva FROM platos WHERE id=? AND activo=1 FOR UPDATE";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (ItemComandaDto item : items) {
                ps.setInt(1, item.idPlato());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Plato activo no encontrado: #" + item.idPlato());
                    if (!rs.getBoolean("precio_clasificado")) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "El plato '" + rs.getString("nombre") + "' requiere clasificar moneda e IVA antes de venderse.");
                    String moneda = rs.getString("moneda_base");
                    BigDecimal precio = "VES".equalsIgnoreCase(moneda) ? rs.getBigDecimal("precio_ves") : rs.getBigDecimal("precio_usd");
                    Boolean aplica = rs.getBoolean("aplica_iva");
                    boolean incluye = rs.getBoolean("precio_incluye_iva");
                    if (rs.wasNull()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "El plato no tiene clasificación de IVA completa.");
                    lineas.add(new Linea(item.idPlato(), rs.getString("nombre"), precio, item.cantidad(), item.comentario(),
                            moneda, aplica, incluye, iva));
                }
            }
        }
        return lineas;
    }

    private List<Linea> leerDetalles(Connection con, int pedido, BigDecimal iva) throws SQLException {
        List<Linea> lineas = new ArrayList<>();
        String sql = "SELECT id_plato,nombre,precio,cantidad,comentario,COALESCE(moneda_base,'USD') moneda_base,aplica_iva,COALESCE(precio_incluye_iva,0) precio_incluye_iva,COALESCE(iva_porcentaje,?) iva_porcentaje FROM detalle_pedidos WHERE id_pedido=? ORDER BY id FOR UPDATE";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setBigDecimal(1, iva); ps.setInt(2, pedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt("id_plato"); Integer idPlato = rs.wasNull() ? 0 : id;
                    lineas.add(new Linea(idPlato, rs.getString("nombre"), rs.getBigDecimal("precio"), rs.getInt("cantidad"),
                            rs.getString("comentario"), rs.getString("moneda_base"), rs.getBoolean("aplica_iva"),
                            rs.getBoolean("precio_incluye_iva"), rs.getBigDecimal("iva_porcentaje")));
                }
            }
        }
        return lineas;
    }

    private int crearPedido(Connection con, SolicitudComandaDto sol, String actor, Integer idMesonero,
            BigDecimal tasa, BigDecimal iva) throws SQLException {
        String sql = "INSERT INTO pedidos(id_sala,num_mesa,tipo_pedido,subtotal,iva_porcentaje,iva_monto,total,usuario,tasa_cambio,subtotal_bs,iva_bs,total_bs,version_precio,id_mesonero,mesonero_nombre) VALUES(?,?,'MESA',0,?,0,0,?,?,0,0,0,0,?,?)";
        try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, sol.idSala()); ps.setInt(2, sol.numeroMesa()); ps.setBigDecimal(3, iva); ps.setString(4, actor); ps.setBigDecimal(5, tasa);
            if (idMesonero == null) ps.setNull(6, Types.INTEGER); else ps.setInt(6,idMesonero);
            ps.setString(7,actor); ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { if (!rs.next()) throw new SQLException("MySQL no devolvió el ID del pedido."); return rs.getInt(1); }
        }
    }

    private void insertarDetalles(Connection con, int pedido, List<Linea> lineas) throws SQLException {
        String sql = "INSERT INTO detalle_pedidos(nombre,precio,cantidad,comentario,id_pedido,aplica_iva,id_plato,moneda_base,precio_incluye_iva,iva_porcentaje) VALUES(?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (Linea l : lineas) {
                ps.setString(1,l.nombre()); ps.setBigDecimal(2,l.precio()); ps.setInt(3,l.cantidad()); ps.setString(4,l.comentario());
                ps.setInt(5,pedido); ps.setBoolean(6,Boolean.TRUE.equals(l.aplicaIva()));
                if (l.idPlato() > 0) ps.setInt(7,l.idPlato()); else ps.setNull(7,Types.INTEGER);
                ps.setString(8,l.moneda()); ps.setBoolean(9,Boolean.TRUE.equals(l.incluyeIva())); ps.setBigDecimal(10,l.iva()); ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void actualizarTotales(Connection con, int pedido, String actor, Integer idMesonero,
            BigDecimal tasa, BigDecimal iva, List<Linea> lineas) throws SQLException {
        var calculo = CalculadoraMonetariaPedido.calcularPedido(lineas.stream().map(l -> new LineaPedidoCalculo(
                l.precio(), l.cantidad(), l.moneda(), l.aplicaIva(), l.incluyeIva(), l.iva())).toList(), tasa);
        BigDecimal subtotal = calculo.subtotalUsd(); BigDecimal ivaUsd = calculo.ivaUsd(); BigDecimal total = calculo.totalUsd();
        try (PreparedStatement ps = con.prepareStatement("UPDATE pedidos SET subtotal=?,iva_porcentaje=?,iva_monto=?,total=?,tasa_cambio=?,subtotal_bs=?,iva_bs=?,total_bs=?,version_precio=version_precio+1,usuario=?,id_mesonero=?,mesonero_nombre=? WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL")) {
            ps.setBigDecimal(1,subtotal); ps.setBigDecimal(2,iva); ps.setBigDecimal(3,ivaUsd); ps.setBigDecimal(4,total); ps.setBigDecimal(5,tasa);
            ps.setBigDecimal(6,calculo.subtotalVes()); ps.setBigDecimal(7,calculo.ivaVes()); ps.setBigDecimal(8,calculo.totalVes()); ps.setString(9,actor);
            if (idMesonero == null) ps.setNull(10,Types.INTEGER); else ps.setInt(10,idMesonero);
            ps.setString(11,actor); ps.setInt(12,pedido);
            if (ps.executeUpdate()!=1) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"El pedido ya no está pendiente.");
        }
    }

    private long insertarMarcha(Connection con, int pedido, String actor, List<Linea> lineas, String hash, String key) throws SQLException {
        int secuencia;
        try (PreparedStatement ps = con.prepareStatement("SELECT COALESCE(MAX(secuencia),0)+1 FROM comandas_marchas WHERE id_pedido=?")) {
            ps.setInt(1,pedido); try (ResultSet rs=ps.executeQuery()){rs.next();secuencia=rs.getInt(1);}
        }
        long id;
        String sql="INSERT INTO comandas_marchas(id_pedido,secuencia,tipo,actor,idempotency_key,payload_sha256) VALUES(?,?,?, ?,?,?)";
        try(PreparedStatement ps=con.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)){
            ps.setInt(1,pedido);ps.setInt(2,secuencia);ps.setString(3,secuencia==1?"INICIAL":"INCREMENTO");ps.setString(4,actor);ps.setString(5,key);ps.setString(6,hash);ps.executeUpdate();
            try(ResultSet rs=ps.getGeneratedKeys()){if(!rs.next())throw new SQLException("MySQL no devolvió el ID de marcha.");id=rs.getLong(1);}
        }
        String detalle="INSERT INTO comandas_marchas_detalle(id_marcha,accion,nombre,cantidad,comentario,id_plato,moneda_base,precio,aplica_iva,precio_incluye_iva,iva_porcentaje) VALUES(?,'PREPARAR',?,?,?,?,?,?,?,?,?)";
        try(PreparedStatement ps=con.prepareStatement(detalle)){
            for(Linea l:lineas){ps.setLong(1,id);ps.setString(2,l.nombre());ps.setInt(3,l.cantidad());ps.setString(4,l.comentario());ps.setInt(5,l.idPlato());ps.setString(6,l.moneda());ps.setBigDecimal(7,l.precio());ps.setBoolean(8,Boolean.TRUE.equals(l.aplicaIva()));ps.setBoolean(9,Boolean.TRUE.equals(l.incluyeIva()));ps.setBigDecimal(10,l.iva());ps.addBatch();}ps.executeBatch();
        }
        return id;
    }

    private int consultarSecuencia(Connection con, long id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT secuencia FROM comandas_marchas WHERE id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("No se encontró secuencia para la marcha " + id);
                return rs.getInt(1);
            }
        }
    }

    private ResultadoComandaDto resultadoComanda(Connection con, int pedido, int sala, int mesa, long marcha,
            int secuencia, int version, boolean repetida) throws SQLException {
        List<MovimientoComandaDto> movimientos = new ArrayList<>();
        String sql = "SELECT id,accion,nombre,cantidad,comentario,id_plato,moneda_base,precio,aplica_iva,precio_incluye_iva,iva_porcentaje FROM comandas_marchas_detalle WHERE id_marcha=? ORDER BY id";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, marcha);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int rawPlato = rs.getInt("id_plato");
                    Integer idPlato = rs.wasNull() ? null : rawPlato;
                    boolean rawAplica = rs.getBoolean("aplica_iva");
                    Boolean aplica = rs.wasNull() ? null : rawAplica;
                    boolean rawIncluye = rs.getBoolean("precio_incluye_iva");
                    Boolean incluye = rs.wasNull() ? null : rawIncluye;
                    movimientos.add(new MovimientoComandaDto(
                            rs.getString("accion"), rs.getLong("id"), rs.getString("nombre"), rs.getInt("cantidad"),
                            rs.getString("comentario"), idPlato, rs.getString("moneda_base"), rs.getBigDecimal("precio"),
                            aplica, incluye, rs.getBigDecimal("iva_porcentaje")));
                }
            }
        }
        int cantidad = movimientos.stream().mapToInt(MovimientoComandaDto::cantidad).sum();
        String tipo;
        try (PreparedStatement ps = con.prepareStatement("SELECT tipo FROM comandas_marchas WHERE id=?")) {
            ps.setLong(1, marcha);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Marcha no encontrada: " + marcha);
                tipo = rs.getString(1);
            }
        }
        ComandaDto dto = new ComandaDto(marcha, pedido, secuencia, tipo, movimientos);
        return new ResultadoComandaDto(pedido, sala, mesa, cantidad, marcha, secuencia, version, repetida, dto);
    }

    private ResultadoComandaDto resolverDuplicado(String key, String hash) {
        try (Connection con = dataSource.getConnection()) {
            ClaveEncontrada encontrada = buscarIdempotencia(con, key);
            if (encontrada == null) return null;
            validarMismoPayload(encontrada.hash(), hash);
            return marcarRepetida(encontrada.resultado());
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error comprobando idempotencia", ex);
        }
    }

    private static void validarMismoPayload(String previo, String actual) {
        if (!MessageDigest.isEqual(previo.getBytes(StandardCharsets.US_ASCII), actual.getBytes(StandardCharsets.US_ASCII))) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "La clave de idempotencia ya se usó con otra comanda.");
        }
    }

    private static ResultadoComandaDto marcarRepetida(ResultadoComandaDto resultado) {
        return new ResultadoComandaDto(resultado.idPedido(), resultado.idSala(), resultado.numeroMesa(),
                resultado.itemsRecibidos(), resultado.idMarcha(), resultado.secuenciaMarcha(),
                resultado.versionPedido(), true, resultado.comanda());
    }

    private static boolean esClaveDuplicada(Throwable error) {
        for (Throwable actual = error; actual != null; actual = actual.getCause()) {
            if (actual instanceof SQLException sql && sql.getErrorCode() == 1062) return true;
        }
        return false;
    }

    static String hashSolicitud(SolicitudComandaDto solicitud) {
        StringBuilder canonico = new StringBuilder()
                .append(solicitud.idSala()).append('|')
                .append(solicitud.numeroMesa());
        for (ItemComandaDto item : solicitud.items()) {
            canonico.append('|').append(item.idPlato()).append(':').append(item.cantidad()).append(':').append(item.comentario());
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonico.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }
}
