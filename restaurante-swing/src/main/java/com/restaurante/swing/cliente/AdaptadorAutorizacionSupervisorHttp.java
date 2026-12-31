package com.restaurante.swing.cliente;

import Modelo.ErrorAplicacionException;
import Servicio.AutorizacionSupervisorContexto;
import Servicio.AutorizadorSupervisor;
import Servicio.PoliticaAcceso;
import com.restaurante.shared.dto.RespuestaAutorizacionSupervisorDto;
import com.restaurante.shared.dto.SolicitudAutorizacionSupervisorDto;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Adaptador remoto de autorización puntual de supervisor contra {@code POST /api/v1/auth/autorizar-supervisor}.
 * Envía el Bearer del operador sin reemplazarlo, limpia {@code char[]} en {@code finally}
 * y retorna el token HMAC de un solo uso para la cabecera {@code X-Supervisor-Token}.
 */
public final class AdaptadorAutorizacionSupervisorHttp implements AutorizadorSupervisor {

    private final ClienteHttpBackend cliente;
    private final Supplier<String> proveedorToken;

    public AdaptadorAutorizacionSupervisorHttp(ClienteHttpBackend cliente, Supplier<String> proveedorToken) {
        this.cliente = Objects.requireNonNull(cliente, "cliente es obligatorio");
        this.proveedorToken = Objects.requireNonNull(proveedorToken, "proveedorToken es obligatorio");
    }

    @Override
    public AutorizacionSupervisorContexto autorizar(
            PoliticaAcceso.Accion accion,
            int recursoId,
            String identificador,
            char[] clave,
            String motivo
    ) {
        try {
            if (accion == null || !AccionesSupervisables.esSupervisable(accion.name())) {
                throw ErrorAplicacionException.validacion("La acción solicitada no admite autorización de supervisor.");
            }
            String tokenBearer = proveedorToken.get();
            if (tokenBearer == null || tokenBearer.isBlank()) {
                throw ErrorAplicacionException.validacion("No hay una sesión remota activa.");
            }
            if (clave == null || clave.length == 0) {
                throw ErrorAplicacionException.validacion("La contraseña del supervisor es obligatoria.");
            }
            SolicitudAutorizacionSupervisorDto solicitud = new SolicitudAutorizacionSupervisorDto(
                    identificador, new String(clave), accion.name(), recursoId, motivo);
            RespuestaAutorizacionSupervisorDto resp = cliente.autorizarSupervisor(tokenBearer, solicitud);
            return new AutorizacionSupervisorContexto(
                    resp.supervisorId(),
                    resp.supervisorNombre(),
                    motivo == null ? "" : motivo.trim(),
                    resp.tokenSupervisor()
            );
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        } finally {
            if (clave != null) {
                Arrays.fill(clave, '\0');
            }
        }
    }
}
