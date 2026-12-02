package com.restaurante.swing.cliente;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClienteHttpBackendTest {

    private HttpServer servidor;
    private ObjectMapper mapper;
    private URI baseUri;

    @BeforeEach
    void setUp() throws Exception {
        mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        servidor.start();
        baseUri = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        if (servidor != null) {
            servidor.stop(0);
        }
    }

    @Test
    void consultarSaludDevuelveDtoCuandoBackendResponde200YToleraCamposNuevosYUtf8() {
        registrarTexto("/api/v1/health", 200, "application/json; charset=invalid-charset", """
                {"estado":"OK","servicio":"restaurante-backend áéíóúñ€","version":"2.0","baseDatosDisponible":true,"timestamp":"2026-12-02T16:00:00Z","campoFuturo":123}
                """);

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            RespuestaSaludDto salud = cliente.consultarSalud();
            assertThat(salud.estado()).isEqualTo("OK");
            assertThat(salud.servicio()).isEqualTo("restaurante-backend áéíóúñ€");
            assertThat(salud.baseDatosDisponible()).isTrue();
        }
    }

    @Test
    void preservaBasePathCuandoLaUrlTieneSubrutaConOSinSlashFinal() {
        Instant instante = Instant.parse("2026-12-02T16:00:00Z");
        registrarJson("/proxy/restaurante/api/v1/health", 200,
                new RespuestaSaludDto("OK", "restaurante-backend", "2.0", true, instante));

        try (ClienteHttpBackend sinSlash = new ClienteHttpBackend(URI.create(baseUri + "/proxy/restaurante"), Duration.ofSeconds(2));
             ClienteHttpBackend conSlash = new ClienteHttpBackend(URI.create(baseUri + "/proxy/restaurante/"), Duration.ofSeconds(2))) {
            assertThat(sinSlash.consultarSalud().estado()).isEqualTo("OK");
            assertThat(conSlash.consultarSalud().estado()).isEqualTo("OK");
        }
    }

    @Test
    void consultarSaludDevuelveEstadoDegradadoCuando503TieneJsonValidoYServicioNoDisponibleSiEsHtmlOVacio() {
        Instant instante = Instant.parse("2026-12-02T16:00:00Z");
        registrarJson("/api/v1/health", 503,
                new RespuestaSaludDto("DEGRADADO", "restaurante-backend", "2.0", false, instante));

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            RespuestaSaludDto salud = cliente.consultarSalud();
            assertThat(salud.estado()).isEqualTo("DEGRADADO");
            assertThat(salud.baseDatosDisponible()).isFalse();
        }

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 503, "text/html", "<html><body>503 Service Unavailable</body></html>");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
        }

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 503, "text/plain", "");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
        }
    }

    @Test
    void traduceErroresHttpDeProxyJsonDesconocidoYErrorApiDto() {
        registrarTexto("/api/v1/health", 400, "application/json", """
                {"codigo":"CODIGO_FUTURO","mensaje":"Error validacion","ruta":"/api/v1/health","timestamp":"2026-12-02T16:00:00Z","detalles":{"k":null,"campo":"x"}}
                """);
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> {
                        ExcepcionApi api = (ExcepcionApi) ex;
                        assertThat(api.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
                        assertThat(api.getDetalles()).containsEntry("campo", "x");
                    });
        }

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 502, "text/html", "Bad Gateway");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
        }

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 405, "text/plain", "Method Not Allowed");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
        }
    }

    @Test
    void fallaConErrorInternoAnte200ConJsonCorruptoOCuerpoVacioYRedireccion302() {
        registrarTexto("/api/v1/health", 200, "application/json", "{invalido");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.ERROR_INTERNO));
        }

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 200, "application/json", "");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.ERROR_INTERNO));
        }

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 302, "text/plain", "");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.ERROR_INTERNO));
        }
    }

    @Test
    void lanzaServicioNoDisponibleCuandoNoHayConexionOTimeoutDeLectura() throws Exception {
        int puertoCerrado;
        try (ServerSocket ss = new ServerSocket(0)) {
            puertoCerrado = ss.getLocalPort();
        }
        try (ClienteHttpBackend clienteCerrado = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + puertoCerrado), Duration.ofSeconds(1))) {
            assertThatThrownBy(clienteCerrado::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
        }

        servidor.createContext("/api/v1/health", exchange -> {
            try {
                Thread.sleep(450);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] cuerpo = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        try (ClienteHttpBackend clienteLento = new ClienteHttpBackend(baseUri, Duration.ofMillis(100))) {
            assertThatThrownBy(clienteLento::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
        }
    }

    @Test
    void rechazaUriYTimeoutInvalidosEnConstructor() {
        assertThatThrownBy(() -> new ClienteHttpBackend(null, Duration.ofSeconds(1)))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(URI.create("ftp://localhost:8080"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(URI.create("/relativa"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(baseUri, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(baseUri, Duration.ofMillis(-5)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void registrarJson(String ruta, int status, Object payload) {
        servidor.createContext(ruta, exchange -> {
            byte[] cuerpo = mapper.writeValueAsBytes(payload);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
    }

    private void registrarTexto(String ruta, int status, String contentType, String contenido) {
        servidor.createContext(ruta, exchange -> {
            byte[] cuerpo = contenido.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", contentType);
            exchange.sendResponseHeaders(status, cuerpo.length == 0 ? -1 : cuerpo.length);
            if (cuerpo.length > 0) {
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            } else {
                exchange.close();
            }
        });
    }
}
