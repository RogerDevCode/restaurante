package com.restaurante.shared.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransferirItemsDtoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void solicitudValidaNormalizaYSerializaEnJson() throws Exception {
        var item = new ItemTransferenciaDto(101, 2);
        var dto = new SolicitudTransferirItemsDto(55, 2, 3, List.of(item), "  Se movió a la otra mesa  ");
        assertThat(dto.motivo()).isEqualTo("Se movió a la otra mesa");
        assertThat(dto.items()).containsExactly(item);

        String json = mapper.writeValueAsString(dto);
        var leido = mapper.readValue(json, SolicitudTransferirItemsDto.class);
        assertThat(leido).isEqualTo(dto);
    }

    @Test
    void rechazaItemsVaciosDuplicadosOCantidadesInvalidas() {
        assertThatThrownBy(() -> new ItemTransferenciaDto(0, 1))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new ItemTransferenciaDto(10, 0))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudTransferirItemsDto(55, 1, 1, List.of(), ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudTransferirItemsDto(55, 1, 1,
                List.of(new ItemTransferenciaDto(10, 1), new ItemTransferenciaDto(10, 2)), ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void resultadoSerializaEnJsonYProtegeListas() throws Exception {
        var res = new ResultadoTransferirItemsDto(
                42, 1, "Salón", 1, false, 3, new BigDecimal("18.00"),
                55, 2, "Terraza", 4, 5, new BigDecimal("42.00"), new BigDecimal("1680.00"),
                List.of(new ItemTransferidoResumenDto("Jugo de Parchita", 2, "", "sin azúcar")),
                "Carlos", "Cambio de grupo", true, List.of("BARRA"));
        String json = mapper.writeValueAsString(res);
        var leido = mapper.readValue(json, ResultadoTransferirItemsDto.class);
        assertThat(leido).isEqualTo(res);
    }
}
