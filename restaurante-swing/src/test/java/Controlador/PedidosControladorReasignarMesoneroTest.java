package Controlador;

import Modelo.ErrorAplicacionException;
import Modelo.PedidosRepositorio;
import Modelo.Usuario;
import Servicio.ConsultaPedidosServicio;
import Servicio.PedidoPdfServicio;
import Servicio.PedidoServicio;
import Servicio.PoliticaAcceso;
import Servicio.RolesSistema;
import com.restaurante.shared.dto.ResultadoReasignarMesoneroDto;
import com.restaurante.shared.dto.SolicitudReasignarMesoneroDto;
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

class PedidosControladorReasignarMesoneroTest {

    @Test
    void maitreConPermisoOperarMesasPuedeReasignarMesonero() {
        Usuario maitre = new Usuario(5, "Maitre Ana", "maitre@r.com", "x", RolesSistema.MAITRE);
        PoliticaAcceso politica = new PoliticaAcceso(maitre, () -> true, Set.of(PoliticaAcceso.Accion.OPERAR_MESAS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        var esperado = new ResultadoReasignarMesoneroDto(
                42, 1, "Salón", 3, 2, "Carlos", 7, "María", 4, "Relevo");
        when(repo.reasignarMesonero(eq(42), any(SolicitudReasignarMesoneroDto.class), eq("Maitre Ana"))).thenReturn(esperado);

        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        var res = controlador.reasignarMesonero(42, 7, 3, "Relevo", "Maitre Ana");
        assertThat(res).isEqualTo(esperado);
        verify(repo).reasignarMesonero(eq(42), eq(new SolicitudReasignarMesoneroDto(7, 3, "Relevo")), eq("Maitre Ana"));
    }

    @Test
    void mesoneroSinPermisoEsRechazadoSinTocarRepositorio() {
        Usuario mesonero = new Usuario(9, "Luis", "luis@r.com", "x", RolesSistema.MESONERO);
        PoliticaAcceso politica = new PoliticaAcceso(mesonero, () -> true, Set.of(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        assertThatThrownBy(() -> controlador.reasignarMesonero(42, 7, 3, "", "Luis"))
                .isInstanceOf(ErrorAplicacionException.class);
        verifyNoInteractions(repo);
    }
}
