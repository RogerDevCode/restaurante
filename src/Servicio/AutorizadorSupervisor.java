package Servicio;

/**
 * Contrato común (monolítico y cliente HTTP) para validar una autorización puntual
 * de supervisor sin cerrar ni modificar la sesión del operador actual.
 */
public interface AutorizadorSupervisor {

    AutorizacionSupervisorContexto autorizar(
            PoliticaAcceso.Accion accion,
            int recursoId,
            String identificador,
            char[] clave,
            String motivo
    );
}
