package Controlador;

import Modelo.ErrorAplicacionException;
import Modelo.PedidosRepositorio;
import Modelo.Usuario;
import Servicio.ConsultaPedidosServicio;
import Servicio.PedidoPdfServicio;
import Servicio.PedidoServicio;
import Servicio.PoliticaAcceso;
import Servicio.RolesSistema;
import com.restaurante.shared.dto.ResultadoUnirMesasDto;
import com.restaurante.shared.dto.SolicitudUnirMesasDto;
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

class PedidosControladorUnirMesasTest {

    @Test
    void maitreConPermisoOperarMesasPuedeUnirMesas() {
        Usuario maitre = new Usuario(5, "Maitre Ana", "maitre@r.com", "x", RolesSistema.MAITRE);
        PoliticaAcceso politica = new PoliticaAcceso(maitre, () -> true, Set.of(PoliticaAcceso.Accion.OPERAR_MESAS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        var esperado = new ResultadoUnirMesasDto(
                42, 1, "Barra", 2, 55, 2, "Salón", 5,
                5, 3, new BigDecimal("48.50"), new BigDecimal("1940.00"),
                "Carlos", "Grupo unido", true, List.of("COCINA"));
        when(repo.unirMesas(eq(42), any(SolicitudUnirMesasDto.class), eq("Maitre Ana"))).thenReturn(esperado);

        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        ResultadoUnirMesasDto res = controlador.unirMesas(42, 55, 2, 4, "Grupo unido", "Maitre Ana");
        assertThat(res).isEqualTo(esperado);
        verify(repo).unirMesas(eq(42), eq(new SolicitudUnirMesasDto(55, 2, 4, "Grupo unido")), eq("Maitre Ana"));
    }

    @Test
    void mesoneroSinPermisoOperarMesasEsRechazadoSinTocarRepositorio() {
        Usuario mesonero = new Usuario(9, "Luis", "luis@r.com", "x", RolesSistema.MESONERO);
        PoliticaAcceso politica = new PoliticaAcceso(mesonero, () -> true,
                Set.of(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS, PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);

        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        assertThatThrownBy(() -> controlador.unirMesas(42, 55, 2, 4, "", "Luis"))
                .isInstanceOf(ErrorAplicacionException.class);
        verifyNoInteractions(repo);
    }
}
