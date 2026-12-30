package com.restaurante.backend.auth;

import com.restaurante.shared.dto.RespuestaAutorizacionSupervisorDto;
import com.restaurante.shared.dto.SolicitudAutorizacionSupervisorDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioAutorizacionSupervisorTest {

    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private AtomicReference<Instant> relojRef;
    private Clock clock;
    private CodificadorContrasenaPbkdf2 codificador;
    private ServicioTokensSesion tokensSesion;
    private RepoAuthStub repo;
    private ServicioAutenticacion servicioAuth;
    private ServicioAutorizacionSupervisor servicio;

    private UsuarioSesionDto operadorCajero;

    @BeforeEach
    void setUp() {
        relojRef = new AtomicReference<>(Instant.parse("2026-12-30T19:00:00Z"));
        clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return relojRef.get(); }
        };
        codificador = new CodificadorContrasenaPbkdf2();
        tokensSesion = new ServicioTokensSesion(SECRETO, clock, Duration.ofHours(14));
        repo = new RepoAuthStub();
        servicioAuth = new ServicioAutenticacion(repo, codificador, tokensSesion, clock);
        servicio = new ServicioAutorizacionSupervisor(servicioAuth, clock);

        String hashAdmin = codificador.hash("adminPass1!".toCharArray());
        String hashCajero = codificador.hash("cajeroPass1!".toCharArray());
        String hashMaitre = codificador.hash("maitrePass1!".toCharArray());

        repo.usuarios.put(1, new RepositorioAutenticacion.UsuarioAuthRegistro(
                1, "Carlos Admin", "admin@rest.local", hashAdmin, "Administrador", true));
        repo.usuarios.put(2, new RepositorioAutenticacion.UsuarioAuthRegistro(
                2, "Pedro Cajero", "cajero@rest.local", hashCajero, "Cajero", true));
        repo.usuarios.put(3, new RepositorioAutenticacion.UsuarioAuthRegistro(
                3, "Lucia Maitre", "maitre@rest.local", hashMaitre, "Maitre", true));

        repo.permisosPorRol.put("Cajero", Set.of("COBRAR_PEDIDOS", "OPERAR_MESAS"));
        repo.permisosPorRol.put("Maitre", Set.of("CANCELAR_CUENTA_PENDIENTE", "RETIRAR_ITEMS_ENVIADOS"));

        operadorCajero = new UsuarioSesionDto(2, "Pedro Cajero", "cajero@rest.local", "Cajero", "CAJA-1",
                Set.of("COBRAR_PEDIDOS", "OPERAR_MESAS"));
    }

    @Test
    void emiteYConsumeUnicaVezYRechazaReplayDesvioYExpiracion() {
        RespuestaAutorizacionSupervisorDto resp = servicio.autorizar(operadorCajero,
                new SolicitudAutorizacionSupervisorDto(
                        "admin@rest.local", "adminPass1!",
                        AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104, "Cliente se arrepintió"));

        assertThat(resp.supervisorId()).isEqualTo(1);
        assertThat(resp.supervisorNombre()).isEqualTo("Carlos Admin");
        assertThat(resp.expiraEn()).isEqualTo(relojRef.get().plusSeconds(60));

        // Desvío a otro pedido, otra acción u otro operador no debe consumir ni aceptar
        assertThatThrownBy(() -> servicio.consumirUnUso(
                resp.tokenSupervisor(), 2, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 105))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);

        assertThatThrownBy(() -> servicio.consumirUnUso(
                resp.tokenSupervisor(), 2, AccionesSupervisables.ANULAR_FACTURA_COBRADA, 104))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);

        assertThatThrownBy(() -> servicio.consumirUnUso(
                resp.tokenSupervisor(), 99, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);

        // Consumo legítimo único
        var verificado = servicio.consumirUnUso(
                resp.tokenSupervisor(), 2, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104);
        assertThat(verificado.supervisorId()).isEqualTo(1);
        assertThat(verificado.supervisorNombre()).isEqualTo("Carlos Admin");
        assertThat(verificado.motivo()).isEqualTo("Cliente se arrepintió");

        // Replay exacto falla
        assertThatThrownBy(() -> servicio.consumirUnUso(
                resp.tokenSupervisor(), 2, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);

        // Expiración a t + 61 s
        RespuestaAutorizacionSupervisorDto resp2 = servicio.autorizar(operadorCajero,
                new SolicitudAutorizacionSupervisorDto(
                        "admin@rest.local", "adminPass1!",
                        AccionesSupervisables.APLICAR_CORTESIA, 200, "Cortesía"));
        relojRef.set(relojRef.get().plusSeconds(61));
        assertThatThrownBy(() -> servicio.consumirUnUso(
                resp2.tokenSupervisor(), 2, AccionesSupervisables.APLICAR_CORTESIA, 200))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);
    }

    @Test
    void rechazaCrossProtocolEntreTokenDeSesionYTokenDeSupervisor() {
        var sesionEmitida = tokensSesion.emitir(1, "Administrador", "CAJA-1");
        assertThatThrownBy(() -> servicio.consumirUnUso(
                sesionEmitida.token(), 2, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104))
                .isInstanceOf(ExcepcionApi.class);

        RespuestaAutorizacionSupervisorDto sup = servicio.autorizar(operadorCajero,
                new SolicitudAutorizacionSupervisorDto(
                        "admin@rest.local", "adminPass1!",
                        AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104, "Motivo"));
        assertThatThrownBy(() -> tokensSesion.validar(sup.tokenSupervisor()))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
    }

    @Test
    void rechazaSiSupervisorEsDesactivadoORevocadoDuranteLos60Segundos() {
        RespuestaAutorizacionSupervisorDto resp = servicio.autorizar(operadorCajero,
                new SolicitudAutorizacionSupervisorDto(
                        "maitre@rest.local", "maitrePass1!",
                        AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104, "Cliente cambió de opinión"));

        // Desactivar supervisor tras emitir el token
        RepositorioAutenticacion.UsuarioAuthRegistro maitre = repo.usuarios.get(3);
        repo.usuarios.put(3, new RepositorioAutenticacion.UsuarioAuthRegistro(
                maitre.id(), maitre.nombre(), maitre.correo(), maitre.passwordGuardada(), maitre.rol(), false));

        assertThatThrownBy(() -> servicio.consumirUnUso(
                resp.tokenSupervisor(), 2, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);

        // Reactivar pero revocar permiso del rol Maitre
        repo.usuarios.put(3, maitre);
        repo.permisosPorRol.put("Maitre", Set.of("CANCELAR_CUENTA_PENDIENTE"));
        assertThatThrownBy(() -> servicio.consumirUnUso(
                resp.tokenSupervisor(), 2, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);
    }

    @Test
    void rechazaSupervisorSinPermisoYCuentaIntentosFallidos() {
        // Cajero intentando autorizarse a sí mismo sin permiso
        assertThatThrownBy(() -> servicio.autorizar(operadorCajero,
                new SolicitudAutorizacionSupervisorDto(
                        "cajero@rest.local", "cajeroPass1!",
                        AccionesSupervisables.ANULAR_FACTURA_COBRADA, 104, "Motivo")))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO);

        // Clave incorrecta registra intento fallido
        assertThatThrownBy(() -> servicio.autorizar(operadorCajero,
                new SolicitudAutorizacionSupervisorDto(
                        "admin@rest.local", "incorrecta",
                        AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104, "Motivo")))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
        assertThat(repo.fallosRegistrados.get()).isEqualTo(1);
    }

    private static final class RepoAuthStub implements RepositorioAutenticacion {
        final Map<Integer, UsuarioAuthRegistro> usuarios = new ConcurrentHashMap<>();
        final Map<String, Set<String>> permisosPorRol = new ConcurrentHashMap<>();
        final Map<Integer, Long> corteUsuario = new ConcurrentHashMap<>();
        final Map<String, Long> corteRol = new ConcurrentHashMap<>();
        final AtomicInteger fallosRegistrados = new AtomicInteger();

        @Override public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String id) {
            return usuarios.values().stream()
                    .filter(u -> u.correo().equalsIgnoreCase(id) || u.nombre().equalsIgnoreCase(id))
                    .findFirst();
        }
        @Override public Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId) {
            return Optional.ofNullable(usuarios.get(usuarioId));
        }
        @Override public boolean estaBloqueado(int usuarioId, long ahoraMs) { return false; }
        @Override public void registrarIntentoFallidoAtomico(int usuarioId, int max, long dur, long ahoraMs) {
            fallosRegistrados.incrementAndGet();
        }
        @Override public void limpiarIntentos(int usuarioId) { }
        @Override public void actualizarHashPasswordSiCoincide(int usuarioId, String esp, String hash) { }
        @Override public Set<String> cargarPermisosRol(String rol) {
            return permisosPorRol.getOrDefault(rol, Set.of());
        }
        @Override public long obtenerCorteRevocacionUsuario(int usuarioId) {
            return corteUsuario.getOrDefault(usuarioId, 0L);
        }
        @Override public long obtenerCorteRevocacionRol(String rol) {
            return corteRol.getOrDefault(rol, 0L);
        }
    }
}
