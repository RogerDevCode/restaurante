package Servicio;

import Modelo.ErrorAplicacionException;
import Modelo.Usuario;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Autorizador de supervisor en modo monolítico.
 * Comparte el registro anti-fuerza bruta de {@link AutenticacionServicio},
 * verifica el estado activo y los permisos configurados del supervisor, limpia
 * el arreglo {@code char[]} en {@code finally} y jamás cambia la sesión activa.
 */
public final class AutorizadorSupervisorLocal implements AutorizadorSupervisor {

    private final AutenticacionServicio autenticacionServicio;
    private final Function<String, Set<PoliticaAcceso.Accion>> cargadorPermisosRol;

    public AutorizadorSupervisorLocal(
            AutenticacionServicio autenticacionServicio,
            ConfiguracionAccesosServicio configuracionAccesos
    ) {
        this(autenticacionServicio,
                Objects.requireNonNull(configuracionAccesos, "configuracionAccesos es obligatorio")::cargarPermisos);
    }

    public AutorizadorSupervisorLocal(
            AutenticacionServicio autenticacionServicio,
            Function<String, Set<PoliticaAcceso.Accion>> cargadorPermisosRol
    ) {
        this.autenticacionServicio = Objects.requireNonNull(autenticacionServicio, "autenticacionServicio es obligatorio");
        this.cargadorPermisosRol = Objects.requireNonNull(cargadorPermisosRol, "cargadorPermisosRol es obligatorio");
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
            if (recursoId <= 0) {
                throw ErrorAplicacionException.validacion("El identificador del recurso debe ser positivo.");
            }
            String razon = motivo == null ? "" : motivo.trim();
            if (razon.isBlank() || razon.length() > 255) {
                throw ErrorAplicacionException.validacion("Debe indicar un motivo válido (1 a 255 caracteres).");
            }
            if (identificador == null || identificador.isBlank() || clave == null || clave.length == 0) {
                throw ErrorAplicacionException.validacion("Ingrese usuario/correo y contraseña del supervisor.");
            }

            Optional<Usuario> opt = autenticacionServicio.autenticar(identificador.trim(), clave);
            if (opt.isEmpty()) {
                throw ErrorAplicacionException.validacion("Usuario o contraseña de supervisor incorrectos.");
            }
            Usuario supervisor = opt.get();
            if (!supervisor.isActivo() || !RolesSistema.reconocido(supervisor.getRol())) {
                throw ErrorAplicacionException.validacion("Usuario o contraseña de supervisor incorrectos.");
            }
            String rol = supervisor.getRol().trim();
            boolean tienePermiso = RolesSistema.ADMINISTRADOR.equals(rol);
            if (!tienePermiso) {
                Set<PoliticaAcceso.Accion> permisos = cargadorPermisosRol.apply(rol);
                tienePermiso = !accion.soloAdministrador() && permisos != null && permisos.contains(accion);
            }
            if (!tienePermiso) {
                throw ErrorAplicacionException.validacion(
                        "El usuario indicado no tiene permiso de supervisión para esta acción.");
            }
            String nombre = supervisor.getNombre() != null && !supervisor.getNombre().isBlank()
                    ? supervisor.getNombre().trim() : identificador.trim();
            return new AutorizacionSupervisorContexto(supervisor.getId(), nombre, razon, null);
        } finally {
            if (clave != null) {
                Arrays.fill(clave, '\0');
            }
        }
    }
}
