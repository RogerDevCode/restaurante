package infraestructura.api;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.assertj.core.api.Assertions.assertThat;

class ServidorRestTabletsBackendBridgeTest {
    private String backendProperty;
    private int port;
    private Field claveActual;
    private Object claveActualAnterior;
    private HttpServer backend;

    @AfterEach
    void limpiar() throws Exception {
        ServidorRestTablets.detener();
        if (backend != null) backend.stop(0);
        if (backendProperty == null) System.clearProperty("restaurante.backend.url");
        else System.setProperty("restaurante.backend.url", backendProperty);
        if (claveActual != null) claveActual.set(null, claveActualAnterior);
    }

    @Test
    void consultaVersionYReenviaComandaPwaConHmacYClaveIdempotenteEstable() throws Exception {
        backendProperty = System.getProperty("restaurante.backend.url");
        byte[] secreto = new byte[32];
        java.util.Arrays.fill(secreto, (byte) 42);
        claveActual = GestorTokensApi.class.getDeclaredField("claveActual");
        claveActual.setAccessible(true);
        claveActualAnterior = claveActual.get(null);
        claveActual.set(null, secreto);

        AtomicInteger consultasVersion = new AtomicInteger();
        AtomicInteger comandas = new AtomicInteger();
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> claveBackend = new AtomicReference<>();
        AtomicReference<String> payloadBackend = new AtomicReference<>();
        backend = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        backend.createContext("/api/v1/pedidos/version-mesa", exchange -> {
            int version = 6 + consultasVersion.incrementAndGet();
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            responder(exchange, 200, "{\"version\":" + version + "}");
        });
        backend.createContext("/api/v1/comandas", exchange -> {
            comandas.incrementAndGet();
            claveBackend.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            payloadBackend.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            responder(exchange, 201, "{\"idPedido\":876}");
        });
        backend.start();

        try (ServerSocket socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
        System.setProperty("restaurante.backend.url", "http://127.0.0.1:" + backend.getAddress().getPort() + "/");
        ServidorRestTablets.iniciar(port);
        String token = tokenHmac(secreto);
        String keyPwa = "PWA-RETRY-" + UUID.randomUUID();
        String cuerpo = "{\"id_sala\":1,\"num_mesa\":2,\"items\":[{\"id_plato\":4,\"cantidad\":2,\"notas\":\"sin cebolla\"}]}";

        HttpResponse<String> primera = enviarComanda(token, keyPwa, cuerpo);
        HttpResponse<String> reintento = enviarComanda(token, keyPwa, cuerpo);

        assertThat(primera.statusCode()).isEqualTo(201);
        assertThat(primera.body()).contains("\"id_pedido\":876");
        assertThat(reintento.statusCode()).isEqualTo(201);
        assertThat(authorization.get()).isEqualTo("Bearer " + token);
        assertThat(claveBackend.get()).isEqualTo(UUID.nameUUIDFromBytes(keyPwa.getBytes(StandardCharsets.UTF_8)).toString());
        assertThat(payloadBackend.get()).contains("\"versionEsperada\":8", "\"numeroMesa\":2", "\"comentario\":\"sin cebolla\"");
        assertThat(consultasVersion).hasValue(2);
        assertThat(comandas).hasValue(2);
    }

    private HttpResponse<String> enviarComanda(String token, String key, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/comandas"))
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String tokenHmac(byte[] secreto) throws Exception {
        long ahora = System.currentTimeMillis();
        String json = "{\"sub\":1,\"cedula\":\"V-12345678\",\"nombre\":\"Mesonero Test\",\"rol\":\"MESONERO\",\"iat\":"
                + ahora + ",\"exp\":" + (ahora + 60_000) + ",\"nonce\":\"fase5\"}";
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secreto, "HmacSHA256"));
        return payload + "." + java.util.HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private static void responder(com.sun.net.httpserver.HttpExchange exchange, int status, String cuerpo) throws java.io.IOException {
        byte[] datos = cuerpo.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, datos.length);
        try (OutputStream salida = exchange.getResponseBody()) { salida.write(datos); }
    }
}
