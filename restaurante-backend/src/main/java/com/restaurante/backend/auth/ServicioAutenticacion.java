package com.restaurante.backend.auth;

import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Reglas de negocio de autenticación, mitigación de fuerza bruta, sesión multi-caja y autorización. */
public final class ServicioAutenticacion {

    public static final int MAX_INTENTOS_FALLIDOS = 5;
    public static final Duration DURACION_BLOQUEO = Duration.ofSeconds(30);
    private static final String MENSAJE_NO_AUTORIZADO = "Usuario o contraseña incorrectos, o la cuenta está temporalmente bloqueada";

    private final RepositorioAutenticacion repositorio;
    private final CodificadorContrasenaPbkdf2 codificador;
    private final ServicioTokensSesion tokens;
    private final Clock clock;
    private final Semaphore semaforoPbkdf2;

    public ServicioAutenticacion(
            RepositorioAutenticacion repositorio,
            CodificadorContrasenaPbkdf2 codificador,
            ServicioTokensSesion tokens,
            Clock clock
    ) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.codificador = Objects.requireNonNull(codificador, "codificador es obligatorio");
        this.tokens = Objects.requireNonNull(tokens, "tokens es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.semaforoPbkdf2 = new Semaphore(Math.max(2, Runtime.getRuntime().availableProcessors()));
    }

    public RespuestaLoginDto iniciarSesion(SolicitudLoginDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        char[] clave = solicitud.clave().toCharArray();
        try {
            Optional<RepositorioAutenticacion.UsuarioAuthRegistro> optUsuario =
                    repositorio.buscarPorIdentificador(solicitud.identificador());

            if (optUsuario.isEmpty()) {
                ejecutarPbkdf2Acotado(() -> {
                    codificador.verificarDummyAntiTiming(clave);
                    return false;
                });
                throw noAutorizado();
            }

            RepositorioAutenticacion.UsuarioAuthRegistro usuario = optUsuario.get();
            String rolNormalizado = normalizarRol(usuario.rol());
            if (!usuario.activo() || !CatalogoRolesPermisos.esRolReconocido(rolNormalizado)
                    || usuario.nombre() == null || usuario.nombre().isBlank()) {
                ejecutarPbkdf2Acotado(() -> {
                    codificador.verificarDummyAntiTiming(clave);
                    return false;
                });
                throw noAutorizado();
            }

            long ahoraMs = clock.instant().toEpochMilli();
            if (repositorio.estaBloqueado(usuario.id(), ahoraMs)) {
                ejecutarPbkdf2Acotado(() -> {
                    codificador.verificarDummyAntiTiming(clave);
                    return false;
                });
                throw noAutorizado();
            }

            long cortePrevio = Math.max(
                    repositorio.obtenerCorteRevocacionUsuario(usuario.id()),
                    repositorio.obtenerCorteRevocacionRol(rolNormalizado));

            boolean claveValida = ejecutarPbkdf2Acotado(() -> verificarClaveTiempoUniforme(clave, usuario.passwordGuardada()));
            if (!claveValida) {
                repositorio.registrarIntentoFallidoAtomico(
                        usuario.id(), MAX_INTENTOS_FALLIDOS, DURACION_BLOQUEO.toMillis(), ahoraMs);
                throw noAutorizado();
            }

            long corteTrasVerif = Math.max(
                    repositorio.obtenerCorteRevocacionUsuario(usuario.id()),
                    repositorio.obtenerCorteRevocacionRol(rolNormalizado));
            if (corteTrasVerif > cortePrevio || corteTrasVerif == Long.MAX_VALUE) {
                throw noAutorizado();
            }

            repositorio.limpiarIntentos(usuario.id());
            if (!codificador.esHashSoportado(usuario.passwordGuardada())) {
                String hashNuevo = ejecutarPbkdf2Acotado(() -> codificador.hash(clave));
                repositorio.actualizarHashPasswordSiCoincide(
                        usuario.id(), usuario.passwordGuardada(), hashNuevo);
            }

            Set<String> permisos = repositorio.cargarPermisosRol(rolNormalizado);
            long iatMinimo = corteTrasVerif > 0 ? corteTrasVerif + 1 : 0L;
            ServicioTokensSesion.TokenEmitido emitido = tokens.emitir(
                    usuario.id(), rolNormalizado, solicitud.caja(), iatMinimo);
            long cortePostEmision = Math.max(
                    repositorio.obtenerCorteRevocacionUsuario(usuario.id()),
                    repositorio.obtenerCorteRevocacionRol(rolNormalizado));
            if (cortePostEmision > corteTrasVerif) {
                throw noAutorizado();
            }

            UsuarioSesionDto usuarioDto = new UsuarioSesionDto(
                    usuario.id(),
                    usuario.nombre(),
                    usuario.correo(),
                    rolNormalizado,
                    solicitud.caja(),
                    permisos
            );
            return new RespuestaLoginDto(emitido.token(), emitido.expiraEn(), usuarioDto);
        } finally {
            Arrays.fill(clave, '\0');
        }
    }

    public UsuarioSesionDto consultarSesionActual(String bearerToken) {
        ServicioTokensSesion.DatosTokenSesion datos = tokens.validar(bearerToken);
        RepositorioAutenticacion.UsuarioAuthRegistro usuario = repositorio.buscarPorId(datos.usuarioId())
                .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión inválida o usuario inexistente"));

        String rolNormalizado = normalizarRol(usuario.rol());
        if (!usuario.activo() || !datos.rol().equals(rolNormalizado)
                || !CatalogoRolesPermisos.esRolReconocido(rolNormalizado)
                || usuario.nombre() == null || usuario.nombre().isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión inválida o revocada");
        }
        long corteDurable = Math.max(
                repositorio.obtenerCorteRevocacionUsuario(usuario.id()),
                repositorio.obtenerCorteRevocacionRol(rolNormalizado));
        if ((corteDurable > 0 && datos.emitidoEnMs() <= corteDurable)
                || repositorio.esTokenRevocado(datos.idToken())) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión revocada");
        }
        Set<String> permisos = repositorio.cargarPermisosRol(rolNormalizado);
        return new UsuarioSesionDto(
                usuario.id(),
                usuario.nombre(),
                usuario.correo(),
                rolNormalizado,
                datos.caja(),
                permisos
        );
    }

    public void cerrarSesion(String bearerToken) {
        ServicioTokensSesion.DatosTokenSesion datos = tokens.registrarRevocadoSinExcederCapacidad(bearerToken);
        if (clock.instant().isBefore(datos.expiraEn())) {
            repositorio.registrarTokenRevocado(datos.idToken(), datos.expiraEn().toEpochMilli());
        }
    }

    /** Revoca en caliente (y de forma durable en BD) todas las sesiones activas del usuario indicado. */
    public void revocarSesionesDeUsuario(int usuarioId) {
        long cortePrevio = repositorio.obtenerCorteRevocacionUsuario(usuarioId);
        long corte = cortePrevio >= Long.MAX_VALUE - 1
                ? Long.MAX_VALUE
                : Math.max(clock.instant().toEpochMilli(), cortePrevio + 1);
        tokens.revocarPorUsuario(usuarioId);
        repositorio.guardarCorteRevocacionUsuario(usuarioId, corte);
    }

    /** Revoca en caliente (y de forma durable en BD) todas las sesiones activas del rol indicado. */
    public void revocarSesionesDeRol(String rol) {
        long cortePrevio = repositorio.obtenerCorteRevocacionRol(rol);
        long corte = cortePrevio >= Long.MAX_VALUE - 1
                ? Long.MAX_VALUE
                : Math.max(clock.instant().toEpochMilli(), cortePrevio + 1);
        tokens.revocarPorRol(rol);
        repositorio.guardarCorteRevocacionRol(rol, corte);
    }

    /** Deriva una clave HMAC separada por dominio usando el mismo secreto maestro configurado. */
    byte[] derivarClaveDominio(String dominio) {
        return tokens.derivarClaveDominio(dominio);
    }

    /**
     * Valida credenciales de un supervisor sin crear ni reemplazar ninguna sesión Bearer,
     * compartiendo PBKDF2 acotado, anti-timing y el bloqueo por intentos fallidos.
     */
    public UsuarioSupervisorVerificado verificarCredencialesSupervisor(String identificador, char[] clave) {
        if (identificador == null || identificador.isBlank() || clave == null || clave.length == 0) {
            throw noAutorizado();
        }
        Optional<RepositorioAutenticacion.UsuarioAuthRegistro> optUsuario =
                repositorio.buscarPorIdentificador(identificador.trim());
        if (optUsuario.isEmpty()) {
            ejecutarPbkdf2Acotado(() -> {
                codificador.verificarDummyAntiTiming(clave);
                return false;
            });
            throw noAutorizado();
        }
        RepositorioAutenticacion.UsuarioAuthRegistro usuario = optUsuario.get();
        String rolNormalizado = normalizarRol(usuario.rol());
        if (!usuario.activo() || !CatalogoRolesPermisos.esRolReconocido(rolNormalizado)
                || usuario.nombre() == null || usuario.nombre().isBlank()) {
            ejecutarPbkdf2Acotado(() -> {
                codificador.verificarDummyAntiTiming(clave);
                return false;
            });
            throw noAutorizado();
        }
        long ahoraMs = clock.instant().toEpochMilli();
        if (repositorio.estaBloqueado(usuario.id(), ahoraMs)) {
            ejecutarPbkdf2Acotado(() -> {
                codificador.verificarDummyAntiTiming(clave);
                return false;
            });
            throw noAutorizado();
        }
        long cortePrevio = Math.max(
                repositorio.obtenerCorteRevocacionUsuario(usuario.id()),
                repositorio.obtenerCorteRevocacionRol(rolNormalizado));
        boolean claveValida = ejecutarPbkdf2Acotado(() -> verificarClaveTiempoUniforme(clave, usuario.passwordGuardada()));
        if (!claveValida) {
            repositorio.registrarIntentoFallidoAtomico(
                    usuario.id(), MAX_INTENTOS_FALLIDOS, DURACION_BLOQUEO.toMillis(), ahoraMs);
            throw noAutorizado();
        }
        long corteTrasVerif = Math.max(
                repositorio.obtenerCorteRevocacionUsuario(usuario.id()),
                repositorio.obtenerCorteRevocacionRol(rolNormalizado));
        if (corteTrasVerif > cortePrevio || corteTrasVerif == Long.MAX_VALUE) {
            throw noAutorizado();
        }
        repositorio.limpiarIntentos(usuario.id());
        if (!codificador.esHashSoportado(usuario.passwordGuardada())) {
            String hashNuevo = ejecutarPbkdf2Acotado(() -> codificador.hash(clave));
            repositorio.actualizarHashPasswordSiCoincide(usuario.id(), usuario.passwordGuardada(), hashNuevo);
        }
        Set<String> permisos = repositorio.cargarPermisosRol(rolNormalizado);
        long iatMinimo = corteTrasVerif > 0 ? corteTrasVerif + 1 : 0L;
        return new UsuarioSupervisorVerificado(usuario.id(), usuario.nombre(), rolNormalizado, permisos, iatMinimo);
    }

    /** Revalida en caliente que el supervisor sigue activo, no revocado y conserva el permiso requerido. */
    public boolean verificarVigenciaSupervisor(int supervisorId, String rolEsperado, long emitidoEnMs, String accionRequerida) {
        if (supervisorId <= 0 || rolEsperado == null || rolEsperado.isBlank() || accionRequerida == null || accionRequerida.isBlank()) {
            return false;
        }
        Optional<RepositorioAutenticacion.UsuarioAuthRegistro> opt = repositorio.buscarPorId(supervisorId);
        if (opt.isEmpty()) {
            return false;
        }
        RepositorioAutenticacion.UsuarioAuthRegistro usuario = opt.get();
        String rolNormalizado = normalizarRol(usuario.rol());
        if (!usuario.activo() || !rolEsperado.equals(rolNormalizado)
                || !CatalogoRolesPermisos.esRolReconocido(rolNormalizado)) {
            return false;
        }
        long corteDurable = Math.max(
                repositorio.obtenerCorteRevocacionUsuario(usuario.id()),
                repositorio.obtenerCorteRevocacionRol(rolNormalizado));
        if (corteDurable > 0 && emitidoEnMs <= corteDurable) {
            return false;
        }
        if (CatalogoRolesPermisos.ROL_ADMINISTRADOR.equals(rolNormalizado)) {
            return true;
        }
        return repositorio.cargarPermisosRol(rolNormalizado).contains(accionRequerida);
    }

    public record UsuarioSupervisorVerificado(
            int id,
            String nombre,
            String rol,
            Set<String> permisos,
            long iatMinimoMs
    ) { }

    private <T> T ejecutarPbkdf2Acotado(java.util.function.Supplier<T> tarea) {
        boolean adquirido = false;
        try {
            adquirido = semaforoPbkdf2.tryAcquire(2, TimeUnit.SECONDS);
            if (!adquirido) {
                throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                        "Servidor ocupado verificando credenciales, reintenta en un momento");
            }
            return tarea.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "Verificación de credenciales interrumpida");
        } finally {
            if (adquirido) {
                semaforoPbkdf2.release();
            }
        }
    }

    private static String normalizarRol(String rol) {
        return rol != null ? rol.trim() : null;
    }

    private boolean verificarClaveTiempoUniforme(char[] clave, String passwordGuardada) {
        boolean esHash = codificador.esHashSoportado(passwordGuardada);
        try {
            boolean ok = codificador.verificar(clave, passwordGuardada);
            if (!esHash) {
                // Evita timing oracle que distinguiría contraseñas heredadas sin migrar de hashes PBKDF2.
                codificador.verificarDummyAntiTiming(clave);
            }
            return ok;
        } catch (IllegalArgumentException ex) {
            codificador.verificarDummyAntiTiming(clave);
            return false;
        }
    }

    private static ExcepcionApi noAutorizado() {
        return new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, MENSAJE_NO_AUTORIZADO);
    }
}
