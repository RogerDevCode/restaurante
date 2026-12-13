package com.restaurante.swing.cliente;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.TipoInforme;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.VersionPedidoMesaDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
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
import java.time.LocalDate;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
    void loginMeYLogoutEnvianTokenBearerYRechazanBearerVacioSinRed() {
        Instant expira = Instant.parse("2026-12-03T04:00:00Z");
        UsuarioSesionDto usuario = new UsuarioSesionDto(5, "Cajero1", "c@r.com", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        AtomicReference<String> authRecibidoMe = new AtomicReference<>();
        AtomicReference<String> authRecibidoLogout = new AtomicReference<>();
        AtomicInteger llamadasRed = new AtomicInteger();

        servidor.createContext("/api/v1/auth/login", exchange -> {
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.hmac", expira, usuario));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/me", exchange -> {
            llamadasRed.incrementAndGet();
            authRecibidoMe.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] cuerpo = mapper.writeValueAsBytes(usuario);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/logout", exchange -> {
            llamadasRed.incrementAndGet();
            authRecibidoLogout.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(() -> cliente.consultarSesionActual(null))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
            assertThatThrownBy(() -> cliente.consultarSesionActual("   "))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
            assertThatThrownBy(() -> cliente.cerrarSesion(""))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
            assertThat(llamadasRed.get()).isZero();

            RespuestaLoginDto login = cliente.iniciarSesion(new SolicitudLoginDto("c@r.com", "1234", "CAJA-1"));
            assertThat(login.token()).isEqualTo("tok.hmac");

            UsuarioSesionDto me = cliente.consultarSesionActual(" " + login.token() + " ");
            assertThat(me.id()).isEqualTo(5);
            assertThat(me.caja()).isEqualTo("CAJA-1");
            assertThat(authRecibidoMe.get()).isEqualTo("Bearer tok.hmac");

            cliente.cerrarSesion(login.token());
            assertThat(authRecibidoLogout.get()).isEqualTo("Bearer tok.hmac");
        }
    }

    @Test
    void propagaErroresHttpDeMeYLogoutYSoportaTokensIndependientesSinEstado() {
        Instant expira = Instant.parse("2026-12-03T04:00:00Z");
        UsuarioSesionDto usuarioA = new UsuarioSesionDto(5, "CajeroA", "a@r.com", "Cajero", "CAJA-1", Set.of());
        UsuarioSesionDto usuarioB = new UsuarioSesionDto(6, "CajeroB", "b@r.com", "Cajero", "CAJA-2", Set.of());
        registrarJson("/api/v1/auth/me", 401,
                ErrorApiDto.of(CodigoErrorApi.NO_AUTORIZADO, "Expirado", "/api/v1/auth/me", expira, Map.of()));
        registrarTexto("/api/v1/auth/logout", 500, "text/plain", "error");

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(() -> cliente.consultarSesionActual("tok.exp"))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
            assertThatThrownBy(() -> cliente.cerrarSesion("tok.exp"))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.ERROR_INTERNO));

            servidor.removeContext("/api/v1/auth/me");
            servidor.createContext("/api/v1/auth/me", exchange -> {
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                UsuarioSesionDto elegido = "Bearer tok.B".equals(auth) ? usuarioB : usuarioA;
                byte[] cuerpo = mapper.writeValueAsBytes(elegido);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            });

            assertThat(cliente.consultarSesionActual("tok.A").id()).isEqualTo(5);
            assertThat(cliente.consultarSesionActual("tok.B").id()).isEqualTo(6);
        }
    }

    @Test
    void consultaVersionMesaYRegistraComandaConBearerEIdempotencia() {
        AtomicReference<String> bearer = new AtomicReference<>();
        AtomicReference<String> clave = new AtomicReference<>();
        AtomicReference<String> payload = new AtomicReference<>();
        servidor.createContext("/api/v1/pedidos/version-mesa", exchange -> {
            assertThat(exchange.getRequestURI().getRawQuery()).isEqualTo("idSala=2&numeroMesa=4");
            byte[] cuerpo = "{\"version\":7}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(cuerpo); }
        });
        servidor.createContext("/api/v1/comandas", exchange -> {
            bearer.set(exchange.getRequestHeaders().getFirst("Authorization"));
            clave.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            payload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] respuesta = mapper.writeValueAsBytes(new ResultadoComandaDto(41, 2, 4, 2, 9, 3, 8, false));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, respuesta.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(respuesta); }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThat(cliente.consultarVersionMesa("token", 2, 4)).isEqualTo(new VersionPedidoMesaDto(7));
            ResultadoComandaDto resultado = cliente.registrarComanda("token", "clave-uuid",
                    new SolicitudComandaDto(2, 4, java.util.List.of(new ItemComandaDto(9, 2, "sin cebolla")), 7));

            assertThat(resultado.idPedido()).isEqualTo(41);
            assertThat(bearer.get()).isEqualTo("Bearer token");
            assertThat(clave.get()).isEqualTo("clave-uuid");
            assertThat(payload.get()).contains("\"versionEsperada\":7", "\"idPlato\":9");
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

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 429, "text/plain", "Too Many Requests");
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(cliente::consultarSalud)
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.LIMITE_EXCEDIDO));
        }

        servidor.removeContext("/api/v1/health");
        registrarTexto("/api/v1/health", 400, "application/json", "{malformado");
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
    void rechazaUriTimeoutOSolicitudLoginInvalidos() {
        assertThatThrownBy(() -> new ClienteHttpBackend(null, Duration.ofSeconds(1)))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(URI.create("ftp://localhost:8080"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(URI.create("/relativa"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(URI.create("http://u:p@localhost:8080"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(URI.create("http://localhost:8080?x=1"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(URI.create("http://localhost:8080#frag"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(baseUri, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteHttpBackend(baseUri, Duration.ofMillis(-5)))
                .isInstanceOf(IllegalArgumentException.class);
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(1))) {
            assertThatThrownBy(() -> cliente.iniciarSesion(null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Test
    void descargarInformeDevuelveBytesYNombreDelServidorSaneado() {
        AtomicReference<String> autorizacion = new AtomicReference<>();
        AtomicReference<String> consulta = new AtomicReference<>();
        servidor.createContext("/api/v1/informes/VENTAS", exchange -> {
            autorizacion.set(exchange.getRequestHeaders().getFirst("Authorization"));
            consulta.set(exchange.getRequestURI().getRawQuery());
            byte[] cuerpo = "﻿Fecha;Total\r\n2026-12-01;30.00\r\n".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/csv; charset=UTF-8");
            exchange.getResponseHeaders().add("Content-Disposition",
                    "attachment; filename=\"../informe-ventas-2026-12-01-2026-12-01.csv\"");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            var solicitud = new SolicitudInformeDto(TipoInforme.VENTAS,
                    LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), FormatoInforme.CSV);
            var informe = cliente.descargarInforme("token-xyz", solicitud);
            assertThat(informe.nombreArchivo()).isEqualTo("informe-ventas-2026-12-01-2026-12-01.csv");
            assertThat(new String(informe.contenido(), StandardCharsets.UTF_8)).contains("30.00");
            assertThat(informe.contenido()[0]).isEqualTo((byte) 0xEF);
            assertThat(autorizacion.get()).isEqualTo("Bearer token-xyz");
            assertThat(consulta.get()).contains("desde=2026-12-01").contains("hasta=2026-12-01").contains("formato=csv");
        }
    }

    @Test
    void descargarInformePropagaErrorSinDevolverArchivoParcial() {
        registrarTexto("/api/v1/informes/VENTAS", 403, "application/json",
                "{\"codigo\":\"NO_AUTORIZADO\",\"mensaje\":\"Sin permiso de historial\",\"detalles\":{}}");

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            var solicitud = new SolicitudInformeDto(TipoInforme.VENTAS,
                    LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), FormatoInforme.PDF);
            assertThatThrownBy(() -> cliente.descargarInforme("token-xyz", solicitud))
                    .isInstanceOf(ExcepcionApi.class);
        }
    }

    @Test
    void suscribirEventosEntregaDatosDeEventosActualizacionYEnviaTokenPorQuery() throws Exception {
        AtomicReference<String> queryRecibida = new AtomicReference<>();
        AtomicReference<String> acceptRecibido = new AtomicReference<>();
        servidor.createContext("/api/v1/eventos", exchange -> {
            queryRecibida.set(exchange.getRequestURI().getRawQuery());
            acceptRecibido.set(exchange.getRequestHeaders().getFirst("Accept"));
            byte[] payload = ("event:actualizacion\nid:1\ndata:{\"secuencia\":1,\"topico\":\"pedidos\",\"cargaUtil\":{\"idPedido\":9}}\n\n"
                    + "event:actualizacion\nid:2\ndata:{\"secuencia\":2,\"topico\":\"comandas\",\"cargaUtil\":{}}\n\n")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(payload);
                os.flush();
                Thread.sleep(30_000);
            } catch (InterruptedException | IOException ignored) {
                // La suscripción de prueba se cerró; el intercambio termina aquí.
            }
        });

        java.util.concurrent.BlockingQueue<String> recibidos = new java.util.concurrent.LinkedBlockingQueue<>();
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2));
             AutoCloseable suscripcion = cliente.suscribirEventos("token-sse", recibidos::offer)) {
            String primero = recibidos.poll(5, java.util.concurrent.TimeUnit.SECONDS);
            String segundo = recibidos.poll(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(primero).contains("\"topico\":\"pedidos\"").contains("\"idPedido\":9");
            assertThat(segundo).contains("\"topico\":\"comandas\"");
            assertThat(queryRecibida.get()).contains("token=token-sse");
            assertThat(acceptRecibido.get()).contains("text/event-stream");
        }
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

    @Test
    void reimprimirYReenviarComandaUsanPostConBearerYDevuelvenElResultado() {
        AtomicReference<String> metodoReimprimir = new AtomicReference<>();
        AtomicReference<String> authReimprimir = new AtomicReference<>();
        servidor.createContext("/api/v1/pedidos/41/comandas/2/reimprimir", exchange -> {
            metodoReimprimir.set(exchange.getRequestMethod());
            authReimprimir.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] cuerpo = "{\"idPedido\":41,\"secuencia\":2,\"reimpresa\":true}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        AtomicReference<String> metodoReenviar = new AtomicReference<>();
        servidor.createContext("/api/v1/pedidos/41/comandas/2/reenviar", exchange -> {
            metodoReenviar.set(exchange.getRequestMethod());
            byte[] cuerpo = ("{\"idPedido\":41,\"secuenciaOrigen\":2,\"secuenciaNueva\":3,\"repetida\":true}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            var reimpresa = cliente.reimprimirComanda("token-xyz", 41, 2);
            assertThat(reimpresa.idPedido()).isEqualTo(41);
            assertThat(reimpresa.secuencia()).isEqualTo(2);
            assertThat(reimpresa.reimpresa()).isTrue();
            assertThat(metodoReimprimir.get()).isEqualTo("POST");
            assertThat(authReimprimir.get()).isEqualTo("Bearer token-xyz");

            var reenviada = cliente.reenviarComanda("token-xyz", 41, 2);
            assertThat(reenviada.secuenciaOrigen()).isEqualTo(2);
            assertThat(reenviada.secuenciaNueva()).isEqualTo(3);
            assertThat(reenviada.repetida()).isTrue();
            assertThat(metodoReenviar.get()).isEqualTo("POST");
        }
    }

    @Test
    void reenviarComandaPropagaElBloqueoPorCuentaCerrada() {
        registrarTexto("/api/v1/pedidos/41/comandas/2/reenviar", 400, "application/json",
                "{\"codigo\":\"VALIDACION\",\"mensaje\":\"La cuenta #41 ya está cerrada (FINALIZADO); no se puede reenviar una comanda a cocina.\",\"ruta\":\"/api/v1/pedidos/41/comandas/2/reenviar\",\"timestamp\":\"2026-12-12T15:00:00Z\",\"detalles\":{}}");

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            assertThatThrownBy(() -> cliente.reenviarComanda("token-xyz", 41, 2))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(ex -> assertThat(ex.getMessage()).contains("ya está cerrada"));
        }
    }
}
