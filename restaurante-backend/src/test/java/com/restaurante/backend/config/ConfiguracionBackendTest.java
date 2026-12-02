package com.restaurante.backend.config;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfiguracionBackendTest {

    @Test
    void cargaValoresDesdeFuenteDePropiedadesConDefaultsSeguros() {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of(
                "API_PORT", "8090",
                "CORS_ORIGINS", "http://localhost:5173, http://127.0.0.1:3000"
        ));

        assertThat(cfg.puertoHttp()).isEqualTo(8090);
        assertThat(cfg.origenesCors()).containsExactly("http://localhost:5173", "http://127.0.0.1:3000");
        assertThat(cfg.tieneConfiguracionBaseDatos()).isFalse();
    }

    @Test
    void construyeJdbcUrlCuandoSeProveenCredencialesExplicitas() {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of(
                "DB_HOST", "127.0.0.1",
                "DB_PORT", "3307",
                "DB_NAME", "restaurante_test",
                "DB_USER", "test_user",
                "DB_PASSWORD", "test_pass"
        ));

        assertThat(cfg.puertoHttp()).isEqualTo(8080);
        assertThat(cfg.tieneConfiguracionBaseDatos()).isTrue();
        assertThat(cfg.jdbcUrl()).contains("jdbc:mysql://127.0.0.1:3307/restaurante_test");
        assertThat(cfg.dbUser()).isEqualTo("test_user");
        assertThat(cfg.origenesCors()).isEqualTo(List.of());
    }

    @Test
    void rechazaPuertoHttpInvalido() {
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("API_PORT", "70000")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("API_PORT", "abc")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
