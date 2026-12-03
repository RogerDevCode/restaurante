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
        fuente.put("MYSQL_HOST", "db.local");
        fuente.put("MYSQL_PORT", "65535");
        fuente.put("MYSQL_DATABASE", "restaurante_test");
        fuente.put("MYSQL_USER", "app_user");
        fuente.put("MYSQL_PASSWORD", "  clave con espacios  ");
        fuente.put("MYSQL_SSL", "true");

        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(fuente);

        assertThat(cfg.hostHttp()).isEqualTo("0.0.0.0");
        assertThat(cfg.puertoHttp()).isEqualTo(1);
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
    void rechazaPuertosFueraDeRangoYTokenSecretDebilOEnBlanco() {
        for (String puertoInvalido : List.of("0", "-1", "65536", "abc")) {
            assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("API_PORT", puertoInvalido)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_PORT", puertoInvalido)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new ConfiguracionBackend("", 8080, null, "127.0.0.1", 3306, null, null, null, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("AUTH_TOKEN_SECRET", "1234567890123456789012345678901")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("AUTH_TOKEN_SECRET", " ".repeat(32))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ConfiguracionBackend.desdeMapa(Map.of("AUTH_TOKEN_SECRET", "0123456789abcdef0123456789abcdef")).authTokenSecret())
                .hasSize(32);
    }

    @Test
    void rechazaConfiguracionParcialDeBaseDeDatosYCaracteresJdbcPeligrosos() {
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_NAME", "restaurante")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_NAME", "restaurante", "DB_USER", "u")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_PASSWORD", "secreto")))
                .isInstanceOf(IllegalArgumentException.class);

        for (String hostPeligroso : List.of("127.0.0.1?x=1", "127.0.0.1:3306", "db;drop", "db\\x", "db name")) {
            assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of(
                    "DB_HOST", hostPeligroso,
                    "DB_NAME", "db",
                    "DB_USER", "u",
                    "DB_PASSWORD", "p"
            ))).isInstanceOf(IllegalArgumentException.class);
        }

        ConfiguracionBackend sinBd = ConfiguracionBackend.desdeMapa(Map.of());
        assertThatThrownBy(sinBd::jdbcUrl).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aceptaIpv6ParseaDbUrlYLeeArchivoEnvRespetandoPrecedencia(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        ConfiguracionBackend ipv6 = ConfiguracionBackend.desdeMapa(Map.of(
                "DB_HOST", "::1",
                "DB_NAME", "restaurante_test",
                "DB_USER", "u",
                "DB_PASSWORD", "p"
        ));
        assertThat(ipv6.dbHost()).isEqualTo("::1");
        assertThat(ConfiguracionBackend.desdeMapa(Map.of(
                "DB_HOST", "[::1]",
                "DB_NAME", "restaurante_test",
                "DB_USER", "u",
                "DB_PASSWORD", "p"
        )).dbHost()).isEqualTo("[::1]");

        java.nio.file.Path envFile = tempDir.resolve(".env");
        java.nio.file.Files.writeString(envFile, """
                # comentario
                DB_URL="jdbc:mysql://10.0.0.5:3307/restaurante_test?useSSL=false"
                DB_USER='app_env'
                DB_PASS=clave_env
                API_PORT=8081
                """);

        ConfiguracionBackend desdeEnv = ConfiguracionBackend.desdeArchivoEnvYEntorno(
                envFile,
                Map.of("API_PORT", "8082"),
                Map.of("restaurante.api.puerto", "9090"));

        assertThat(desdeEnv.puertoHttp()).isEqualTo(9090);
        assertThat(desdeEnv.dbHost()).isEqualTo("10.0.0.5");
        assertThat(desdeEnv.dbPort()).isEqualTo(3307);
        assertThat(desdeEnv.dbName()).isEqualTo("restaurante_test");
        assertThat(desdeEnv.dbUser()).isEqualTo("app_env");
        assertThat(desdeEnv.dbPassword()).isEqualTo("clave_env");

        // .env con MYSQL_* reales no debe pisar -DDB_URL de mayor prioridad (props / env)
        java.nio.file.Path envReal = tempDir.resolve("real.env");
        java.nio.file.Files.writeString(envReal, """
                MYSQL_HOST=127.0.0.1
                MYSQL_PORT=3306
                MYSQL_DATABASE=restaurante
                MYSQL_USER=prod
                MYSQL_PASSWORD=prod_pwd
                """);
        ConfiguracionBackend overridePorDbUrl = ConfiguracionBackend.desdeArchivoEnvYEntorno(
                envReal,
                Map.of("DB_USER", "test_user", "DB_PASSWORD", "test_pwd"),
                Map.of("DB_URL", "jdbc:mysql://10.9.9.9:3307/restaurante_test?useSSL=false"));
        assertThat(overridePorDbUrl.dbHost()).isEqualTo("10.9.9.9");
        assertThat(overridePorDbUrl.dbPort()).isEqualTo(3307);
        assertThat(overridePorDbUrl.dbName()).isEqualTo("restaurante_test");
        assertThat(overridePorDbUrl.dbUser()).isEqualTo("test_user");
        assertThat(overridePorDbUrl.dbPassword()).isEqualTo("test_pwd");

        // DB_URL sin puerto en capa superior no hereda MYSQL_PORT=3306 de .env (o si .env usa 3307)
        java.nio.file.Path envPuerto = tempDir.resolve("puerto.env");
        java.nio.file.Files.writeString(envPuerto, "MYSQL_PORT=3309\nMYSQL_DATABASE=restaurante\n");
        ConfiguracionBackend urlSinPuerto = ConfiguracionBackend.desdeArchivoEnvYEntorno(
                envPuerto,
                Map.of("DB_URL", "jdbc:mysql://db.prod/restaurante_test", "DB_USER", "u", "DB_PASSWORD", "p"),
                Map.of());
        assertThat(urlSinPuerto.dbHost()).isEqualTo("db.prod");
        assertThat(urlSinPuerto.dbPort()).isEqualTo(3306);
        assertThat(urlSinPuerto.dbName()).isEqualTo("restaurante_test");

        for (String urlInvalida : List.of(
                "no-es-jdbc-mysql",
                "jdbc:mysql://host:3307/",
                "jdbc:mysql://host:99999/db",
                "jdbc:mysql://host:3307/db extra",
                "jdbc:mysql://host/db;bad")) {
            assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("DB_URL", urlInvalida)))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        ConfiguracionBackend caracas = ConfiguracionBackend.desdeMapa(Map.of("RESTAURANTE_ZONA_HORARIA", "America/Caracas"));
        assertThat(caracas.zonaHoraria()).isEqualTo(java.time.ZoneId.of("America/Caracas"));
        assertThatThrownBy(() -> ConfiguracionBackend.desdeMapa(Map.of("RESTAURANTE_ZONA_HORARIA", "Zona/Inexistente")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
