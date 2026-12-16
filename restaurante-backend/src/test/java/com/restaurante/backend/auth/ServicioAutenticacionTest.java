package com.restaurante.backend.auth;

import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioAutenticacionTest {

    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private AtomicReference<Instant> relojRef;
    private CodificadorContrasenaPbkdf2 codificador;
    private ServicioTokensSesion tokens;
    private RepoAuthEnMemoria repo;
    private ServicioAutenticacion servicio;

    @BeforeEach
    void setUp() {
        relojRef = new AtomicReference<>(Instant.parse("2026-12-02T15:00:00Z"));
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return relojRef.get(); }
        };
        codificador = new CodificadorContrasenaPbkdf2();
        tokens = new ServicioTokensSesion(SECRETO, clock, Duration.ofHours(14));
        repo = new RepoAuthEnMemoria();
        servicio = new ServicioAutenticacion(repo, codificador, tokens, clock);
    }

    @Test
    void autenticaUsuarioPbkdf2YCargaPermisosYPermiteMultiplesCajas() {
        String hash = codificador.hash("clave123".toCharArray());
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                1, "CajeroUno", "cajero@rest.local", hash, "Cajero", true));
        repo.permisosPorRol.put("Cajero", Set.of("COBRAR_PEDIDOS", "CONSULTAR_HISTORIAL"));

        RespuestaLoginDto r1 = servicio.iniciarSesion(new SolicitudLoginDto("cajero@rest.local", "clave123", "CAJA-1"));
        RespuestaLoginDto r2 = servicio.iniciarSesion(new SolicitudLoginDto("CajeroUno", "clave123", "CAJA-2"));

        assertThat(r1.token()).isNotEqualTo(r2.token());
        assertThat(r1.usuario().id()).isEqualTo(1);
        assertThat(r1.usuario().rol()).isEqualTo("Cajero");
        assertThat(r1.usuario().caja()).isEqualTo("CAJA-1");
        assertThat(r2.usuario().caja()).isEqualTo("CAJA-2");
        assertThat(r1.usuario().permisos()).containsExactlyInAnyOrder("COBRAR_PEDIDOS", "CONSULTAR_HISTORIAL");
    }

    @Test
    void migraClaveLegacyTextoPlanoAPbkdf2ConCasYSinSobrescribirCambioAdmin() {
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                2, "admin_legacy", "admin@rest.local", "admin", "Administrador", true));
        repo.permisosPorRol.put("Administrador", Set.of("COBRAR_PEDIDOS", "GESTIONAR_USUARIOS"));

        RespuestaLoginDto res = servicio.iniciarSesion(new SolicitudLoginDto("admin@rest.local", "admin", "CAJA-1"));

        assertThat(res.usuario().rol()).isEqualTo("Administrador");
        assertThat(codificador.esHashSoportado(repo.usuariosPorId.get(2).passwordGuardada())).isTrue();

        // CAS rechaza actualización si la contraseña guardada cambió concurrentemente
        repo.actualizarHashPasswordSiCoincide(2, "otro_valor_antiguo", "hash_viejo");
        assertThat(repo.usuariosPorId.get(2).passwordGuardada()).isNotEqualTo("hash_viejo");
    }

    @Test
    void bloqueaAlQuintoIntentoFallidoYDesbloqueaAlVencerVentanaDe30Segundos() {
        String hash = codificador.hash("correcta".toCharArray());
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                3, "CajeroBloqueo", "bloqueo@rest.local", hash, "Cajero", true));

        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> servicio.iniciarSesion(new SolicitudLoginDto("bloqueo@rest.local", "mala", "CAJA-1")))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
            assertThat(repo.intentos.get(3)[1]).isZero();
        }

        assertThatThrownBy(() -> servicio.iniciarSesion(new SolicitudLoginDto("bloqueo@rest.local", "mala", "CAJA-1")))
                .isInstanceOf(ExcepcionApi.class);
        assertThat(repo.intentos.get(3)[0]).isEqualTo(5);
        assertThat(repo.intentos.get(3)[1]).isEqualTo(relojRef.get().toEpochMilli() + 30_000L);

        relojRef.set(relojRef.get().plusSeconds(29));
        assertThatThrownBy(() -> servicio.iniciarSesion(new SolicitudLoginDto("bloqueo@rest.local", "correcta", "CAJA-1")))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));

        relojRef.set(relojRef.get().plusSeconds(1));
        RespuestaLoginDto ok = servicio.iniciarSesion(new SolicitudLoginDto("bloqueo@rest.local", "correcta", "CAJA-1"));
        assertThat(ok.usuario().id()).isEqualTo(3);
        assertThat(repo.intentos).doesNotContainKey(3);
    }

    @Test
    void fallosConcurrentesDesdeVariasCajasNoPierdenConteoYAplicanBloqueo() throws Exception {
        String hash = codificador.hash("correcta".toCharArray());
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                10, "MultiCaja", "multi@rest.local", hash, "Cajero", true));

        int hilos = 8;
        CountDownLatch listos = new CountDownLatch(hilos);
        CountDownLatch arrancar = new CountDownLatch(1);
        AtomicInteger rechazos = new AtomicInteger();

        try (var pool = Executors.newFixedThreadPool(hilos)) {
            for (int i = 0; i < hilos; i++) {
                final int idx = i;
                pool.submit(() -> {
                    listos.countDown();
                    arrancar.await();
                    try {
                        servicio.iniciarSesion(new SolicitudLoginDto("multi@rest.local", "mala", "CAJA-" + idx));
                    } catch (ExcepcionApi ex) {
                        if (ex.getCodigo() == CodigoErrorApi.NO_AUTORIZADO) {
                            rechazos.incrementAndGet();
                        }
                    }
                    return null;
                });
            }
            listos.await(2, TimeUnit.SECONDS);
            arrancar.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(rechazos.get()).isEqualTo(hilos);
        assertThat(repo.intentos.get(10)[0]).isGreaterThanOrEqualTo(5);
        assertThat(repo.estaBloqueado(10, relojRef.get().toEpochMilli())).isTrue();
    }

    @Test
    void rechazaUsuarioInactivoRolNoReconocidoInexistenteYHashCorruptoSinExponerDiferencias() {
        String hash = codificador.hash("secreta".toCharArray());
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                4, "Inactivo", "inactivo@rest.local", hash, "Cajero", false));
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                5, "RolRaro", "raro@rest.local", hash, "SuperHacker", true));
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                6, "HashRoto", "roto@rest.local", "pbkdf2-sha256$corrupto", "Cajero", true));
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                8, "   ", "sin.nombre@rest.local", hash, "Cajero", true));

        for (String id : Set.of("inactivo@rest.local", "raro@rest.local", "noexiste@rest.local",
                "roto@rest.local", "sin.nombre@rest.local")) {
            assertThatThrownBy(() -> servicio.iniciarSesion(new SolicitudLoginDto(id, "secreta", "")))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
        }
    }

    @Test
    void consultarSesionActualRevalidaEstadoActivoCambioDeRolYRevocacionPorLogout() {
        String hash = codificador.hash("clave".toCharArray());
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                7, "Mesonero1", "meso@rest.local", hash, "Mesonero", true));
        repo.permisosPorRol.put("Mesonero", Set.of("REGISTRAR_PEDIDOS"));

        RespuestaLoginDto login1 = servicio.iniciarSesion(new SolicitudLoginDto("meso@rest.local", "clave", "TABLET-1"));
        RespuestaLoginDto login2 = servicio.iniciarSesion(new SolicitudLoginDto("meso@rest.local", "clave", "CAJA-1"));

        UsuarioSesionDto actual = servicio.consultarSesionActual(login1.token());
        assertThat(actual.id()).isEqualTo(7);
        assertThat(actual.caja()).isEqualTo("TABLET-1");
        assertThat(actual.permisos()).containsExactly("REGISTRAR_PEDIDOS");

        servicio.cerrarSesion(login1.token());
        assertThatThrownBy(() -> servicio.consultarSesionActual(login1.token()))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
        assertThat(servicio.consultarSesionActual(login2.token()).caja()).isEqualTo("CAJA-1");

        // Cambio de rol posterior al login revoca la sesión
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                7, "Mesonero1", "meso@rest.local", hash, "Host", true));
        assertThatThrownBy(() -> servicio.consultarSesionActual(login2.token()))
                .isInstanceOf(ExcepcionApi.class);

        // Desactivación posterior también revoca
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                7, "Mesonero1", "meso@rest.local", hash, "Mesonero", false));
        assertThatThrownBy(() -> servicio.consultarSesionActual(login2.token()))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void revocacionDurableSobreviveReinicioDeBackendConMismoSecreto() {
        repo.guardarUsuario(new RepositorioAutenticacion.UsuarioAuthRegistro(
                12, "Cajero", "cajero@rest.com", codificador.hash("Clave123!".toCharArray()), "Cajero", true));
        repo.permisosPorRol.put("Cajero", Set.of("COBRAR_PEDIDOS"));

        Clock reloj = Clock.fixed(relojRef.get(), ZoneOffset.UTC);
        byte[] secretoCompartido = SECRETO.clone();
        ServicioAutenticacion instanciaA = new ServicioAutenticacion(
                repo, codificador, new ServicioTokensSesion(secretoCompartido, reloj, Duration.ofHours(8)), reloj);

        String tokenPrevio = instanciaA.iniciarSesion(new SolicitudLoginDto("cajero@rest.com", "Clave123!", "CAJA-1")).token();
        instanciaA.revocarSesionesDeUsuario(12);

        // Simula reinicio de backend o segunda instancia con nuevo ServicioTokensSesion y mismo secreto + misma BD
        ServicioAutenticacion instanciaB = new ServicioAutenticacion(
                repo, codificador, new ServicioTokensSesion(secretoCompartido, reloj, Duration.ofHours(8)), reloj);

        assertThatThrownBy(() -> instanciaB.consultarSesionActual(tokenPrevio))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo")
                .isEqualTo(CodigoErrorApi.NO_AUTORIZADO);

        String tokenNuevo = instanciaB.iniciarSesion(new SolicitudLoginDto("cajero@rest.com", "Clave123!", "CAJA-1")).token();
        assertThat(instanciaB.consultarSesionActual(tokenNuevo).id()).isEqualTo(12);

        // Doble revocación en el mismo milisegundo (Clock.fixed) también revoca tokenNuevo
        instanciaB.revocarSesionesDeUsuario(12);
        assertThatThrownBy(() -> instanciaB.consultarSesionActual(tokenNuevo))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo")
                .isEqualTo(CodigoErrorApi.NO_AUTORIZADO);

        // Logout durable sobrevive a un reinicio de backend
        String tokenLogout = instanciaB.iniciarSesion(new SolicitudLoginDto("cajero@rest.com", "Clave123!", "CAJA-1")).token();
        instanciaB.cerrarSesion(tokenLogout);
        ServicioAutenticacion instanciaC = new ServicioAutenticacion(
                repo, codificador, new ServicioTokensSesion(secretoCompartido, reloj, Duration.ofHours(8)), reloj);
        assertThatThrownBy(() -> instanciaC.consultarSesionActual(tokenLogout))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo")
                .isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
    }

    private static final class RepoAuthEnMemoria implements RepositorioAutenticacion {
        final Map<Integer, UsuarioAuthRegistro> usuariosPorId = new ConcurrentHashMap<>();
        final Map<Integer, long[]> intentos = new ConcurrentHashMap<>();
        final Map<String, Set<String>> permisosPorRol = new ConcurrentHashMap<>();

        void guardarUsuario(UsuarioAuthRegistro u) {
            usuariosPorId.put(u.id(), u);
        }

        @Override
        public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String identificador) {
            return usuariosPorId.values().stream()
                    .filter(u -> u.correo().equals(identificador) || u.nombre().equals(identificador))
                    .findFirst();
        }

        @Override
        public Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId) {
            return Optional.ofNullable(usuariosPorId.get(usuarioId));
        }

        @Override
        public boolean estaBloqueado(int usuarioId, long ahoraMs) {
            long[] estado = intentos.get(usuarioId);
            return estado != null && estado[1] > ahoraMs;
        }

        @Override
        public void registrarIntentoFallidoAtomico(int usuarioId, int maxIntentos, long duracionBloqueoMs, long ahoraMs) {
            intentos.compute(usuarioId, (k, actual) -> {
                if (actual != null && actual[1] > ahoraMs) {
                    return actual;
                }
                int base = (actual != null && actual[1] > 0) ? 0 : (actual != null ? (int) actual[0] : 0);
                int nuevos = base + 1;
                long bloqueo = nuevos >= maxIntentos ? ahoraMs + duracionBloqueoMs : 0L;
                return new long[]{nuevos, bloqueo};
            });
        }

        @Override
        public void limpiarIntentos(int usuarioId) {
            intentos.remove(usuarioId);
        }

        @Override
        public void actualizarHashPasswordSiCoincide(int usuarioId, String passwordEsperada, String hashActualizado) {
            usuariosPorId.computeIfPresent(usuarioId, (k, actual) ->
                    actual.passwordGuardada().equals(passwordEsperada)
                            ? new UsuarioAuthRegistro(actual.id(), actual.nombre(), actual.correo(),
                                    hashActualizado, actual.rol(), actual.activo())
                            : actual);
        }

        @Override
        public Set<String> cargarPermisosRol(String rol) {
            return permisosPorRol.getOrDefault(rol, Set.of());
        }

        private final Map<Integer, Long> cortesUsuario = new ConcurrentHashMap<>();
        private final Map<String, Long> cortesRol = new ConcurrentHashMap<>();

        @Override
        public void guardarCorteRevocacionUsuario(int usuarioId, long corteMs) {
            cortesUsuario.merge(usuarioId, corteMs, Math::max);
        }

        @Override
        public long obtenerCorteRevocacionUsuario(int usuarioId) {
            return cortesUsuario.getOrDefault(usuarioId, 0L);
        }

        @Override
        public void guardarCorteRevocacionRol(String rol, long corteMs) {
            cortesRol.merge(rol.trim().toLowerCase(java.util.Locale.ROOT), corteMs, Math::max);
        }

        @Override
        public long obtenerCorteRevocacionRol(String rol) {
            return cortesRol.getOrDefault(rol.trim().toLowerCase(java.util.Locale.ROOT), 0L);
        }

        private final Map<String, Long> jtiRevocados = new ConcurrentHashMap<>();

        @Override
        public void registrarTokenRevocado(String idToken, long expiraEnMs) {
            jtiRevocados.put(idToken, expiraEnMs);
        }

        @Override
        public boolean esTokenRevocado(String idToken) {
            return jtiRevocados.containsKey(idToken);
        }
    }
}
