package com.restaurante.backend.pedidos;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioAutenticacion;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.backend.auth.ServicioTokensSesion;
import com.restaurante.backend.http.AplicacionBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.*;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SupervisionOperacionesBackendTest {

    private static final Instant INSTANTE = Instant.parse("2026-12-30T19:00:00Z");
    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
    private final Clock reloj = Clock.fixed(INSTANTE, ZoneOffset.UTC);
    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
            .disable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Test
    void retiroEnComandaExigeSupervisorYCajeroPuedeRetirarConTokenUnicoYReintentoIdempotente() {
        AtomicReference<String> motivoAuditoriaCapturado = new AtomicReference<>();
        AtomicReference<String> ultimaClaveIdemp = new AtomicReference<>();
        AtomicReference<ResultadoComandaDto> ultimoResultado = new AtomicReference<>();
        AtomicBoolean simHayRetiro = new AtomicBoolean(true);

        RepositorioPedidosBackend repoStub = new RepoPedidosStubBase() {
            @Override
            public ResultadoComandaDto ajustarComanda(int idPedido, SolicitudAjustarComandaDto solicitud,
                    String claveIdempotencia, String actor, Integer idMesonero,
                    ValidadorSupervisionRetiro validadorRetiro) {
                if (claveIdempotencia.equals(ultimaClaveIdemp.get()) && ultimoResultado.get() != null) {
                    var prev = ultimoResultado.get();
                    return new ResultadoComandaDto(prev.idPedido(), prev.idSala(), prev.numeroMesa(),
                            prev.itemsRecibidos(), prev.idMarcha(), prev.secuenciaMarcha(), prev.versionPedido(),
                            true, prev.comanda());
                }
                String motivoAud = solicitud.motivo();
                if (simHayRetiro.get() && validadorRetiro != null) {
                    motivoAud = validadorRetiro.validarYAutorizar("RETIRAR: 1x Parrilla Mixta");
                }
                motivoAuditoriaCapturado.set(motivoAud);
                ultimaClaveIdemp.set(claveIdempotencia);
                MovimientoComandaDto mov = new MovimientoComandaDto("RETIRAR", 1L, "Parrilla Mixta", 1, "",
                        1, "USD", BigDecimal.TEN, true, false, BigDecimal.valueOf(16), "");
                ResultadoComandaDto res = new ResultadoComandaDto(
                        idPedido, 1, 1, 1, 50L, 2, solicitud.versionEsperada() + 1, false,
                        new ComandaDto(50L, idPedido, 2, "AJUSTE", List.of(mov)));
                ultimoResultado.set(res);
                return res;
            }
        };

        Javalin app = crearApp(repoStub, null);
        JavalinTest.test(app, (server, client) -> {
            String bearerCajero = login(client, "cajero@rest.local", "cajero123");
            SolicitudAjustarComandaDto sol = new SolicitudAjustarComandaDto(
                    1, "Retiro por cliente",
                    List.of(new ItemComandaDto(2, 1, "", List.of())), true, false);

            // Sin token supervisor → 403
            var sinSup = client.put("/api/v1/pedidos/104/comanda", sol,
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header("Idempotency-Key", UUID.randomUUID().toString()));
            assertThat(sinSup.code()).isEqualTo(403);

            // Emitir token supervisor
            String tokSup = autorizarSupervisor(client, bearerCajero,
                    AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104, "Cliente se arrepintió");
            String idemp = UUID.randomUUID().toString();

            // Con token supervisor → 201 y auditoría dual
            var conSup = client.put("/api/v1/pedidos/104/comanda", sol,
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header("Idempotency-Key", idemp)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokSup));
            assertThat(conSup.code()).isEqualTo(201);
            assertThat(motivoAuditoriaCapturado.get())
                    .contains("[SUPERVISOR: Carlos Admin (#1)]")
                    .contains("Cliente se arrepintió");

            // Reintento idempotente con misma Idempotency-Key y mismo token ya consumido → 200 repetida=true
            var reintento = client.put("/api/v1/pedidos/104/comanda", sol,
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header("Idempotency-Key", idemp)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokSup));
            assertThat(reintento.code()).isEqualTo(200);

            // Replay con nueva Idempotency-Key → 403 (token ya consumido)
            var replay = client.put("/api/v1/pedidos/104/comanda", sol,
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokSup));
            assertThat(replay.code()).isEqualTo(403);
        });
    }

    @Test
    void sesionPinMesoneroPwaNoPuedeRetirarItemsNiUsarTokenSupervisor() {
        RepositorioPedidosBackend repoStub = new RepoPedidosStubBase() {
            @Override
            public ResultadoComandaDto ajustarComanda(int idPedido, SolicitudAjustarComandaDto solicitud,
                    String claveIdempotencia, String actor, Integer idMesonero,
                    ValidadorSupervisionRetiro validadorRetiro) {
                if (validadorRetiro != null) {
                    validadorRetiro.validarYAutorizar("RETIRAR: 1x Pollo");
                }
                throw new AssertionError("No debía persistir el retiro desde PWA");
            }
        };
        String hashPin = new CodificadorContrasenaPbkdf2().hash("1234".toCharArray());
        String claveHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        ServicioSesionMesoneroBackend mockMesonero = new ServicioSesionMesoneroBackend(
                new com.restaurante.backend.auth.RepositorioSesionMesoneroBackend() {
                    @Override public Optional<String> claveActualHex() { return Optional.of(claveHex); }
                    @Override public Optional<String> nombreMesoneroActivo(int id) {
                        return id == 55 ? Optional.of("Luis Mesonero") : Optional.empty();
                    }
                    @Override public List<MesoneroActivoRow> listarMesonerosActivosConPin() {
                        return List.of(new MesoneroActivoRow(55, "V-55", "Luis Mesonero", hashPin));
                    }
                }, mapper, reloj);

        Javalin app = crearApp(repoStub, mockMesonero);
        JavalinTest.test(app, (server, client) -> {
            String tokenMesonero = mockMesonero.autenticarPorCodigo("1234").token();
            SolicitudAjustarComandaDto sol = new SolicitudAjustarComandaDto(
                    1, "Retiro PWA", List.of(new ItemComandaDto(2, 1, "", List.of())), true, false);
            var res = client.put("/api/v1/pedidos/104/comanda", sol,
                    req -> req.header("Authorization", "Bearer " + tokenMesonero)
                            .header("Idempotency-Key", UUID.randomUUID().toString()));
            assertThat(res.code()).isEqualTo(403);
        });
    }

    @Test
    void anularFugaConRetiroUltimoItemYRetorno200YLegado204YCortesiaYAnulacionFacturaConSupervisor() {
        AtomicReference<String> motivoFuga = new AtomicReference<>();
        AtomicReference<String> motivoCortesia = new AtomicReference<>();
        AtomicReference<String> motivoAnulacion = new AtomicReference<>();

        RepositorioPedidosBackend repoStub = new RepoPedidosStubBase() {
            @Override
            public boolean anularFuga(int idPedido, int versionEsperada, String motivo, String actor) {
                motivoFuga.set(motivo);
                return true;
            }
            @Override
            public ResultadoComandaDto anularFugaConRetiro(int idPedido, int versionEsperada, String motivo,
                    String actor, boolean imprimirEnCliente) {
                motivoFuga.set(motivo);
                MovimientoComandaDto mov = new MovimientoComandaDto("RETIRAR", 1L, "Parrilla Mixta", 1, "",
                        1, "USD", BigDecimal.TEN, true, false, BigDecimal.valueOf(16), "");
                return new ResultadoComandaDto(idPedido, 1, 1, 1, 88L, 2, versionEsperada + 1, false,
                        new ComandaDto(88L, idPedido, 2, "AJUSTE", List.of(mov)));
            }
            @Override
            public ResultadoCobroDto cobrar(int idPedido, SolicitudCobroDto solicitud, String clave, String actor,
                    AutorizadorOperacion autorizador) {
                String m = autorizador != null ? autorizador.autorizarYFormatearMotivo() : solicitud.motivoCortesia();
                motivoCortesia.set(m);
                DetalleFacturaFiscalDto detFac = new DetalleFacturaFiscalDto("Parrilla Mixta", 1,
                        BigDecimal.TEN, "USD", false, false, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN);
                FacturaFiscalDto fac = new FacturaFiscalDto("FAC-" + idPedido, null, "2026-12-30T19:00:00",
                        solicitud.clienteNombre(), solicitud.clienteDocumento(),
                        BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.valueOf(950),
                        BigDecimal.ZERO, solicitud.pagos(), List.of(detFac));
                return new ResultadoCobroDto(idPedido, solicitud.versionEsperada(), false, fac);
            }
            @Override
            public ResultadoAnulacionFacturaDto anularFactura(int idPedido, SolicitudAnularFacturaDto solicitud,
                    String clave, String actor, AutorizadorOperacion autorizador) {
                String m = autorizador != null ? autorizador.autorizarYFormatearMotivo() : solicitud.motivo();
                motivoAnulacion.set(m);
                return new ResultadoAnulacionFacturaDto(idPedido, solicitud.versionEsperada(), false,
                        "NC-" + idPedido, "FAC-" + idPedido, "2026-12-30T19:00:00", m, BigDecimal.TEN);
            }
        };

        Javalin app = crearApp(repoStub, null);
        JavalinTest.test(app, (server, client) -> {
            String bearerCajero = login(client, "cajero@rest.local", "cajero123");

            // 1. Retiro último ítem (enviarRetiroCocina = true) → requiere CANCELAR_CUENTA_PENDIENTE
            String tokUltimo = autorizarSupervisor(client, bearerCajero,
                    AccionesSupervisables.CANCELAR_CUENTA_PENDIENTE, 104, "Cliente se arrepintió del plato");
            var resUltimo = client.post("/api/v1/pedidos/104/anular-fuga",
                    new SolicitudAnularFugaDto(1, "Cliente se arrepintió del plato", true, true),
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokUltimo));
            assertThat(resUltimo.code()).isEqualTo(200);
            ResultadoComandaDto dtoRet = mapper.readValue(resUltimo.body().string(), ResultadoComandaDto.class);
            assertThat(dtoRet.comanda().movimientos()).hasSize(1);
            assertThat(dtoRet.comanda().movimientos().get(0).accion()).isEqualTo("RETIRAR");
            assertThat(motivoFuga.get()).contains("[SUPERVISOR: Carlos Admin (#1)]");

            // 2. Fuga clásica (enviarRetiroCocina = false) → conserva 204
            String tokFuga = autorizarSupervisor(client, bearerCajero,
                    AccionesSupervisables.CANCELAR_CUENTA_PENDIENTE, 105, "Se retiró sin pagar");
            var resFuga = client.post("/api/v1/pedidos/105/anular-fuga",
                    new SolicitudAnularFugaDto(1, "Se retiró sin pagar"),
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokFuga));
            assertThat(resFuga.code()).isEqualTo(204);

            // 3. Cortesía por Cajero sin token → 403; con token → 201 y auditoría dual
            SolicitudCobroDto solCort = new SolicitudCobroDto(1, "Cliente", "V-1",
                    List.of(new PagoCobroDto("CORTESIA", "USD", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, null, 1)),
                    "Cumpleaños");
            var cortSin = client.post("/api/v1/pedidos/106/cobrar", solCort,
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header("Idempotency-Key", UUID.randomUUID().toString()));
            assertThat(cortSin.code()).isEqualTo(403);

            String tokCort = autorizarSupervisor(client, bearerCajero,
                    AccionesSupervisables.APLICAR_CORTESIA, 106, "Cumpleaños");
            var cortOk = client.post("/api/v1/pedidos/106/cobrar", solCort,
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokCort));
            assertThat(cortOk.code()).isEqualTo(201);
            assertThat(motivoCortesia.get()).startsWith("CORTESIA: [SUPERVISOR: Carlos Admin (#1)]");

            // 4. Anulación de factura cobrada por Cajero con token → 201 y auditoría dual
            String tokAnul = autorizarSupervisor(client, bearerCajero,
                    AccionesSupervisables.ANULAR_FACTURA_COBRADA, 107, "Error de monto");
            var anulOk = client.post("/api/v1/pedidos/107/anular-factura",
                    new SolicitudAnularFacturaDto(1, "Error de monto"),
                    req -> req.header("Authorization", "Bearer " + bearerCajero)
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN, tokAnul));
            assertThat(anulOk.code()).isEqualTo(201);
            assertThat(motivoAnulacion.get()).contains("[SUPERVISOR: Carlos Admin (#1)]");
        });
    }

    private Javalin crearApp(RepositorioPedidosBackend repoPedidos, ServicioSesionMesoneroBackend mesonero) {
        CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();
        ServicioTokensSesion tokens = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(8));
        String hashCajero = codificador.hash("cajero123".toCharArray());
        String hashAdmin = codificador.hash("admin123".toCharArray());
        RepositorioAutenticacion repoAuth = new RepositorioAutenticacion() {
            private final UsuarioAuthRegistro cajero = new UsuarioAuthRegistro(
                    2, "Pedro Cajero", "cajero@rest.local", hashCajero, "Cajero", true);
            private final UsuarioAuthRegistro admin = new UsuarioAuthRegistro(
                    1, "Carlos Admin", "admin@rest.local", hashAdmin, "Administrador", true);

            @Override public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String id) {
                if ("cajero@rest.local".equalsIgnoreCase(id)) return Optional.of(cajero);
                if ("admin@rest.local".equalsIgnoreCase(id)) return Optional.of(admin);
                return Optional.empty();
            }
            @Override public Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId) {
                if (usuarioId == 2) return Optional.of(cajero);
                if (usuarioId == 1) return Optional.of(admin);
                return Optional.empty();
            }
            @Override public boolean estaBloqueado(int usuarioId, long ahoraMs) { return false; }
            @Override public void registrarIntentoFallidoAtomico(int usuarioId, int max, long dur, long ahoraMs) { }
            @Override public void limpiarIntentos(int usuarioId) { }
            @Override public void actualizarHashPasswordSiCoincide(int usuarioId, String esp, String hash) { }
            @Override public Set<String> cargarPermisosRol(String rol) {
                return "Administrador".equals(rol)
                        ? Set.of("RETIRAR_ITEMS_ENVIADOS", "CANCELAR_CUENTA_PENDIENTE", "APLICAR_CORTESIA", "ANULAR_FACTURA_COBRADA")
                        : Set.of("COBRAR_PEDIDOS", "OPERAR_MESAS", "CONSULTAR_HISTORIAL");
            }
        };
        ServicioAutenticacion auth = new ServicioAutenticacion(repoAuth, codificador, tokens, reloj);
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "restaurante-backend", "dev");
        ServicioPedidosBackend pedidos = new ServicioPedidosBackend(repoPedidos, (s, r, a) -> { });
        return new AplicacionBackend(salud, auth, null, null, pedidos, mesonero, null, reloj).crearApp();
    }

    private String login(io.javalin.testtools.HttpClient client, String correo, String clave) throws Exception {
        var r = client.post("/api/v1/auth/login", new SolicitudLoginDto(correo, clave, "CAJA-1"));
        assertThat(r.code()).isEqualTo(200);
        return mapper.readValue(r.body().string(), RespuestaLoginDto.class).token();
    }

    private String autorizarSupervisor(io.javalin.testtools.HttpClient client, String bearer,
            String accion, int recursoId, String motivo) throws Exception {
        var r = client.post("/api/v1/auth/autorizar-supervisor",
                new SolicitudAutorizacionSupervisorDto("admin@rest.local", "admin123", accion, recursoId, motivo),
                req -> req.header("Authorization", "Bearer " + bearer));
        assertThat(r.code()).isEqualTo(200);
        return mapper.readValue(r.body().string(), RespuestaAutorizacionSupervisorDto.class).tokenSupervisor();
    }

    private abstract static class RepoPedidosStubBase implements RepositorioPedidosBackend {
        @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
        @Override public PedidoDto obtenerPendiente(int idPedido) { throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "No"); }
        @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { throw new UnsupportedOperationException(); }
        @Override public boolean anularFuga(int id, int v, String m, String a) { return false; }
        @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { throw new UnsupportedOperationException(); }
    }
}
