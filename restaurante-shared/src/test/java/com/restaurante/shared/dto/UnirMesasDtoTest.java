package com.restaurante.shared.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnirMesasDtoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void solicitudValidaNormalizaMotivoYSerializaEnJson() throws Exception {
        var dto = new SolicitudUnirMesasDto(55, 2, 4, "  Grupo se unió en terraza  ");
        assertThat(dto.idPedidoDestino()).isEqualTo(55);
        assertThat(dto.versionEsperadaOrigen()).isEqualTo(2);
        assertThat(dto.versionEsperadaDestino()).isEqualTo(4);
        assertThat(dto.motivo()).isEqualTo("Grupo se unió en terraza");

        String json = mapper.writeValueAsString(dto);
        var leido = mapper.readValue(json, SolicitudUnirMesasDto.class);
        assertThat(leido).isEqualTo(dto);
    }

    @Test
    void solicitudRechazaIdsVersionesInvalidasOMotivoLargo() {
        assertThatThrownBy(() -> new SolicitudUnirMesasDto(0, 1, 1, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudUnirMesasDto(55, 0, 1, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudUnirMesasDto(55, 1, 0, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudUnirMesasDto(55, 1, 1, "x".repeat(201)))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void resultadoProtegeListaDestinosYSerializaEnJson() throws Exception {
        List<String> destinos = new ArrayList<>();
        destinos.add("COCINA");
        var dto = new ResultadoUnirMesasDto(
                42, 1, "Barra", 2,
                55, 2, "Salón", 5,
                5, 3, new BigDecimal("48.50"), new BigDecimal("1940.00"),
                "Carlos", "Mismo grupo", true, destinos);
        destinos.add("BARRA");

        assertThat(dto.destinosCocinaAfectados()).containsExactly("COCINA");
        assertThat(dto.mesaOrigenMantenidaOcupada()).isFalse();
        String json = mapper.writeValueAsString(dto);
        var leido = mapper.readValue(json, ResultadoUnirMesasDto.class);
        assertThat(leido).isEqualTo(dto);
    }

    @Test
    void solicitudYResultadoSoportanUnionFisicaYJsonLegadoSinCampoNuevo() throws Exception {
        var solFisica = new SolicitudUnirMesasDto(55, 2, 4, "Mesas juntas", true);
        assertThat(solFisica.mantenerMesaOrigenOcupada()).isTrue();
        assertThat(mapper.readValue(mapper.writeValueAsString(solFisica), SolicitudUnirMesasDto.class))
                .isEqualTo(solFisica);

        String jsonLegado = "{\"idPedidoDestino\":55,\"versionEsperadaOrigen\":2,\"versionEsperadaDestino\":4,\"motivo\":\"ok\"}";
        var desdeLegado = mapper.readValue(jsonLegado, SolicitudUnirMesasDto.class);
        assertThat(desdeLegado.mantenerMesaOrigenOcupada()).isFalse();

        var mesaUnida = new MesaDto(1, "Salón", "P", 5, "P-5", "SALON", false, true, null, "Carlos", 55, 1, 2);
        assertThat(mesaUnida.esMesaUnidaSecundaria()).isTrue();
        assertThat(mapper.readValue(mapper.writeValueAsString(mesaUnida), MesaDto.class)).isEqualTo(mesaUnida);
    }
}
