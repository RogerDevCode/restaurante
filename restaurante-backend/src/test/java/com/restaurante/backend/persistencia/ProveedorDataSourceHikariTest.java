package com.restaurante.backend.persistencia;

import com.restaurante.backend.config.ConfiguracionBackend;
import com.restaurante.backend.salud.VerificadorSaludJdbc;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProveedorDataSourceHikariTest {

    @Test
    void permiteArranqueDegradadoYSondaDevuelveFalseCuandoMysqlNoEscucha() throws Exception {
        int puertoCerrado;
        try (ServerSocket ss = new ServerSocket(0)) {
            puertoCerrado = ss.getLocalPort();
        }
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeMapa(Map.of(
                "DB_HOST", "127.0.0.1",
                "DB_PORT", String.valueOf(puertoCerrado),
                "DB_NAME", "restaurante_test",
                "DB_USER", "test_user",
                "DB_PASSWORD", "test_pass"
        ));

        try (ProveedorDataSourceHikari proveedor = new ProveedorDataSourceHikari(cfg)) {
            assertThat(proveedor.dataSource()).isNotNull();
            VerificadorSaludJdbc verificador = new VerificadorSaludJdbc(proveedor.dataSource(), 1);
            assertThat(verificador.getAsBoolean()).isFalse();
        }
    }

    @Test
    void rechazaConfiguracionNula() {
        assertThatThrownBy(() -> new ProveedorDataSourceHikari(null))
                .isInstanceOf(NullPointerException.class);
    }
}
