package com.restaurante.backend.salud;

import com.restaurante.shared.dto.RespuestaSaludDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServicioSaludBackendTest {

    private static final Instant INSTANTE_FIJO = Instant.parse("2026-12-02T15:00:00Z");
    private final Clock relojFijo = Clock.fixed(INSTANTE_FIJO, ZoneOffset.UTC);

    @Mock
    private PuertoSaludBaseDatos puertoSalud;

    @Test
    void reportaOkCuandoBaseDeDatosEstaDisponible() {
        when(puertoSalud.estaDisponible()).thenReturn(true);
        ServicioSaludBackend servicio = new ServicioSaludBackend(puertoSalud, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");

        RespuestaSaludDto respuesta = servicio.consultar();

        assertThat(respuesta.estado()).isEqualTo("OK");
        assertThat(respuesta.baseDatosDisponible()).isTrue();
        assertThat(respuesta.servicio()).isEqualTo("restaurante-backend");
        assertThat(respuesta.version()).isEqualTo("2.0.0-SNAPSHOT");
        assertThat(respuesta.timestamp()).isEqualTo(INSTANTE_FIJO);
    }

    @Test
    void reportaDegradadoCuandoBaseDeDatosNoResponde() {
        when(puertoSalud.estaDisponible()).thenReturn(false);
        ServicioSaludBackend servicio = new ServicioSaludBackend(puertoSalud, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");

        RespuestaSaludDto respuesta = servicio.consultar();

        assertThat(respuesta.estado()).isEqualTo("DEGRADADO");
        assertThat(respuesta.baseDatosDisponible()).isFalse();
    }

    @Test
    void reportaDegradadoSinPropagarExcepcionSiSondaFalla() {
        when(puertoSalud.estaDisponible()).thenThrow(new IllegalStateException("Timeout JDBC"));
        ServicioSaludBackend servicio = new ServicioSaludBackend(puertoSalud, relojFijo, "restaurante-backend", "2.0.0-SNAPSHOT");

        RespuestaSaludDto respuesta = servicio.consultar();

        assertThat(respuesta.estado()).isEqualTo("DEGRADADO");
        assertThat(respuesta.baseDatosDisponible()).isFalse();
    }
}
