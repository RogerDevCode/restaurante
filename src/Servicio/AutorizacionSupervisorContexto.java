package Servicio;

/**
 * Contexto efímero de autorización puntual de supervisor (one-shot override).
 * Solo autoriza la operación en curso y nunca sustituye la sesión del operador.
 */
public record AutorizacionSupervisorContexto(
        int supervisorId,
        String supervisorNombre,
        String motivo,
        String tokenRemotoOpcional
) {
    /** Indica permiso directo del operador actual (sin elevación de otro usuario). */
    public static AutorizacionSupervisorContexto directa(String motivo) {
        return new AutorizacionSupervisorContexto(0, "", motivo == null ? "" : motivo.trim(), null);
    }

    public boolean esAutorizacionDirecta() {
        return supervisorId <= 0;
    }

    public boolean tieneSupervisor() {
        return supervisorId > 0 && supervisorNombre != null && !supervisorNombre.isBlank();
    }
}
