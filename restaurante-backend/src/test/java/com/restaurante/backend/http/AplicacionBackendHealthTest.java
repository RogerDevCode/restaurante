package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.Javalin;
import io.javalin.http.BadRequestResponse;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AplicacionBackendHealthTest {

    private static final Instant INSTANTE_FIJO = Instant.parse("2026-12-02T15:30:00Z");
    private final Clock relojFijo = Clock.fixed(INSTANTE_FIJO, ZoneOffset.UTC);
    private final ObjectMapper mapper = AplicacionBackend.crearObjectMapper();

    @Test
    void healthDevuelve200JsonCuandoBaseDatosEstaDisponible() {
        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(() -> true, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        Javalin app = new AplicacionBackend(servicioSalud, null, relojFijo).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/health");
            assertThat(res.code()).isEqualTo(200);
            assertThat(res.headers().get("Content-Type")).anyMatch(v -> v.contains("application/json"));
            RespuestaSaludDto dto = mapper.readValue(res.body().string(), RespuestaSaludDto.class);
            assertThat(dto.estado()).isEqualTo("OK");
            assertThat(dto.baseDatosDisponible()).isTrue();
            assertThat(dto.timestamp()).isEqualTo(INSTANTE_FIJO);
        });
    }

    @Test
    void healthDevuelve503CuandoBaseDatosNoEstaDisponible() {
        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(() -> false, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        Javalin app = new AplicacionBackend(servicioSalud, null, relojFijo).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/health");
            assertThat(res.code()).isEqualTo(503);
            RespuestaSaludDto dto = mapper.readValue(res.body().string(), RespuestaSaludDto.class);
            assertThat(dto.estado()).isEqualTo("DEGRADADO");
            assertThat(dto.baseDatosDisponible()).isFalse();
        });
    }

    @Test
    void rutaInexistenteYMetodoNoRegistradoDevuelvenErrorApiDtoConsistente() {
        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(() -> true, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        Javalin app = new AplicacionBackend(servicioSalud, null, relojFijo).crearApp();

        JavalinTest.test(app, (server, client) -> {
            var res404 = client.get("/api/v1/inexistente");
            assertThat(res404.code()).isEqualTo(404);
            ErrorApiDto err404 = mapper.readValue(res404.body().string(), ErrorApiDto.class);
            assertThat(err404.codigo()).isEqualTo("NO_ENCONTRADO");
            assertThat(err404.ruta()).isEqualTo("/api/v1/inexistente");
            assertThat(err404.timestamp()).isEqualTo(INSTANTE_FIJO);

            var resPost = client.post("/api/v1/health", "{}");
            assertThat(resPost.code()).isEqualTo(404);
            ErrorApiDto errPost = mapper.readValue(resPost.body().string(), ErrorApiDto.class);
            assertThat(errPost.codigo()).isEqualTo("NO_ENCONTRADO");
        });
    }

    @Test
    void traduceExcepcionesApiHttpYFallosInternosIncluyendoIllegalArgumentSinFiltrarDetalles() {
        Javalin app = Javalin.create(config -> {
            new ManejadorErroresHttp(relojFijo).registrar(config.routes);
            config.routes.get("/api/v1/test/validacion", ctx -> {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Campo monto invalido", Map.of("campo", "monto"));
            });
            config.routes.get("/api/v1/test/conflicto", ctx -> {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Mesa ocupada");
            });
            config.routes.get("/api/v1/test/arg-interno", ctx -> {
                throw new IllegalArgumentException("Detalle interno no expuesto");
            });
            config.routes.get("/api/v1/test/http-ex", ctx -> {
                Map<String, String> details = new HashMap<>();
                details.put("nulo", null);
                details.put("param", "id");
                throw new BadRequestResponse("", details);
            });
            config.routes.get("/api/v1/test/fallo-interno", ctx -> {
                throw new IllegalStateException("Detalle confidencial de SQL interno");
            });
        });

        JavalinTest.test(app, (server, client) -> {
            var resVal = client.get("/api/v1/test/validacion");
            assertThat(resVal.code()).isEqualTo(400);
            ErrorApiDto errVal = mapper.readValue(resVal.body().string(), ErrorApiDto.class);
            assertThat(errVal.codigo()).isEqualTo("VALIDACION");
            assertThat(errVal.mensaje()).isEqualTo("Campo monto invalido");
            assertThat(errVal.detalles()).containsEntry("campo", "monto");

            var resConf = client.get("/api/v1/test/conflicto");
            assertThat(resConf.code()).isEqualTo(409);
            assertThat(mapper.readValue(resConf.body().string(), ErrorApiDto.class).codigo()).isEqualTo("CONFLICTO");

            var resArg = client.get("/api/v1/test/arg-interno");
            assertThat(resArg.code()).isEqualTo(500);
            String bodyArg = resArg.body().string();
            assertThat(mapper.readValue(bodyArg, ErrorApiDto.class).codigo()).isEqualTo("ERROR_INTERNO");
            assertThat(bodyArg).doesNotContain("Detalle interno no expuesto");

            var resHttp = client.get("/api/v1/test/http-ex");
            assertThat(resHttp.code()).isEqualTo(400);
            ErrorApiDto errHttp = mapper.readValue(resHttp.body().string(), ErrorApiDto.class);
            assertThat(errHttp.mensaje()).isEqualTo("Error HTTP 400");
            assertThat(errHttp.detalles()).containsExactlyEntriesOf(Map.of("param", "id"));

            var resErr = client.get("/api/v1/test/fallo-interno");
            assertThat(resErr.code()).isEqualTo(500);
            String cuerpo = resErr.body().string();
            ErrorApiDto errInt = mapper.readValue(cuerpo, ErrorApiDto.class);
            assertThat(errInt.codigo()).isEqualTo("ERROR_INTERNO");
            assertThat(cuerpo).doesNotContain("Detalle confidencial");
        });
    }
}
