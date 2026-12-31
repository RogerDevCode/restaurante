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
        return liberarMesasUnidasDePedidoYRetornar(con, idPedido).size();
    }

    public static List<MesaRef> liberarMesasUnidasDePedidoYRetornar(Connection con, int idPedido) throws SQLException {
        if (idPedido <= 0) return Collections.emptyList();
        String claveIdx = MesasUnidasCodec.clavePedido(idPedido);
        String valIdx = leerClaveForUpdate(con, claveIdx);
        TreeSet<MesaRef> refs = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(valIdx));
        for (MesaUnidaDto u : buscarPorPedidoPrincipalForUpdate(con, idPedido)) {
            refs.add(new MesaRef(u.idSalaSecundaria(), u.numMesaSecundaria()));
        }
        List<MesaRef> liberadas = new ArrayList<>();
        for (MesaRef r : refs) {
            if (borrarClaveSiPerteneceA(con, MesasUnidasCodec.claveMesa(r.idSala(), r.numMesa()), idPedido)) {
                liberadas.add(r);
            }
        }
        borrarClave(con, claveIdx);
        return liberadas;
    }

    /**
     * Anexa físicamente una mesa libre {@code (idSalaSec, numMesaSec)} a un pedido {@code MESA} {@code PENDIENTE}.
     * Respeta el orden global de locks {@code salas(id ASC) -> pedidos(id ASC) -> configuracion_sistema(clave ASC)}
     * y reclama {@code mesa.unida.<s2>.<m2>} mediante {@code INSERT IGNORE} (mutex atómico sobre PK, sin gap-locks).
     */
    public static com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            Connection con,
            int idPedidoPrincipal,
            int idSalaSec,
            int numMesaSec,
            String motivo,
            String actor) throws SQLException {
        if (idPedidoPrincipal <= 0 || idSalaSec <= 0 || numMesaSec <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido principal y la mesa a anexar deben ser válidos.");
        }
        // 1. Pista sin lock para determinar orden ascendente de salas
        int idSalaHint = 0;
        try (PreparedStatement ps = con.prepareStatement("SELECT id_sala FROM pedidos WHERE id=?")) {
            ps.setInt(1, idPedidoPrincipal);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedidoPrincipal);
                }
                idSalaHint = rs.getInt("id_sala");
            }
        }
        if (idSalaHint <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Solo los pedidos de tipo MESA pueden anexar mesas.");
        }

        // 2. Lock de salas en orden ascendente de ID (mismo orden que registrarComanda)
        int[] salasOrden = (idSalaHint == idSalaSec)
                ? new int[]{idSalaSec}
                : new int[]{Math.min(idSalaHint, idSalaSec), Math.max(idSalaHint, idSalaSec)};
        String nombreSalaSec = "";
        String tipoSalaSec = "SALON";
        int capacidadSec = 0;
        for (int sLock : salasOrden) {
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT nombre, mesas, COALESCE(tipo, 'SALON') AS tipo FROM salas WHERE id=? FOR UPDATE")) {
                ps.setInt(1, sLock);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala no encontrada: #" + sLock);
                    }
                    if (sLock == idSalaSec) {
                        nombreSalaSec = rs.getString("nombre");
                        capacidadSec = rs.getInt("mesas");
                        tipoSalaSec = rs.getString("tipo");
                    }
                }
            }
        }
        if (numMesaSec > capacidadSec) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "La mesa #" + numMesaSec + " está fuera del rango de '" + nombreSalaSec + "' (1-" + capacidadSec + ").");
        }

        // 3. Lock del pedido principal y verificación de invariantes
        int idSalaPrinc;
        int numMesaPrinc;
        String tipoPedido;
        String estado;
        boolean cerrada;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id_sala, num_mesa, tipo_pedido, estado, cerrada_en FROM pedidos WHERE id=? FOR UPDATE")) {
            ps.setInt(1, idPedidoPrincipal);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedidoPrincipal);
                }
                idSalaPrinc = rs.getInt("id_sala");
                numMesaPrinc = rs.getInt("num_mesa");
                tipoPedido = rs.getString("tipo_pedido");
                estado = rs.getString("estado");
                cerrada = rs.getTimestamp("cerrada_en") != null;
            }
        }
        if (idSalaPrinc != idSalaHint) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "La cuenta principal cambió de sala durante la operación; actualiza e intenta de nuevo.");
        }
        if (!"MESA".equalsIgnoreCase(tipoPedido)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Solo se pueden anexar mesas a cuentas de tipo MESA.");
        }
        if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta principal ya no está abierta.");
        }
        if (idSalaPrinc == idSalaSec && numMesaPrinc == numMesaSec) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "No se puede anexar la mesa principal consigo misma.");
        }

        // Verificar que la mesa secundaria no tiene un pedido abierto propio
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id FROM pedidos WHERE id_sala=? AND num_mesa=? AND estado='PENDIENTE' AND cerrada_en IS NULL")) {
            ps.setInt(1, idSalaSec);
            ps.setInt(2, numMesaSec);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La mesa " + numMesaSec + " ya tiene una cuenta abierta (#" + rs.getInt("id")
                                    + "). Usa 'Unir con otra mesa' en su lugar.");
                }
            }
        }

        // 4. Reclamo atómico por INSERT IGNORE sobre PK de configuracion_sistema (sin gap-lock deadlock)
        String claveMesa = MesasUnidasCodec.claveMesa(idSalaSec, numMesaSec);
        String valorNuevo = MesasUnidasCodec.codificarValorMesa(idPedidoPrincipal, idSalaPrinc, numMesaPrinc);
        boolean yaEstaba = false;
        int inserted;
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT IGNORE INTO configuracion_sistema(clave, valor, descripcion) VALUES(?,?,?)")) {
            ps.setString(1, claveMesa);
            ps.setString(2, valorNuevo);
            ps.setString(3, "Mesa libre anexada físicamente al pedido #" + idPedidoPrincipal);
            inserted = ps.executeUpdate();
        }
        if (inserted == 0) {
            String existente = leerClaveForUpdate(con, claveMesa);
            MesaUnidaDto dtoExist = MesasUnidasCodec.parsearEntradaMesa(claveMesa, existente);
            if (dtoExist != null && dtoExist.idPedidoPrincipal() == idPedidoPrincipal) {
                yaEstaba = true;
            } else if (dtoExist != null && esPedidoPendienteAbierto(con, dtoExist.idPedidoPrincipal())) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "La mesa " + numMesaSec + " ya está unida físicamente a la cuenta #"
                                + dtoExist.idPedidoPrincipal() + " (Mesa " + dtoExist.numMesaPrincipal() + ").");
            } else {
                // Vínculo huérfano: auto-reparar
                upsertClave(con, claveMesa, valorNuevo,
                        "Mesa libre anexada físicamente al pedido #" + idPedidoPrincipal);
                if (dtoExist != null) {
                    quitarDeIndicePedido(con, dtoExist.idPedidoPrincipal(), new MesaRef(idSalaSec, numMesaSec));
                }
            }
        }

        // 5. Actualizar índice pedido.mesas_unidas.<idPedidoPrincipal> (deduplicado y ordenado)
        String claveIdx = MesasUnidasCodec.clavePedido(idPedidoPrincipal);
        String valIdx = leerClaveForUpdate(con, claveIdx);
        TreeSet<MesaRef> refs = new TreeSet<>(MesasUnidasCodec.parsearListaMesas(valIdx));
        refs.add(new MesaRef(idSalaSec, numMesaSec));
        upsertClave(con, claveIdx, MesasUnidasCodec.codificarListaMesas(refs),
                "Índice de mesas secundarias unidas al pedido #" + idPedidoPrincipal);

        // Limpiar eventual marca por_limpiar si existía en esa mesa
        borrarClave(con, com.restaurante.shared.catalogo.MetadatosMesaCodec.clavePorLimpiar(idSalaSec, numMesaSec));

        String prefSec = com.restaurante.shared.catalogo.ReglasCatalogo.sugerirPrefijoSala(
                nombreSalaSec, com.restaurante.shared.catalogo.ReglasCatalogo.TIPO_SALA_BARRA.equalsIgnoreCase(tipoSalaSec));
        String codigoSec = com.restaurante.shared.catalogo.ReglasCatalogo.formatearCodigoMesa(prefSec, numMesaSec);

        if (!yaEstaba) {
            String sufijo = (motivo == null || motivo.isBlank()) ? "" : (" | " + motivo.trim());
            String aud = "Mesa libre anexada: " + nombreSalaSec + " M-" + numMesaSec + " (" + codigoSec + ")" + sufijo;
            if (aud.length() > 255) aud = aud.substring(0, 255);
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) "
                            + "VALUES(?,'ANEXAR_MESA',?,?,CURRENT_TIMESTAMP)")) {
                ps.setInt(1, idPedidoPrincipal);
                ps.setString(2, aud);
                ps.setString(3, actor);
                ps.executeUpdate();
            }
        }
        return new com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto(
                idPedidoPrincipal, idSalaPrinc, numMesaPrinc, idSalaSec, numMesaSec, codigoSec, yaEstaba);
    }

    /** Devuelve todas las mesas anexas activas de un pedido principal ordenadas por (idSala, numMesa). */
    public static List<MesaUnidaDto> consultarAnexasDePedido(Connection con, int idPedidoPrincipal) throws SQLException {
        if (idPedidoPrincipal <= 0) return Collections.emptyList();
        String valIdx = null;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave=?")) {
            if (ps == null) return Collections.emptyList();
            ps.setString(1, MesasUnidasCodec.clavePedido(idPedidoPrincipal));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs != null && rs.next()) valIdx = rs.getString("valor");
            }
        }
        List<MesaRef> refs = MesasUnidasCodec.parsearListaMesas(valIdx);
        if (refs.isEmpty()) return Collections.emptyList();
        List<MesaUnidaDto> salida = new ArrayList<>();
        for (MesaRef r : refs) {
            String clave = MesasUnidasCodec.claveMesa(r.idSala(), r.numMesa());
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT valor FROM configuracion_sistema WHERE clave=?")) {
                ps.setString(1, clave);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        MesaUnidaDto dto = MesasUnidasCodec.parsearEntradaMesa(clave, rs.getString("valor"));
                        if (dto != null && dto.idPedidoPrincipal() == idPedidoPrincipal) {
                            salida.add(dto);
                        }
                    }
                }
            }
        }
        return salida;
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
        borrarClave(con, com.restaurante.shared.catalogo.MetadatosMesaCodec.clavePorLimpiar(idSala, numMesa));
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
