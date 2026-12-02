package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AplicacionBackendHealthTest {

    private static final Instant INSTANTE_FIJO = Instant.parse("2026-12-02T15:30:00Z");
    private final Clock relojFijo = Clock.fixed(INSTANTE_FIJO, ZoneOffset.UTC);
    private final ObjectMapper mapper = FabricaJackson.crearObjectMapper();

    @Test
    void healthDevuelve200YJsonCuandoBaseDatosDisponible() {
        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(() -> true, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        Javalin app = new AplicacionBackend(servicioSalud, relojFijo, List.of(), List.of()).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/health");
            assertThat(res.code()).isEqualTo(200);
            RespuestaSaludDto dto = mapper.readValue(res.body().string(), RespuestaSaludDto.class);
            assertThat(dto.estado()).isEqualTo("OK");
            assertThat(dto.baseDatosDisponible()).isTrue();
            assertThat(dto.timestamp()).isEqualTo(INSTANTE_FIJO);
        });
    }

    @Test
    void healthDevuelve503CuandoBaseDatosNoEstaDisponible() {
        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(() -> false, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        Javalin app = new AplicacionBackend(servicioSalud, relojFijo, List.of(), List.of()).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/health");
            assertThat(res.code()).isEqualTo(503);
            RespuestaSaludDto dto = mapper.readValue(res.body().string(), RespuestaSaludDto.class);
            assertThat(dto.estado()).isEqualTo("DEGRADADO");
            assertThat(dto.baseDatosDisponible()).isFalse();
        });
    }

    @Test
    void rutaInexistenteDevuelve404ConErrorApiDto() {
        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(() -> true, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        Javalin app = new AplicacionBackend(servicioSalud, relojFijo, List.of(), List.of()).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/inexistente");
            assertThat(res.code()).isEqualTo(404);
            ErrorApiDto err = mapper.readValue(res.body().string(), ErrorApiDto.class);
            assertThat(err.codigo()).isEqualTo("NO_ENCONTRADO");
            assertThat(err.ruta()).isEqualTo("/api/v1/inexistente");
            assertThat(err.timestamp()).isEqualTo(INSTANTE_FIJO);
        });
    }

    @Test
    void traduccionesDeExcepcionesApiYErroresNoControladosSonUniformesYSeguras() {
        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(() -> true, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        ModuloRutas rutasPrueba = routes -> {
            routes.get("/api/v1/test/validacion", ctx -> {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Campo monto invalido", Map.of("campo", "monto"));
            });
            routes.get("/api/v1/test/fallo-interno", ctx -> {
                throw new IllegalStateException("Detalle confidencial de SQL interno");
            });
        };
        Javalin app = new AplicacionBackend(servicioSalud, relojFijo, List.of(), List.of(rutasPrueba)).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var resVal = client.get("/api/v1/test/validacion");
            assertThat(resVal.code()).isEqualTo(400);
            ErrorApiDto errVal = mapper.readValue(resVal.body().string(), ErrorApiDto.class);
            assertThat(errVal.codigo()).isEqualTo("VALIDACION");
            assertThat(errVal.mensaje()).isEqualTo("Campo monto invalido");
            assertThat(errVal.detalles()).containsEntry("campo", "monto");

            var resErr = client.get("/api/v1/test/fallo-interno");
            assertThat(resErr.code()).isEqualTo(500);
            String cuerpo = resErr.body().string();
            ErrorApiDto errInt = mapper.readValue(cuerpo, ErrorApiDto.class);
            assertThat(errInt.codigo()).isEqualTo("ERROR_INTERNO");
            assertThat(cuerpo).doesNotContain("Detalle confidencial");
        });
    }
}
