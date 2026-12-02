package com.restaurante.shared;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContratosSaludYErrorTest {

    private static final Instant AHORA = Instant.parse("2026-12-02T14:00:00Z");

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Test
    void codigoErrorApiExponeYMapeaStatusHttpNormalesYLimites() {
        assertThat(CodigoErrorApi.VALIDACION.statusHttp()).isEqualTo(400);
        assertThat(CodigoErrorApi.NO_AUTORIZADO.statusHttp()).isEqualTo(401);
        assertThat(CodigoErrorApi.PROHIBIDO.statusHttp()).isEqualTo(403);
        assertThat(CodigoErrorApi.NO_ENCONTRADO.statusHttp()).isEqualTo(404);
        assertThat(CodigoErrorApi.CONFLICTO.statusHttp()).isEqualTo(409);
        assertThat(CodigoErrorApi.LIMITE_EXCEDIDO.statusHttp()).isEqualTo(429);
        assertThat(CodigoErrorApi.SERVICIO_NO_DISPONIBLE.statusHttp()).isEqualTo(503);
        assertThat(CodigoErrorApi.ERROR_INTERNO.statusHttp()).isEqualTo(500);

        assertThat(CodigoErrorApi.desdeStatusHttp(400)).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(CodigoErrorApi.desdeStatusHttp(401)).isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
        assertThat(CodigoErrorApi.desdeStatusHttp(403)).isEqualTo(CodigoErrorApi.PROHIBIDO);
        assertThat(CodigoErrorApi.desdeStatusHttp(404)).isEqualTo(CodigoErrorApi.NO_ENCONTRADO);
        assertThat(CodigoErrorApi.desdeStatusHttp(405)).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(CodigoErrorApi.desdeStatusHttp(409)).isEqualTo(CodigoErrorApi.CONFLICTO);
        assertThat(CodigoErrorApi.desdeStatusHttp(422)).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(CodigoErrorApi.desdeStatusHttp(429)).isEqualTo(CodigoErrorApi.LIMITE_EXCEDIDO);
        assertThat(CodigoErrorApi.desdeStatusHttp(499)).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(CodigoErrorApi.desdeStatusHttp(500)).isEqualTo(CodigoErrorApi.ERROR_INTERNO);
        assertThat(CodigoErrorApi.desdeStatusHttp(502)).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE);
        assertThat(CodigoErrorApi.desdeStatusHttp(503)).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE);
        assertThat(CodigoErrorApi.desdeStatusHttp(504)).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE);
        assertThat(CodigoErrorApi.desdeStatusHttp(302)).isEqualTo(CodigoErrorApi.ERROR_INTERNO);
    }

    @Test
    void excepcionApiConservaEstadoCausaYCopiaInmutable() {
        Map<String, String> detalles = new HashMap<>();
        detalles.put("campo", "puerto");
        RuntimeException causa = new RuntimeException("raiz");

        ExcepcionApi ex = new ExcepcionApi(CodigoErrorApi.VALIDACION, "Puerto invalido", detalles, causa);
        detalles.put("otro", "mutado");

        assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(ex.getStatusHttp()).isEqualTo(400);
        assertThat(ex.getMessage()).isEqualTo("Puerto invalido");
        assertThat(ex.getCause()).isSameAs(causa);
        assertThat(ex.getDetalles()).containsExactlyEntriesOf(Map.of("campo", "puerto"));
        assertThatThrownBy(() -> ex.getDetalles().put("x", "y"))
                .isInstanceOf(UnsupportedOperationException.class);

        ExcepcionApi simple = new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Duplicado");
        assertThat(simple.getDetalles()).isEmpty();
        assertThat(simple.getCause()).isNull();
    }

    @Test
    void excepcionApiRechazaParametrosNulosOInvalidos() {
        assertThatThrownBy(() -> new ExcepcionApi(null, "msg")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ExcepcionApi(CodigoErrorApi.VALIDACION, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExcepcionApi(CodigoErrorApi.VALIDACION, "   ")).isInstanceOf(IllegalArgumentException.class);

        Map<String, String> conValorNulo = new HashMap<>();
        conValorNulo.put("campo", null);
        assertThatThrownBy(() -> new ExcepcionApi(CodigoErrorApi.VALIDACION, "msg", conValorNulo))
                .isInstanceOf(IllegalArgumentException.class);

        Map<String, String> conClaveVacia = new HashMap<>();
        conClaveVacia.put(" ", "x");
        assertThatThrownBy(() -> new ExcepcionApi(CodigoErrorApi.VALIDACION, "msg", conClaveVacia))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void errorApiDtoSeSerializaDeserializaYSaneaEntradasNulas() throws Exception {
        ErrorApiDto dto = ErrorApiDto.of(CodigoErrorApi.NO_ENCONTRADO, "Mesa no existe", "/api/v1/mesas/99", AHORA, Map.of("id", "99"));

        String json = mapper.writeValueAsString(dto);
        ErrorApiDto leido = mapper.readValue(json, ErrorApiDto.class);

        assertThat(leido.codigo()).isEqualTo("NO_ENCONTRADO");
        assertThat(leido.mensaje()).isEqualTo("Mesa no existe");
        assertThat(leido.ruta()).isEqualTo("/api/v1/mesas/99");
        assertThat(leido.timestamp()).isEqualTo(AHORA);
        assertThat(leido.detalles()).containsEntry("id", "99");

        // Simula JSON externo con valor null en detalles o campos desconocidos
        String jsonExterno = """
                {"codigo":"VALIDACION","mensaje":"Error","ruta":null,"timestamp":"2026-12-02T14:00:00Z","detalles":{"k":null,"ok":"1"},"extra":"ignorar"}
                """;
        ErrorApiDto saneado = mapper.readValue(jsonExterno, ErrorApiDto.class);
        assertThat(saneado.ruta()).isEmpty();
        assertThat(saneado.detalles()).containsExactlyEntriesOf(Map.of("ok", "1"));
    }

    @Test
    void errorApiDtoRechazaCamposObligatoriosNulosOBlancos() {
        assertThatThrownBy(() -> new ErrorApiDto(null, "msg", "/", AHORA, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ErrorApiDto(" ", "msg", "/", AHORA, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ErrorApiDto("VALIDACION", null, "/", AHORA, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ErrorApiDto("VALIDACION", "  ", "/", AHORA, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ErrorApiDto("VALIDACION", "msg", "/", null, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ErrorApiDto.of(null, "msg", "/", AHORA, null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void respuestaSaludDtoValidaTodosLosCamposYSerializa() throws Exception {
        RespuestaSaludDto salud = new RespuestaSaludDto("OK", "restaurante-backend", "2.0.0-SNAPSHOT", true, AHORA);

        String json = mapper.writeValueAsString(salud);
        RespuestaSaludDto leido = mapper.readValue(json, RespuestaSaludDto.class);
        assertThat(leido).isEqualTo(salud);

        assertThatThrownBy(() -> new RespuestaSaludDto(null, "svc", "1", true, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RespuestaSaludDto(" ", "svc", "1", true, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RespuestaSaludDto("OK", null, "1", true, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RespuestaSaludDto("OK", " ", "1", true, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RespuestaSaludDto("OK", "svc", null, true, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RespuestaSaludDto("OK", "svc", " ", true, AHORA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RespuestaSaludDto("OK", "svc", "1", true, null)).isInstanceOf(NullPointerException.class);
    }
}
