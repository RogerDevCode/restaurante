package com.restaurante.swing.cliente;

import Modelo.PedidosRepositorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.ResultadoDividirCuentaDto;
import com.restaurante.shared.dto.SolicitudDividirCuentaDto;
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

class AdaptadorPedidosDividirCuentaHttpTest {

    @Test
    void enviaDivisionDeCuentaAlBackendYDeserializaResultado() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> bodyRecibido = new AtomicReference<>();
        var esperado = new ResultadoDividirCuentaDto(
                42, 1, "Salón", 3, 4, new BigDecimal("20.00"),
                88, "RAPIDO", null, "", null, new BigDecimal("14.00"), new BigDecimal("560.00"),
                List.of(new ItemTransferidoResumenDto("Pabellón", 1, "", "")), "Factura aparte");

        server.createContext("/api/v1/pedidos/42/dividir-cuenta", exchange -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("POST");
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer tok-maitre");
            bodyRecibido.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = mapper.writeValueAsBytes(esperado);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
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

            var sol = new SolicitudDividirCuentaDto(3, List.of(new ItemTransferenciaDto(10, 1)), null, null, "Factura aparte");
            assertThat(adaptador.dividirCuenta(42, sol, "Maitre Ana")).isEqualTo(esperado);
            assertThat(bodyRecibido.get()).contains("\"idDetalle\":10");
            verifyNoInteractions(legado);
        } finally {
            server.stop(0);
        }
    }
}
