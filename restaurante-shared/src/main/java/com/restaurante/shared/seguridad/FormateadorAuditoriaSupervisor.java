package com.restaurante.shared.seguridad;

/**
 * Formatea motivos de auditoría dual (operador + supervisor) respetando siempre
 * el límite físico de la columna SQL destino (evita {@code Data truncation}).
 */
public final class FormateadorAuditoriaSupervisor {

    public static final int MAX_AUDITORIA_PEDIDOS = 255;
    public static final int MAX_INVENTARIO_MOVIMIENTOS = 255;
    public static final int MAX_SALDOS_MOVIMIENTOS = 500;

    private static final int MAX_NOMBRE_SUPERVISOR = 40;

    private FormateadorAuditoriaSupervisor() {
    }

    public static String formatear(
            String prefijoOpcional,
            String supervisorNombre,
            int supervisorId,
            String motivo,
            String detalleOpcional,
            int maxChars
    ) {
        if (maxChars <= 0) {
            return "";
        }
        String prefijo = prefijoOpcional == null ? "" : prefijoOpcional;
        String nombreLimpio = supervisorNombre == null || supervisorNombre.isBlank()
                ? "Supervisor" : supervisorNombre.trim();
        String nombreAcotado = truncar(nombreLimpio, MAX_NOMBRE_SUPERVISOR);
        String motivoLimpio = motivo == null ? "" : motivo.trim();
        String detalleLimpio = detalleOpcional == null ? "" : detalleOpcional.trim();

        StringBuilder sb = new StringBuilder();
        sb.append(prefijo);
        if (supervisorId > 0) {
            sb.append("[SUPERVISOR: ").append(nombreAcotado).append(" (#").append(supervisorId).append(")]");
            if (!motivoLimpio.isEmpty()) {
                sb.append(' ').append(motivoLimpio);
            }
        } else {
            sb.append(motivoLimpio);
        }
        if (!detalleLimpio.isEmpty()) {
            if (sb.length() > prefijo.length()) {
                sb.append(" | ");
            }
            sb.append(detalleLimpio);
        }
        return truncar(sb.toString(), maxChars);
    }

    public static String truncar(String texto, int maxChars) {
        if (texto == null || maxChars <= 0) {
            return "";
        }
        if (texto.length() <= maxChars) {
            return texto;
        }
        if (maxChars == 1) {
            return "…";
        }
        return texto.substring(0, maxChars - 1) + "…";
    }
}
