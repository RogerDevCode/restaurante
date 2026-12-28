package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.pedidos.RepositorioPedidosBackend;
import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudCambiarMesaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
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
class ControladorPedidosCambioMesaHttpTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC);
    private static final ObjectMapper MAPPER = AplicacionBackend.crearObjectMapper();

    @Mock
    private ServicioSaludBackend servicioSalud;
    @Mock
    private ServicioAutenticacion servicioAuth;

    @Test
    void servicioValidaParametrosYDelegaAlRepositorio() {
        AtomicReference<String> actorCapturado = new AtomicReference<>();
        var esperado = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 3, 2, "Terraza", 7, 4, "Carlos", "Piden sombra", true, List.of("COCINA", "BARRA"));
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoCambiarMesaDto cambiarMesa(int idPedido, SolicitudCambiarMesaDto solicitud, String actor) {
                actorCapturado.set(actor);
                return esperado;
            }
        };
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);
        var solicitud = new SolicitudCambiarMesaDto(2, 7, 3, "Piden sombra");

        assertThat(servicio.cambiarMesa(42, solicitud, "  Maitre Ana  ")).isEqualTo(esperado);
        assertThat(actorCapturado.get()).isEqualTo("Maitre Ana");

        assertThatThrownBy(() -> servicio.cambiarMesa(0, solicitud, "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> servicio.cambiarMesa(42, solicitud, "  "))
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
            @Override public ResultadoCambiarMesaDto cambiarMesa(int idPedido, SolicitudCambiarMesaDto solicitud, String actor) {
                if (solicitud.numeroMesaDestino() == 9) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La mesa destino ya está ocupada.");
                }
                return new ResultadoCambiarMesaDto(
                        idPedido, 1, "Salón", 3, solicitud.idSalaDestino(), "Terraza",
                        solicitud.numeroMesaDestino(), solicitud.versionEsperada() + 1,
                        "Carlos", solicitud.motivo(), true, List.of("COCINA"));
            }
        };

        Javalin app = new AplicacionBackend(
                servicioSalud, servicioAuth, null, null, new ServicioPedidosBackend(repo), null, null, RELOJ)
                .crearApp();

        JavalinTest.test(app, (server, client) -> {
            String bodyOk = """
                    {"idSalaDestino":2,"numeroMesaDestino":7,"versionEsperada":3,"motivo":"Sombra"}
                    """;
            // Sin token -> 401
            assertThat(client.post("/api/v1/pedidos/42/cambiar-mesa", bodyOk).code()).isEqualTo(401);

            // Mesonero sin OPERAR_MESAS -> 403
            assertThat(client.post("/api/v1/pedidos/42/cambiar-mesa", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-mesonero")).code()).isEqualTo(403);

            // Maitre con OPERAR_MESAS -> 200 con DTO completo
            var ok = client.post("/api/v1/pedidos/42/cambiar-mesa", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-maitre"));
            assertThat(ok.code()).isEqualTo(200);
            ResultadoCambiarMesaDto res = MAPPER.readValue(ok.body().string(), ResultadoCambiarMesaDto.class);
            assertThat(res.idPedido()).isEqualTo(42);
            assertThat(res.numeroMesaDestino()).isEqualTo(7);
            assertThat(res.nuevaVersion()).isEqualTo(4);
            assertThat(res.destinosCocinaAfectados()).containsExactly("COCINA");

            // Mesa ocupada -> 409
            String bodyOcupada = """
                    {"idSalaDestino":2,"numeroMesaDestino":9,"versionEsperada":3,"motivo":""}
                    """;
            assertThat(client.post("/api/v1/pedidos/42/cambiar-mesa", bodyOcupada,
                    req -> req.header("Authorization", "Bearer tok-maitre")).code()).isEqualTo(409);

            // Payload inválido -> 400
            String bodyInvalido = """
                    {"idSalaDestino":0,"numeroMesaDestino":7,"versionEsperada":3,"motivo":""}
                    """;
            assertThat(client.post("/api/v1/pedidos/42/cambiar-mesa", bodyInvalido,
                    req -> req.header("Authorization", "Bearer tok-maitre")).code()).isEqualTo(400);
        });
    }
}
