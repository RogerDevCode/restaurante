package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;

/** Solicitud de emisión de token de autorización puntual de supervisor (one-shot). */
public record SolicitudAutorizacionSupervisorDto(
        String identificador,
        String clave,
        String accion,
        int recursoId,
        String motivo
) {
    public SolicitudAutorizacionSupervisorDto {
        identificador = identificador == null ? "" : identificador.trim();
        if (identificador.isBlank() || identificador.length() > 120) {
            throw validar("El usuario o correo del supervisor es obligatorio.");
        }
        if (clave == null || clave.isEmpty() || clave.length() > 200) {
            throw validar("La contraseña del supervisor es obligatoria.");
        }
        accion = accion == null ? "" : accion.trim();
        if (!AccionesSupervisables.esSupervisable(accion)) {
            throw validar("La acción solicitada no es supervisable.");
        }
        if (recursoId <= 0) {
            throw validar("El identificador del recurso debe ser positivo.");
        }
        motivo = motivo == null ? "" : motivo.trim();
        if (motivo.isBlank() || motivo.length() > 255) {
            throw validar("El motivo debe contener entre 1 y 255 caracteres.");
        }
    }

    @Override
    public String toString() {
        return "SolicitudAutorizacionSupervisorDto[identificador=" + identificador
                + ", clave=[REDACTED], accion=" + accion
                + ", recursoId=" + recursoId
                + ", motivo=" + motivo + "]";
    }

    private static ExcepcionApi validar(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
