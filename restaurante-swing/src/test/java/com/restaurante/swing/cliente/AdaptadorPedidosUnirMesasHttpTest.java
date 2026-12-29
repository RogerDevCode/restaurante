package com.restaurante.swing.cliente;

import Modelo.PedidosRepositorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.ResultadoUnirMesasDto;
import com.restaurante.shared.dto.SolicitudUnirMesasDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdaptadorPedidosUnirMesasHttpTest {

    @Test
    void enviaUnionDeMesasAlBackendYDeserializaResultado() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> bodyRecibido = new AtomicReference<>();
        var esperado = new ResultadoUnirMesasDto(
                42, 1, "Barra", 2, 55, 2, "Salón", 5,
                5, 3, new BigDecimal("48.50"), new BigDecimal("1940.00"),
                "Carlos", "Mismo grupo", true, List.of("COCINA", "BARRA"));

        server.createContext("/api/v1/pedidos/42/unir-mesa", exchange -> {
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

            var solicitud = new SolicitudUnirMesasDto(55, 2, 4, "Mismo grupo");
            ResultadoUnirMesasDto actual = adaptador.unirMesas(42, solicitud, "Maitre Ana");

            assertThat(actual).isEqualTo(esperado);
            assertThat(bodyRecibido.get()).contains("\"idPedidoDestino\":55")
                    .contains("\"versionEsperadaOrigen\":2")
                    .contains("\"versionEsperadaDestino\":4");
            verifyNoInteractions(legado);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void propagaConflicto409DesdeBackend() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/pedidos/42/unir-mesa", exchange -> {
            byte[] response = "{\"codigo\":\"CONFLICTO\",\"mensaje\":\"La mesa destino está en cobro.\"}"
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

            assertThatThrownBy(() -> adaptador.unirMesas(42, new SolicitudUnirMesasDto(55, 2, 4, ""), "Maitre Ana"))
                    .isInstanceOf(ExcepcionApi.class)
                    .extracting(ex -> ((ExcepcionApi) ex).getCodigo())
                    .isEqualTo(CodigoErrorApi.CONFLICTO);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void consultaMesasUnidasYDesvinculaPorHttp() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        server.createContext("/api/v1/salas/1/mesas", exchange -> {
            byte[] response = mapper.writeValueAsBytes(List.of(
                    new com.restaurante.shared.dto.MesaDto(1, "Salón", "P", 2, "P-2", "SALON", false, true, 55, "Ana"),
                    new com.restaurante.shared.dto.MesaDto(1, "Salón", "P", 5, "P-5", "SALON", false, true, null, null, 55, 1, 2)
            ));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.createContext("/api/v1/mesas", exchange -> {
            byte[] response = mapper.writeValueAsBytes(
                    new com.restaurante.shared.dto.ResultadoDesvincularMesaDto(1, 5, 55, true));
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
            AdaptadorPedidosHttp adaptador = new AdaptadorPedidosHttp(cliente, () -> "tok-maitre", mock(PedidosRepositorio.class));

            var unidas = adaptador.consultarMesasUnidasEnSala(1);
            assertThat(unidas).containsKey(5);
            assertThat(unidas.get(5).idPedidoPrincipal()).isEqualTo(55);
            assertThat(unidas.get(5).numMesaPrincipal()).isEqualTo(2);

            var desv = adaptador.desvincularMesaUnida(1, 5, "Maitre Ana");
            assertThat(desv.estabaVinculada()).isTrue();
            assertThat(desv.idPedidoPrincipal()).isEqualTo(55);
        } finally {
            server.stop(0);
        }
    }
}
