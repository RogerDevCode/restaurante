package com.restaurante.shared;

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

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void codigoErrorApiExponeStatusHttpEsperados() {
        assertThat(CodigoErrorApi.VALIDACION.statusHttp()).isEqualTo(400);
        assertThat(CodigoErrorApi.NO_AUTORIZADO.statusHttp()).isEqualTo(401);
        assertThat(CodigoErrorApi.PROHIBIDO.statusHttp()).isEqualTo(403);
        assertThat(CodigoErrorApi.NO_ENCONTRADO.statusHttp()).isEqualTo(404);
        assertThat(CodigoErrorApi.CONFLICTO.statusHttp()).isEqualTo(409);
        assertThat(CodigoErrorApi.SERVICIO_NO_DISPONIBLE.statusHttp()).isEqualTo(503);
        assertThat(CodigoErrorApi.ERROR_INTERNO.statusHttp()).isEqualTo(500);

        assertThat(CodigoErrorApi.desdeStatusHttp(400)).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(CodigoErrorApi.desdeStatusHttp(401)).isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
        assertThat(CodigoErrorApi.desdeStatusHttp(403)).isEqualTo(CodigoErrorApi.PROHIBIDO);
        assertThat(CodigoErrorApi.desdeStatusHttp(404)).isEqualTo(CodigoErrorApi.NO_ENCONTRADO);
        assertThat(CodigoErrorApi.desdeStatusHttp(409)).isEqualTo(CodigoErrorApi.CONFLICTO);
        assertThat(CodigoErrorApi.desdeStatusHttp(503)).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE);
        assertThat(CodigoErrorApi.desdeStatusHttp(418)).isEqualTo(CodigoErrorApi.ERROR_INTERNO);
    }

    @Test
    void excepcionApiConservaEstadoYCopiaInmutableDeDetalles() {
        Map<String, String> detalles = new HashMap<>();
        detalles.put("campo", "puerto");

        ExcepcionApi ex = new ExcepcionApi(CodigoErrorApi.VALIDACION, "Puerto invalido", detalles);
        detalles.put("otro", "mutado");

        assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(ex.getStatusHttp()).isEqualTo(400);
        assertThat(ex.getMessage()).isEqualTo("Puerto invalido");
        assertThat(ex.getDetalles()).containsExactlyEntriesOf(Map.of("campo", "puerto"));
        assertThatThrownBy(() -> ex.getDetalles().put("x", "y"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void errorApiDtoSeSerializaYDeserializaConJackson() throws Exception {
        Instant ahora = Instant.parse("2026-12-02T14:00:00Z");
        ErrorApiDto dto = ErrorApiDto.of(CodigoErrorApi.NO_ENCONTRADO, "Mesa no existe", "/api/v1/mesas/99", ahora, Map.of("id", "99"));

        String json = mapper.writeValueAsString(dto);
        ErrorApiDto leido = mapper.readValue(json, ErrorApiDto.class);

        assertThat(leido.codigo()).isEqualTo("NO_ENCONTRADO");
        assertThat(leido.mensaje()).isEqualTo("Mesa no existe");
        assertThat(leido.ruta()).isEqualTo("/api/v1/mesas/99");
        assertThat(leido.timestamp()).isEqualTo(ahora);
        assertThat(leido.detalles()).containsEntry("id", "99");
    }

    @Test
    void respuestaSaludDtoValidaCamposObligatoriosYSerializa() throws Exception {
        Instant ahora = Instant.parse("2026-12-02T14:00:00Z");
        RespuestaSaludDto salud = new RespuestaSaludDto("OK", "restaurante-backend", "2.0.0-SNAPSHOT", true, ahora);

        String json = mapper.writeValueAsString(salud);
        RespuestaSaludDto leido = mapper.readValue(json, RespuestaSaludDto.class);

        assertThat(leido).isEqualTo(salud);
        assertThatThrownBy(() -> new RespuestaSaludDto(" ", "restaurante-backend", "2.0", true, ahora))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
