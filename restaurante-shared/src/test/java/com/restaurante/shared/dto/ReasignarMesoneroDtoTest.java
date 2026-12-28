package com.restaurante.shared.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReasignarMesoneroDtoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void solicitudValidaNormalizaMotivoYSerializaEnJson() throws Exception {
        var sol = new SolicitudReasignarMesoneroDto(7, 3, "  Cambio de turno tarde  ");
        assertThat(sol.motivo()).isEqualTo("Cambio de turno tarde");
        assertThat(mapper.readValue(mapper.writeValueAsString(sol), SolicitudReasignarMesoneroDto.class))
                .isEqualTo(sol);
    }

    @Test
    void rechazaDatosInvalidos() {
        assertThatThrownBy(() -> new SolicitudReasignarMesoneroDto(0, 1, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudReasignarMesoneroDto(7, 0, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudReasignarMesoneroDto(7, 1, "x".repeat(201)))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void resultadoSerializaEnJson() throws Exception {
        var res = new ResultadoReasignarMesoneroDto(
                42, 1, "Salón", 3, 2, "Carlos", 7, "María", 4, "Cambio de turno");
        assertThat(mapper.readValue(mapper.writeValueAsString(res), ResultadoReasignarMesoneroDto.class))
                .isEqualTo(res);
    }
}
