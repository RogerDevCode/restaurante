package Servicio;

import Modelo.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PedidoServicioSupervisionTest {

    @Test
    void cajeroPuedeRetirarItemConSupervisorAunqueNoTengaEditarPedidosAbiertos() {
        Usuario cajero = new Usuario(2, "Pedro Cajero", "cajero@rest.local", "", RolesSistema.CAJERO);
        PoliticaAcceso polCajero = new PoliticaAcceso(cajero, () -> true,
                Set.of(PoliticaAcceso.Accion.COBRAR_PEDIDOS, PoliticaAcceso.Accion.OPERAR_MESAS));

        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        when(repo.actualizarPedidoCompletoConMarcha(eq(104), any(), any(), eq(true), eq(false), any()))
                .thenReturn(new ResultadoPedidoComanda(104, true, null));

        PedidoServicio srv = new PedidoServicio(repo, polCajero);
        Pedidos ped = pedidoValido();
        List<DetallePedido> dets = List.of(detalleValido());

        // Sin supervisor, cajero no puede actualizar
        assertThatThrownBy(() -> srv.actualizarPedidoCompletoConMarcha(104, ped, dets, true, false, null))
                .isInstanceOf(ErrorAplicacionException.class);

        // Con supervisor autorizado, cajero SÍ puede retirar
        AutorizacionSupervisorContexto sup = new AutorizacionSupervisorContexto(1, "Carlos Admin", "Cliente se arrepintió", null);
        ResultadoPedidoComanda res = srv.actualizarPedidoCompletoConMarcha(104, ped, dets, true, false, sup);
        assertThat(res.guardado()).isTrue();
        verify(repo).actualizarPedidoCompletoConMarcha(104, ped, dets, true, false, sup);
    }

    @Test
    void retirarUltimoItemYCancelarCuentaExigePermisoOSupervisor() {
        Usuario cajero = new Usuario(2, "Pedro Cajero", "cajero@rest.local", "", RolesSistema.CAJERO);
        PoliticaAcceso polCajero = new PoliticaAcceso(cajero, () -> true, Set.of(PoliticaAcceso.Accion.COBRAR_PEDIDOS));

        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        when(repo.retirarUltimoItemYCancelarCuenta(eq(104), anyString(), anyString(), eq(true), eq(false), any()))
                .thenReturn(new ResultadoPedidoComanda(104, true, null));

        PedidoServicio srv = new PedidoServicio(repo, polCajero);

        assertThatThrownBy(() -> srv.retirarUltimoItemYCancelarCuenta(
                104, "Cliente se arrepintió", "Pedro Cajero", true, false, null))
                .isInstanceOf(ErrorAplicacionException.class);

        AutorizacionSupervisorContexto sup = new AutorizacionSupervisorContexto(1, "Carlos Admin", "Cliente se arrepintió", null);
        ResultadoPedidoComanda res = srv.retirarUltimoItemYCancelarCuenta(
                104, "Cliente se arrepintió", "Pedro Cajero", true, false, sup);
        assertThat(res.guardado()).isTrue();
        verify(repo).retirarUltimoItemYCancelarCuenta(104, "Cliente se arrepintió", "Pedro Cajero", true, false, sup);
    }

    @Test
    void cortesiaMonoliticaEnConsultaPedidosExigePermisoOSupervisor() {
        Usuario cajero = new Usuario(2, "Pedro Cajero", "cajero@rest.local", "", RolesSistema.CAJERO);
        PoliticaAcceso polCajero = new PoliticaAcceso(cajero, () -> true, Set.of(PoliticaAcceso.Accion.COBRAR_PEDIDOS));

        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        when(repo.actualizarEstadoConCliente(eq(104), eq("Cliente"), eq("V-1"), eq("CORTESIA"), anyList(), eq("Cumpleaños"), any()))
                .thenReturn(true);

        ConsultaPedidosServicio consultas = new ConsultaPedidosServicio(repo, polCajero);
        List<PagoPedido> pagoCortesia = List.of(new PagoPedido("CORTESIA", "USD", BigDecimal.TEN));

        assertThatThrownBy(() -> consultas.finalizarConCliente(
                104, "Cliente", "V-1", "CORTESIA", pagoCortesia, "Cumpleaños", null))
                .isInstanceOf(ErrorAplicacionException.class);

        AutorizacionSupervisorContexto sup = new AutorizacionSupervisorContexto(1, "Carlos Admin", "Cumpleaños", null);
        boolean ok = consultas.finalizarConCliente(
                104, "Cliente", "V-1", "CORTESIA", pagoCortesia, "Cumpleaños", sup);
        assertThat(ok).isTrue();
        verify(repo).actualizarEstadoConCliente(104, "Cliente", "V-1", "CORTESIA", pagoCortesia, "Cumpleaños", sup);
    }

    private static Pedidos pedidoValido() {
        Pedidos p = new Pedidos();
        p.setId_sala(1);
        p.setNum_mesa(1);
        p.setSubtotal(BigDecimal.TEN);
        p.setIvaPorcentaje(BigDecimal.ZERO);
        p.setIvaMonto(BigDecimal.ZERO);
        p.setTotalDecimal(BigDecimal.TEN);
        p.setTasaCambio(BigDecimal.valueOf(950));
        p.setSubtotalBs(BigDecimal.valueOf(9500));
        p.setIvaBs(BigDecimal.ZERO);
        p.setTotalBs(BigDecimal.valueOf(9500));
        p.setUsuario("Pedro Cajero");
        return p;
    }

    private static DetallePedido detalleValido() {
        DetallePedido d = new DetallePedido();
        d.setIdPlato(1);
        d.setNombre("Parrilla Mixta");
        d.setCantidad(1);
        d.setPrecioDecimal(BigDecimal.TEN);
        d.setMonedaBase("USD");
        d.setAplicaIva(false);
        d.setPrecioIncluyeIva(false);
        d.setIvaPorcentaje(BigDecimal.ZERO);
        return d;
    }
}
