package com.restaurante.shared.catalogo;

/**
 * Codificación determinista de metadatos operativos de mesas en {@code configuracion_sistema}
 * sin modificaciones de esquema SQL (VERSION_ESQUEMA = 27).
 */
public final class MetadatosMesaCodec {

    public static final String PREFIJO_ALIAS = "pedido.alias.";
    public static final String PREFIJO_PREFACTURA = "pedido.prefactura.";
    public static final String PREFIJO_POR_LIMPIAR = "mesa.por_limpiar.";
    public static final String PREFIJO_LOCK_COBRO = "lock.cobro.pedido.";

    public record DatosPorLimpiar(int idSala, int numMesa, long epochMs, String usuario, int idPedidoPrevio) {}

    private MetadatosMesaCodec() {}

    public static String claveAlias(int idPedido) {
        if (idPedido <= 0) throw new IllegalArgumentException("idPedido debe ser positivo.");
        return PREFIJO_ALIAS + idPedido;
    }

    public static String clavePreFactura(int idPedido) {
        if (idPedido <= 0) throw new IllegalArgumentException("idPedido debe ser positivo.");
        return PREFIJO_PREFACTURA + idPedido;
    }

    public static String clavePorLimpiar(int idSala, int numMesa) {
        if (idSala <= 0 || numMesa <= 0) throw new IllegalArgumentException("idSala y numMesa deben ser positivos.");
        return PREFIJO_POR_LIMPIAR + idSala + "." + numMesa;
    }

    public static String clavePorLimpiarPrefijoSala(int idSala) {
        if (idSala <= 0) throw new IllegalArgumentException("idSala debe ser positivo.");
        return PREFIJO_POR_LIMPIAR + idSala + ".";
    }

    public static String codificarPorLimpiar(long epochMs, String usuario, int idPedidoPrevio) {
        String usr = usuario == null ? "" : usuario.replace('|', ' ').trim();
        if (usr.length() > 60) usr = usr.substring(0, 60);
        return Math.max(0L, epochMs) + "|" + usr + "|" + Math.max(0, idPedidoPrevio);
    }

    public static DatosPorLimpiar parsearPorLimpiar(String clave, String valor) {
        if (clave == null || !clave.startsWith(PREFIJO_POR_LIMPIAR) || valor == null || valor.isBlank()) return null;
        String resto = clave.substring(PREFIJO_POR_LIMPIAR.length());
        int punto = resto.indexOf('.');
        if (punto <= 0 || punto >= resto.length() - 1) return null;
        try {
            int s = Integer.parseInt(resto.substring(0, punto).trim());
            int m = Integer.parseInt(resto.substring(punto + 1).trim());
            if (s <= 0 || m <= 0) return null;
            String[] partes = valor.trim().split("\\|", -1);
            long ts = Long.parseLong(partes[0].trim());
            String usr = partes.length >= 2 ? partes[1].trim() : "";
            int idPrev = partes.length >= 3 && !partes[2].isBlank() ? Integer.parseInt(partes[2].trim()) : 0;
            return new DatosPorLimpiar(s, m, ts, usr, idPrev);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public static Integer parsearIdPedidoDeClave(String clave, String prefijo) {
        if (clave == null || prefijo == null || !clave.startsWith(prefijo)) return null;
        try {
            int id = Integer.parseInt(clave.substring(prefijo.length()).trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static Long parsearEpochMs(String valor) {
        if (valor == null || valor.isBlank()) return null;
        try {
            long ts = Long.parseLong(valor.trim());
            return ts > 0 ? ts : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** True si la clave pertenece al estado efímero de mesas/pedidos (no es configuración visible general). */
    public static boolean esClaveOperativaInterna(String clave) {
        if (clave == null) return false;
        String c = clave.trim();
        return c.startsWith(MesasUnidasCodec.PREFIJO_MESA_UNIDA)
                || c.startsWith(MesasUnidasCodec.PREFIJO_PEDIDO_MESAS_UNIDAS)
                || c.startsWith(PREFIJO_ALIAS)
                || c.startsWith(PREFIJO_PREFACTURA)
                || c.startsWith(PREFIJO_POR_LIMPIAR)
                || c.startsWith(PREFIJO_LOCK_COBRO);
    }

    /** Evalúa la alerta de rotación en servidor; umbral {@code <= 0} desactiva cada alerta. */
    public static AlertaRotacionMesa evaluarAlertaRotacion(
            long minutosActiva, Long minutosPreFactura, int umbralEsperaMin, int umbralCuentaMin) {
        if (minutosPreFactura != null && umbralCuentaMin > 0 && minutosPreFactura >= umbralCuentaMin) {
            return AlertaRotacionMesa.CUENTA_DEMORADA;
        }
        if (umbralEsperaMin > 0 && minutosActiva >= umbralEsperaMin) {
            return AlertaRotacionMesa.ESPERA_ALTA;
        }
        return AlertaRotacionMesa.NONE;
    }
}
