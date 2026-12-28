package Controlador;

import Modelo.ErrorAplicacionException;
import Modelo.PedidosRepositorio;
import Modelo.Usuario;
import Servicio.ConsultaPedidosServicio;
import Servicio.PedidoPdfServicio;
import Servicio.PedidoServicio;
import Servicio.PoliticaAcceso;
import Servicio.RolesSistema;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.ResultadoDividirCuentaDto;
import com.restaurante.shared.dto.SolicitudDividirCuentaDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PedidosControladorDividirCuentaTest {

    @Test
    void maitreConPermisoOperarMesasPuedeDividirCuenta() {
        Usuario maitre = new Usuario(5, "Maitre Ana", "maitre@r.com", "x", RolesSistema.MAITRE);
        PoliticaAcceso politica = new PoliticaAcceso(maitre, () -> true, Set.of(PoliticaAcceso.Accion.OPERAR_MESAS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        var esperado = new ResultadoDividirCuentaDto(
                42, 1, "Salón", 3, 4, new BigDecimal("20.00"),
                88, "RAPIDO", null, "", null, new BigDecimal("14.00"), new BigDecimal("560.00"),
                List.of(new ItemTransferidoResumenDto("Pabellón", 1, "", "")), "Aparte");
        when(repo.dividirCuenta(eq(42), any(SolicitudDividirCuentaDto.class), eq("Maitre Ana"))).thenReturn(esperado);

        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        List<ItemTransferenciaDto> items = List.of(new ItemTransferenciaDto(10, 1));
        var res = controlador.dividirCuenta(42, 3, items, null, null, "Aparte", "Maitre Ana");
        assertThat(res).isEqualTo(esperado);
        verify(repo).dividirCuenta(eq(42), eq(new SolicitudDividirCuentaDto(3, items, null, null, "Aparte")), eq("Maitre Ana"));
    }

    @Test
    void mesoneroSinPermisoEsRechazadoSinTocarRepositorio() {
        Usuario mesonero = new Usuario(9, "Luis", "luis@r.com", "x", RolesSistema.MESONERO);
        PoliticaAcceso politica = new PoliticaAcceso(mesonero, () -> true, Set.of(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        assertThatThrownBy(() -> controlador.dividirCuenta(42, 3, List.of(new ItemTransferenciaDto(10, 1)), null, null, "", "Luis"))
                .isInstanceOf(ErrorAplicacionException.class);
        verifyNoInteractions(repo);
    }
}
