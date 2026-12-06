package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioSesionMesoneroBackend;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.backend.pedidos.RepositorioPedidosBackend;
import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AplicacionBackendPedidosHmacTest {
    private static final String CLAVE = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-03T15:00:00Z"), ZoneOffset.UTC);
    private static final ObjectMapper MAPPER = AplicacionBackend.crearObjectMapper();

    @Test
    void aceptaTokenPwaEnBackendSeparadoYProtegeVersionComandaYRetiro() throws Exception {
        AtomicReference<String> actor = new AtomicReference<>();
        AtomicReference<SolicitudAjustarComandaDto> ajusteCapturado = new AtomicReference<>();
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(pedido()); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return pedido(); }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String key, String quien, Integer idMesonero) {
                actor.set(quien);
                return resultado("INICIAL", "PREPARAR", 1, false);
            }
            @Override public boolean anularFuga(int id, int version, String motivo, String quien) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String key, String quien, Integer idMesonero) {
                actor.set(quien); ajusteCapturado.set(s);
                return resultado("AJUSTE", "RETIRAR", 1, false);
            }
        };
        ServicioSesionMesoneroBackend sesiones = new ServicioSesionMesoneroBackend(new RepositorioSesionMesoneroBackend() {
            @Override public Optional<String> claveActualHex() { return Optional.of(CLAVE); }
            @Override public Optional<String> nombreMesoneroActivo(int id) { return id == 12 ? Optional.of("Ana Pérez") : Optional.empty(); }
        }, MAPPER, RELOJ);
        var salud = new ServicioSaludBackend(() -> true, RELOJ, "backend-it", "test");
        ServicioPedidosBackend pedidos = new ServicioPedidosBackend(repo);
        Javalin app = new AplicacionBackend(salud, null, null, null, pedidos, sesiones, RELOJ).crearApp();
        String token = tokenPwa();

        JavalinTest.test(app, (server, client) -> {
            var version = client.get("/api/v1/pedidos/version-mesa?idSala=2&numeroMesa=4",
                    request -> request.header("Authorization", "Bearer " + token));
            assertThat(version.code()).isEqualTo(200);
            assertThat(version.body().string()).contains("\"version\":3");

            String key = java.util.UUID.randomUUID().toString();
            var comando = client.post("/api/v1/comandas", """
                    {"idSala":2,"numeroMesa":4,"versionEsperada":3,"imprimirComanda":false,
                     "items":[{"idPlato":9,"cantidad":1,"comentario":"normal"}]}
                    """, request -> {
                        request.header("Authorization", "Bearer " + token);
                        request.header("Idempotency-Key", key);
                    });
            assertThat(comando.code()).isEqualTo(201);
            assertThat(actor.get()).isEqualTo("Ana Pérez");

            var ajuste = client.put("/api/v1/pedidos/41/comanda", new SolicitudAjustarComandaDto(3,
                    "Retiro validado", List.of(new ItemComandaDto(9, 1, "normal")), false), request -> {
                        request.header("Authorization", "Bearer " + token);
                        request.header("Idempotency-Key", java.util.UUID.randomUUID().toString());
                    });
            assertThat(ajuste.code()).isEqualTo(201);
            assertThat(actor.get()).isEqualTo("Ana Pérez");
            assertThat(ajusteCapturado.get().motivo()).isEqualTo("Retiro validado");
        });
    }

    @Test
    void rechazaTokenPwaAlteradoEnEndpointDePedidos() {
        Javalin app = new AplicacionBackend(new ServicioSaludBackend(() -> true, RELOJ, "backend-it", "test"),
                null, null, null, new ServicioPedidosBackend(new RepositorioPedidosBackend() {
                    @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
                    @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
                    @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
                    @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
                    @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
                }), new ServicioSesionMesoneroBackend(new RepositorioSesionMesoneroBackend() {
                    @Override public Optional<String> claveActualHex() { return Optional.of(CLAVE); }
                    @Override public Optional<String> nombreMesoneroActivo(int id) { return Optional.of("Ana Pérez"); }
                }, MAPPER, RELOJ), RELOJ).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var response = client.get("/api/v1/pedidos/version-mesa?idSala=2&numeroMesa=4",
                    request -> request.header("Authorization", "Bearer " + tokenPwaUnchecked() + "x"));
            assertThat(response.code()).isEqualTo(401);
        });
    }

    private static PedidoDto pedido() {
        return new PedidoDto(41, 2, 4, "MESA", "PENDIENTE", 3,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "Ana Pérez", "2026-12-03", List.<DetallePedidoDto>of());
    }

    private static ResultadoComandaDto resultado(String tipo, String accion, int cantidad, boolean repetida) {
        var movimiento = new MovimientoComandaDto(accion, 1, "Arepa", cantidad, "normal", 9,
                "USD", BigDecimal.TEN, true, false, new BigDecimal("16.00"));
        var comanda = new ComandaDto(99, 41, 3, tipo, List.of(movimiento));
        return new ResultadoComandaDto(41, 2, 4, cantidad, 99, 3, 4, repetida, comanda);
    }

    private static String tokenPwa() throws Exception { return tokenPwaUnchecked(); }

    private static String tokenPwaUnchecked() {
        try {
            String json = "{\"sub\":12,\"cedula\":\"V-12\",\"nombre\":\"Ana Pérez\",\"rol\":\"MESONERO\",\"iat\":"
                    + RELOJ.millis() + ",\"exp\":" + (RELOJ.millis() + Duration.ofHours(2).toMillis()) + ",\"nonce\":\"fase5\"}";
            String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HexFormat.of().parseHex(CLAVE), "HmacSHA256"));
            return payload + "." + HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
