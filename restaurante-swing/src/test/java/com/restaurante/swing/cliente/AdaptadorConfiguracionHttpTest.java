package com.restaurante.swing.cliente;

import Modelo.Config;
import Modelo.ConfigClaves;
import Modelo.ErrorAplicacionException;
import Modelo.ModoSalidaTicket;
import Modelo.ResultadoActualizacionPrecios;
import Servicio.GestorBloqueoCobro;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.BloqueoCobroDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.dto.SolicitudMutarBloqueoCobroDto;
import com.restaurante.shared.dto.ResultadoMutacionBloqueoCobroDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdaptadorConfiguracionHttpTest {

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
    void clienteYAdaptadorConsultanYActualizanEmpresaConfiguracionYTasaConBearer() throws Exception {
        Instant expira = Instant.now().plusSeconds(3600);
        Instant hoy = Instant.now();
        UsuarioSesionDto admin = new UsuarioSesionDto(
                1, "Admin", "admin@rest.local", "Administrador", "CAJA-0", Set.of("EDITAR_CONFIGURACION"));

        EmpresaConfigDto empresaInicial = new EmpresaConfigDto(
                1, "J-12345678-0", "Arepera Avila", "0212-1112233", "Chacao",
                "Bienvenidos", new BigDecimal("42.5000"), new BigDecimal("16.00"),
                "/logo.png", "Consumidor Final", "V-00000000", 24,
                true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B");

        AtomicReference<String> ultimoAuthHeader = new AtomicReference<>();
        AtomicReference<SolicitudActualizarEmpresaDto> ultimaSolEmpresa = new AtomicReference<>();
        AtomicReference<SolicitudActualizarTasaDto> ultimaSolTasa = new AtomicReference<>();
        AtomicInteger llamadasTasaGet = new AtomicInteger();

        servidor.createContext("/api/v1/auth/login", exchange -> responderJson(exchange, 200,
                new RespuestaLoginDto("tok.cfg.1", expira, admin)));
        servidor.createContext("/api/v1/empresa", exchange -> {
            ultimoAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            if ("GET".equals(exchange.getRequestMethod())) {
                responderJson(exchange, 200, empresaInicial);
            } else if ("PUT".equals(exchange.getRequestMethod())) {
                SolicitudActualizarEmpresaDto sol = mapper.readValue(exchange.getRequestBody(), SolicitudActualizarEmpresaDto.class);
                ultimaSolEmpresa.set(sol);
                responderJson(exchange, 200, new EmpresaConfigDto(
                        sol.id(), sol.rif(), sol.nombre(), sol.telefono(), sol.direccion(),
                        sol.mensaje(), empresaInicial.tasaDolar(), sol.ivaPorcentaje(),
                        sol.logoPath(), sol.clienteDefaultNombre(), sol.clienteDefaultDocumento(),
                        sol.mesesRetencionPedidos(), sol.imprimirLogoTicket(),
                        sol.impresoraTickets(), sol.modoSalidaTickets(), sol.modoAtencion()));
            }
        });
        servidor.createContext("/api/v1/configuracion", exchange -> {
            ultimoAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            if ("GET".equals(exchange.getRequestMethod())) {
                responderJson(exchange, 200, new ConfiguracionOperativaDto(
                        Map.of("modo_atencion", "OPCION_C", "imprimir_comanda_cocina", "1"),
                        Map.of("modo_atencion", hoy)));
            } else {
                SolicitudActualizarConfiguracionDto sol = mapper.readValue(
                        exchange.getRequestBody(), SolicitudActualizarConfiguracionDto.class);
                responderJson(exchange, 200, new ConfiguracionOperativaDto(sol.valores(), Map.of()));
            }
        });
        servidor.createContext("/api/v1/tasa-cambio", exchange -> {
            ultimoAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            if ("GET".equals(exchange.getRequestMethod())) {
                llamadasTasaGet.incrementAndGet();
                responderJson(exchange, 200, new EstadoTasaCambioDto(new BigDecimal("42.5000"), hoy, false, 3));
            } else {
                SolicitudActualizarTasaDto sol = mapper.readValue(exchange.getRequestBody(), SolicitudActualizarTasaDto.class);
                ultimaSolTasa.set(sol);
                responderJson(exchange, 200, new ResultadoTasaCambioDto(
                        new BigDecimal("42.5000"), sol.tasaNueva(), 3,
                        new BigDecimal("300.00"), new BigDecimal("350.00"), List.of(10, 11, 12), false));
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorAutenticacionHttp auth = new AdaptadorAutenticacionHttp(cliente, "CAJA-0");
            auth.autenticar("admin@rest.local", "clave");
            AdaptadorConfiguracionHttp cfgHttp = new AdaptadorConfiguracionHttp(cliente, auth::tokenActual);

            Config cargada = cfgHttp.cargarEmpresa();
            assertThat(cargada.getRif()).isEqualTo("J-12345678-0");
            assertThat(cargada.getTasaDolar()).isEqualByComparingTo("42.5000");
            assertThat(cargada.getModoSalidaTickets()).isEqualTo(ModoSalidaTicket.TERMICA_DIRECTA);
            assertThat(ultimoAuthHeader.get()).isEqualTo("Bearer tok.cfg.1");

            cargada.setNombre("Nueva Arepera");
            cargada.setModoSalidaTickets(ModoSalidaTicket.VISOR_PDF);
            Config guardada = cfgHttp.guardarEmpresa(cargada);
            assertThat(guardada.getNombre()).isEqualTo("Nueva Arepera");
            assertThat(guardada.getTasaDolar()).isEqualByComparingTo("42.5000");
            assertThat(ultimaSolEmpresa.get().nombre()).isEqualTo("Nueva Arepera");

            Map<String, String> todos = cfgHttp.obtenerTodos();
            assertThat(todos).containsEntry("modo_atencion", "OPCION_C")
                    .containsEntry(ConfigClaves.TASA_DOLAR, "42.5000");
            assertThat(cfgHttp.contarPedidosAbiertosTasa()).isEqualTo(3);

            // En el EDT nunca debe ejecutar llamada HTTP bloqueante para frescura/fecha de tasa
            int previasTasaGet = llamadasTasaGet.get();
            final boolean[] desactEnEdt = new boolean[1];
            final Timestamp[] fechaEnEdt = new Timestamp[1];
            SwingUtilities.invokeAndWait(() -> {
                desactEnEdt[0] = cfgHttp.estaTasaDesactualizadaSeguroEdt();
                fechaEnEdt[0] = cfgHttp.obtenerFechaActualizacion(ConfigClaves.TASA_DOLAR);
            });
            assertThat(llamadasTasaGet.get()).isEqualTo(previasTasaGet);
            assertThat(desactEnEdt[0]).isFalse();
            assertThat(fechaEnEdt[0]).isEqualTo(Timestamp.from(hoy));

            ResultadoActualizacionPrecios res = cfgHttp.actualizarTasaYRecalcular(new BigDecimal("49.0000"), "id-tasa-1");
            assertThat(ultimaSolTasa.get().idempotencyKey()).isEqualTo("id-tasa-1");
            assertThat(res.pedidosRecalculados()).isEqualTo(3);
            assertThat(res.pedidosAfectados()).containsExactly(10, 11, 12);

            cfgHttp.guardar(ConfigClaves.IMPRIMIR_COMANDA_COCINA, "0");
            assertThat(cfgHttp.obtener(ConfigClaves.MODO_ATENCION, "OPCION_B")).isEqualTo("OPCION_C");

            // obtenerFechaActualizacion sobre clave operativa en EDT lee de caché sin llamadas HTTP
            final Timestamp[] fechaModoEnEdt = new Timestamp[1];
            SwingUtilities.invokeAndWait(() ->
                    fechaModoEnEdt[0] = cfgHttp.obtenerFechaActualizacion(ConfigClaves.MODO_ATENCION));
            assertThat(fechaModoEnEdt[0]).isEqualTo(Timestamp.from(hoy));

            Servicio.ConfiguracionServicio srvRemoto = new Servicio.ConfiguracionServicio(
                    cfgHttp, cfgHttp::contarPedidosAbiertosTasa,
                    (tasa, usr, key) -> cfgHttp.actualizarTasaYRecalcular(tasa, key));
            assertThat(srvRemoto.contarPedidosAbiertosAfectadosPorTasa()).isEqualTo(3);
            assertThat(srvRemoto.esTasaDolarDesactualizada()).isFalse();
            ResultadoActualizacionPrecios viaServicio = srvRemoto.actualizarTasaYRecalcularPendientes(
                    new BigDecimal("51.0000"), "Admin", "key-srv-1");
            assertThat(viaServicio.pedidosRecalculados()).isEqualTo(3);
            assertThat(ultimaSolTasa.get().idempotencyKey()).isEqualTo("key-srv-1");

            // Tras actualizar tasa, la caché en el EDT debe reflejar inmediatamente tasa vigente (false)
            final boolean[] desactPostUpdate = new boolean[1];
            SwingUtilities.invokeAndWait(() -> desactPostUpdate[0] = cfgHttp.estaTasaDesactualizadaSeguroEdt());
            assertThat(desactPostUpdate[0]).isFalse();

            assertThatThrownBy(() -> cfgHttp.guardarEmpresa(null))
                    .isInstanceOf(ErrorAplicacionException.class);
            assertThatThrownBy(() -> cfgHttp.eliminar("modo_atencion"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Test
    void traduceErrores401_403_409_y_TokenAusenteSinLlamarAlBackend() {
        Instant ahora = Instant.now();
        servidor.createContext("/api/v1/empresa", exchange -> responderJson(exchange, 403,
                ErrorApiDto.of(CodigoErrorApi.PROHIBIDO, "Sin permiso EDITAR_CONFIGURACION", "/api/v1/empresa", ahora, Map.of())));
        servidor.createContext("/api/v1/tasa-cambio", exchange -> responderJson(exchange, 409,
                ErrorApiDto.of(CodigoErrorApi.CONFLICTO, "Clave de idempotencia en conflicto", "/api/v1/tasa-cambio", ahora, Map.of())));
        servidor.createContext("/api/v1/configuracion", exchange -> responderJson(exchange, 503,
                ErrorApiDto.of(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "Base temporalmente caída", "/api/v1/configuracion", ahora, Map.of())));

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorConfiguracionHttp sinSesion = new AdaptadorConfiguracionHttp(cliente, () -> null);
            assertThatThrownBy(sinSesion::cargarEmpresa)
                    .isInstanceOf(ErrorAplicacionException.class)
                    .hasMessageContaining("sesión");

            assertThatThrownBy(() -> cliente.consultarEmpresa("  "))
                    .isInstanceOf(ExcepcionApi.class)
                    .extracting(e -> ((ExcepcionApi) e).getCodigo())
                    .isEqualTo(CodigoErrorApi.NO_AUTORIZADO);

            AdaptadorConfiguracionHttp conToken = new AdaptadorConfiguracionHttp(cliente, () -> "tok.abc");
            assertThatThrownBy(conToken::cargarEmpresa)
                    .isInstanceOf(ErrorAplicacionException.class)
                    .hasMessageContaining("EDITAR_CONFIGURACION");

            assertThatThrownBy(() -> conToken.actualizarTasaYRecalcular(new BigDecimal("50.0000"), "k1"))
                    .isInstanceOf(ErrorAplicacionException.class)
                    .hasMessageContaining("idempotencia");

            assertThatThrownBy(() -> conToken.guardar(ConfigClaves.MODO_ATENCION, "OPCION_B"))
                    .isInstanceOf(ErrorAplicacionException.class)
                    .hasMessageContaining("Base temporalmente caída");
            assertThat(conToken.obtener(ConfigClaves.MODO_ATENCION, "OPCION_B")).isEqualTo("OPCION_B");
            assertThatThrownBy(() -> conToken.obtenerFechaActualizacion(ConfigClaves.MODO_ATENCION))
                    .isInstanceOf(ErrorAplicacionException.class)
                    .hasMessageContaining("Base temporalmente caída");
        }
    }

    @Test
    void leaseRemotoUsaLecturaEstrictaYComparacionAtomicaPorBackend() throws Exception {
        AtomicReference<String> lease = new AtomicReference<>();
        servidor.createContext("/api/v1/pedidos/7/bloqueo-cobro", exchange -> {
            if (exchange.getRequestMethod().equals("GET")) {
                responderJson(exchange, 200, new BloqueoCobroDto(lease.get()));
                return;
            }
            SolicitudMutarBloqueoCobroDto solicitud = mapper.readValue(exchange.getRequestBody(),
                    SolicitudMutarBloqueoCobroDto.class);
            boolean aplicado = java.util.Objects.equals(lease.get(), solicitud.valorEsperado());
            if (aplicado) lease.set(solicitud.valorNuevo());
            responderJson(exchange, 200, new ResultadoMutacionBloqueoCobroDto(aplicado));
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorConfiguracionHttp adaptador = new AdaptadorConfiguracionHttp(cliente, () -> "tok.caja");
            String clave = GestorBloqueoCobro.PREFIJO_CLAVE + 7;
            assertThat(adaptador.obtenerEstrictamente(clave, null)).isNull();
            assertThat(adaptador.compararYActualizar(clave, null, "lease-1")).isTrue();
            assertThat(adaptador.obtenerEstrictamente(clave, null)).isEqualTo("lease-1");
            assertThat(adaptador.compararYActualizar(clave, "otro-lease", "lease-2")).isFalse();
            assertThat(adaptador.compararYEliminar(clave, "lease-1")).isTrue();
        }
    }

    private void responderJson(com.sun.net.httpserver.HttpExchange exchange, int status, Object cuerpoDto) throws java.io.IOException {
        byte[] bytes = mapper.writeValueAsBytes(cuerpoDto);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
