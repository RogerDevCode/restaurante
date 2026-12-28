package com.restaurante.swing.cliente;

import Modelo.PedidosRepositorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.ResultadoReasignarMesoneroDto;
import com.restaurante.shared.dto.SolicitudReasignarMesoneroDto;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdaptadorPedidosReasignarMesoneroHttpTest {

    @Test
    void enviaReasignacionDeMesoneroAlBackendYDeserializaResultado() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> bodyRecibido = new AtomicReference<>();
        var esperado = new ResultadoReasignarMesoneroDto(
                42, 1, "Salón", 3, 2, "Carlos", 7, "María", 4, "Relevo turno");

        server.createContext("/api/v1/pedidos/42/reasignar-mesonero", exchange -> {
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

            var sol = new SolicitudReasignarMesoneroDto(7, 3, "Relevo turno");
            assertThat(adaptador.reasignarMesonero(42, sol, "Maitre Ana")).isEqualTo(esperado);
            assertThat(bodyRecibido.get()).contains("\"idMesoneroDestino\":7");
            verifyNoInteractions(legado);
        } finally {
            server.stop(0);
        }
    }
}
