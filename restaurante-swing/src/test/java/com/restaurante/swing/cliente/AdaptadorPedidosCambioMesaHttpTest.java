package com.restaurante.swing.cliente;

import Modelo.PedidosRepositorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
import com.restaurante.shared.dto.SolicitudCambiarMesaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdaptadorPedidosCambioMesaHttpTest {

    @Test
    void enviaCambioDeMesaAlBackendYDeserializaResultado() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> bodyRecibido = new AtomicReference<>();
        var esperado = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 3, 2, "Terraza", 7, 4, "Carlos", "Prefieren sombra", true, List.of("COCINA", "BARRA"));

        server.createContext("/api/v1/pedidos/42/cambiar-mesa", exchange -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("POST");
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer tok-maitre");
            bodyRecibido.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = mapper.writeValueAsBytes(esperado);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        try {
            URI baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(5));
            PedidosRepositorio legado = mock(PedidosRepositorio.class);
            AdaptadorPedidosHttp adaptador = new AdaptadorPedidosHttp(cliente, () -> "tok-maitre", legado);

            var solicitud = new SolicitudCambiarMesaDto(2, 7, 3, "Prefieren sombra");
            ResultadoCambiarMesaDto actual = adaptador.cambiarMesa(42, solicitud, "Maitre Ana");

            assertThat(actual).isEqualTo(esperado);
            assertThat(bodyRecibido.get()).contains("\"idSalaDestino\":2")
                    .contains("\"numeroMesaDestino\":7")
                    .contains("\"versionEsperada\":3");
            verifyNoInteractions(legado);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void propagaConflicto409DesdeBackend() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/pedidos/42/cambiar-mesa", exchange -> {
            byte[] response = "{\"codigo\":\"CONFLICTO\",\"mensaje\":\"La mesa destino ya está ocupada.\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(409, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        try {
            URI baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(5));
            AdaptadorPedidosHttp adaptador = new AdaptadorPedidosHttp(cliente, () -> "tok-maitre", mock(PedidosRepositorio.class));

            assertThatThrownBy(() -> adaptador.cambiarMesa(42, new SolicitudCambiarMesaDto(2, 7, 3, ""), "Maitre Ana"))
                    .isInstanceOf(ExcepcionApi.class)
                    .extracting(ex -> ((ExcepcionApi) ex).getCodigo())
                    .isEqualTo(CodigoErrorApi.CONFLICTO);
        } finally {
            server.stop(0);
        }
    }
}
