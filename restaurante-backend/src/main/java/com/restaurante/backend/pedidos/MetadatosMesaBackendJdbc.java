package com.restaurante.backend.pedidos;

import com.restaurante.shared.catalogo.MesasUnidasCodec;
import com.restaurante.shared.catalogo.MesasUnidasCodec.MesaRef;
import com.restaurante.shared.catalogo.MetadatosMesaCodec;
import com.restaurante.shared.catalogo.MetadatosMesaCodec.DatosPorLimpiar;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Soporte JDBC transaccional en backend para metadatos operativos efímeros de mesas y pedidos
 * ({@code mesa.por_limpiar.*}, {@code pedido.prefactura.*}, {@code pedido.alias.*}) en
 * {@code configuracion_sistema}, sin modificar el esquema SQL (VERSION_ESQUEMA = 27).
 */
public final class MetadatosMesaBackendJdbc {

    private MetadatosMesaBackendJdbc() {}

    /** Lee la bandera operativa {@code mesa_estado_por_limpiar} (default {@code false}). */
    public static boolean estaHabilitadoPorLimpiar(Connection con) throws SQLException {
        String val = leerValor(con, CatalogoConfiguracionOperativa.MESA_ESTADO_POR_LIMPIAR);
        return "1".equals(val) || "true".equalsIgnoreCase(val);
    }

    /**
     * Si {@code mesa_estado_por_limpiar = 1}, marca {@code mesa.por_limpiar.<idSala>.<numMesa>}
     * en la mesa principal y en las mesas anexas liberadas al cobrar.
     */
    public static void marcarPorLimpiarSiHabilitado(
            Connection con,
            int idPedido,
            int idSalaPrincipal,
            int numMesaPrincipal,
            List<MesaRef> anexasLiberadas,
            String actor) throws SQLException {
        if (!estaHabilitadoPorLimpiar(con)) return;
        long ahora = System.currentTimeMillis();
        String valor = MetadatosMesaCodec.codificarPorLimpiar(ahora, actor, idPedido);
        if (idSalaPrincipal > 0 && numMesaPrincipal > 0) {
            upsertClave(con, MetadatosMesaCodec.clavePorLimpiar(idSalaPrincipal, numMesaPrincipal),
                    valor, "Mesa pendiente por limpiar tras cobro pedido #" + idPedido);
        }
        if (anexasLiberadas != null) {
            for (MesaRef ref : anexasLiberadas) {
                if (ref != null && ref.idSala() > 0 && ref.numMesa() > 0) {
                    upsertClave(con, MetadatosMesaCodec.clavePorLimpiar(ref.idSala(), ref.numMesa()),
                            valor, "Mesa anexa pendiente por limpiar tras cobro pedido #" + idPedido);
                }
            }
        }
    }

    /** Limpia la marca {@code mesa.por_limpiar.<idSala>.<numMesa>} de forma idempotente. */
    public static boolean marcarMesaLista(Connection con, int idSala, int numMesa) throws SQLException {
        if (idSala <= 0 || numMesa <= 0) return false;
        return borrarClave(con, MetadatosMesaCodec.clavePorLimpiar(idSala, numMesa));
    }

    /** Auto-limpia la marca {@code por_limpiar} al abrir o mover un pedido hacia esta mesa. */
    public static void limpiarPorLimpiarAlAbrir(Connection con, int idSala, int numMesa) throws SQLException {
        if (idSala <= 0 || numMesa <= 0) return;
        borrarClave(con, MetadatosMesaCodec.clavePorLimpiar(idSala, numMesa));
    }

    /** Consulta en lote todas las mesas marcadas {@code por_limpiar} (opcionalmente filtradas por sala). */
    public static Map<Integer, Map<Integer, DatosPorLimpiar>> consultarPorLimpiar(Connection con, Integer idSalaFiltro)
            throws SQLException {
        String prefijo = (idSalaFiltro != null && idSalaFiltro > 0)
                ? MetadatosMesaCodec.clavePorLimpiarPrefijoSala(idSalaFiltro) + "%"
                : MetadatosMesaCodec.PREFIJO_POR_LIMPIAR + "%";
        Map<Integer, Map<Integer, DatosPorLimpiar>> res = new LinkedHashMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE ?")) {
            if (ps == null) return Collections.emptyMap();
            ps.setString(1, prefijo);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs == null) return Collections.emptyMap();
                while (rs.next()) {
                    DatosPorLimpiar datos = MetadatosMesaCodec.parsearPorLimpiar(
                            rs.getString("clave"), rs.getString("valor"));
                    if (datos != null) {
                        res.computeIfAbsent(datos.idSala(), k -> new LinkedHashMap<>())
                                .put(datos.numMesa(), datos);
                    }
                }
            }
        }
        return res;
    }

    /** Elimina todos los metadatos por-pedido ({@code pedido.prefactura.<id>}, {@code pedido.alias.<id>}) al cerrar. */
    public static void limpiarMetadatosPedido(Connection con, int idPedido) throws SQLException {
        if (idPedido <= 0) return;
        borrarClave(con, MetadatosMesaCodec.clavePreFactura(idPedido));
        borrarClave(con, MetadatosMesaCodec.claveAlias(idPedido));
    }

    /**
     * Persiste la marca de pre-factura del pedido una sola vez ({@code INSERT IGNORE} — primera emisión).
     * Devuelve el timestamp en milisegundos persistido (el original si ya existía).
     */
    public static long marcarPreFacturaPrimeraVez(Connection con, int idPedido) throws SQLException {
        if (idPedido <= 0) {
            throw new com.restaurante.shared.error.ExcepcionApi(
                    com.restaurante.shared.error.CodigoErrorApi.VALIDACION, "El pedido debe ser válido.");
        }
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT estado, cerrada_en FROM pedidos WHERE id = ?")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new com.restaurante.shared.error.ExcepcionApi(
                            com.restaurante.shared.error.CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                }
                if (!"PENDIENTE".equalsIgnoreCase(rs.getString("estado")) || rs.getTimestamp("cerrada_en") != null) {
                    throw new com.restaurante.shared.error.ExcepcionApi(
                            com.restaurante.shared.error.CodigoErrorApi.CONFLICTO, "El pedido ya no está pendiente.");
                }
            }
        }
        String clave = MetadatosMesaCodec.clavePreFactura(idPedido);
        long ahora = System.currentTimeMillis();
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT IGNORE INTO configuracion_sistema(clave, valor, descripcion) VALUES(?,?,?)")) {
            ps.setString(1, clave);
            ps.setString(2, String.valueOf(ahora));
            ps.setString(3, "Marca de primera pre-factura emitida para pedido #" + idPedido);
            ps.executeUpdate();
        }
        Long guardado = MetadatosMesaCodec.parsearEpochMs(leerValor(con, clave));
        return guardado != null ? guardado : ahora;
    }

    /** Consulta en lote todas las pre-facturas activas ({@code idPedido -> epochMs}). */
    public static Map<Integer, Long> consultarPreFacturasActivas(Connection con) throws SQLException {
        Map<Integer, Long> res = new LinkedHashMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE ?")) {
            if (ps == null) return Collections.emptyMap();
            ps.setString(1, MetadatosMesaCodec.PREFIJO_PREFACTURA + "%");
            try (ResultSet rs = ps.executeQuery()) {
                if (rs == null) return Collections.emptyMap();
                while (rs.next()) {
                    Integer idPed = MetadatosMesaCodec.parsearIdPedidoDeClave(
                            rs.getString("clave"), MetadatosMesaCodec.PREFIJO_PREFACTURA);
                    Long ts = MetadatosMesaCodec.parsearEpochMs(rs.getString("valor"));
                    if (idPed != null && ts != null) {
                        res.put(idPed, ts);
                    }
                }
            }
        }
        return res;
    }

    public static int leerUmbralEsperaMin(Connection con) throws SQLException {
        return leerEnteroPositivoOCero(con, CatalogoConfiguracionOperativa.MESA_ALERTA_ESPERA_MIN, 45);
    }

    public static int leerUmbralCuentaMin(Connection con) throws SQLException {
        return leerEnteroPositivoOCero(con, CatalogoConfiguracionOperativa.MESA_ALERTA_CUENTA_MIN, 15);
    }

    /** Guarda o elimina (si vacío) el alias corto sanitizado de un pedido PENDIENTE abierto. */
    public static String guardarAlias(Connection con, int idPedido, String aliasCrudo) throws SQLException {
        if (idPedido <= 0) {
            throw new com.restaurante.shared.error.ExcepcionApi(
                    com.restaurante.shared.error.CodigoErrorApi.VALIDACION, "El pedido debe ser válido.");
        }
        String alias = com.restaurante.shared.catalogo.AliasMesaSanitizador.validarYNormalizar(aliasCrudo);
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT estado, cerrada_en FROM pedidos WHERE id = ?")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new com.restaurante.shared.error.ExcepcionApi(
                            com.restaurante.shared.error.CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                }
                if (!"PENDIENTE".equalsIgnoreCase(rs.getString("estado")) || rs.getTimestamp("cerrada_en") != null) {
                    throw new com.restaurante.shared.error.ExcepcionApi(
                            com.restaurante.shared.error.CodigoErrorApi.CONFLICTO, "La cuenta ya no está abierta.");
                }
            }
        }
        String clave = MetadatosMesaCodec.claveAlias(idPedido);
        if (alias.isEmpty()) {
            borrarClave(con, clave);
        } else {
            upsertClave(con, clave, alias, "Alias corto de grupo para pedido #" + idPedido);
        }
        return alias;
    }

    /** Consulta en lote todos los alias activos ({@code idPedido -> alias}). */
    public static Map<Integer, String> consultarAliasActivos(Connection con) throws SQLException {
        Map<Integer, String> res = new LinkedHashMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE ?")) {
            if (ps == null) return Collections.emptyMap();
            ps.setString(1, MetadatosMesaCodec.PREFIJO_ALIAS + "%");
            try (ResultSet rs = ps.executeQuery()) {
                if (rs == null) return Collections.emptyMap();
                while (rs.next()) {
                    Integer idPed = MetadatosMesaCodec.parsearIdPedidoDeClave(
                            rs.getString("clave"), MetadatosMesaCodec.PREFIJO_ALIAS);
                    String val = rs.getString("valor");
                    if (idPed != null && val != null && !val.isBlank()) {
                        res.put(idPed, val.trim());
                    }
                }
            }
        }
        return res;
    }

    /** En fusión de mesas: si el destino no tiene alias y el origen sí, lo hereda; siempre limpia metadatos del origen. */
    public static void heredarAliasYLimpiarOrigenEnFusion(Connection con, int idPedidoOrigen, int idPedidoDestino)
            throws SQLException {
        if (idPedidoOrigen <= 0 || idPedidoDestino <= 0) return;
        String aliasOrig = leerValor(con, MetadatosMesaCodec.claveAlias(idPedidoOrigen));
        String aliasDest = leerValor(con, MetadatosMesaCodec.claveAlias(idPedidoDestino));
        if ((aliasDest == null || aliasDest.isBlank()) && aliasOrig != null && !aliasOrig.isBlank()) {
            upsertClave(con, MetadatosMesaCodec.claveAlias(idPedidoDestino), aliasOrig.trim(),
                    "Alias heredado desde pedido #" + idPedidoOrigen);
        }
        limpiarMetadatosPedido(con, idPedidoOrigen);
    }

    private static int leerEnteroPositivoOCero(Connection con, String clave, int defecto) throws SQLException {
        String raw = leerValor(con, clave);
        if (raw == null || raw.isBlank()) return defecto;
        try {
            int v = Integer.parseInt(raw.trim());
            return Math.max(0, v);
        } catch (NumberFormatException ex) {
            return defecto;
        }
    }

    /** Purga defensiva de claves efímeras huérfanas (sin pedido PENDIENTE abierto). */
    public static int purgarClavesOperativasHuerfanas(Connection con) throws SQLException {
        int borradas = 0;
        String[] prefijos = {
                MetadatosMesaCodec.PREFIJO_ALIAS,
                MetadatosMesaCodec.PREFIJO_PREFACTURA,
                MesasUnidasCodec.PREFIJO_PEDIDO_MESAS_UNIDAS
        };
        for (String prefijo : prefijos) {
            try (PreparedStatement ps = con.prepareStatement(
                    "DELETE FROM configuracion_sistema WHERE clave LIKE ? "
                            + "AND CAST(SUBSTRING(clave, ?) AS UNSIGNED) NOT IN "
                            + "(SELECT id FROM pedidos WHERE estado = 'PENDIENTE' AND cerrada_en IS NULL)")) {
                ps.setString(1, prefijo + "%");
                ps.setInt(2, prefijo.length() + 1);
                borradas += ps.executeUpdate();
            }
        }
        return borradas;
    }

    static String leerValor(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave = ?")) {
            if (ps == null) return null;
            ps.setString(1, clave);
            try (ResultSet rs = ps.executeQuery()) {
                return (rs != null && rs.next()) ? rs.getString("valor") : null;
            }
        }
    }

    static void upsertClave(Connection con, String clave, String valor, String descripcion) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO configuracion_sistema(clave, valor, descripcion) VALUES(?,?,?) "
                        + "ON DUPLICATE KEY UPDATE valor=VALUES(valor), descripcion=VALUES(descripcion), "
                        + "actualizado_en=CURRENT_TIMESTAMP")) {
            ps.setString(1, clave);
            ps.setString(2, valor);
            ps.setString(3, descripcion);
            ps.executeUpdate();
        }
    }

    static boolean borrarClave(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM configuracion_sistema WHERE clave = ?")) {
            if (ps == null) return false;
            ps.setString(1, clave);
            return ps.executeUpdate() > 0;
        }
    }
}
