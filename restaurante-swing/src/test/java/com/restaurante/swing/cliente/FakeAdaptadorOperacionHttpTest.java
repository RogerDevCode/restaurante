package com.restaurante.swing.cliente;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.net.http.HttpTimeoutException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Inyección de errores 401/403/500/timeout sobre el adaptador real, vía su transporte falso. */
class FakeAdaptadorOperacionHttpTest {

    @Test
    void traduce401403500ComoElClienteReal() {
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conFalloHttp(401).listarUsuarios())
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        ex -> org.assertj.core.api.Assertions.assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conFalloHttp(403).buscarClientes("ana"))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        ex -> org.assertj.core.api.Assertions.assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO));
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conFalloHttp(500).obtenerDashboardGerencial())
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        ex -> org.assertj.core.api.Assertions.assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.ERROR_INTERNO));
    }

    @Test
    void timeoutLlegaComoServicioNoDisponibleConCausa() {
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conTimeout().listarUsuarios())
                .isInstanceOfSatisfying(ExcepcionApi.class, ex -> {
                    org.assertj.core.api.Assertions.assertThat(ex.getCodigo())
                            .isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE);
                    org.assertj.core.api.Assertions.assertThat(ex.getCause())
                            .isInstanceOf(HttpTimeoutException.class);
                });
    }
}
