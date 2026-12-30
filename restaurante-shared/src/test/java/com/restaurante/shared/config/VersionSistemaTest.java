package com.restaurante.shared.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.RespuestaSaludDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class VersionSistemaTest {

    @Test
    void exponeMetadatosNoNulosYEtiquetaConEsquema() {
        assertThat(VersionSistema.VERSION_ESQUEMA_BD).isEqualTo(27);
        assertThat(VersionSistema.versionAplicacion()).isNotBlank().doesNotContain("${");
        assertThat(VersionSistema.fechaCompilacion()).isNotBlank().doesNotContain("${");
        assertThat(VersionSistema.commitCorto()).isNotBlank().doesNotContain("${");
        assertThat(VersionSistema.etiquetaCompleta())
                .contains("v" + VersionSistema.versionAplicacion())
                .contains("BD V27");
        assertThat(VersionSistema.bloqueCliVersion())
                .contains("APP_VERSION=" + VersionSistema.versionAplicacion())
                .contains("DB_SCHEMA=27");
    }

    @Test
    void evaluaCompatibilidadDeEsquemaEntreClienteYServidor() {
        assertThat(VersionSistema.compatibilidadEsquema(27, 27))
                .isEqualTo(VersionSistema.EstadoCompatibilidad.COMPATIBLE);
        assertThat(VersionSistema.compatibilidadEsquema(26, 27))
                .isEqualTo(VersionSistema.EstadoCompatibilidad.CLIENTE_DESACTUALIZADO);
        assertThat(VersionSistema.compatibilidadEsquema(27, 26))
                .isEqualTo(VersionSistema.EstadoCompatibilidad.SERVIDOR_DESACTUALIZADO);
        assertThat(VersionSistema.compatibilidadEsquema(27, null))
                .isEqualTo(VersionSistema.EstadoCompatibilidad.DESCONOCIDO);
        assertThat(VersionSistema.compatibilidadEsquema(0, 27))
                .isEqualTo(VersionSistema.EstadoCompatibilidad.DESCONOCIDO);
    }

    @Test
    void respuestaSaludDtoConservaRetrocompatibilidadJsonYConstructores() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        String jsonViejo = """
                {"estado":"OK","servicio":"restaurante-backend","version":"2.0.0-SNAPSHOT","baseDatosDisponible":true,"timestamp":"2026-12-30T10:00:00Z"}
                """;
        RespuestaSaludDto vieja = mapper.readValue(jsonViejo, RespuestaSaludDto.class);
        assertThat(vieja.estado()).isEqualTo("OK");
        assertThat(vieja.versionEsquemaBd()).isNull();
        assertThat(vieja.versionEsquemaEsperada()).isNull();
        assertThat(vieja.commitCompilacion()).isNull();

        RespuestaSaludDto completa = new RespuestaSaludDto(
                "OK", "restaurante-backend", "2.1.0", true, Instant.parse("2026-12-30T10:00:00Z"),
                27, 27, "abc1234");
        String jsonNueva = mapper.writeValueAsString(completa);
        RespuestaSaludDto leida = mapper.readValue(jsonNueva, RespuestaSaludDto.class);
        assertThat(leida).isEqualTo(completa);
        assertThat(new RespuestaSaludDto("OK", "svc", "2.1.0", true, Instant.EPOCH, 27).versionEsquemaBd())
                .isEqualTo(27);
    }
}
