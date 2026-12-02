package com.restaurante.backend;

import com.restaurante.backend.config.ConfiguracionBackend;
import com.restaurante.backend.persistencia.ProveedorDataSourceHikari;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestauranteBackendMainTest {

    @Test
    void construirAppSinBdResponde503EnHealthYEnAuthSinDevolver404() {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of());
        Javalin app = RestauranteBackendMain.construirApp(cfg, null, Clock.fixed(Instant.parse("2026-12-02T16:00:00Z"), ZoneOffset.UTC));

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/health");
            assertThat(res.code()).isEqualTo(503);
            assertThat(res.body().string()).contains("DEGRADADO");

            assertThat(client.post("/api/v1/auth/login", "{\"identificador\":\"a\",\"clave\":\"b\"}").code()).isEqualTo(503);
            assertThat(client.get("/api/v1/auth/me").code()).isEqualTo(503);
            assertThat(client.post("/api/v1/auth/logout", "").code()).isEqualTo(503);
        });
    }

    @Test
    void construirAppConDataSourceInalcanzableResponde503SinAbortar() throws Exception {
        int puertoCerrado;
        try (ServerSocket ss = new ServerSocket(0)) {
            puertoCerrado = ss.getLocalPort();
        }
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of(
                "DB_PORT", String.valueOf(puertoCerrado),
                "DB_NAME", "restaurante_test",
                "DB_USER", "u",
                "DB_PASSWORD", "p"
        ));

        try (ProveedorDataSourceHikari ds = new ProveedorDataSourceHikari(cfg)) {
            Javalin app = RestauranteBackendMain.construirApp(cfg, ds, Clock.systemUTC());
            JavalinTest.test(app, (server, client) -> {
                var res = client.get("/api/v1/health");
                assertThat(res.code()).isEqualTo(503);

                var resLogin = client.post("/api/v1/auth/login", "{\"identificador\":\"admin\",\"clave\":\"admin\"}");
                assertThat(resLogin.code()).isEqualTo(503);
            });
        }

        ConfiguracionBackend cfgConSecreto = ConfiguracionBackend.desdeMapa(Map.of(
                "DB_PORT", String.valueOf(puertoCerrado),
                "DB_NAME", "restaurante_test",
                "DB_USER", "u",
                "DB_PASSWORD", "p",
                "AUTH_TOKEN_SECRET", "0123456789abcdef0123456789abcdef"
        ));
        String tokenValido = com.restaurante.backend.auth.ServicioTokensSesion
                .conClaveOGenerada("0123456789abcdef0123456789abcdef", Clock.systemUTC())
                .emitir(1, "Administrador", "CAJA-1").token();
        try (ProveedorDataSourceHikari dsConSecreto = new ProveedorDataSourceHikari(cfgConSecreto)) {
            Javalin appConSecreto = RestauranteBackendMain.construirApp(cfgConSecreto, dsConSecreto, Clock.systemUTC());
            JavalinTest.test(appConSecreto, (server, client) -> {
                var resMe = client.get("/api/v1/auth/me", req -> req.header("Authorization", "Bearer " + tokenValido));
                assertThat(resMe.code()).isEqualTo(503);
            });
        }
    }
}
