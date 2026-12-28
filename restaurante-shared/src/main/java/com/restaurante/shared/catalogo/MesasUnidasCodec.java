package com.restaurante.shared.catalogo;

import com.restaurante.shared.dto.MesaUnidaDto;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * Codificación determinista de mesas unidas físicamente en {@code configuracion_sistema},
 * sin cambios de esquema SQL (VERSION_ESQUEMA = 27).
 *
 * <ul>
 *   <li>{@code mesa.unida.<idSala>.<numMesa>} = {@code <idPedidoPrincipal>|<idSalaPrincipal>|<numMesaPrincipal>}</li>
 *   <li>{@code pedido.mesas_unidas.<idPedidoPrincipal>} = {@code <idSala>:<numMesa>,<idSala>:<numMesa>}</li>
 * </ul>
 */
public final class MesasUnidasCodec {

    public static final String PREFIJO_MESA_UNIDA = "mesa.unida.";
    public static final String PREFIJO_PEDIDO_MESAS_UNIDAS = "pedido.mesas_unidas.";

    public record MesaRef(int idSala, int numMesa) implements Comparable<MesaRef> {
        @Override
        public int compareTo(MesaRef o) {
            int cmp = Integer.compare(this.idSala, o.idSala);
            return cmp != 0 ? cmp : Integer.compare(this.numMesa, o.numMesa);
        }

        public String aToken() {
            return idSala + ":" + numMesa;
        }
    }

    private MesasUnidasCodec() {}

    public static String claveMesa(int idSala, int numMesa) {
        if (idSala <= 0 || numMesa <= 0) {
            throw new IllegalArgumentException("idSala y numMesa deben ser positivos.");
        }
        return PREFIJO_MESA_UNIDA + idSala + "." + numMesa;
    }

    public static String claveMesaPrefijoSala(int idSala) {
        if (idSala <= 0) {
            throw new IllegalArgumentException("idSala debe ser positivo.");
        }
        return PREFIJO_MESA_UNIDA + idSala + ".";
    }

    public static String clavePedido(int idPedidoPrincipal) {
        if (idPedidoPrincipal <= 0) {
            throw new IllegalArgumentException("idPedidoPrincipal debe ser positivo.");
        }
        return PREFIJO_PEDIDO_MESAS_UNIDAS + idPedidoPrincipal;
    }

    public static String codificarValorMesa(int idPedidoPrincipal, int idSalaPrincipal, int numMesaPrincipal) {
        if (idPedidoPrincipal <= 0 || idSalaPrincipal <= 0 || numMesaPrincipal <= 0) {
            throw new IllegalArgumentException("Identificadores de pedido/mesa principal deben ser positivos.");
        }
        return idPedidoPrincipal + "|" + idSalaPrincipal + "|" + numMesaPrincipal;
    }

    public static MesaRef parsearClaveMesa(String clave) {
        if (clave == null || !clave.startsWith(PREFIJO_MESA_UNIDA)) return null;
        String resto = clave.substring(PREFIJO_MESA_UNIDA.length());
        int punto = resto.indexOf('.');
        if (punto <= 0 || punto >= resto.length() - 1) return null;
        try {
            int s = Integer.parseInt(resto.substring(0, punto).trim());
            int m = Integer.parseInt(resto.substring(punto + 1).trim());
            return (s > 0 && m > 0) ? new MesaRef(s, m) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static MesaUnidaDto parsearEntradaMesa(String clave, String valor) {
        MesaRef ref = parsearClaveMesa(clave);
        if (ref == null || valor == null || valor.isBlank()) return null;
        String[] partes = valor.trim().split("\\|");
        if (partes.length < 3) return null;
        try {
            int idPed = Integer.parseInt(partes[0].trim());
            int idSalaP = Integer.parseInt(partes[1].trim());
            int numMesaP = Integer.parseInt(partes[2].trim());
            if (idPed <= 0 || idSalaP <= 0 || numMesaP <= 0) return null;
            return new MesaUnidaDto(ref.idSala(), ref.numMesa(), idPed, idSalaP, numMesaP);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public static String codificarListaMesas(Collection<MesaRef> mesas) {
        if (mesas == null || mesas.isEmpty()) return "";
        TreeSet<MesaRef> ordenadas = new TreeSet<>();
        for (MesaRef r : mesas) {
            if (r != null && r.idSala() > 0 && r.numMesa() > 0) {
                ordenadas.add(r);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (MesaRef r : ordenadas) {
            if (!sb.isEmpty()) sb.append(',');
            sb.append(r.aToken());
        }
        return sb.toString();
    }

    public static List<MesaRef> parsearListaMesas(String valor) {
        if (valor == null || valor.isBlank()) return Collections.emptyList();
        TreeSet<MesaRef> res = new TreeSet<>();
        for (String tok : valor.split(",")) {
            String t = tok.trim();
            int sep = t.indexOf(':');
            if (sep <= 0 || sep >= t.length() - 1) continue;
            try {
                int s = Integer.parseInt(t.substring(0, sep).trim());
                int m = Integer.parseInt(t.substring(sep + 1).trim());
                if (s > 0 && m > 0) res.add(new MesaRef(s, m));
            } catch (NumberFormatException ignored) {
                // Ignorar tokens corruptos defensivamente
            }
        }
        return new ArrayList<>(res);
    }
}
