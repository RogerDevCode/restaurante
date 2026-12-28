package com.restaurante.shared.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CambioMesaDtoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void solicitudValidaNormalizaMotivoYSerializaEnJson() throws Exception {
        var dto = new SolicitudCambiarMesaDto(2, 5, 3, "  pidieron mesa cerca de la ventana  ");
        assertThat(dto.idSalaDestino()).isEqualTo(2);
        assertThat(dto.numeroMesaDestino()).isEqualTo(5);
        assertThat(dto.versionEsperada()).isEqualTo(3);
        assertThat(dto.motivo()).isEqualTo("pidieron mesa cerca de la ventana");

        String json = mapper.writeValueAsString(dto);
        var leido = mapper.readValue(json, SolicitudCambiarMesaDto.class);
        assertThat(leido).isEqualTo(dto);
    }

    @Test
    void solicitudPermiteMotivoNuloOEnBlancoComoVacio() {
        assertThat(new SolicitudCambiarMesaDto(1, 2, 1, null).motivo()).isEmpty();
        assertThat(new SolicitudCambiarMesaDto(1, 2, 1, "   ").motivo()).isEmpty();
    }

    @Test
    void solicitudRechazaDatosInvalidosOMotivoMuyLargo() {
        assertThatThrownBy(() -> new SolicitudCambiarMesaDto(0, 2, 1, ""))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudCambiarMesaDto(1, 0, 1, ""))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudCambiarMesaDto(1, 2, 0, ""))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudCambiarMesaDto(1, 2, 1, "a".repeat(201)))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void resultadoProtegeListaDeDestinosYSerializaEnJson() throws Exception {
        List<String> destinos = new ArrayList<>();
        destinos.add("COCINA");
        destinos.add("BARRA");
        var dto = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 3, 2, "Terraza", 7, 4, "Carlos", "Prefieren sombra", true, destinos);
        destinos.add("POSTRES");

        assertThat(dto.destinosCocinaAfectados()).containsExactly("COCINA", "BARRA");
        String json = mapper.writeValueAsString(dto);
        var leido = mapper.readValue(json, ResultadoCambiarMesaDto.class);
        assertThat(leido).isEqualTo(dto);
    }

    @Test
    void catalogoIncluyePermisoOperarMesasNoExclusivoAdmin() {
        assertThat(CatalogoRolesPermisos.todosLosPermisos()).contains("OPERAR_MESAS");
        assertThat(CatalogoRolesPermisos.claveConfiguracion("Maitre", "OPERAR_MESAS"))
                .isEqualTo("seguridad.rol.maitre.operar_mesas");
        assertThat(CatalogoRolesPermisos.resolverPermisos("Maitre",
                Map.of("seguridad.rol.maitre.operar_mesas", "1")))
                .contains("OPERAR_MESAS");
        assertThat(CatalogoRolesPermisos.resolverPermisos("Mesonero",
                Map.of("seguridad.rol.mesonero.operar_mesas", "0")))
                .doesNotContain("OPERAR_MESAS");
    }
}
