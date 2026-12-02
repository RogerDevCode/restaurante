package com.restaurante.backend.config;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfiguracionBackendTest {

    @Test
    void cargaValoresPorDefectoSegurosCuandoElMapaEstaVacio() {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of());

        assertThat(cfg.hostHttp()).isEqualTo("127.0.0.1");
        assertThat(cfg.puertoHttp()).isEqualTo(8080);
        assertThat(cfg.origenesCors()).isEmpty();
        assertThat(cfg.dbHost()).isEqualTo("127.0.0.1");
        assertThat(cfg.dbPort()).isEqualTo(3306);
        assertThat(cfg.tieneConfiguracionBaseDatos()).isFalse();
        assertThat(ConfiguracionBackend.versionAplicacion()).isNotBlank();
    }

    @Test
    void aceptaPuertosLimiteYPreservaEspaciosEnPassword() {
        Map<String, String> fuente = new HashMap<>();
        fuente.put("API_HOST", "0.0.0.0");
        fuente.put("API_PORT", "1");
        fuente.put("CORS_ORIGINS", " http://localhost:5173 , , http://127.0.0.1:3000 ");
        fuente.put("MYSQL_HOST", "db.local");
        fuente.put("MYSQL_PORT", "65535");
        fuente.put("MYSQL_DATABASE", "restaurante_test");
        fuente.put("MYSQL_USER", "app_user");
        fuente.put("MYSQL_PASSWORD", "  clave con espacios  ");
        fuente.put("MYSQL_SSL", "true");

        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(fuente);

        assertThat(cfg.hostHttp()).isEqualTo("0.0.0.0");
        assertThat(cfg.puertoHttp()).isEqualTo(1);
        assertThat(cfg.origenesCors()).containsExactly("http://localhost:5173", "http://127.0.0.1:3000");
        assertThat(cfg.dbPort()).isEqualTo(65535);
        assertThat(cfg.dbPassword()).isEqualTo("  clave con espacios  ");
        assertThat(cfg.dbSsl()).isTrue();
        assertThat(cfg.tieneConfiguracionBaseDatos()).isTrue();
        assertThat(cfg.jdbcUrl())
                .startsWith("jdbc:mysql://db.local:65535/restaurante_test?")
                .contains("useSSL=true")
                .contains("allowPublicKeyRetrieval=false");
    }

    @Test
    void soportaPuertoMaximoHttpYPasswordVaciaExplicitaYSystemPropertyFallback() {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of(
                "restaurante.api.puerto", "65535",
                "DB_NAME", "restaurante_test",
                "DB_USER", "root",
                "DB_PASSWORD", ""
        ));

        assertThat(cfg.puertoHttp()).isEqualTo(65535);
        assertThat(cfg.tieneConfiguracionBaseDatos()).isTrue();
        assertThat(cfg.dbPassword()).isEmpty();
    }

    @Test
    void desdeEntornoYPropiedadesPriorizaPropiedadesDelSistema() {
        String clavePort = "restaurante.api.puerto";
        String anterior = System.getProperty(clavePort);
        try {
            System.setProperty(clavePort, "9191");
            ConfiguracionBackend cfg = ConfiguracionBackend.desdeEntornoYPropiedades();
            assertThat(cfg.puertoHttp()).isEqualTo(9191);
        } finally {
            if (anterior == null) {
                System.clearProperty(clavePort);
            } else {
                System.setProperty(clavePort, anterior);
            }
        }
    }

    @Test
    void rechazaPuertosFueraDeRangoYNoNumericos() {
        for (String puertoInvalido : List.of("0", "-1", "65536", "abc")) {
            assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("API_PORT", puertoInvalido)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_PORT", puertoInvalido)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new ConfiguracionBackend("", 8080, List.of(), "127.0.0.1", 3306, null, null, null, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rechazaConfiguracionParcialDeBaseDeDatosYCaracteresJdbcPeligrosos() {
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_NAME", "restaurante")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_NAME", "restaurante", "DB_USER", "u")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_PASSWORD", "secreto")))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of(
                "DB_HOST", "127.0.0.1?allowLoadLocalInfile=true",
                "DB_NAME", "db",
                "DB_USER", "u",
                "DB_PASSWORD", "p"
        ))).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of(
                "DB_NAME", "db?useSSL=false",
                "DB_USER", "u",
                "DB_PASSWORD", "p"
        ))).isInstanceOf(IllegalArgumentException.class);

        ConfiguracionBackend sinBd = ConfiguracionBackend.desdeMapa(Map.of());
        assertThatThrownBy(sinBd::jdbcUrl).isInstanceOf(IllegalStateException.class);
    }
}
