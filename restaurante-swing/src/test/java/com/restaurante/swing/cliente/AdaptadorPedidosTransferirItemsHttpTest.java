package com.restaurante.swing.cliente;

import Modelo.PedidosRepositorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.ResultadoTransferirItemsDto;
import com.restaurante.shared.dto.SolicitudTransferirItemsDto;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdaptadorPedidosTransferirItemsHttpTest {

    @Test
    void enviaTransferenciaDeItemsAlBackendYDeserializaResultado() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> bodyRecibido = new AtomicReference<>();
        var esperado = new ResultadoTransferirItemsDto(
                42, 1, "Salón", 1, false, 3, new BigDecimal("18.00"),
                55, 2, "Terraza", 4, 5, new BigDecimal("42.00"), new BigDecimal("1680.00"),
                List.of(new ItemTransferidoResumenDto("Jugo", 2, "", "")),
                "Carlos", "Se movió", true, List.of("BARRA"));

        server.createContext("/api/v1/pedidos/42/transferir-items", exchange -> {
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

            var sol = new SolicitudTransferirItemsDto(55, 2, 4, List.of(new ItemTransferenciaDto(10, 2)), "Se movió");
            assertThat(adaptador.transferirItems(42, sol, "Maitre Ana")).isEqualTo(esperado);
            assertThat(bodyRecibido.get()).contains("\"idDetalle\":10").contains("\"cantidad\":2");
            verifyNoInteractions(legado);
        } finally {
            server.stop(0);
        }
    }
}
