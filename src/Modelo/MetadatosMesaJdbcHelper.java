package Modelo;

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
 * Soporte JDBC transaccional en monolito para metadatos operativos efímeros de mesas y pedidos
 * en {@code configuracion_sistema} sin cambios de esquema (VERSION_ESQUEMA = 27).
 * Paridad estricta con {@code MetadatosMesaBackendJdbc}.
 */
public final class MetadatosMesaJdbcHelper {

    private MetadatosMesaJdbcHelper() {}

    public static boolean estaHabilitadoPorLimpiar(Connection con) throws SQLException {
        String val = leerValorSeguro(con, CatalogoConfiguracionOperativa.MESA_ESTADO_POR_LIMPIAR);
        return "1".equals(val) || "true".equalsIgnoreCase(val);
    }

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
            upsertClaveSeguro(con, MetadatosMesaCodec.clavePorLimpiar(idSalaPrincipal, numMesaPrincipal),
                    valor, "Mesa pendiente por limpiar tras cobro pedido #" + idPedido);
        }
        if (anexasLiberadas != null) {
            for (MesaRef ref : anexasLiberadas) {
                if (ref != null && ref.idSala() > 0 && ref.numMesa() > 0) {
                    upsertClaveSeguro(con, MetadatosMesaCodec.clavePorLimpiar(ref.idSala(), ref.numMesa()),
                            valor, "Mesa anexa pendiente por limpiar tras cobro pedido #" + idPedido);
                }
            }
        }
    }

    public static boolean marcarMesaLista(Connection con, int idSala, int numMesa) throws SQLException {
        if (idSala <= 0 || numMesa <= 0) return false;
        return borrarClaveSeguro(con, MetadatosMesaCodec.clavePorLimpiar(idSala, numMesa));
    }

    public static void limpiarPorLimpiarAlAbrir(Connection con, int idSala, int numMesa) throws SQLException {
        if (idSala <= 0 || numMesa <= 0) return;
        borrarClaveSeguro(con, MetadatosMesaCodec.clavePorLimpiar(idSala, numMesa));
    }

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
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return Collections.emptyMap();
            throw ex;
        }
        return res;
    }

    public static void limpiarMetadatosPedido(Connection con, int idPedido) throws SQLException {
        if (idPedido <= 0) return;
        borrarClaveSeguro(con, MetadatosMesaCodec.clavePreFactura(idPedido));
        borrarClaveSeguro(con, MetadatosMesaCodec.claveAlias(idPedido));
    }

    public static long marcarPreFacturaPrimeraVez(Connection con, int idPedido) throws SQLException {
        if (idPedido <= 0) return 0L;
        String clave = MetadatosMesaCodec.clavePreFactura(idPedido);
        long ahora = System.currentTimeMillis();
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT IGNORE INTO configuracion_sistema(clave, valor, descripcion) VALUES(?,?,?)")) {
            if (ps != null) {
                ps.setString(1, clave);
                ps.setString(2, String.valueOf(ahora));
                ps.setString(3, "Marca de primera pre-factura emitida para pedido #" + idPedido);
                ps.executeUpdate();
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return ahora;
            throw ex;
        }
        Long guardado = MetadatosMesaCodec.parsearEpochMs(leerValorSeguro(con, clave));
        return guardado != null ? guardado : ahora;
    }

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
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return Collections.emptyMap();
            throw ex;
        }
        return res;
    }

    public static int leerUmbralEsperaMin(Connection con) throws SQLException {
        return leerEnteroPositivoOCero(con, CatalogoConfiguracionOperativa.MESA_ALERTA_ESPERA_MIN, 45);
    }

    public static int leerUmbralCuentaMin(Connection con) throws SQLException {
        return leerEnteroPositivoOCero(con, CatalogoConfiguracionOperativa.MESA_ALERTA_CUENTA_MIN, 15);
    }

    public static String guardarAlias(Connection con, int idPedido, String aliasCrudo) throws SQLException {
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El pedido debe ser válido.");
        }
        String alias;
        try {
            alias = com.restaurante.shared.catalogo.AliasMesaSanitizador.validarYNormalizar(aliasCrudo);
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
        String clave = MetadatosMesaCodec.claveAlias(idPedido);
        if (alias.isEmpty()) {
            borrarClaveSeguro(con, clave);
        } else {
            upsertClaveSeguro(con, clave, alias, "Alias corto de grupo para pedido #" + idPedido);
        }
        return alias;
    }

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
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return Collections.emptyMap();
            throw ex;
        }
        return res;
    }

    public static void heredarAliasYLimpiarOrigenEnFusion(Connection con, int idPedidoOrigen, int idPedidoDestino)
            throws SQLException {
        if (idPedidoOrigen <= 0 || idPedidoDestino <= 0) return;
        String aliasOrig = leerValorSeguro(con, MetadatosMesaCodec.claveAlias(idPedidoOrigen));
        String aliasDest = leerValorSeguro(con, MetadatosMesaCodec.claveAlias(idPedidoDestino));
        if ((aliasDest == null || aliasDest.isBlank()) && aliasOrig != null && !aliasOrig.isBlank()) {
            upsertClaveSeguro(con, MetadatosMesaCodec.claveAlias(idPedidoDestino), aliasOrig.trim(),
                    "Alias heredado desde pedido #" + idPedidoOrigen);
        }
        limpiarMetadatosPedido(con, idPedidoOrigen);
    }

    private static int leerEnteroPositivoOCero(Connection con, String clave, int defecto) throws SQLException {
        String raw = leerValorSeguro(con, clave);
        if (raw == null || raw.isBlank()) return defecto;
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ex) {
            return defecto;
        }
    }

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
            } catch (SQLException ex) {
                if (ex.getErrorCode() == 1146) return borradas;
                throw ex;
            }
        }
        return borradas;
    }

    static String leerValorSeguro(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave = ?")) {
            if (ps == null) return null;
            ps.setString(1, clave);
            try (ResultSet rs = ps.executeQuery()) {
                return (rs != null && rs.next()) ? rs.getString("valor") : null;
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return null;
            throw ex;
        }
    }

    static void upsertClaveSeguro(Connection con, String clave, String valor, String descripcion) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO configuracion_sistema(clave, valor, descripcion) VALUES(?,?,?) "
                        + "ON DUPLICATE KEY UPDATE valor=VALUES(valor), descripcion=VALUES(descripcion), "
                        + "actualizado_en=CURRENT_TIMESTAMP")) {
            if (ps == null) return;
            ps.setString(1, clave);
            ps.setString(2, valor);
            ps.setString(3, descripcion);
            ps.executeUpdate();
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return;
            throw ex;
        }
    }

    static boolean borrarClaveSeguro(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM configuracion_sistema WHERE clave = ?")) {
            if (ps == null) return false;
            ps.setString(1, clave);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return false;
            throw ex;
        }
    }
}
