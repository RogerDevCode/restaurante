package com.restaurante.swing.cliente;

import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.ResumenFiscalVentasDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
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

    @Test
    void delegaInventarioYMovimientosConTokenActivo() {
        when(authHttp.tokenActual()).thenReturn("bearer-inv");
        when(clienteHttp.listarInventario("bearer-inv")).thenReturn(List.of(
                new ItemInventarioDto(8, "Malta", "Bebidas", 12, 5, false, false, 14, 26)));
        var sol = new SolicitudMovimientoInventarioDto(8, "ENTRADA", 6, "Caja");
        var mov = new MovimientoInventarioDto(9L, 8, "Malta", "ENTRADA", 6, 12, 18, null, "Caja", "admin", "2026-12-09 12:00:00");
        when(clienteHttp.registrarMovimientoInventario("bearer-inv", sol)).thenReturn(mov);
        when(clienteHttp.listarMovimientosInventario("bearer-inv", 8, 50)).thenReturn(List.of(mov));

        AdaptadorOperacionHttp adaptador = new AdaptadorOperacionHttp(clienteHttp, authHttp);
        var items = adaptador.listarInventario();
        assertThat(items).hasSize(1);
        assertThat(items.get(0).totalVendido()).isEqualTo(14);
        assertThat(items.get(0).totalEntradas()).isEqualTo(26);
        assertThat(adaptador.registrarMovimientoInventario(sol).stockNuevo()).isEqualTo(18);
        assertThat(adaptador.listarMovimientosInventario(8, 50)).hasSize(1);
    }
}
