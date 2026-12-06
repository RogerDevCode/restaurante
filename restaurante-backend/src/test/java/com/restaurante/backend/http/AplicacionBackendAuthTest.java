package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioAutenticacion;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioTokensSesion;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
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

import static org.assertj.core.api.Assertions.assertThat;

class AplicacionBackendAuthTest {

    private static final Instant INSTANTE = Instant.parse("2026-12-02T15:00:00Z");
    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private final Clock reloj = Clock.fixed(INSTANTE, ZoneOffset.UTC);
    private final ObjectMapper mapper = AplicacionBackend.crearObjectMapper();

    private Javalin crearAppConAuth(int maxIntentosPorMinuto) {
        CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();
        ServicioTokensSesion tokens = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(8));
        String hash = codificador.hash("clave123".toCharArray());
        RepositorioAutenticacion repo = new RepositorioAutenticacion() {
            private final UsuarioAuthRegistro usuario = new UsuarioAuthRegistro(
                    1, "Cajero1", "cajero@rest.local", hash, "Cajero", true);

            @Override public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String id) {
                return ("cajero@rest.local".equals(id) || "Cajero1".equals(id)) ? Optional.of(usuario) : Optional.empty();
            }
            @Override public Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId) {
                return usuarioId == 1 ? Optional.of(usuario) : Optional.empty();
            }
            @Override public boolean estaBloqueado(int usuarioId, long ahoraMs) { return false; }
            @Override public void registrarIntentoFallidoAtomico(int usuarioId, int maxIntentos, long duracionMs, long ahoraMs) { }
            @Override public void limpiarIntentos(int usuarioId) { }
            @Override public void actualizarHashPasswordSiCoincide(int usuarioId, String esperada, String hashAct) { }
            @Override public Set<String> cargarPermisosRol(String rol) { return Set.of("COBRAR_PEDIDOS"); }
        };
        ServicioAutenticacion auth = new ServicioAutenticacion(repo, codificador, tokens, reloj);
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "restaurante-backend", "dev");
        return new AplicacionBackend(salud, auth, reloj, maxIntentosPorMinuto).crearApp();
    }

    @Test
    void loginMeYLogoutOperanMultiCajaYLogoutEsIdempotente() {
        Javalin app = crearAppConAuth(30);

        JavalinTest.test(app, (server, client) -> {
            var resLogin1 = client.post("/api/v1/auth/login", new SolicitudLoginDto("cajero@rest.local", "clave123", "CAJA-1"));
            assertThat(resLogin1.code()).isEqualTo(200);
            RespuestaLoginDto dto1 = mapper.readValue(resLogin1.body().string(), RespuestaLoginDto.class);
            assertThat(dto1.usuario().caja()).isEqualTo("CAJA-1");
            assertThat(dto1.usuario().permisos()).containsExactly("COBRAR_PEDIDOS");

            var resLogin2 = client.post("/api/v1/auth/login", new SolicitudLoginDto("Cajero1", "clave123", "CAJA-2"));
            assertThat(resLogin2.code()).isEqualTo(200);
            RespuestaLoginDto dto2 = mapper.readValue(resLogin2.body().string(), RespuestaLoginDto.class);
            assertThat(dto2.token()).isNotEqualTo(dto1.token());
            assertThat(dto2.usuario().caja()).isEqualTo("CAJA-2");

            var resMe = client.get("/api/v1/auth/me", req -> req.header("Authorization", "Bearer " + dto1.token()));
            assertThat(resMe.code()).isEqualTo(200);
            UsuarioSesionDto sesion = mapper.readValue(resMe.body().string(), UsuarioSesionDto.class);
            assertThat(sesion.id()).isEqualTo(1);
            assertThat(sesion.caja()).isEqualTo("CAJA-1");

            var resLogout = client.post("/api/v1/auth/logout", "", req -> req.header("Authorization", "Bearer " + dto1.token()));
            assertThat(resLogout.code()).isEqualTo(204);
            var resLogout2 = client.post("/api/v1/auth/logout", "", req -> req.header("Authorization", "Bearer " + dto1.token()));
            assertThat(resLogout2.code()).isEqualTo(204);

            var resMeRevocado = client.get("/api/v1/auth/me", req -> req.header("Authorization", "Bearer " + dto1.token()));
            assertThat(resMeRevocado.code()).isEqualTo(401);

            var resMeCaja2 = client.get("/api/v1/auth/me", req -> req.header("Authorization", "Bearer " + dto2.token()));
            assertThat(resMeCaja2.code()).isEqualTo(200);
        });
    }

    @Test
    void rechazaCredencialesInvalidasJsonNuloOMalformadoRateLimitYTokenAusente() {
        Javalin app = crearAppConAuth(30);

        JavalinTest.test(app, (server, client) -> {
            var resMalaClave = client.post("/api/v1/auth/login", new SolicitudLoginDto("cajero@rest.local", "incorrecta", "CAJA-1"));
            assertThat(resMalaClave.code()).isEqualTo(401);
            assertThat(mapper.readValue(resMalaClave.body().string(), ErrorApiDto.class).codigo()).isEqualTo("NO_AUTORIZADO");

            var resBodyNull = client.post("/api/v1/auth/login", "null");
            assertThat(resBodyNull.code()).isEqualTo(400);
            assertThat(mapper.readValue(resBodyNull.body().string(), ErrorApiDto.class).codigo()).isEqualTo("VALIDACION");

            var resBodyVacio = client.post("/api/v1/auth/login", "");
            assertThat(resBodyVacio.code()).isEqualTo(400);
            assertThat(mapper.readValue(resBodyVacio.body().string(), ErrorApiDto.class).codigo()).isEqualTo("VALIDACION");

            var resJsonRoto = client.post("/api/v1/auth/login", "{invalido");
            assertThat(resJsonRoto.code()).isEqualTo(400);
            assertThat(mapper.readValue(resJsonRoto.body().string(), ErrorApiDto.class).codigo()).isEqualTo("VALIDACION");

            var resClaveLarga = client.post("/api/v1/auth/login", Map.of("identificador", "cajero", "clave", "x".repeat(257)));
            assertThat(resClaveLarga.code()).isEqualTo(400);
            assertThat(mapper.readValue(resClaveLarga.body().string(), ErrorApiDto.class).codigo()).isEqualTo("VALIDACION");

            var resCamposFaltantes = client.post("/api/v1/auth/login", Map.of("identificador", "  ", "clave", ""));
            assertThat(resCamposFaltantes.code()).isEqualTo(400);
            assertThat(mapper.readValue(resCamposFaltantes.body().string(), ErrorApiDto.class).codigo()).isEqualTo("VALIDACION");

            assertThat(client.get("/api/v1/auth/me").code()).isEqualTo(401);
            assertThat(client.get("/api/v1/auth/me", req -> req.header("Authorization", "Basic abc")).code()).isEqualTo(401);
            assertThat(client.get("/api/v1/auth/me", req -> req.header("Authorization", "Bearer   ")).code()).isEqualTo(401);
            assertThat(client.post("/api/v1/auth/logout", "").code()).isEqualTo(401);
            assertThat(client.get("/api/v1/auth/login").code()).isEqualTo(404);
        });

        // Rate limit por IP responde 429 LIMITE_EXCEDIDO
        Javalin appLimitada = crearAppConAuth(2);
        JavalinTest.test(appLimitada, (server, client) -> {
            assertThat(client.post("/api/v1/auth/login", new SolicitudLoginDto("x", "y", "")).code()).isEqualTo(401);
            assertThat(client.post("/api/v1/auth/login", new SolicitudLoginDto("x", "y", "")).code()).isEqualTo(401);
            var limitado = client.post("/api/v1/auth/login", new SolicitudLoginDto("x", "y", ""));
            assertThat(limitado.code()).isEqualTo(429);
            assertThat(mapper.readValue(limitado.body().string(), ErrorApiDto.class).codigo())
                    .isEqualTo(CodigoErrorApi.LIMITE_EXCEDIDO.name());
        });
    }

    @Test
    void cajeroSinPermisoFiscalNoPuedeAnularFacturaCobrada() {
        Javalin app=crearAppConAuth(30);
        JavalinTest.test(app,(server,client)->{
            var login=client.post("/api/v1/auth/login",new SolicitudLoginDto("cajero@rest.local","clave123","CAJA-1"));
            RespuestaLoginDto sesion;
            try {sesion=mapper.readValue(login.body().string(),RespuestaLoginDto.class);}
            catch(java.io.IOException ex){throw new RuntimeException(ex);}
            var response=client.post("/api/v1/pedidos/41/anular-factura","{\"versionEsperada\":3,\"motivo\":\"error\"}",request->{
                request.header("Authorization","Bearer "+sesion.token());request.header("Idempotency-Key",java.util.UUID.randomUUID().toString());
            });
            assertThat(response.code()).isEqualTo(403);
            var arqueo=client.get("/api/v1/caja/arqueo?fecha=2026-12-03",request->request.header("Authorization","Bearer "+sesion.token()));
            assertThat(arqueo.code()).isEqualTo(403);
            var documento=client.get("/api/v1/pedidos/41/documento",request->request.header("Authorization","Bearer "+sesion.token()));
            assertThat(documento.code()).isEqualTo(403);
        });
    }
}
