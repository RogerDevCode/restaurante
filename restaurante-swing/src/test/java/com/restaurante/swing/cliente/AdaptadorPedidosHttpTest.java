package com.restaurante.swing.cliente;

import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdaptadorPedidosHttpTest {
    @Test
    void enviaReduccionDeCantidadComoAjusteAuditadoConIdempotencia() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        server.createContext("/api/v1/pedidos/41", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer token");
            byte[] response = mapper.writeValueAsBytes(pedidoFixtureConLinea(3));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.createContext("/api/v1/pedidos/41/comanda", exchange -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("PUT");
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer token");
            assertThat(exchange.getRequestHeaders().getFirst("Idempotency-Key")).isNotBlank();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(body).contains("\"versionEsperada\":3", "Ajuste o anulación de líneas", "\"cantidad\":1");
            var retiro = new MovimientoComandaDto("RETIRAR", 1, "Arepa", 2, "sin cebolla", 9,
                    "USD", new java.math.BigDecimal("10.00"), true, false, new java.math.BigDecimal("16.00"));
            var result = new ResultadoComandaDto(41, 2, 4, 2, 99, 3, 4, false,
                    new ComandaDto(99, 41, 3, "AJUSTE", List.of(retiro)));
            byte[] response = mapper.writeValueAsBytes(result);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            PedidosRepositorio legacy = mock(PedidosRepositorio.class);
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", legacy);
            Pedidos pedido = new Pedidos();
            DetallePedido linea = new DetallePedido(8, "Arepa", new java.math.BigDecimal("10.00"), 1, "sin cebolla", 41);
            linea.setIdPlato(9);

            var result = adapter.actualizarPedidoCompletoConMarcha(41, pedido, List.of(linea), true);

            assertThat(result.idPedido()).isEqualTo(41);
            assertThat(result.marcha()).isNull();
            verifyNoInteractions(legacy);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void conservaClaveDeIdempotenciaSwingCuandoElPrimerEnvioFallaYSeReintenta() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicInteger intentos = new AtomicInteger();
        AtomicReference<String> primeraClave = new AtomicReference<>();
        AtomicReference<String> segundaClave = new AtomicReference<>();
        server.createContext("/api/v1/pedidos/41", exchange -> {
            byte[] response = mapper.writeValueAsBytes(pedidoFixtureConLinea(3));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.createContext("/api/v1/pedidos/41/comanda", exchange -> {
            int intento = intentos.incrementAndGet();
            String key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
            if (intento == 1) primeraClave.set(key); else segundaClave.set(key);
            byte[] response = (intento == 1 ? "{\"error\":\"disponibilidad\"}" :
                    mapper.writeValueAsString(new ResultadoComandaDto(41, 2, 4, 2, 99, 3, 4, false)))
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(intento == 1 ? 503 : 201, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            PedidosRepositorio legacy = mock(PedidosRepositorio.class);
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", legacy);
            Pedidos pedido = new Pedidos();
            DetallePedido linea = new DetallePedido(8, "Arepa", new java.math.BigDecimal("10.00"), 1, "sin cebolla", 41);
            linea.setIdPlato(9);

            assertThatThrownBy(() -> adapter.actualizarPedidoCompletoConMarcha(41, pedido, List.of(linea), true))
                    .isInstanceOf(RuntimeException.class);
            var respuesta = adapter.actualizarPedidoCompletoConMarcha(41, pedido, List.of(linea), true);

            assertThat(respuesta.idPedido()).isEqualTo(41);
            assertThat(primeraClave.get()).isNotBlank().isEqualTo(segundaClave.get());
            assertThat(intentos).hasValue(2);
            verifyNoInteractions(legacy);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void consultaEstadoYOcupacionDeMesasDesdeLaApi() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        server.createContext("/api/v1/pedidos", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer token");
            byte[] response = mapper.writeValueAsBytes(new PedidoDto[]{pedidoFixture(41, 2, 4)});
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", mock(PedidosRepositorio.class));

            assertThat(adapter.verificarStado(4, 2)).isEqualTo(41);
            assertThat(adapter.contarMesasOcupadasPorSala()).containsEntry(2, 1);
            assertThat(adapter.consultarMesonerosMesasPendientes(2)).containsEntry(4, "ana");
            assertThat(adapter.consultarDetalleMesasPendientes(2).get(4).totalUsd())
                    .isEqualByComparingTo("11.60");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void consultaPedidoPendienteYLineasRemotasParaPrecuentaSinUsarRepositorioJdbc() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        server.createContext("/api/v1/pedidos/41", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer token");
            PedidoDto pedido = pedidoFixture(41, 2, 4);
            pedido = new PedidoDto(pedido.id(), pedido.idSala(), pedido.numeroMesa(), pedido.tipoPedido(),
                    pedido.estado(), pedido.version(), pedido.ivaPorcentaje(), pedido.subtotal(), pedido.ivaMonto(),
                    pedido.total(), pedido.tasaCambio(), pedido.subtotalBs(), pedido.ivaBs(), pedido.totalBs(),
                    pedido.usuario(), pedido.fecha(), List.of(new DetallePedidoDto(8, 9, "Arepa",
                            new java.math.BigDecimal("10.00"), 1, "sin cebolla", "USD", true, false,
                            new java.math.BigDecimal("16.00"), false)));
            byte[] response = mapper.writeValueAsBytes(pedido);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            PedidosRepositorio legacy = mock(PedidosRepositorio.class);
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", legacy);

            Pedidos pedido = adapter.verPedido(41);
            List<DetallePedido> detalles = adapter.verPedidoDetalle(41);

            assertThat(pedido.getId()).isEqualTo(41);
            assertThat(pedido.getTotalBs()).isEqualByComparingTo("464.00");
            assertThat(detalles).hasSize(1);
            assertThat(detalles.get(0).getNombre()).isEqualTo("Arepa");
            assertThat(detalles.get(0).getComentario()).isEqualTo("sin cebolla");
            assertThat(detalles.get(0).getPrecioDecimal()).isEqualByComparingTo("10.00");
            verifyNoInteractions(legacy);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void consultaFacturaFinalizadaPorElEndpointDeDocumentoSinCaerAlRepositorioJdbc() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        server.createContext("/api/v1/pedidos/41", exchange -> {
            byte[] response = mapper.writeValueAsBytes(java.util.Map.of(
                    "codigo", "NO_ENCONTRADO", "mensaje", "Pedido pendiente no encontrado: #41"));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(404, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.createContext("/api/v1/pedidos/41/documento", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer token");
            PedidoDto factura = new PedidoDto(41, 2, 4, "MESA", "FINALIZADO", 4,
                    new java.math.BigDecimal("16.00"), new java.math.BigDecimal("10.00"),
                    new java.math.BigDecimal("1.60"), new java.math.BigDecimal("11.60"),
                    new java.math.BigDecimal("40.00"), new java.math.BigDecimal("400.00"),
                    new java.math.BigDecimal("64.00"), new java.math.BigDecimal("464.00"), "ana", "2026-12-03",
                    List.of(new DetallePedidoDto(8, 9, "Arepa", new java.math.BigDecimal("10.00"), 1,
                            "sin cebolla", "USD", true, false, new java.math.BigDecimal("16.00"), false)));
            byte[] response = mapper.writeValueAsBytes(factura);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            PedidosRepositorio legacy = mock(PedidosRepositorio.class);
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", legacy);

            Pedidos factura = adapter.verPedido(41);
            List<DetallePedido> detalles = adapter.verPedidoDetalle(41);

            assertThat(factura.getEstado()).isEqualTo("FINALIZADO");
            assertThat(factura.getVersionPrecio()).isEqualTo(4);
            assertThat(detalles).singleElement().satisfies(linea ->
                    assertThat(linea.getNombre()).isEqualTo("Arepa"));
            verifyNoInteractions(legacy);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sinCambiosSinIdDeLineaNoEmitePutNiTocaLegado() throws Exception {
        // D1/R1/R2: el carrito del split se carga sin ids de línea; si el
        // destino coincide con lo persistido (cantidad agregada y comentario
        // normalizado trim+lower+NFC), el adaptador no debe emitir el PUT
        // de ajuste (el backend lo rechaza como ajuste vacío).
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicInteger puts = new AtomicInteger();
        server.createContext("/api/v1/pedidos/41", exchange -> {
            byte[] response = mapper.writeValueAsBytes(pedidoFixtureConLinea(2));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.createContext("/api/v1/pedidos/41/comanda", exchange -> {
            puts.incrementAndGet();
            byte[] response = "{\"error\":\"no-debio-llamar-put\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(500, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            PedidosRepositorio legacy = mock(PedidosRepositorio.class);
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", legacy);
            Pedidos pedido = new Pedidos();
            // Dos líneas x1 del mismo plato equivalen a la persistida x2 (R2);
            // el comentario difiere solo en caso/espacios (R1: no-op).
            var l1 = new DetallePedido(0, "Arepa", new java.math.BigDecimal("10.00"), 1, " Sin Cebolla ", 41);
            l1.setIdPlato(9);
            var l2 = new DetallePedido(0, "Arepa", new java.math.BigDecimal("10.00"), 1, "sin cebolla", 41);
            l2.setIdPlato(9);

            var result = adapter.actualizarPedidoCompletoConMarcha(41, pedido, List.of(l1, l2), true);

            assertThat(result.idPedido()).isEqualTo(41);
            assertThat(result.guardado()).isTrue();
            assertThat(result.marcha()).isNull();
            assertThat(puts.get()).isZero();
            verifyNoInteractions(legacy);
        } finally {
            server.stop(0);
        }
    }

    private static PedidoDto pedidoFixture(int id, int idSala, int mesa) {
        return new PedidoDto(id, idSala, mesa, "MESA", "PENDIENTE", 3,
                new java.math.BigDecimal("16.00"), new java.math.BigDecimal("10.00"),
                new java.math.BigDecimal("1.60"), new java.math.BigDecimal("11.60"),
                new java.math.BigDecimal("40.00"), new java.math.BigDecimal("400.00"),
                new java.math.BigDecimal("64.00"), new java.math.BigDecimal("464.00"), "ana", "2026-12-03", List.of());
    }

    private static PedidoDto pedidoFixtureConLinea(int cantidad) {
        return new PedidoDto(41, 2, 4, "MESA", "PENDIENTE", 3,
                new java.math.BigDecimal("16.00"), new java.math.BigDecimal("30.00"),
                new java.math.BigDecimal("4.80"), new java.math.BigDecimal("34.80"),
                new java.math.BigDecimal("40.00"), new java.math.BigDecimal("1200.00"),
                new java.math.BigDecimal("192.00"), new java.math.BigDecimal("1392.00"), "ana", "2026-12-03",
                List.of(new DetallePedidoDto(8, 9, "Arepa", new java.math.BigDecimal("10.00"), cantidad,
                        "sin cebolla", "USD", true, false, new java.math.BigDecimal("16.00"), false)));
    }

    @Test
    void registraComandaConImpresionEnClienteYDevuelveLaMarchaMapeada() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> cuerpo = new AtomicReference<>();
        server.createContext("/api/v1/comandas", exchange -> {
            cuerpo.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var movimiento = new MovimientoComandaDto("PREPARAR", 1, "Arepa", 2, "sin cebolla", 9,
                    "USD", new java.math.BigDecimal("10.00"), true, false, new java.math.BigDecimal("16.00"), "Término medio");
            var comanda = new ComandaDto(9, 41, 1, "INICIAL", List.of(movimiento));
            byte[] response = mapper.writeValueAsBytes(new ResultadoComandaDto(41, 2, 4, 2, 9, 1, 1, false, comanda));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            PedidosRepositorio legacy = mock(PedidosRepositorio.class);
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", legacy);
            Pedidos pedido = new Pedidos();
            pedido.setId_sala(2);
            pedido.setNum_mesa(4);
            DetallePedido linea = new DetallePedido();
            linea.setIdPlato(9);
            linea.setCantidad(2);
            linea.setComentario("sin cebolla");

            var resultado = adapter.registrarPedidoCompletoConMarcha(
                    pedido, List.of(linea), true, true);

            assertThat(cuerpo.get()).contains("\"imprimirComanda\":true", "\"imprimirEnCliente\":true");
            assertThat(resultado.idPedido()).isEqualTo(41);
            assertThat(resultado.marcha()).isNotNull();
            assertThat(resultado.marcha().id()).isEqualTo(9);
            assertThat(resultado.marcha().idPedido()).isEqualTo(41);
            assertThat(resultado.marcha().secuencia()).isEqualTo(1);
            assertThat(resultado.marcha().tipo()).isEqualTo(Modelo.ComandaMarcha.Tipo.INICIAL);
            assertThat(resultado.marcha().movimientos()).singleElement().satisfies(mov -> {
                assertThat(mov.accion()).isEqualTo(Modelo.MovimientoComanda.Accion.PREPARAR);
                assertThat(mov.nombre()).isEqualTo("Arepa");
                assertThat(mov.cantidad()).isEqualTo(2);
                assertThat(mov.variantes()).isEqualTo("Término medio");
            });
            verifyNoInteractions(legacy);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void noDevuelveMarchaSiRespuestaEsRepetidaOCareceDeMovimientos() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicInteger llamadas = new AtomicInteger();
        server.createContext("/api/v1/comandas", exchange -> {
            exchange.getRequestBody().readAllBytes();
            var movimiento = new MovimientoComandaDto("PREPARAR", 1, "Arepa", 1, "", 9,
                    "USD", new java.math.BigDecimal("10.00"), true, false, new java.math.BigDecimal("16.00"));
            var comanda = new ComandaDto(9, 41, 1, "INICIAL", List.of(movimiento));
            ResultadoComandaDto result;
            if (llamadas.incrementAndGet() == 1) {
                result = new ResultadoComandaDto(41, 2, 4, 1, 9, 1, 1, true, comanda);
            } else {
                result = new ResultadoComandaDto(41, 2, 4, 1, 9, 1, 1, false,
                        new ComandaDto(9, 41, 1, "INICIAL", List.of()));
            }
            byte[] response = mapper.writeValueAsBytes(result);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", mock(PedidosRepositorio.class));
            Pedidos pedido = new Pedidos();
            pedido.setId_sala(2);
            pedido.setNum_mesa(4);
            DetallePedido linea = new DetallePedido();
            linea.setIdPlato(9);
            linea.setCantidad(1);

            assertThat(adapter.registrarPedidoCompletoConMarcha(pedido, List.of(linea), true, true).marcha()).isNull();
            assertThat(adapter.registrarPedidoCompletoConMarcha(pedido, List.of(linea), true, true).marcha()).isNull();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void ajusteConImpresionEnClienteMapeaLaMarchaYActualizaHuellaDeIdempotencia() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> primeraClave = new AtomicReference<>();
        AtomicReference<String> segundaClave = new AtomicReference<>();
        AtomicReference<String> cuerpo = new AtomicReference<>();
        AtomicInteger llamadas = new AtomicInteger();
        server.createContext("/api/v1/pedidos/41", exchange -> {
            byte[] response = mapper.writeValueAsBytes(pedidoFixtureConLinea(3));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.createContext("/api/v1/pedidos/41/comanda", exchange -> {
            int n = llamadas.incrementAndGet();
            if (n == 1) primeraClave.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            else segundaClave.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            cuerpo.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var mov = new MovimientoComandaDto("RETIRAR", 1, "Arepa", 1, "", 9,
                    "USD", new java.math.BigDecimal("10.00"), true, false, new java.math.BigDecimal("16.00"));
            byte[] response = mapper.writeValueAsBytes(new ResultadoComandaDto(41, 2, 4, 1, 99, 3, 4, false,
                    new ComandaDto(99, 41, 3, "AJUSTE", List.of(mov))));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", mock(PedidosRepositorio.class));
            Pedidos pedido = new Pedidos();
            DetallePedido linea = new DetallePedido(8, "Arepa", new java.math.BigDecimal("10.00"), 1,
                    "sin cebolla", 41);
            linea.setIdPlato(9);

            var sinLocal = adapter.actualizarPedidoCompletoConMarcha(41, pedido, List.of(linea), true, false);
            var local = adapter.actualizarPedidoCompletoConMarcha(41, pedido, List.of(linea), true, true);

            assertThat(sinLocal.marcha()).isNull();
            assertThat(local.marcha()).isNotNull();
            assertThat(local.marcha().tipo()).isEqualTo(Modelo.ComandaMarcha.Tipo.AJUSTE);
            assertThat(local.marcha().movimientos()).singleElement()
                    .extracting(Modelo.MovimientoComanda::accion)
                    .isEqualTo(Modelo.MovimientoComanda.Accion.RETIRAR);
            assertThat(cuerpo.get()).contains("\"imprimirEnCliente\":true");
            assertThat(primeraClave.get()).isNotBlank().isNotEqualTo(segundaClave.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void registraPedidoNuevoPorApiSinInvocarElRepositorioJdbc() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper mapper = new ObjectMapper();
        server.createContext("/api/v1/comandas", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer token");
            assertThat(exchange.getRequestHeaders().getFirst("Idempotency-Key")).isNotBlank();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(body).contains("\"versionEsperada\":0", "\"imprimirComanda\":false",
                    "\"imprimirEnCliente\":false", "\"idPlato\":9");
            byte[] response = mapper.writeValueAsBytes(new ResultadoComandaDto(41, 2, 4, 2, 9, 1, 1, false));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try (ClienteHttpBackend client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2))) {
            PedidosRepositorio legacy = mock(PedidosRepositorio.class);
            var adapter = new AdaptadorPedidosHttp(client, () -> "token", legacy);
            Pedidos pedido = new Pedidos();
            pedido.setId_sala(2);
            pedido.setNum_mesa(4);
            DetallePedido linea = new DetallePedido();
            linea.setIdPlato(9);
            linea.setCantidad(2);
            linea.setComentario("sin cebolla");

            var resultado = adapter.registrarPedidoCompletoConMarcha(pedido, List.of(linea), false);

            assertThat(resultado.idPedido()).isEqualTo(41);
            assertThat(resultado.marcha()).isNull();
            verifyNoInteractions(legacy);
        } finally {
            server.stop(0);
        }
    }
}
