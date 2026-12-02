package com.restaurante.swing.cliente;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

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
    void consultarSaludDevuelveDtoCuandoBackendResponde200() {
        Instant instante = Instant.parse("2026-12-02T16:00:00Z");
        registrarJson("/api/v1/health", 200,
                new RespuestaSaludDto("OK", "restaurante-backend", "2.0.0-SNAPSHOT", true, instante));

        ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2));
        RespuestaSaludDto salud = cliente.consultarSalud();

        assertThat(salud.estado()).isEqualTo("OK");
        assertThat(salud.baseDatosDisponible()).isTrue();
        assertThat(salud.timestamp()).isEqualTo(instante);
    }

    @Test
    void consultarSaludDevuelveEstadoDegradadoCuandoBackendResponde503() {
        Instant instante = Instant.parse("2026-12-02T16:00:00Z");
        registrarJson("/api/v1/health", 503,
                new RespuestaSaludDto("DEGRADADO", "restaurante-backend", "2.0.0-SNAPSHOT", false, instante));

        ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2));
        RespuestaSaludDto salud = cliente.consultarSalud();

        assertThat(salud.estado()).isEqualTo("DEGRADADO");
        assertThat(salud.baseDatosDisponible()).isFalse();
    }

    @Test
    void traduceErrorApiDtoAExcepcionApiConCodigoYDetalles() {
        Instant instante = Instant.parse("2026-12-02T16:00:00Z");
        registrarJson("/api/v1/recurso", 400,
                ErrorApiDto.of(CodigoErrorApi.VALIDACION, "Campo requerido", "/api/v1/recurso", instante, Map.of("campo", "nombre")));

        ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2));

        assertThatThrownBy(() -> cliente.get("/api/v1/recurso", RespuestaSaludDto.class))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> {
                    ExcepcionApi apiEx = (ExcepcionApi) ex;
                    assertThat(apiEx.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
                    assertThat(apiEx.getMessage()).isEqualTo("Campo requerido");
                    assertThat(apiEx.getDetalles()).containsEntry("campo", "nombre");
                });
    }

    @Test
    void lanzaServicioNoDisponibleCuandoNoHayConexionConBackend() throws Exception {
        int puertoCerrado;
        try (ServerSocket ss = new ServerSocket(0)) {
            puertoCerrado = ss.getLocalPort();
        }
        ClienteHttpBackend cliente = new ClienteHttpBackend(URI.create("http://127.0.0.1:" + puertoCerrado), Duration.ofSeconds(1));

        assertThatThrownBy(cliente::consultarSalud)
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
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
}
