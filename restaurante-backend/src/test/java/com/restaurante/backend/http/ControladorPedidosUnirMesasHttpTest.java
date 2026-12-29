package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.pedidos.RepositorioPedidosBackend;
import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.ResultadoUnirMesasDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.SolicitudUnirMesasDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ControladorPedidosUnirMesasHttpTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-28T13:00:00Z"), ZoneOffset.UTC);
    private static final ObjectMapper MAPPER = AplicacionBackend.crearObjectMapper();

    @Mock
    private ServicioSaludBackend servicioSalud;
    @Mock
    private ServicioAutenticacion servicioAuth;

    @Test
    void servicioValidaIdsDistintosYDelegaAlRepositorio() {
        AtomicReference<String> actorCapturado = new AtomicReference<>();
        var esperado = new ResultadoUnirMesasDto(
                42, 1, "Barra", 2, 55, 2, "Salón", 5,
                5, 3, new BigDecimal("48.50"), new BigDecimal("1940.00"),
                "Carlos", "Mismo grupo", true, List.of("COCINA", "BARRA"));
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoUnirMesasDto unirMesas(int idPedidoOrigen, SolicitudUnirMesasDto solicitud, String actor) {
                actorCapturado.set(actor);
                return esperado;
            }
        };
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);
        var solicitud = new SolicitudUnirMesasDto(55, 2, 4, "Mismo grupo");

        assertThat(servicio.unirMesas(42, solicitud, "  Maitre Ana ")).isEqualTo(esperado);
        assertThat(actorCapturado.get()).isEqualTo("Maitre Ana");

        // No puede unirse una cuenta consigo misma
        assertThatThrownBy(() -> servicio.unirMesas(55, solicitud, "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> servicio.unirMesas(0, solicitud, "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> servicio.unirMesas(42, solicitud, " "))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
    }

    @Test
    void endpointExigePermisoOperarMesasYPropagaErrores() {
        UsuarioSesionDto maitre = new UsuarioSesionDto(
                5, "Maitre Ana", "maitre@r.com", CatalogoRolesPermisos.ROL_MAITRE, "DIRECTA",
                Set.of("OPERAR_MESAS", "CONSULTAR_PEDIDOS_PENDIENTES"));
        UsuarioSesionDto mesonero = new UsuarioSesionDto(
                9, "Luis Mesonero", "luis@r.com", CatalogoRolesPermisos.ROL_MESONERO, "DIRECTA",
                Set.of("REGISTRAR_PEDIDOS", "CONSULTAR_PEDIDOS_PENDIENTES"));

        when(servicioAuth.consultarSesionActual("tok-maitre")).thenReturn(maitre);
        when(servicioAuth.consultarSesionActual("tok-mesonero")).thenReturn(mesonero);

        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoUnirMesasDto unirMesas(int idPedidoOrigen, SolicitudUnirMesasDto solicitud, String actor) {
                if (solicitud.idPedidoDestino() == 99) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La mesa destino está en proceso de cobro.");
                }
                return new ResultadoUnirMesasDto(
                        idPedidoOrigen, 1, "Barra", 2,
                        solicitud.idPedidoDestino(), 2, "Salón", 5,
                        solicitud.versionEsperadaDestino() + 1, 3,
                        new BigDecimal("48.50"), new BigDecimal("1940.00"),
                        "Carlos", solicitud.motivo(), true, List.of("COCINA", "BARRA"),
                        solicitud.mantenerMesaOrigenOcupada());
            }
            @Override public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
                    int idSala, int numMesa, String actor) {
                return new com.restaurante.shared.dto.ResultadoDesvincularMesaDto(idSala, numMesa, 55, true);
            }
            @Override public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
                    int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
                return new com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto(
                        idPedidoPrincipal, 1, 2, solicitud.idSalaSecundaria(), solicitud.numMesaSecundaria(),
                        "P-" + solicitud.numMesaSecundaria(), false);
            }
            @Override public boolean marcarMesaLista(int idSala, int numMesa, String actor) {
                return true;
            }
            @Override public long marcarPreFactura(int idPedido, String actor) {
                return 1735460000000L;
            }
            @Override public String actualizarAliasPedido(int idPedido, String alias, String actor) {
                return com.restaurante.shared.catalogo.AliasMesaSanitizador.validarYNormalizar(alias);
            }
        };

        Javalin app = new AplicacionBackend(
                servicioSalud, servicioAuth, null, null, new ServicioPedidosBackend(repo), null, null, RELOJ)
                .crearApp();

        JavalinTest.test(app, (server, client) -> {
            String bodyOk = """
                    {"idPedidoDestino":55,"versionEsperadaOrigen":2,"versionEsperadaDestino":4,"motivo":"Mismo grupo","mantenerMesaOrigenOcupada":true}
                    """;
            assertThat(client.post("/api/v1/pedidos/42/unir-mesa", bodyOk).code()).isEqualTo(401);
            assertThat(client.post("/api/v1/pedidos/42/unir-mesa", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-mesonero")).code()).isEqualTo(403);

            var ok = client.post("/api/v1/pedidos/42/unir-mesa", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-maitre"));
            assertThat(ok.code()).isEqualTo(200);
            ResultadoUnirMesasDto res = MAPPER.readValue(ok.body().string(), ResultadoUnirMesasDto.class);
            assertThat(res.idPedidoOrigen()).isEqualTo(42);
            assertThat(res.idPedidoDestino()).isEqualTo(55);
            assertThat(res.itemsTransferidos()).isEqualTo(3);
            assertThat(res.mesaOrigenMantenidaOcupada()).isTrue();

            assertThat(client.post("/api/v1/mesas/1/2/desvincular", "{}",
                    req -> req.header("Authorization", "Bearer tok-mesonero")).code()).isEqualTo(403);
            var desvOk = client.post("/api/v1/mesas/1/2/desvincular", "{}",
                    req -> req.header("Authorization", "Bearer tok-maitre"));
            assertThat(desvOk.code()).isEqualTo(200);
            var desv = MAPPER.readValue(desvOk.body().string(), com.restaurante.shared.dto.ResultadoDesvincularMesaDto.class);
            assertThat(desv.estabaVinculada()).isTrue();
            assertThat(desv.idPedidoPrincipal()).isEqualTo(55);

            String bodyAnexar = "{\"idSalaSecundaria\":1,\"numMesaSecundaria\":6,\"motivo\":\"Grupo grande\"}";
            assertThat(client.post("/api/v1/pedidos/55/anexar-mesa", bodyAnexar,
                    req -> req.header("Authorization", "Bearer tok-mesonero")).code()).isEqualTo(403);
            var anexarOk = client.post("/api/v1/pedidos/55/anexar-mesa", bodyAnexar,
                    req -> req.header("Authorization", "Bearer tok-maitre"));
            assertThat(anexarOk.code()).isEqualTo(200);
            var resAnexar = MAPPER.readValue(anexarOk.body().string(),
                    com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto.class);
            assertThat(resAnexar.idPedidoPrincipal()).isEqualTo(55);
            assertThat(resAnexar.numMesaSecundaria()).isEqualTo(6);

            // Marcar mesa lista (Por limpiar -> Libre): permitido para Mesonero (REGISTRAR_PEDIDOS) y Maitre (OPERAR_MESAS)
            assertThat(client.post("/api/v1/mesas/1/2/marcar-lista", "{}").code()).isEqualTo(401);
            assertThat(client.post("/api/v1/mesas/1/2/marcar-lista", "{}",
                    req -> req.header("Authorization", "Bearer tok-mesonero")).code()).isEqualTo(200);
            assertThat(client.post("/api/v1/mesas/1/2/marcar-lista", "{}",
                    req -> req.header("Authorization", "Bearer tok-maitre")).code()).isEqualTo(200);

            // Marcar pre-factura persistida: permitido para consultas/mesonero/maitre, rechazado sin auth
            assertThat(client.post("/api/v1/pedidos/55/prefactura", "{}").code()).isEqualTo(401);
            var preOk = client.post("/api/v1/pedidos/55/prefactura", "{}",
                    req -> req.header("Authorization", "Bearer tok-mesonero"));
            assertThat(preOk.code()).isEqualTo(200);
            assertThat(preOk.body().string()).contains("1735460000000");

            // Alias corto de grupo: 401 sin auth, 200 mesonero/maitre, 400 payload XSS/ESC-POS
            String bodyAlias = "{\"alias\":\"Cumpleaños Ana\"}";
            assertThat(client.put("/api/v1/pedidos/55/alias", bodyAlias).code()).isEqualTo(401);
            var aliasOk = client.put("/api/v1/pedidos/55/alias", bodyAlias,
                    req -> req.header("Authorization", "Bearer tok-mesonero"));
            assertThat(aliasOk.code()).isEqualTo(200);
            assertThat(aliasOk.body().string()).contains("Cumpleaños Ana");
            assertThat(client.put("/api/v1/pedidos/55/alias", "{\"alias\":\"<script>x</script>\"}",
                    req -> req.header("Authorization", "Bearer tok-maitre")).code()).isEqualTo(400);

            String bodyConflicto = """
                    {"idPedidoDestino":99,"versionEsperadaOrigen":2,"versionEsperadaDestino":4,"motivo":""}
                    """;
            assertThat(client.post("/api/v1/pedidos/42/unir-mesa", bodyConflicto,
                    req -> req.header("Authorization", "Bearer tok-maitre")).code()).isEqualTo(409);

            // Mismo pedido origen == destino -> 400
            String bodyMismo = """
                    {"idPedidoDestino":42,"versionEsperadaOrigen":2,"versionEsperadaDestino":2,"motivo":""}
                    """;
            assertThat(client.post("/api/v1/pedidos/42/unir-mesa", bodyMismo,
                    req -> req.header("Authorization", "Bearer tok-maitre")).code()).isEqualTo(400);
        });
    }
}
