package com.restaurante.backend.pedidos;

import com.restaurante.shared.catalogo.MesasUnidasCodec;
import com.restaurante.shared.catalogo.MesasUnidasCodec.MesaRef;
import com.restaurante.shared.dto.MesaUnidaDto;
import com.restaurante.shared.dto.ResultadoDesvincularMesaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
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
 * Soporte JDBC transaccional en backend para mesas unidas físicamente en {@code configuracion_sistema}
 * sin modificaciones de esquema (VERSION_ESQUEMA = 27).
 */
public final class MesasUnidasBackendJdbc {

    private MesasUnidasBackendJdbc() {}

    /**
     * Verifica con {@code FOR UPDATE} que la mesa no esté vinculada físicamente a otra cuenta abierta.
     * Si el vínculo apunta a un pedido ya cerrado o inexistente, lo auto-limpia de forma defensiva.
     */
    public static void verificarMesaNoUnidaFisicamente(Connection con, int idSala, int numMesa) throws SQLException {
        if (idSala <= 0 || numMesa <= 0) return;
        String clave = MesasUnidasCodec.claveMesa(idSala, numMesa);
        String valor = leerClaveForUpdate(con, clave);
        if (valor == null) return;

        MesaUnidaDto vinculo = MesasUnidasCodec.parsearEntradaMesa(clave, valor);
        if (vinculo == null) {
            borrarClave(con, clave);
            return;
        }
        if (esPedidoPendienteAbierto(con, vinculo.idPedidoPrincipal())) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "La mesa " + numMesa + " está unida físicamente a la cuenta #"
                            + vinculo.idPedidoPrincipal() + " (Mesa " + vinculo.numMesaPrincipal()
                            + "). Pague la cuenta principal o desvincule la mesa primero.");
        }
        // Auto-reparación defensiva de vínculo huérfano
        borrarClave(con, clave);
        quitarDeIndicePedido(con, vinculo.idPedidoPrincipal(), new MesaRef(idSala, numMesa));
    }

    /**
     * Actualiza los vínculos físicos dentro de la transacción de {@code unirMesas}.
     * Soporta fusiones en cadena (M5 -> M2 -> M1) re-apuntando las secundarias previas del origen.
     */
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
        String clavePedPrimero = MesasUnidasCodec.clavePedido(primero);
        String clavePedSegundo = MesasUnidasCodec.clavePedido(segundo);
        String valPrimero = leerClaveForUpdate(con, clavePedPrimero);
        String valSegundo = leerClaveForUpdate(con, clavePedSegundo);

        String valOrig = (primero == idPedidoOrigen) ? valPrimero : valSegundo;
        String valDest = (primero == idPedidoDestino) ? valPrimero : valSegundo;

        TreeSet<MesaRef> refsOrig = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(valOrig));
        // Defensa adicional por si había alguna entrada sin índice
        for (MesaUnidaDto u : buscarPorPedidoPrincipalForUpdate(con, idPedidoOrigen)) {
            refsOrig.add(new MesaRef(u.idSalaSecundaria(), u.numMesaSecundaria()));
        }

        if (!mantenerMesaOrigenOcupada) {
            // El grupo se mudó de mesa: liberar cualquier secundaria previa atada al origen
            for (MesaRef r : refsOrig) {
                borrarClaveSiPerteneceA(con, MesasUnidasCodec.claveMesa(r.idSala(), r.numMesa()), idPedidoOrigen);
            }
            borrarClave(con, MesasUnidasCodec.clavePedido(idPedidoOrigen));
            return;
        }

        TreeSet<MesaRef> refsDest = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(valDest));
        MesaRef refDestino = new MesaRef(idSalaDestino, numMesaDestino);
        MesaRef refOrigen = new MesaRef(idSalaOrigen, numMesaOrigen);
        String nuevoValor = MesasUnidasCodec.codificarValorMesa(idPedidoDestino, idSalaDestino, numMesaDestino);

        // Re-apuntar secundarias previas del origen + vincular la mesa origen actual
        refsOrig.add(refOrigen);
        refsOrig.remove(refDestino);
        for (MesaRef r : refsOrig) {
            upsertClave(con, MesasUnidasCodec.claveMesa(r.idSala(), r.numMesa()), nuevoValor,
                    "Mesa secundaria unida físicamente al pedido #" + idPedidoDestino);
            refsDest.add(r);
        }
        refsDest.remove(refDestino);

        borrarClave(con, MesasUnidasCodec.clavePedido(idPedidoOrigen));
        if (!refsDest.isEmpty()) {
            upsertClave(con, MesasUnidasCodec.clavePedido(idPedidoDestino),
                    MesasUnidasCodec.codificarListaMesas(refsDest),
                    "Índice de mesas secundarias unidas al pedido #" + idPedidoDestino);
        }
    }

    /**
     * Libera todas las mesas secundarias vinculadas a {@code idPedido} dentro de la transacción actual
     * (cobro, anulación por fuga, cortesía, cambio de mesa del principal o cierre por transferencia total).
     */
    public static int liberarMesasUnidasDePedido(Connection con, int idPedido) throws SQLException {
        if (idPedido <= 0) return 0;
        String claveIdx = MesasUnidasCodec.clavePedido(idPedido);
        String valIdx = leerClaveForUpdate(con, claveIdx);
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
        borrarClave(con, claveIdx);
        return liberadas;
    }

    /**
     * Desvincula manualmente una mesa secundaria y registra auditoría sobre el pedido principal.
     */
    public static ResultadoDesvincularMesaDto desvincularMesa(
            Connection con, int idSala, int numMesa, String actor) throws SQLException {
        String clave = MesasUnidasCodec.claveMesa(idSala, numMesa);
        String valor = leerClaveForUpdate(con, clave);
        if (valor == null) {
            return new ResultadoDesvincularMesaDto(idSala, numMesa, 0, false);
        }
        MesaUnidaDto vinculo = MesasUnidasCodec.parsearEntradaMesa(clave, valor);
        borrarClave(con, clave);
        if (vinculo == null) {
            return new ResultadoDesvincularMesaDto(idSala, numMesa, 0, false);
        }
        quitarDeIndicePedido(con, vinculo.idPedidoPrincipal(), new MesaRef(idSala, numMesa));

        String motivo = "Mesa secundaria liberada manualmente: Sala #" + idSala + " M-" + numMesa;
        if (motivo.length() > 255) motivo = motivo.substring(0, 255);
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) "
                        + "VALUES(?,'DESVINCULAR_MESA',?,?,CURRENT_TIMESTAMP)")) {
            ps.setInt(1, vinculo.idPedidoPrincipal());
            ps.setString(2, motivo);
            ps.setString(3, actor);
            ps.executeUpdate();
        }
        return new ResultadoDesvincularMesaDto(idSala, numMesa, vinculo.idPedidoPrincipal(), true);
    }

    /**
     * Devuelve todas las mesas unidas físicamente activas (cuyo pedido principal sigue PENDIENTE abierto),
     * agrupadas por {@code idSala -> (numMesa -> MesaUnidaDto)}.
     */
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
        }
        if (candidatas.isEmpty()) return Collections.emptyMap();

        Set<Integer> pedidosActivos = consultarPedidosPendientesAbiertos(con, pedidos);
        if (pedidosActivos.isEmpty()) return Collections.emptyMap();

        Map<Integer, Map<Integer, MesaUnidaDto>> res = new LinkedHashMap<>();
        for (MesaUnidaDto dto : candidatas) {
            if (pedidosActivos.contains(dto.idPedidoPrincipal())) {
                res.computeIfAbsent(dto.idSalaSecundaria(), k -> new LinkedHashMap<>())
                        .put(dto.numMesaSecundaria(), dto);
            }
        }
        return res;
    }

    /** Número máximo de mesa unida físicamente activa en la sala (para proteger {@code modificarSala}). */
    public static int maxMesaUnidaActivaEnSala(Connection con, int idSala) throws SQLException {
        Map<Integer, MesaUnidaDto> enSala = consultarActivas(con, idSala).getOrDefault(idSala, Map.of());
        int max = 0;
        for (int n : enSala.keySet()) {
            max = Math.max(max, n);
        }
        return max;
    }

    private static String leerClaveForUpdate(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave=? FOR UPDATE")) {
            if (ps == null) return null;
            ps.setString(1, clave);
            try (ResultSet rs = ps.executeQuery()) {
                return (rs != null && rs.next()) ? rs.getString("valor") : null;
            }
        }
    }

    private static void upsertClave(Connection con, String clave, String valor, String desc) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO configuracion_sistema(clave, valor, descripcion) VALUES(?,?,?) "
                        + "ON DUPLICATE KEY UPDATE valor=VALUES(valor), descripcion=VALUES(descripcion), actualizado_en=CURRENT_TIMESTAMP")) {
            ps.setString(1, clave);
            ps.setString(2, valor);
            ps.setString(3, desc);
            ps.executeUpdate();
        }
    }

    private static void borrarClave(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM configuracion_sistema WHERE clave=?")) {
            ps.setString(1, clave);
            ps.executeUpdate();
        }
    }

    private static boolean borrarClaveSiPerteneceA(Connection con, String clave, int idPedidoPrincipal)
            throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM configuracion_sistema WHERE clave=? AND valor LIKE ?")) {
            ps.setString(1, clave);
            ps.setString(2, idPedidoPrincipal + "|%");
            return ps.executeUpdate() > 0;
        }
    }

    private static void quitarDeIndicePedido(Connection con, int idPedidoPrincipal, MesaRef objetivo) throws SQLException {
        if (idPedidoPrincipal <= 0) return;
        String claveIdx = MesasUnidasCodec.clavePedido(idPedidoPrincipal);
        String actual = leerClaveForUpdate(con, claveIdx);
        if (actual == null) return;
        TreeSet<MesaRef> refs = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(actual));
        if (!refs.remove(objetivo)) return;
        if (refs.isEmpty()) {
            borrarClave(con, claveIdx);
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
                    if (dto != null && dto.idPedidoPrincipal() == idPedidoPrincipal) {
                        out.add(dto);
                    }
                }
            }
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
