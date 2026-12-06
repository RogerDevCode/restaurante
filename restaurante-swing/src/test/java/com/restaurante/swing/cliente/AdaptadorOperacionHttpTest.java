package com.restaurante.swing.cliente;

import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.ResumenFiscalVentasDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdaptadorOperacionHttpTest {

    @Mock
    private ClienteHttpBackend clienteHttp;
    @Mock
    private AdaptadorAutenticacionHttp authHttp;

    @Test
    void delegaClientesUsuariosDashboardYLibroConTokenActivo() {
        when(authHttp.tokenActual()).thenReturn("bearer-ok");
        when(clienteHttp.buscarClientes("bearer-ok", "ana")).thenReturn(List.of(
                new ClienteResumenDto(1, "V-1", "Ana", "", "", "", 1, BigDecimal.TEN, BigDecimal.TEN)));
        when(clienteHttp.listarUsuarios("bearer-ok")).thenReturn(List.of(
                new UsuarioResumenDto(1, "Admin", "admin@r.com", "Administrador", true)));
        when(clienteHttp.obtenerDashboardGerencial("bearer-ok")).thenReturn(
                new DashboardGerencialDto(BigDecimal.ONE, BigDecimal.ONE, 1, BigDecimal.ONE, BigDecimal.ONE,
                        1, 1, 0, List.of(), List.of(), List.of(), List.of()));
        when(clienteHttp.consultarLibroVentas("bearer-ok", 2026, 12, "MES_COMPLETO")).thenReturn(
                new LibroVentasDto(List.of(),
                        new ResumenFiscalVentasDto(0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        List.of()));

        AdaptadorOperacionHttp adaptador = new AdaptadorOperacionHttp(clienteHttp, authHttp);
        assertThat(adaptador.buscarClientes("ana")).hasSize(1);
        assertThat(adaptador.listarUsuarios()).hasSize(1);
        assertThat(adaptador.obtenerDashboardGerencial().pedidosHoy()).isEqualTo(1);
        assertThat(adaptador.consultarLibroVentas(2026, 12, "MES_COMPLETO").registros()).isEmpty();

        adaptador.cambiarEstadoUsuario(2, false);
        verify(clienteHttp).cambiarEstadoUsuario("bearer-ok", 2, false);
        adaptador.crearUsuario("Cajero", "cajero@r.com", "Clave1234", "Cajero");
        verify(clienteHttp).crearUsuario(eq("bearer-ok"), any());
    }

    @Test
    void rechazaOperacionSinSesionActiva() {
        when(authHttp.tokenActual()).thenReturn(null);
        AdaptadorOperacionHttp adaptador = new AdaptadorOperacionHttp(clienteHttp, authHttp);
        assertThatThrownBy(() -> adaptador.listarUsuarios())
                .isInstanceOf(IllegalStateException.class);
    }
}
