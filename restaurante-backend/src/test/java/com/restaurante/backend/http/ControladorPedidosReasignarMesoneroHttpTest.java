package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.pedidos.RepositorioPedidosBackend;
import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.ResultadoReasignarMesoneroDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.SolicitudReasignarMesoneroDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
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
class ControladorPedidosReasignarMesoneroHttpTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-28T16:00:00Z"), ZoneOffset.UTC);
    private static final ObjectMapper MAPPER = AplicacionBackend.crearObjectMapper();

    @Mock
    private ServicioSaludBackend servicioSalud;
    @Mock
    private ServicioAutenticacion servicioAuth;

    @Test
    void servicioValidaYDelegaAlRepositorio() {
        AtomicReference<String> actorCap = new AtomicReference<>();
        var esperado = new ResultadoReasignarMesoneroDto(
                42, 1, "Salón", 3, 2, "Carlos", 7, "María", 4, "Cambio de turno");
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoReasignarMesoneroDto reasignarMesonero(int idPedido, SolicitudReasignarMesoneroDto sol, String actor) {
                actorCap.set(actor);
                return esperado;
            }
        };
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);
        var sol = new SolicitudReasignarMesoneroDto(7, 3, "Cambio de turno");

        assertThat(servicio.reasignarMesonero(42, sol, "  Maitre Ana ")).isEqualTo(esperado);
        assertThat(actorCap.get()).isEqualTo("Maitre Ana");

        assertThatThrownBy(() -> servicio.reasignarMesonero(0, sol, "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> servicio.reasignarMesonero(42, sol, " "))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
    }

    @Test
    void endpointExigePermisoOperarMesasYRetorna200() {
        UsuarioSesionDto maitre = new UsuarioSesionDto(
                5, "Maitre Ana", "maitre@r.com", CatalogoRolesPermisos.ROL_MAITRE, "DIRECTA",
                Set.of("OPERAR_MESAS", "CONSULTAR_PEDIDOS_PENDIENTES"));
        UsuarioSesionDto mesonero = new UsuarioSesionDto(
                9, "Luis", "luis@r.com", CatalogoRolesPermisos.ROL_MESONERO, "DIRECTA",
                Set.of("REGISTRAR_PEDIDOS"));

        when(servicioAuth.consultarSesionActual("tok-maitre")).thenReturn(maitre);
        when(servicioAuth.consultarSesionActual("tok-mesonero")).thenReturn(mesonero);

        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoReasignarMesoneroDto reasignarMesonero(int idPedido, SolicitudReasignarMesoneroDto sol, String actor) {
                return new ResultadoReasignarMesoneroDto(
                        idPedido, 1, "Salón", 3, 2, "Carlos",
                        sol.idMesoneroDestino(), "María", sol.versionEsperada() + 1, sol.motivo());
            }
        };

        Javalin app = new AplicacionBackend(
                servicioSalud, servicioAuth, null, null, new ServicioPedidosBackend(repo), null, null, RELOJ)
                .crearApp();

        JavalinTest.test(app, (server, client) -> {
            String bodyOk = """
                    {"idMesoneroDestino":7,"versionEsperada":3,"motivo":"Relevo tarde"}
                    """;
            assertThat(client.post("/api/v1/pedidos/42/reasignar-mesonero", bodyOk).code()).isEqualTo(401);
            assertThat(client.post("/api/v1/pedidos/42/reasignar-mesonero", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-mesonero")).code()).isEqualTo(403);

            var ok = client.post("/api/v1/pedidos/42/reasignar-mesonero", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-maitre"));
            assertThat(ok.code()).isEqualTo(200);
            ResultadoReasignarMesoneroDto res = MAPPER.readValue(ok.body().string(), ResultadoReasignarMesoneroDto.class);
            assertThat(res.idMesoneroNuevo()).isEqualTo(7);
            assertThat(res.nombreMesoneroNuevo()).isEqualTo("María");
        });
    }
}
