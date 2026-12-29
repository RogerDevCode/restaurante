package Modelo;

import com.restaurante.shared.catalogo.MesasUnidasCodec;
import com.restaurante.shared.catalogo.MesasUnidasCodec.MesaRef;
import com.restaurante.shared.dto.MesaUnidaDto;
import com.restaurante.shared.dto.ResultadoDesvincularMesaDto;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Soporte JDBC transaccional en el monolito para mesas unidas físicamente en {@code configuracion_sistema}
 * sin cambios de esquema (VERSION_ESQUEMA = 27). Paridad estricta con {@code MesasUnidasBackendJdbc}.
 */
public final class MesasUnidasJdbcHelper {

    private MesasUnidasJdbcHelper() {}

    public static void verificarMesaNoUnidaFisicamente(Connection con, int idSala, int numMesa) throws SQLException {
        if (idSala <= 0 || numMesa <= 0) return;
        String clave = MesasUnidasCodec.claveMesa(idSala, numMesa);
        String valor = leerClaveForUpdateSeguro(con, clave);
        if (valor == null) return;

        MesaUnidaDto vinculo = MesasUnidasCodec.parsearEntradaMesa(clave, valor);
        if (vinculo == null) {
            borrarClaveSeguro(con, clave);
            return;
        }
        if (esPedidoPendienteAbierto(con, vinculo.idPedidoPrincipal())) {
            throw ErrorAplicacionException.validacion(
                    "La mesa " + numMesa + " está unida físicamente a la cuenta #"
                            + vinculo.idPedidoPrincipal() + " (Mesa " + vinculo.numMesaPrincipal()
                            + "). Pague la cuenta principal o desvincule la mesa primero.");
        }
        borrarClaveSeguro(con, clave);
        quitarDeIndicePedido(con, vinculo.idPedidoPrincipal(), new MesaRef(idSala, numMesa));
    }

    public static void vincularYTransferirEnFusion(
            Connection con,
            int idPedidoOrigen,
            int idSalaOrigen,
            int numMesaOrigen,
            int idPedidoDestino,
            int idSalaDestino,
            int numMesaDestino,
            boolean mantenerMesaOrigenOcupada) throws SQLException {
        int primero = Math.min(idPedidoOrigen, idPedidoDestino);
        int segundo = Math.max(idPedidoOrigen, idPedidoDestino);
        String valPrimero = leerClaveForUpdateSeguro(con, MesasUnidasCodec.clavePedido(primero));
        String valSegundo = leerClaveForUpdateSeguro(con, MesasUnidasCodec.clavePedido(segundo));

        String valOrig = (primero == idPedidoOrigen) ? valPrimero : valSegundo;
        String valDest = (primero == idPedidoDestino) ? valPrimero : valSegundo;

        TreeSet<MesaRef> refsOrig = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(valOrig));
        for (MesaUnidaDto u : buscarPorPedidoPrincipalForUpdate(con, idPedidoOrigen)) {
            refsOrig.add(new MesaRef(u.idSalaSecundaria(), u.numMesaSecundaria()));
        }

        if (!mantenerMesaOrigenOcupada) {
            for (MesaRef r : refsOrig) {
                borrarClaveSiPerteneceA(con, MesasUnidasCodec.claveMesa(r.idSala(), r.numMesa()), idPedidoOrigen);
            }
            borrarClaveSeguro(con, MesasUnidasCodec.clavePedido(idPedidoOrigen));
            return;
        }

        TreeSet<MesaRef> refsDest = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(valDest));
        MesaRef refDestino = new MesaRef(idSalaDestino, numMesaDestino);
        MesaRef refOrigen = new MesaRef(idSalaOrigen, numMesaOrigen);
        String nuevoValor = MesasUnidasCodec.codificarValorMesa(idPedidoDestino, idSalaDestino, numMesaDestino);

        refsOrig.add(refOrigen);
        refsOrig.remove(refDestino);
        for (MesaRef r : refsOrig) {
            upsertClave(con, MesasUnidasCodec.claveMesa(r.idSala(), r.numMesa()), nuevoValor,
                    "Mesa secundaria unida físicamente al pedido #" + idPedidoDestino);
            refsDest.add(r);
        }
        refsDest.remove(refDestino);

        borrarClaveSeguro(con, MesasUnidasCodec.clavePedido(idPedidoOrigen));
        if (!refsDest.isEmpty()) {
            upsertClave(con, MesasUnidasCodec.clavePedido(idPedidoDestino),
                    MesasUnidasCodec.codificarListaMesas(refsDest),
                    "Índice de mesas secundarias unidas al pedido #" + idPedidoDestino);
        }
    }

    public static int liberarMesasUnidasDePedido(Connection con, int idPedido) throws SQLException {
        if (idPedido <= 0) return 0;
        String claveIdx = MesasUnidasCodec.clavePedido(idPedido);
        String valIdx = leerClaveForUpdateSeguro(con, claveIdx);
        TreeSet<MesaRef> refs = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(valIdx));
        for (MesaUnidaDto u : buscarPorPedidoPrincipalForUpdate(con, idPedido)) {
            refs.add(new MesaRef(u.idSalaSecundaria(), u.numMesaSecundaria()));
        }
        int liberadas = 0;
        for (MesaRef r : refs) {
            if (borrarClaveSiPerteneceA(con, MesasUnidasCodec.claveMesa(r.idSala(), r.numMesa()), idPedido)) {
                liberadas++;
            }
        }
        borrarClaveSeguro(con, claveIdx);
        return liberadas;
    }

    public static ResultadoDesvincularMesaDto desvincularMesa(
            Connection con, int idSala, int numMesa, String actor) throws SQLException {
        String clave = MesasUnidasCodec.claveMesa(idSala, numMesa);
        String valor = leerClaveForUpdateSeguro(con, clave);
        if (valor == null) {
            return new ResultadoDesvincularMesaDto(idSala, numMesa, 0, false);
        }
        MesaUnidaDto vinculo = MesasUnidasCodec.parsearEntradaMesa(clave, valor);
        borrarClaveSeguro(con, clave);
        if (vinculo == null) {
            return new ResultadoDesvincularMesaDto(idSala, numMesa, 0, false);
        }
        quitarDeIndicePedido(con, vinculo.idPedidoPrincipal(), new MesaRef(idSala, numMesa));

        String motivo = "Mesa secundaria liberada manualmente: Sala #" + idSala + " M-" + numMesa;
        if (motivo.length() > 255) motivo = motivo.substring(0, 255);
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) "
                        + "VALUES (?, 'DESVINCULAR_MESA', ?, ?, CURRENT_TIMESTAMP)")) {
            ps.setInt(1, vinculo.idPedidoPrincipal());
            ps.setString(2, motivo);
            ps.setString(3, (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema");
            ps.executeUpdate();
        }
        return new ResultadoDesvincularMesaDto(idSala, numMesa, vinculo.idPedidoPrincipal(), true);
    }

    public static Map<Integer, Map<Integer, MesaUnidaDto>> consultarActivas(Connection con, Integer idSalaFiltro)
            throws SQLException {
        String prefijo = (idSalaFiltro != null && idSalaFiltro > 0)
                ? MesasUnidasCodec.claveMesaPrefijoSala(idSalaFiltro) + "%"
                : MesasUnidasCodec.PREFIJO_MESA_UNIDA + "%";
        List<MesaUnidaDto> candidatas = new ArrayList<>();
        Set<Integer> pedidos = new HashSet<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE ?")) {
            if (ps == null) return Collections.emptyMap();
            ps.setString(1, prefijo);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs == null) return Collections.emptyMap();
                while (rs.next()) {
                    MesaUnidaDto dto = MesasUnidasCodec.parsearEntradaMesa(rs.getString("clave"), rs.getString("valor"));
                    if (dto != null) {
                        candidatas.add(dto);
                        pedidos.add(dto.idPedidoPrincipal());
                    }
                }
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return Collections.emptyMap();
            throw ex;
        }
        if (candidatas.isEmpty()) return Collections.emptyMap();

        Set<Integer> activos = consultarPedidosPendientesAbiertos(con, pedidos);
        if (activos.isEmpty()) return Collections.emptyMap();

        Map<Integer, Map<Integer, MesaUnidaDto>> res = new LinkedHashMap<>();
        for (MesaUnidaDto dto : candidatas) {
            if (activos.contains(dto.idPedidoPrincipal())) {
                res.computeIfAbsent(dto.idSalaSecundaria(), k -> new LinkedHashMap<>())
                        .put(dto.numMesaSecundaria(), dto);
            }
        }
        return res;
    }

    public static int maxMesaUnidaActivaEnSala(Connection con, int idSala) throws SQLException {
        Map<Integer, MesaUnidaDto> enSala = consultarActivas(con, idSala).getOrDefault(idSala, Map.of());
        int max = 0;
        for (int n : enSala.keySet()) max = Math.max(max, n);
        return max;
    }

    private static String leerClaveForUpdateSeguro(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave=? FOR UPDATE")) {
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

    private static void upsertClave(Connection con, String clave, String valor, String desc) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE valor = VALUES(valor), descripcion = VALUES(descripcion), actualizado_en = CURRENT_TIMESTAMP")) {
            ps.setString(1, clave);
            ps.setString(2, valor);
            ps.setString(3, desc);
            ps.executeUpdate();
        }
    }

    private static void borrarClaveSeguro(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM configuracion_sistema WHERE clave=?")) {
            ps.setString(1, clave);
            ps.executeUpdate();
        } catch (SQLException ex) {
            if (ex.getErrorCode() != 1146) throw ex;
        }
    }

    private static boolean borrarClaveSiPerteneceA(Connection con, String clave, int idPedidoPrincipal)
            throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM configuracion_sistema WHERE clave=? AND valor LIKE ?")) {
            ps.setString(1, clave);
            ps.setString(2, idPedidoPrincipal + "|%");
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1146) return false;
            throw ex;
        }
    }

    private static void quitarDeIndicePedido(Connection con, int idPedidoPrincipal, MesaRef objetivo) throws SQLException {
        if (idPedidoPrincipal <= 0) return;
        String claveIdx = MesasUnidasCodec.clavePedido(idPedidoPrincipal);
        String actual = leerClaveForUpdateSeguro(con, claveIdx);
        if (actual == null) return;
        TreeSet<MesaRef> refs = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(actual));
        if (!refs.remove(objetivo)) return;
        if (refs.isEmpty()) {
            borrarClaveSeguro(con, claveIdx);
        } else {
            upsertClave(con, claveIdx, MesasUnidasCodec.codificarListaMesas(refs),
                    "Índice de mesas secundarias unidas al pedido #" + idPedidoPrincipal);
        }
    }

    private static List<MesaUnidaDto> buscarPorPedidoPrincipalForUpdate(Connection con, int idPedidoPrincipal)
            throws SQLException {
        List<MesaUnidaDto> out = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clave, valor FROM configuracion_sistema WHERE clave LIKE ? AND valor LIKE ? FOR UPDATE")) {
            ps.setString(1, MesasUnidasCodec.PREFIJO_MESA_UNIDA + "%");
            ps.setString(2, idPedidoPrincipal + "|%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MesaUnidaDto dto = MesasUnidasCodec.parsearEntradaMesa(rs.getString("clave"), rs.getString("valor"));
                    if (dto != null && dto.idPedidoPrincipal() == idPedidoPrincipal) out.add(dto);
                }
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() != 1146) throw ex;
        }
        return out;
    }

    private static boolean esPedidoPendienteAbierto(Connection con, int idPedido) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT 1 FROM pedidos WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static Set<Integer> consultarPedidosPendientesAbiertos(Connection con, Set<Integer> ids) throws SQLException {
        if (ids.isEmpty()) return Set.of();
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        Set<Integer> activos = new HashSet<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id FROM pedidos WHERE estado='PENDIENTE' AND cerrada_en IS NULL AND id IN (" + placeholders + ")")) {
            int i = 1;
            for (Integer id : ids) ps.setInt(i++, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) activos.add(rs.getInt("id"));
            }
        }
        return activos;
    }
}
