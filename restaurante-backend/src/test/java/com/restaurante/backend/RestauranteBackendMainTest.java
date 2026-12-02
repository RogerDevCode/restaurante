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
    void construirAppSinBdResponde503EnHealth() {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of());
        Javalin app = RestauranteBackendMain.construirApp(cfg, null, Clock.fixed(Instant.parse("2026-12-02T16:00:00Z"), ZoneOffset.UTC));

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/health");
            assertThat(res.code()).isEqualTo(503);
            assertThat(res.body().string()).contains("DEGRADADO");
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
            });
        }
    }
}
