package com.restaurante.swing.cliente;

import Modelo.ErrorAplicacionException;
import Modelo.Usuario;
import Servicio.PoliticaAcceso;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdaptadorAutenticacionHttpTest {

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
    void autenticarEnviaCajaDevuelveUsuarioYMapeaPermisosTolerandoPermisosFuturos() {
        AtomicReference<SolicitudLoginDto> recibida = new AtomicReference<>();
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto sesion = new UsuarioSesionDto(
                8, "Cajero1", "c@r.local", "Cajero", "CAJA-2", Set.of("COBRAR_PEDIDOS", "PERMISO_FUTURO_DESCONOCIDO"));

        servidor.createContext("/api/v1/auth/login", exchange -> {
            recibida.set(mapper.readValue(exchange.getRequestBody(), SolicitudLoginDto.class));
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.1", expira, sesion));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-2");
            Optional<Usuario> resultado = adaptador.autenticar("  c@r.local ", "miClave");

            assertThat(recibida.get()).isEqualTo(new SolicitudLoginDto("c@r.local", "miClave", "CAJA-2"));
            assertThat(resultado).isPresent();
            assertThat(resultado.get().getId()).isEqualTo(8);
            assertThat(resultado.get().getRol()).isEqualTo("Cajero");
            assertThat(adaptador.ultimaSesion()).contains(sesion);
            assertThat(adaptador.sesionLocalVigente()).isTrue();
            assertThat(AdaptadorAutenticacionHttp.mapearPermisos(sesion))
                    .containsExactly(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        }
    }

    @Test
    void segundoLoginFallidoCon401DevuelveVacioYLimpiaSesionPrevia() {
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto sesion = new UsuarioSesionDto(8, "Cajero1", "c@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        AtomicInteger intento = new AtomicInteger();

        servidor.createContext("/api/v1/auth/login", exchange -> {
            if (intento.incrementAndGet() == 1) {
                byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.1", expira, sesion));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
                return;
            }
            byte[] cuerpo = mapper.writeValueAsBytes(ErrorApiDto.of(
                    CodigoErrorApi.NO_AUTORIZADO, "Credenciales inválidas", "/api/v1/auth/login", expira, Map.of()));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(401, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-1");
            assertThat(adaptador.autenticar("c@r.local", "ok")).isPresent();
            assertThat(adaptador.ultimaSesion()).isPresent();
            assertThat(adaptador.sesionLocalVigente()).isTrue();

            Optional<Usuario> segundo = adaptador.autenticar("bad", "bad");
            assertThat(segundo).isEmpty();
            assertThat(adaptador.ultimaSesion()).isEmpty();
            assertThat(adaptador.sesionLocalVigente()).isFalse();
        }
    }

    @Test
    void verificarVigenciaRemotaRefrescaEn200RevocaEn401YLanzaErrorEn503SinBorrarSesion() {
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto inicial = new UsuarioSesionDto(8, "Cajero1", "c@r.local", "Cajero", "CAJA-1", Set.of("VER_REPORTES"));
        UsuarioSesionDto actualizada = new UsuarioSesionDto(8, "Cajero1", "c@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        AtomicInteger llamadasMe = new AtomicInteger();

        servidor.createContext("/api/v1/auth/login", exchange -> {
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.vig", expira, inicial));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/me", exchange -> {
            int n = llamadasMe.incrementAndGet();
            if (n == 1) {
                byte[] cuerpo = mapper.writeValueAsBytes(actualizada);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            } else if (n == 2) {
                byte[] cuerpo = mapper.writeValueAsBytes(ErrorApiDto.of(
                        CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "BD caída", "/api/v1/auth/me", expira, Map.of()));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(503, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            } else {
                byte[] cuerpo = mapper.writeValueAsBytes(ErrorApiDto.of(
                        CodigoErrorApi.NO_AUTORIZADO, "Revocado", "/api/v1/auth/me", expira, Map.of()));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(401, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-1");
            assertThat(adaptador.verificarVigenciaRemota()).isFalse();
            assertThat(llamadasMe.get()).isZero();

            adaptador.autenticar("c@r.local", "ok");
            assertThat(adaptador.verificarVigenciaRemota()).isTrue();
            assertThat(adaptador.ultimaSesion()).contains(actualizada);

            assertThatThrownBy(adaptador::verificarVigenciaRemota)
                    .isInstanceOf(ErrorAplicacionException.class);
            assertThat(adaptador.sesionLocalVigente()).isTrue();

            assertThat(adaptador.verificarVigenciaRemota()).isFalse();
            assertThat(adaptador.ultimaSesion()).isEmpty();
            assertThat(adaptador.sesionLocalVigente()).isFalse();

            // Tras quedar revocada no realiza más llamadas innecesarias
            assertThat(adaptador.verificarVigenciaRemota()).isFalse();
            assertThat(llamadasMe.get()).isEqualTo(3);
        }
    }

    @Test
    void cerrarSesionSilenciosamenteEnviaBearerLimpiaEstadoLocalYEsIdempotente() {
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto sesion = new UsuarioSesionDto(8, "Cajero1", "c@r.local", "Cajero", "CAJA-1", Set.of());
        AtomicReference<String> authLogout = new AtomicReference<>();
        AtomicInteger llamadasLogout = new AtomicInteger();

        servidor.createContext("/api/v1/auth/login", exchange -> {
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.cerrar", expira, sesion));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/logout", exchange -> {
            llamadasLogout.incrementAndGet();
            authLogout.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-1");
            adaptador.cerrarSesionSilenciosamente();
            assertThat(llamadasLogout.get()).isZero();

            adaptador.autenticar("c@r.local", "ok");
            adaptador.cerrarSesionSilenciosamente();
            assertThat(authLogout.get()).isEqualTo("Bearer tok.cerrar");
            assertThat(adaptador.ultimaSesion()).isEmpty();
            assertThat(adaptador.sesionLocalVigente()).isFalse();

            adaptador.cerrarSesionSilenciosamente();
            assertThat(llamadasLogout.get()).isEqualTo(1);
        }
    }

    @Test
    void lanzaErrorAplicacionSiBackendNoRespondeOCredencialesVacias() throws Exception {
        int puertoCerrado;
        try (ServerSocket ss = new ServerSocket(0)) {
            puertoCerrado = ss.getLocalPort();
        }
        try (ClienteHttpBackend cliente = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + puertoCerrado), Duration.ofSeconds(1))) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-1");

            assertThatThrownBy(() -> adaptador.autenticar("u", "p"))
                    .isInstanceOf(ErrorAplicacionException.class);
            assertThatThrownBy(() -> adaptador.autenticar(" ", "p"))
                    .isInstanceOf(ErrorAplicacionException.class);
            assertThatThrownBy(() -> adaptador.autenticar("u", ""))
                    .isInstanceOf(ErrorAplicacionException.class);
        }
    }

    @Test
    void cierreAsincronoYMeEnVueloNoResucitanNiPisanUnaNuevaSesion() throws Exception {
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto sesion1 = new UsuarioSesionDto(8, "U1", "u1@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        UsuarioSesionDto sesion2 = new UsuarioSesionDto(9, "U2", "u2@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        AtomicInteger logins = new AtomicInteger();
        var meEnVuelo = new java.util.concurrent.CountDownLatch(1);
        var liberarMe = new java.util.concurrent.CountDownLatch(1);
        var logoutRecibido = new java.util.concurrent.CopyOnWriteArrayList<String>();

        servidor.createContext("/api/v1/auth/login", exchange -> {
            int n = logins.incrementAndGet();
            RespuestaLoginDto dto = n == 1
                    ? new RespuestaLoginDto("tok.primero", expira, sesion1)
                    : new RespuestaLoginDto("tok.segundo", expira, sesion2);
            byte[] cuerpo = mapper.writeValueAsBytes(dto);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/me", exchange -> {
            meEnVuelo.countDown();
            try {
                liberarMe.await(3, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] cuerpo = mapper.writeValueAsBytes(sesion1);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/logout", exchange -> {
            logoutRecibido.add(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-1");
            adaptador.autenticar("u1@r.local", "ok");

            var futuroMe = executor.submit(adaptador::verificarVigenciaRemota);
            assertThat(meEnVuelo.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

            // Cierre inmediato en EDT previo a un segundo login
            Runnable cierrePrimero = adaptador.desvincularParaCierre();
            assertThat(adaptador.ultimaSesion()).isEmpty();
            assertThat(adaptador.sesionLocalVigente()).isFalse();

            // Se completa /me del token anterior mientras entra el segundo login
            adaptador.autenticar("u2@r.local", "ok");
            liberarMe.countDown();
            assertThat(futuroMe.get(3, java.util.concurrent.TimeUnit.SECONDS)).isFalse();

            // Ejecutar cierre asíncrono del primer token NO debe borrar la segunda sesión
            cierrePrimero.run();
            assertThat(logoutRecibido).containsExactly("Bearer tok.primero");
            assertThat(adaptador.ultimaSesion()).contains(sesion2);
            assertThat(adaptador.sesionLocalVigente()).isTrue();
        }
    }

    @Test
    void verificarVigenciaRemotaConcurrenteSobreMismoTokenNoProvocaFalsoPositivo() throws Exception {
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto sesion = new UsuarioSesionDto(8, "U1", "u1@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        var dosEnVuelo = new java.util.concurrent.CountDownLatch(2);
        var liberar = new java.util.concurrent.CountDownLatch(1);

        servidor.createContext("/api/v1/auth/login", exchange -> {
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.unico", expira, sesion));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/me", exchange -> {
            dosEnVuelo.countDown();
            try {
                liberar.await(3, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] cuerpo = mapper.writeValueAsBytes(sesion);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-1");
            adaptador.autenticar("u1@r.local", "ok");

            var f1 = executor.submit(adaptador::verificarVigenciaRemota);
            var f2 = executor.submit(adaptador::verificarVigenciaRemota);
            assertThat(dosEnVuelo.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            liberar.countDown();

            assertThat(f1.get(3, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(f2.get(3, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(adaptador.ultimaSesion()).contains(sesion);
        }
    }

    @Test
    void sesionActivaYVerificadaFallaCerradoCuandoBackendResponde503YSeRecuperaEn200() {
        AtomicReference<Instant> relojRef = new AtomicReference<>(Instant.parse("2026-12-02T15:00:00Z"));
        java.time.Clock clock = new java.time.Clock() {
            @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            @Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return relojRef.get(); }
        };
        Instant expira = relojRef.get().plusSeconds(3600);
        UsuarioSesionDto sesion = new UsuarioSesionDto(8, "U1", "u1@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        AtomicInteger modoMe = new AtomicInteger(503);

        servidor.createContext("/api/v1/auth/login", exchange -> {
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.reval", expira, sesion));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/me", exchange -> {
            if (modoMe.get() == 503) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
            } else {
                byte[] cuerpo = mapper.writeValueAsBytes(sesion);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(
                    cliente, "CAJA-1", clock, Duration.ofSeconds(5));
            adaptador.autenticar("u1@r.local", "ok");
            assertThat(adaptador.sesionActivaYVerificada()).isTrue();

            // Avanza caché -> falla 503 -> falla cerrado aunque token local no haya expirado
            relojRef.set(relojRef.get().plusSeconds(6));
            assertThat(adaptador.sesionActivaYVerificada()).isFalse();
            assertThat(adaptador.ultimaSesion()).contains(sesion);

            // Backend vuelve a 200 -> revalida y recupera acceso automáticamente
            modoMe.set(200);
            assertThat(adaptador.sesionActivaYVerificada()).isTrue();

            // Expiración de reloj local también invalida de inmediato sin red
            relojRef.set(expira.plusSeconds(1));
            assertThat(adaptador.sesionLocalVigente()).isFalse();
            assertThat(adaptador.sesionActivaYVerificada()).isFalse();
        }
    }

    @Test
    void fallo503TardioDeTokenAnteriorNoContaminaEnlaceDeNuevaSesion() throws Exception {
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto s1 = new UsuarioSesionDto(8, "U1", "u1@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        UsuarioSesionDto s2 = new UsuarioSesionDto(9, "U2", "u2@r.local", "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));
        AtomicInteger loginN = new AtomicInteger();
        var me1EnVuelo = new java.util.concurrent.CountDownLatch(1);
        var liberarMe1 = new java.util.concurrent.CountDownLatch(1);

        servidor.createContext("/api/v1/auth/login", exchange -> {
            RespuestaLoginDto dto = loginN.incrementAndGet() == 1
                    ? new RespuestaLoginDto("tok.uno", expira, s1)
                    : new RespuestaLoginDto("tok.dos", expira, s2);
            byte[] cuerpo = mapper.writeValueAsBytes(dto);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/me", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if ("Bearer tok.uno".equals(auth)) {
                me1EnVuelo.countDown();
                try {
                    liberarMe1.await(3, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
            } else {
                byte[] cuerpo = mapper.writeValueAsBytes(s2);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, "CAJA-1");
            adaptador.autenticar("u1@r.local", "ok");

            var futuroMe1 = executor.submit(adaptador::verificarVigenciaRemota);
            assertThat(me1EnVuelo.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

            adaptador.desvincularParaCierre();
            adaptador.autenticar("u2@r.local", "ok");
            liberarMe1.countDown();

            assertThatThrownBy(() -> {
                try {
                    futuroMe1.get(3, java.util.concurrent.TimeUnit.SECONDS);
                } catch (java.util.concurrent.ExecutionException ee) {
                    throw ee.getCause();
                }
            }).isInstanceOf(ErrorAplicacionException.class);

            assertThat(adaptador.ultimaSesion()).contains(s2);
            assertThat(adaptador.sesionActivaYVerificada()).isTrue();
        }
    }
}
