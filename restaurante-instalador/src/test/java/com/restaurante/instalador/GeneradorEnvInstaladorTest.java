package com.restaurante.instalador;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GeneradorEnvInstaladorTest {

    @Test
    void generaEnvConSecretosAleatoriosUnicosYDatosMysql() {
        String env1 = GeneradorEnvInstalador.generarContenido("127.0.0.1", 3306, "restaurante", "app_user", "s3cr3t");
        String env2 = GeneradorEnvInstalador.generarContenido("127.0.0.1", 3306, "restaurante", "app_user", "s3cr3t");

        Map<String, String> m1 = GeneradorEnvInstalador.parsearEnv(env1);
        Map<String, String> m2 = GeneradorEnvInstalador.parsearEnv(env2);

        assertThat(m1.get("DB_HOST")).isEqualTo("127.0.0.1");
        assertThat(m1.get("DB_PORT")).isEqualTo("3306");
        assertThat(m1.get("DB_NAME")).isEqualTo("restaurante");
        assertThat(m1.get("DB_USER")).isEqualTo("app_user");
        assertThat(m1.get("DB_PASSWORD")).isEqualTo("s3cr3t");
        assertThat(m1.get("AUTH_TOKEN_SECRET")).hasSizeGreaterThanOrEqualTo(64);
        assertThat(m1.get("BACKUP_HMAC_KEY")).hasSizeGreaterThanOrEqualTo(64);
        assertThat(m1.get("AUTH_TOKEN_SECRET")).isNotEqualTo(m2.get("AUTH_TOKEN_SECRET"));
        assertThat(m1.get("BACKUP_HMAC_KEY")).isNotEqualTo(m2.get("BACKUP_HMAC_KEY"));
    }

    @Test
    void leerEnvIgnoraComentariosYComillas(@TempDir Path temp) throws Exception {
        Path env = temp.resolve(".env");
        Files.writeString(env, "# comentario\nDB_HOST=\"127.0.0.1\"\nDB_PORT=3307\n\nDB_NAME=restaurante_test\n");

        Map<String, String> m = GeneradorEnvInstalador.leerEnv(env);

        assertThat(m.get("DB_HOST")).isEqualTo("127.0.0.1");
        assertThat(m.get("DB_PORT")).isEqualTo("3307");
        assertThat(m.get("DB_NAME")).isEqualTo("restaurante_test");
    }
}
