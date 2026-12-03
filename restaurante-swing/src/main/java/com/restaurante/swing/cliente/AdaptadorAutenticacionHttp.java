package com.restaurante.swing.cliente;

import Modelo.AutenticacionRepositorio;
import Modelo.ErrorAplicacionException;
import Modelo.Usuario;
import Servicio.PoliticaAcceso;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** Adaptador de sesión Swing (titular único y atómico del estado de sesión en el cliente HTTP). */
public final class AdaptadorAutenticacionHttp implements AutenticacionRepositorio {

    private static final Duration TTL_CACHE_VIGENCIA_DEFAULT = Duration.ofSeconds(5);

    private final ClienteHttpBackend cliente;
    private final String nombreCaja;
    private final Clock clock;
    private final Duration ttlCacheVigencia;
    private final AtomicReference<EstadoSesion> estado = new AtomicReference<>();

    public AdaptadorAutenticacionHttp(ClienteHttpBackend cliente, String nombreCaja) {
        this(cliente, nombreCaja, Clock.systemUTC(), TTL_CACHE_VIGENCIA_DEFAULT);
    }

    AdaptadorAutenticacionHttp(ClienteHttpBackend cliente, String nombreCaja, Clock clock, Duration ttlCacheVigencia) {
        this.cliente = Objects.requireNonNull(cliente, "cliente es obligatorio");
        this.nombreCaja = nombreCaja == null ? "" : nombreCaja.trim();
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.ttlCacheVigencia = Objects.requireNonNull(ttlCacheVigencia, "ttlCacheVigencia es obligatorio");
    }

    @Override
    public Optional<Usuario> autenticar(String correo, String clave) {
        if (correo == null || correo.trim().isEmpty() || clave == null || clave.isEmpty()) {
            throw ErrorAplicacionException.validacion("El correo y la contraseña son obligatorios.");
        }
        this.estado.set(null);
        try {
            RespuestaLoginDto respuesta = cliente.iniciarSesion(new SolicitudLoginDto(correo, clave, nombreCaja));
            this.estado.set(new EstadoSesion(respuesta, true, clock.instant()));
            UsuarioSesionDto u = respuesta.usuario();
            return Optional.of(new Usuario(u.id(), u.nombre(), u.correo(), "", u.rol(), true));
        } catch (ExcepcionApi ex) {
            if (ex.getCodigo() == CodigoErrorApi.NO_AUTORIZADO) {
                return Optional.empty();
            }
            if (ex.getCodigo() == CodigoErrorApi.VALIDACION) {
                throw ErrorAplicacionException.validacion(ex.getMessage());
            }
            throw new ErrorAplicacionException(ex.getMessage(), ex);
        }
    }

    public boolean verificarVigenciaRemota() {
        EstadoSesion actual = this.estado.get();
        if (actual == null) {
            return false;
        }
        String tokenUsado = actual.respuesta().token();
        try {
            UsuarioSesionDto fresca = cliente.consultarSesionActual(tokenUsado);
            Instant ahora = clock.instant();
            EstadoSesion resultante = this.estado.updateAndGet(curr -> {
                if (curr == null || !Objects.equals(curr.respuesta().token(), tokenUsado)) {
                    return curr;
                }
                RespuestaLoginDto renovada = new RespuestaLoginDto(curr.respuesta().token(), curr.respuesta().expiraEn(), fresca);
                return new EstadoSesion(renovada, true, ahora);
            });
            return resultante != null && Objects.equals(resultante.respuesta().token(), tokenUsado);
        } catch (ExcepcionApi ex) {
            if (ex.getCodigo() == CodigoErrorApi.NO_AUTORIZADO) {
                this.estado.updateAndGet(curr ->
                        (curr != null && Objects.equals(curr.respuesta().token(), tokenUsado)) ? null : curr);
                return false;
            }
            this.estado.updateAndGet(curr -> {
                if (curr == null || !Objects.equals(curr.respuesta().token(), tokenUsado)) {
                    return curr;
                }
                return new EstadoSesion(curr.respuesta(), false, curr.ultimaVerificacion());
            });
            throw new ErrorAplicacionException(ex.getMessage(), ex);
        }
    }

    public Optional<UsuarioSesionDto> ultimaSesion() {
        EstadoSesion actual = this.estado.get();
        return actual != null ? Optional.of(actual.respuesta().usuario()) : Optional.empty();
    }

    public Set<PoliticaAcceso.Accion> permisosActuales() {
        EstadoSesion actual = this.estado.get();
        return actual != null ? mapearPermisos(actual.respuesta().usuario()) : Set.of();
    }

    public boolean sesionLocalVigente() {
        EstadoSesion actual = this.estado.get();
        return actual != null && clock.instant().isBefore(actual.respuesta().expiraEn());
    }

    String tokenActual() {
        EstadoSesion actual = this.estado.get();
        return actual != null ? actual.respuesta().token() : null;
    }

    /**
     * Evalúa vigencia con política fail-closed: nunca bloquea el EDT y, fuera del EDT,
     * revalida `/api/v1/auth/me` cuando el caché corto expira o el enlace quedó degradado.
     */
    public boolean sesionActivaYVerificada() {
        EstadoSesion actual = this.estado.get();
        if (actual == null || !clock.instant().isBefore(actual.respuesta().expiraEn())) {
            return false;
        }
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            return actual.enlaceDisponible();
        }
        Instant verificada = actual.ultimaVerificacion();
        boolean fresca = actual.enlaceDisponible()
                && verificada != null
                && Duration.between(verificada, clock.instant()).compareTo(ttlCacheVigencia) < 0;
        if (fresca) {
            return true;
        }
        try {
            return verificarVigenciaRemota();
        } catch (ErrorAplicacionException ex) {
            return false;
        }
    }

    /** Limpia el estado local de forma síncrona y devuelve la revocación HTTP del token capturado. */
    public Runnable desvincularParaCierre() {
        EstadoSesion saliente = this.estado.getAndSet(null);
        if (saliente == null) {
            return () -> {};
        }
        String token = saliente.respuesta().token();
        return () -> {
            try {
                cliente.cerrarSesion(token);
            } catch (RuntimeException ignored) {
            }
        };
    }

    public void cerrarSesionSilenciosamente() {
        desvincularParaCierre().run();
    }

    private record EstadoSesion(
            RespuestaLoginDto respuesta,
            boolean enlaceDisponible,
            Instant ultimaVerificacion
    ) { }

    public static Set<PoliticaAcceso.Accion> mapearPermisos(UsuarioSesionDto sesion) {
        if (sesion == null || sesion.permisos().isEmpty()) {
            return Set.of();
        }
        EnumSet<PoliticaAcceso.Accion> acciones = EnumSet.noneOf(PoliticaAcceso.Accion.class);
        for (String nombre : sesion.permisos()) {
            try {
                acciones.add(PoliticaAcceso.Accion.valueOf(nombre));
            } catch (IllegalArgumentException ignored) {
                // Tolerar permisos futuros del backend que esta versión de cliente aún no conoce.
            }
        }
        return Set.copyOf(acciones);
    }
}
