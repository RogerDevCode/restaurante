package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioAutenticacion;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.auth.ServicioTokensSesion;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.RespuestaAutorizacionSupervisorDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudAutorizacionSupervisorDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ControladorAuthSupervisorHttpTest {

    private static final Instant INSTANTE = Instant.parse("2026-12-30T19:00:00Z");
    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private final Clock reloj = Clock.fixed(INSTANTE, ZoneOffset.UTC);
    private final ObjectMapper mapper = AplicacionBackend.crearObjectMapper();

    private Javalin crearApp(AtomicReference<String> tokenCapturadoEnCobro) {
        CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();
        ServicioTokensSesion tokens = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(8));
        String hashCajero = codificador.hash("cajero123".toCharArray());
        String hashAdmin = codificador.hash("admin123".toCharArray());
        RepositorioAutenticacion repo = new RepositorioAutenticacion() {
            private final UsuarioAuthRegistro cajero = new UsuarioAuthRegistro(
                    2, "Pedro Cajero", "cajero@rest.local", hashCajero, "Cajero", true);
            private final UsuarioAuthRegistro admin = new UsuarioAuthRegistro(
                    1, "Carlos Admin", "admin@rest.local", hashAdmin, "Administrador", true);

            @Override public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String id) {
                if ("cajero@rest.local".equalsIgnoreCase(id)) return Optional.of(cajero);
                if ("admin@rest.local".equalsIgnoreCase(id)) return Optional.of(admin);
                return Optional.empty();
            }
            @Override public Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId) {
                if (usuarioId == 2) return Optional.of(cajero);
                if (usuarioId == 1) return Optional.of(admin);
                return Optional.empty();
            }
            @Override public boolean estaBloqueado(int usuarioId, long ahoraMs) { return false; }
            @Override public void registrarIntentoFallidoAtomico(int usuarioId, int max, long dur, long ahoraMs) { }
            @Override public void limpiarIntentos(int usuarioId) { }
            @Override public void actualizarHashPasswordSiCoincide(int usuarioId, String esp, String hash) { }
            @Override public Set<String> cargarPermisosRol(String rol) {
                return "Administrador".equals(rol) ? Set.of("ANULAR_FACTURA_COBRADA", "APLICAR_CORTESIA") : Set.of("COBRAR_PEDIDOS");
            }
        };
        ServicioAutenticacion auth = new ServicioAutenticacion(repo, codificador, tokens, reloj);
        ServicioAutorizacionSupervisor sup = new ServicioAutorizacionSupervisor(auth, reloj);
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "restaurante-backend", "dev");

        Javalin app = Javalin.create(cfg -> {
            cfg.jsonMapper(new io.javalin.json.JavalinJackson(AplicacionBackend.crearObjectMapper(), true));
            new ManejadorErroresHttp(reloj).registrar(cfg.routes);
            new ManejadorAccesoHttp(auth, null, sup).registrar(cfg.routes);
            new ControladorAuthHttp(auth, null, sup, 30, reloj).registrar(cfg.routes);

            cfg.routes.post("/api/v1/test-cobro/{id}", ctx -> {
                tokenCapturadoEnCobro.set(ManejadorAccesoHttp.tokenSupervisorActual(ctx));
                ctx.status(200).json(Map.of("ok", true));
            }, RolRuta.COBRAR_PEDIDOS);

            cfg.routes.post("/api/v1/test-anular/{id}", ctx -> ctx.status(200).json(Map.of("ok", true)),
                    RolRuta.ANULAR_FACTURA_COBRADA);

            cfg.routes.post("/api/v1/test-usuarios/{id}", ctx -> ctx.status(200).json(Map.of("ok", true)),
                    RolRuta.GESTIONAR_USUARIOS);
        });
        return app;
    }

    @Test
    void emiteTokenSupervisorYEntregaHeaderInclusoCuandoRutaPasaPorPermisoBase() {
        AtomicReference<String> tokenEnCobro = new AtomicReference<>();
        Javalin app = crearApp(tokenEnCobro);

        JavalinTest.test(app, (server, client) -> {
            // Sin Bearer → 401
            var sinAuth = client.post("/api/v1/auth/autorizar-supervisor",
                    new SolicitudAutorizacionSupervisorDto("admin@rest.local", "admin123",
                            AccionesSupervisables.APLICAR_CORTESIA, 104, "Cortesía"));
            assertThat(sinAuth.code()).isEqualTo(401);

            // Login Cajero
            var login = client.post("/api/v1/auth/login", new SolicitudLoginDto("cajero@rest.local", "cajero123", "CAJA-1"));
            assertThat(login.code()).isEqualTo(200);
            String bearerCajero = mapper.readValue(login.body().string(), RespuestaLoginDto.class).token();

            // Emitir token de supervisor para CORTESIA en pedido 104
            var resSupCort = client.post("/api/v1/auth/autorizar-supervisor",
                    new SolicitudAutorizacionSupervisorDto("admin@rest.local", "admin123",
                            AccionesSupervisables.APLICAR_CORTESIA, 104, "Cortesía"),
                    req -> req.header("Authorization", "Bearer " + bearerCajero));
            assertThat(resSupCort.code()).isEqualTo(200);
            RespuestaAutorizacionSupervisorDto dtoCort = mapper.readValue(
                    resSupCort.body().string(), RespuestaAutorizacionSupervisorDto.class);

            // Ruta con permiso base COBRAR_PEDIDOS (el cajero ya lo tiene): header DEBE llegar al handler
            var resCobro = client.post("/api/v1/test-cobro/104", Map.of(),
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, dtoCort.tokenSupervisor()));
            assertThat(resCobro.code()).isEqualTo(200);
            assertThat(tokenEnCobro.get()).isEqualTo(dtoCort.tokenSupervisor());

            // Ruta sin permiso (ANULAR_FACTURA_COBRADA): sin token → 403
            var sinTokenAnular = client.post("/api/v1/test-anular/104", Map.of(),
                    req -> req.header("Authorization", "Bearer " + bearerCajero));
            assertThat(sinTokenAnular.code()).isEqualTo(403);

            // Emitir token para ANULAR_FACTURA_COBRADA en 104: pasa para 104, falla para 105
            var resSupAnular = client.post("/api/v1/auth/autorizar-supervisor",
                    new SolicitudAutorizacionSupervisorDto("admin@rest.local", "admin123",
                            AccionesSupervisables.ANULAR_FACTURA_COBRADA, 104, "Error fiscal"),
                    req -> req.header("Authorization", "Bearer " + bearerCajero));
            assertThat(resSupAnular.code()).isEqualTo(200);
            String tokAnular = mapper.readValue(resSupAnular.body().string(), RespuestaAutorizacionSupervisorDto.class)
                    .tokenSupervisor();

            var anularOk = client.post("/api/v1/test-anular/104", Map.of(),
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokAnular));
            assertThat(anularOk.code()).isEqualTo(200);

            var anularOtroId = client.post("/api/v1/test-anular/105", Map.of(),
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokAnular));
            assertThat(anularOtroId.code()).isEqualTo(403);

            // Ruta administrativa GESTIONAR_USUARIOS rechaza SIEMPRE (403)
            var adminBypass = client.post("/api/v1/test-usuarios/104", Map.of(),
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokAnular));
            assertThat(adminBypass.code()).isEqualTo(403);
        });
    }
}
