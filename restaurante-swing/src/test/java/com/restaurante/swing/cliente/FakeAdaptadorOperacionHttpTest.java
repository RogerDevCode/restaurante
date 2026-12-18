package com.restaurante.swing.cliente;

import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.net.http.HttpTimeoutException;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** Inyección de errores 401/403/500/timeout y datos exitosos sobre el adaptador real, vía su transporte falso. */
class FakeAdaptadorOperacionHttpTest {

    @Test
    void traduce401403500ComoElClienteReal() {
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conFalloHttp(401).listarUsuarios())
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        ex -> assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conFalloHttp(403).buscarClientes("ana"))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        ex -> assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.PROHIBIDO));
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conFalloHttp(500).obtenerDashboardGerencial())
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        ex -> assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.ERROR_INTERNO));
    }

    @Test
    void timeoutLlegaComoServicioNoDisponibleConCausa() {
        assertThatThrownBy(() -> FakeAdaptadorOperacionHttp.conTimeout().listarUsuarios())
                .isInstanceOfSatisfying(ExcepcionApi.class, ex -> {
                    assertThat(ex.getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE);
                    assertThat(ex.getCause()).isInstanceOf(HttpTimeoutException.class);
                });
    }

    @Test
    void conClientePermiteResponderDatosExitososConTokenFake() {
        UsuarioResumenDto admin = new UsuarioResumenDto(1, "Admin", "admin@local", "ADMINISTRADOR", true);
        AdaptadorOperacionHttp adaptador = FakeAdaptadorOperacionHttp.conCliente(
                cliente -> when(cliente.listarUsuarios(FakeAdaptadorOperacionHttp.TOKEN_FAKE))
                        .thenReturn(List.of(admin)));

        assertThat(adaptador.listarUsuarios()).containsExactly(admin);
    }
}
