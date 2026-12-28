package com.restaurante.shared.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DividirCuentaDtoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void solicitudValidaSoportaCuentaIndependienteOMesaLibreYSerializaEnJson() throws Exception {
        var independiente = new SolicitudDividirCuentaDto(
                2, List.of(new ItemTransferenciaDto(10, 1)), null, null, "  Factura separada  ");
        assertThat(independiente.esDestinoMesaLibre()).isFalse();
        assertThat(independiente.motivo()).isEqualTo("Factura separada");
        assertThat(mapper.readValue(mapper.writeValueAsString(independiente), SolicitudDividirCuentaDto.class))
                .isEqualTo(independiente);

        var enMesa = new SolicitudDividirCuentaDto(
                2, List.of(new ItemTransferenciaDto(10, 1)), 1, 5, "");
        assertThat(enMesa.esDestinoMesaLibre()).isTrue();
    }

    @Test
    void rechazaDestinoIncompletoItemsVaciosODuplicados() {
        var item = new ItemTransferenciaDto(10, 1);
        // Solo sala sin mesa o solo mesa sin sala -> VALIDACION
        assertThatThrownBy(() -> new SolicitudDividirCuentaDto(1, List.of(item), 1, null, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudDividirCuentaDto(1, List.of(item), null, 5, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudDividirCuentaDto(1, List.of(), null, null, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudDividirCuentaDto(1, List.of(item, new ItemTransferenciaDto(10, 2)), null, null, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void resultadoSerializaEnJson() throws Exception {
        var res = new ResultadoDividirCuentaDto(
                42, 1, "Salón", 3, 4, new BigDecimal("20.00"),
                88, "RAPIDO", null, "", null, new BigDecimal("14.00"), new BigDecimal("560.00"),
                List.of(new ItemTransferidoResumenDto("Pabellón", 1, "", "")), "Factura aparte");
        var leido = mapper.readValue(mapper.writeValueAsString(res), ResultadoDividirCuentaDto.class);
        assertThat(leido).isEqualTo(res);
    }
}
