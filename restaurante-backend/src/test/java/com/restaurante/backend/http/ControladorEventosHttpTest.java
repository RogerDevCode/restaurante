package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioAutenticacion;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioTokensSesion;
import com.restaurante.backend.eventos.TopicosEventos;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ControladorEventosHttpTest {

    private static final Instant INSTANTE = Instant.parse("2026-12-02T15:00:00Z");
    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private final Clock reloj = Clock.fixed(INSTANTE, ZoneOffset.UTC);
    private final ObjectMapper mapper = AplicacionBackend.crearObjectMapper();

    private AplicacionBackend crearAplicacion() {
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
            @Override public Set<String> cargarPermisosRol(String rol) { return Set.of("CONSULTAR_PEDIDOS_PENDIENTES"); }
        };
        ServicioAutenticacion auth = new ServicioAutenticacion(repo, codificador, tokens, reloj);
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "restaurante-backend", "dev");
        return new AplicacionBackend(salud, auth, reloj, 30);
    }

    private String login(io.javalin.testtools.HttpClient client) throws Exception {
        var res = client.post("/api/v1/auth/login", new SolicitudLoginDto("cajero@rest.local", "clave123", "CAJA-1"));
        assertThat(res.code()).isEqualTo(200);
        return mapper.readValue(res.body().string(), RespuestaLoginDto.class).token();
    }

    @Test
    void eventosSinTokenDevuelve401YTokenPorQuerySoloValeEnEventos() {
        Javalin app = crearAplicacion().crearApp();
        JavalinTest.test(app, (server, client) -> {
            assertThat(client.get("/api/v1/eventos").code()).isEqualTo(401);
            String token = login(client);
            // ?token= en otra ruta NO autentica (solo /api/v1/eventos lo admite por EventSource)
            assertThat(client.get("/api/v1/auth/me?token=" + token).code()).isEqualTo(401);
            assertThat(client.get("/api/v1/auth/me", req -> req.header("Authorization", "Bearer " + token)).code()).isEqualTo(200);
        });
    }

    @Test
    void eventosEmpujaInvalidacionTrasPublicarYRepiteDesdeLastEventId() throws Exception {
        AplicacionBackend aplicacion = crearAplicacion();
        Javalin app = aplicacion.crearApp();
        JavalinTest.test(app, (server, client) -> {
            String token = login(client);
            int puerto = server.port();
            HttpClient http = HttpClient.newHttpClient();

            HttpRequest peticion = HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + puerto + "/api/v1/eventos?token=" + token))
                    .header("Accept", "text/event-stream")
                    .timeout(Duration.ofMinutes(2))
                    .GET().build();
            HttpResponse<Stream<String>> respuesta = http.send(peticion, HttpResponse.BodyHandlers.ofLines());
            assertThat(respuesta.statusCode()).isEqualTo(200);
            assertThat(respuesta.headers().firstValue("Content-Type"))
                    .hasValueSatisfying(valor -> assertThat(valor).contains("text/event-stream"));

            BlockingQueue<String> lineas = new LinkedBlockingQueue<>();
            Thread lector = Thread.ofVirtual().start(() -> respuesta.body().forEach(lineas::offer));

            // La suscripción SSE se registra asíncrono en el servidor: publicar en reintentos acotados
            String bloque = "";
            for (int intento = 0; intento < 20 && !bloque.contains("actualizacion"); intento++) {
                aplicacion.busEventos().publicar(TopicosEventos.PEDIDOS, Map.of("idPedido", 42));
                bloque = tomarHasta(lineas, new String[] {"pedidos", "42"}, Duration.ofMillis(700));
            }
            assertThat(bloque).contains("actualizacion");

            respuesta.body().close();
            lector.join(3000);

            // Replay: reconectar con Last-Event-ID=0 debe reenviar el evento histórico
            HttpRequest reconexion = HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + puerto + "/api/v1/eventos?token=" + token))
                    .header("Accept", "text/event-stream")
                    .header("Last-Event-Id", "0")
                    .timeout(Duration.ofMinutes(2))
                    .GET().build();
            HttpResponse<Stream<String>> respuesta2 = http.send(reconexion, HttpResponse.BodyHandlers.ofLines());
            assertThat(respuesta2.statusCode()).isEqualTo(200);
            BlockingQueue<String> lineas2 = new LinkedBlockingQueue<>();
            Thread lector2 = Thread.ofVirtual().start(() -> respuesta2.body().forEach(lineas2::offer));
            assertThat(tomarHasta(lineas2, "pedidos")).contains("actualizacion");
            respuesta2.body().close();
            lector2.join(3000);
        });
    }

    private static String tomarHasta(BlockingQueue<String> lineas, String... fragmentos) throws InterruptedException {
        return tomarHasta(lineas, fragmentos, Duration.ofSeconds(10));
    }

    private static String tomarHasta(BlockingQueue<String> lineas, String[] fragmentos, Duration espera) throws InterruptedException {
        StringBuilder acumulado = new StringBuilder();
        long limite = System.nanoTime() + espera.toNanos();
        while (System.nanoTime() < limite) {
            String linea = lineas.poll(500, TimeUnit.MILLISECONDS);
            if (linea != null) {
                acumulado.append(linea).append('\n');
                boolean cumple = true;
                for (String fragmento : fragmentos) {
                    cumple &= acumulado.toString().contains(fragmento);
                }
                if (cumple) {
                    return acumulado.toString();
                }
            }
        }
        return acumulado.toString();
    }
}
