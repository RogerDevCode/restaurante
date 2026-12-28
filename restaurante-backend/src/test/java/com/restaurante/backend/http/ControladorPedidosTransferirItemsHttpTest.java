package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.pedidos.RepositorioPedidosBackend;
import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.ResultadoTransferirItemsDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.SolicitudTransferirItemsDto;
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
class ControladorPedidosTransferirItemsHttpTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-28T14:00:00Z"), ZoneOffset.UTC);
    private static final ObjectMapper MAPPER = AplicacionBackend.crearObjectMapper();

    @Mock
    private ServicioSaludBackend servicioSalud;
    @Mock
    private ServicioAutenticacion servicioAuth;

    @Test
    void servicioValidaIdsDistintosYDelegaAlRepositorio() {
        AtomicReference<String> actorCap = new AtomicReference<>();
        var esperado = new ResultadoTransferirItemsDto(
                42, 1, "Salón", 1, false, 3, new BigDecimal("18.00"),
                55, 2, "Terraza", 4, 5, new BigDecimal("42.00"), new BigDecimal("1680.00"),
                List.of(new ItemTransferidoResumenDto("Jugo", 1, "", "")),
                "Carlos", "Se movió", true, List.of("BARRA"));
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoTransferirItemsDto transferirItems(int idOrig, SolicitudTransferirItemsDto sol, String actor) {
                actorCap.set(actor);
                return esperado;
            }
        };
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);
        var sol = new SolicitudTransferirItemsDto(55, 2, 4, List.of(new ItemTransferenciaDto(10, 1)), "Se movió");

        assertThat(servicio.transferirItems(42, sol, "  Maitre Ana ")).isEqualTo(esperado);
        assertThat(actorCap.get()).isEqualTo("Maitre Ana");

        assertThatThrownBy(() -> servicio.transferirItems(55, sol, "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> servicio.transferirItems(42, sol, " "))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
    }

    @Test
    void endpointExigePermisoOperarMesasYPropagaErrores() {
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
            @Override public ResultadoTransferirItemsDto transferirItems(int idOrig, SolicitudTransferirItemsDto sol, String actor) {
                return new ResultadoTransferirItemsDto(
                        idOrig, 1, "Salón", 1, false, sol.versionEsperadaOrigen() + 1, new BigDecimal("18.00"),
                        sol.idPedidoDestino(), 2, "Terraza", 4, sol.versionEsperadaDestino() + 1,
                        new BigDecimal("42.00"), new BigDecimal("1680.00"),
                        List.of(new ItemTransferidoResumenDto("Jugo", 1, "", "")),
                        "Carlos", sol.motivo(), true, List.of("BARRA"));
            }
        };

        Javalin app = new AplicacionBackend(
                servicioSalud, servicioAuth, null, null, new ServicioPedidosBackend(repo), null, null, RELOJ)
                .crearApp();

        JavalinTest.test(app, (server, client) -> {
            String bodyOk = """
                    {"idPedidoDestino":55,"versionEsperadaOrigen":2,"versionEsperadaDestino":4,
                     "items":[{"idDetalle":10,"cantidad":1}],"motivo":"Cambio"}
                    """;
            assertThat(client.post("/api/v1/pedidos/42/transferir-items", bodyOk).code()).isEqualTo(401);
            assertThat(client.post("/api/v1/pedidos/42/transferir-items", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-mesonero")).code()).isEqualTo(403);

            var ok = client.post("/api/v1/pedidos/42/transferir-items", bodyOk,
                    req -> req.header("Authorization", "Bearer tok-maitre"));
            assertThat(ok.code()).isEqualTo(200);
            ResultadoTransferirItemsDto res = MAPPER.readValue(ok.body().string(), ResultadoTransferirItemsDto.class);
            assertThat(res.idPedidoDestino()).isEqualTo(55);
            assertThat(res.itemsTransferidos()).hasSize(1);
        });
    }
}
