package com.restaurante.swing.cliente;

import Modelo.ErrorAplicacionException;
import Modelo.Usuario;
import Servicio.PoliticaAcceso;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EnsambladorLoginSwingTest {

    private HttpServer servidor;
    private ObjectMapper mapper;
    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {
        mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        servidor.start();
        baseUrl = "http://127.0.0.1:" + servidor.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (servidor != null) {
            servidor.stop(0);
        }
    }

    @Test
    void modoRemotoAutenticaConstruyePoliticaVerificaVigenciaYCierraUnaSolaVez() {
        Instant expira = Instant.now().plusSeconds(3600);
        UsuarioSesionDto sesionInicial = new UsuarioSesionDto(
                4, "CajeroRemoto", "c@r.local", "Cajero", "CAJA-3", Set.of("COBRAR_PEDIDOS"));
        UsuarioSesionDto sesionActualizada = new UsuarioSesionDto(
                4, "CajeroRemoto", "c@r.local", "Cajero", "CAJA-3", Set.of("CONSULTAR_HISTORIAL"));
        AtomicInteger llamadasLogout = new AtomicInteger();
        AtomicInteger llamadasMe = new AtomicInteger();

        servidor.createContext("/api/v1/auth/login", exchange -> {
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.remoto", expira, sesionInicial));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        servidor.createContext("/api/v1/auth/me", exchange -> {
            if (llamadasMe.incrementAndGet() == 1) {
                byte[] cuerpo = mapper.writeValueAsBytes(sesionActualizada);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            } else {
                byte[] cuerpo = mapper.writeValueAsBytes(ErrorApiDto.of(
                        CodigoErrorApi.NO_AUTORIZADO, "Revocada", "/api/v1/auth/me", expira, Map.of()));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(401, cuerpo.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(cuerpo);
                }
            }
        });
        servidor.createContext("/api/v1/auth/logout", exchange -> {
            llamadasLogout.incrementAndGet();
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });

        try (EnsambladorLoginSwing ensamblador = EnsambladorLoginSwing.desdeConfiguracion(
                Map.of("RESTAURANTE_API_URL", baseUrl, "RESTAURANTE_CAJA", "CAJA-3"),
                Duration.ofSeconds(2))) {
            assertThat(ensamblador.esModoRemoto()).isTrue();

            Usuario usuarioDummy = new Usuario(4, "CajeroRemoto", "c@r.local", "", "Cajero", true);
            assertThatThrownBy(() -> ensamblador.crearPolitica(usuarioDummy))
                    .isInstanceOf(IllegalStateException.class);

            Optional<Usuario> usuario = ensamblador.controlador().autenticarUsuario("c@r.local", "clave");
            assertThat(usuario).isPresent();

            PoliticaAcceso politica = ensamblador.crearPolitica(usuario.get());
            assertThat(politica.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).isTrue();
            assertThat(politica.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)).isFalse();
            assertThat(politica.permite(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA)).isFalse();

            // Tras /me el cambio de permisos se refleja en caliente sin re-login
            assertThat(ensamblador.verificarVigenciaUsuario(usuario.get())).isTrue();
            assertThat(politica.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)).isFalse();
            assertThat(politica.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)).isTrue();

            // 401 en /me revoca de inmediato todos los permisos
            assertThat(ensamblador.verificarVigenciaUsuario(usuario.get())).isFalse();
            assertThat(politica.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)).isFalse();

            ensamblador.controlador().cerrarSesionActiva();
            ensamblador.close();
            ensamblador.close();
            assertThat(llamadasLogout.get()).isZero();
        }

        // También cuando close() cierra directamente una sesión aún vigente, solo envía un logout
        try (EnsambladorLoginSwing ensamblador2 = EnsambladorLoginSwing.desdeConfiguracion(
                Map.of("RESTAURANTE_API_URL", baseUrl), Duration.ofSeconds(2))) {
            ensamblador2.controlador().autenticarUsuario("c@r.local", "clave");
            ensamblador2.close();
            ensamblador2.close();
            assertThat(llamadasLogout.get()).isEqualTo(1);
        }
    }

    @Test
    void modoRemotoDelegaBloqueoSoloAlBackendSinDobleBloqueoLocalTras5Fallos() {
        AtomicInteger llamadasLogin = new AtomicInteger();
        Instant ahora = Instant.now();
        servidor.createContext("/api/v1/auth/login", exchange -> {
            llamadasLogin.incrementAndGet();
            byte[] cuerpo = mapper.writeValueAsBytes(ErrorApiDto.of(
                    CodigoErrorApi.NO_AUTORIZADO, "Credenciales inválidas", "/api/v1/auth/login", ahora, Map.of()));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(401, cuerpo.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(cuerpo);
            }
        });

        try (EnsambladorLoginSwing ensamblador = EnsambladorLoginSwing.desdeConfiguracion(
                Map.of("RESTAURANTE_API_URL", baseUrl), Duration.ofSeconds(2))) {
            for (int i = 0; i < 6; i++) {
                assertThat(ensamblador.controlador().autenticarUsuario("c@r.local", "mal")).isEmpty();
            }
            assertThat(llamadasLogin.get()).isEqualTo(6);
            assertThatThrownBy(() -> ensamblador.controlador().autenticarUsuario("   ", "mal"))
                    .isInstanceOf(ErrorAplicacionException.class);
        }
    }

    @Test
    void sinUrlConfiguradaUsaModoLocalYRechazaUrlInvalida() {
        try (EnsambladorLoginSwing local = EnsambladorLoginSwing.desdeConfiguracion(Map.of(), Duration.ofSeconds(2))) {
            assertThat(local.esModoRemoto()).isFalse();
            assertThat(local.controlador()).isNotNull();
            local.controlador().cerrarSesionActiva();
        }

        assertThatThrownBy(() -> EnsambladorLoginSwing.desdeConfiguracion(
                Map.of("RESTAURANTE_API_URL", "no-es-una-url-valida"), Duration.ofSeconds(2)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void detectaPropiedadApiEnEntornoYAlineaCatalogoConPoliticaAcceso() {
        String previo = System.getProperty("restaurante.api.url");
        try {
            System.setProperty("restaurante.api.url", baseUrl);
            assertThat(EnsambladorLoginSwing.hayApiConfiguradaEnEntorno()).isTrue();
            try (EnsambladorLoginSwing ensamblador = EnsambladorLoginSwing.desdeEntornoYPropiedades()) {
                assertThat(ensamblador.esModoRemoto()).isTrue();
            }
        } finally {
            if (previo == null) {
                System.clearProperty("restaurante.api.url");
            } else {
                System.setProperty("restaurante.api.url", previo);
            }
        }

        try (EnsambladorLoginSwing local = EnsambladorLoginSwing.desdeConfiguracion(Map.of(), Duration.ofSeconds(2))) {
            assertThat(local.adaptadorConfiguracion()).isEmpty();
            assertThat(local.verificarVigenciaUsuario(null)).isFalse();
            assertThat(local.verificarVigenciaUsuario(new Usuario(0, "X", "x@y.com", "", "Cajero"))).isFalse();
        }

        Instant exp = Instant.now().plusSeconds(60);
        UsuarioSesionDto dto = new UsuarioSesionDto(4, "CajeroRemoto", "c@r.local", "Cajero", "", Set.of());
        servidor.createContext("/api/v1/auth/login", ex -> {
            byte[] cuerpo = mapper.writeValueAsBytes(new RespuestaLoginDto("tok.x", exp, dto));
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(cuerpo);
            }
        });
        try (EnsambladorLoginSwing rem = EnsambladorLoginSwing.desdeConfiguracion(
                Map.of("RESTAURANTE_API_URL", baseUrl), Duration.ofSeconds(2))) {
            assertThat(rem.adaptadorConfiguracion()).isPresent();
            rem.controlador().autenticarUsuario("c@r.local", "clave");
            Usuario distinto = new Usuario(99, "Otro", "o@r.local", "", "Cajero", true);
            assertThatThrownBy(() -> rem.crearPolitica(distinto)).isInstanceOf(IllegalStateException.class);
        }

        var accionesShared = com.restaurante.shared.seguridad.CatalogoRolesPermisos.acciones().stream()
                .map(a -> a.nombre() + ":" + a.soloAdministrador())
                .toList();
        var accionesSwing = java.util.Arrays.stream(PoliticaAcceso.Accion.values())
                .map(a -> a.name() + ":" + a.soloAdministrador())
                .toList();
        assertThat(accionesSwing).isEqualTo(accionesShared);
    }

    @Test
    void verificadorSesionNoBloqueaEdtUsaCacheYEsFailClosed() throws Exception {
        Usuario admin = new Usuario(2, "Admin", "admin@local", "", "Administrador", true);
        java.util.concurrent.atomic.AtomicInteger llamadas = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicBoolean respuesta = new java.util.concurrent.atomic.AtomicBoolean(true);

        // 1. Caché off-EDT: múltiples consultas seguidas solo invocan BD una vez
        java.util.function.BooleanSupplier vCache = EnsambladorLoginSwing.crearVerificadorSesionConCache(
                admin, () -> {
                    llamadas.incrementAndGet();
                    return respuesta.get();
                });
        assertThat(vCache.getAsBoolean()).isTrue();
        assertThat(vCache.getAsBoolean()).isTrue();
        assertThat(vCache.getAsBoolean()).isTrue();
        assertThat(llamadas.get()).isEqualTo(1);

        // 2. En el EDT nunca bloquea esperando una consulta lenta de BD
        java.util.concurrent.CountDownLatch inicioBg = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch liberarBg = new java.util.concurrent.CountDownLatch(1);
        java.util.function.BooleanSupplier vEdt = EnsambladorLoginSwing.crearVerificadorSesionConCache(
                admin, () -> {
                    inicioBg.countDown();
                    try {
                        liberarBg.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    throw new RuntimeException("Timeout simulado MySQL");
                });
        long t0 = System.nanoTime();
        java.util.concurrent.atomic.AtomicBoolean enEdtResultado = new java.util.concurrent.atomic.AtomicBoolean();
        javax.swing.SwingUtilities.invokeAndWait(() -> enEdtResultado.set(vEdt.getAsBoolean()));
        long elapsedMs = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        assertThat(elapsedMs).as("no debe bloquear el EDT esperando JDBC").isLessThan(300);
        assertThat(enEdtResultado.get()).isTrue();
        assertThat(inicioBg.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

        // 3. Al fallar la revalidación off-EDT, queda fail-closed (false)
        liberarBg.countDown();
        long limite = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
        while (vEdt.getAsBoolean() && System.nanoTime() < limite) {
            Thread.sleep(20);
        }
        assertThat(vEdt.getAsBoolean()).as("fail-closed tras error en BD").isFalse();

        // 4. Usuario inválido siempre retorna false sin consultar BD
        java.util.function.BooleanSupplier vNull = EnsambladorLoginSwing.crearVerificadorSesionConCache(
                null, () -> { throw new AssertionError("no debe consultar"); });
        assertThat(vNull.getAsBoolean()).isFalse();
    }
}
