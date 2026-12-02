package com.restaurante.shared;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContratosAuthTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Test
    void solicitudLoginNormalizaIdentificadorYCajaSinRecortarClaveYRespeteLimiteLongitud() {
        SolicitudLoginDto dto = new SolicitudLoginDto("  admin@restaurante.local  ", "  claveConEspacios ", "  CAJA-1 ");

        assertThat(dto.identificador()).isEqualTo("admin@restaurante.local");
        assertThat(dto.clave()).isEqualTo("  claveConEspacios ");
        assertThat(dto.caja()).isEqualTo("CAJA-1");

        SolicitudLoginDto sinCaja = new SolicitudLoginDto("admin", "x".repeat(256), null);
        assertThat(sinCaja.caja()).isEmpty();
        assertThat(sinCaja.clave()).hasSize(256);
    }

    @Test
    void solicitudLoginRechazaIdentificadorOClaveInvalidosOLongitudExcesiva() {
        assertThatThrownBy(() -> new SolicitudLoginDto(null, "1234", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudLoginDto("   ", "1234", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudLoginDto("admin", null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudLoginDto("admin", "", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudLoginDto("admin", "x".repeat(257), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudLoginDto("a".repeat(151), "1234", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudLoginDto("admin", "1234", "C".repeat(65)))
                .isInstanceOf(IllegalArgumentException.class);

        SolicitudLoginDto enBorde = new SolicitudLoginDto("a".repeat(150), "1234", "C".repeat(64));
        assertThat(enBorde.identificador()).hasSize(150);
        assertThat(enBorde.caja()).hasSize(64);
    }

    @Test
    void usuarioSesionDtoSaneaPermisosInmutablesConservaCajaYSerializa() throws Exception {
        Set<String> permisosMutables = new HashSet<>();
        permisosMutables.add("COBRAR_PEDIDOS");
        permisosMutables.add(" ");
        permisosMutables.add(null);

        UsuarioSesionDto usuario = new UsuarioSesionDto(
                7, "Cajero Uno", "cajero@local.com", "Cajero", "  CAJA-2 ", permisosMutables);
        permisosMutables.add("EDITAR_CONFIGURACION");

        assertThat(usuario.caja()).isEqualTo("CAJA-2");
        assertThat(usuario.permisos()).containsExactly("COBRAR_PEDIDOS");
        assertThatThrownBy(() -> usuario.permisos().add("OTRO")).isInstanceOf(UnsupportedOperationException.class);

        Instant expira = Instant.parse("2026-12-03T04:00:00Z");
        RespuestaLoginDto login = new RespuestaLoginDto("tok.sig", expira, usuario);
        String json = mapper.writeValueAsString(login);
        RespuestaLoginDto leido = mapper.readValue(json, RespuestaLoginDto.class);

        assertThat(leido).isEqualTo(login);
    }

    @Test
    void usuarioSesionYRespuestaLoginRechazanInvariantesRotas() {
        UsuarioSesionDto valido = new UsuarioSesionDto(1, "Admin", "a@b.com", "Administrador", "", Set.of());

        assertThatThrownBy(() -> new UsuarioSesionDto(0, "Admin", "a@b.com", "Administrador", "", Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UsuarioSesionDto(1, " ", "a@b.com", "Administrador", "", Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UsuarioSesionDto(1, "Admin", null, " ", "", Set.of()))
                .isInstanceOf(IllegalArgumentException.class);

        Instant expira = Instant.parse("2026-12-03T04:00:00Z");
        assertThatThrownBy(() -> new RespuestaLoginDto(" ", expira, valido)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RespuestaLoginDto("tok", null, valido)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RespuestaLoginDto("tok", expira, null)).isInstanceOf(NullPointerException.class);
    }
}
