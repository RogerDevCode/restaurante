package com.restaurante.backend.salud;

import com.restaurante.shared.dto.RespuestaSaludDto;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioSaludBackendTest {

    private static final Instant INSTANTE_FIJO = Instant.parse("2026-12-02T15:00:00Z");
    private final Clock relojFijo = Clock.fixed(INSTANTE_FIJO, ZoneOffset.UTC);

    @Test
    void reportaOkCuandoBaseDeDatosEstaDisponible() {
        ServicioSaludBackend servicio = new ServicioSaludBackend(() -> true, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");

        RespuestaSaludDto respuesta = servicio.consultar();

        assertThat(respuesta.estado()).isEqualTo("OK");
        assertThat(respuesta.baseDatosDisponible()).isTrue();
        assertThat(respuesta.servicio()).isEqualTo("restaurante-backend");
        assertThat(respuesta.version()).isEqualTo("2.0.0-SNAPSHOT");
        assertThat(respuesta.timestamp()).isEqualTo(INSTANTE_FIJO);
    }

    @Test
    void reportaDegradadoCuandoBaseDeDatosNoResponde() {
        ServicioSaludBackend servicio = new ServicioSaludBackend(() -> false, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");

        RespuestaSaludDto respuesta = servicio.consultar();

        assertThat(respuesta.estado()).isEqualTo("DEGRADADO");
        assertThat(respuesta.baseDatosDisponible()).isFalse();
    }

    @Test
    void reportaDegradadoSinPropagarExcepcionSiSondaFalla() {
        ServicioSaludBackend servicio = new ServicioSaludBackend(
                () -> {
                    throw new IllegalStateException("Timeout JDBC");
                },
                relojFijo,
                "restaurante-backend",
                "2.0.0-SNAPSHOT"
        );

        RespuestaSaludDto respuesta = servicio.consultar();

        assertThat(respuesta.estado()).isEqualTo("DEGRADADO");
        assertThat(respuesta.baseDatosDisponible()).isFalse();
    }

    @Test
    void reportaVersionEsquemaBdCuandoBaseDeDatosEstaDisponible() {
        ServicioSaludBackend ok = new ServicioSaludBackend(() -> true, () -> 27, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        assertThat(ok.consultar().versionEsquemaBd()).isEqualTo(27);

        ServicioSaludBackend caido = new ServicioSaludBackend(() -> false, () -> 27, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");
        assertThat(caido.consultar().versionEsquemaBd()).isNull();
    }

    @Test
    void rechazaDependenciasNulasOEnBlanco() {
        assertThatThrownBy(() -> new ServicioSaludBackend(null, relojFijo, "svc", "1.0")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ServicioSaludBackend(() -> true, null, "svc", "1.0")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ServicioSaludBackend(() -> true, relojFijo, " ", "1.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ServicioSaludBackend(() -> true, relojFijo, "svc", "")).isInstanceOf(IllegalArgumentException.class);
    }
}
