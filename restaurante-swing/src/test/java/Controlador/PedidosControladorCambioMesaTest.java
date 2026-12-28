package Controlador;

import Modelo.ErrorAplicacionException;
import Modelo.PedidosRepositorio;
import Modelo.Usuario;
import Servicio.ConsultaPedidosServicio;
import Servicio.PedidoPdfServicio;
import Servicio.PedidoServicio;
import Servicio.PoliticaAcceso;
import Servicio.RolesSistema;
import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
import com.restaurante.shared.dto.SolicitudCambiarMesaDto;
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

class PedidosControladorCambioMesaTest {

    @Test
    void maitreConPermisoOperarMesasPuedeCambiarDeMesa() {
        Usuario maitre = new Usuario(5, "Maitre Ana", "maitre@r.com", "x", RolesSistema.MAITRE);
        PoliticaAcceso politica = new PoliticaAcceso(maitre, () -> true, Set.of(PoliticaAcceso.Accion.OPERAR_MESAS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        var esperado = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 3, 2, "Terraza", 7, 4, "Carlos", "Sombra", true, List.of("COCINA"));
        when(repo.cambiarMesa(eq(42), any(SolicitudCambiarMesaDto.class), eq("Maitre Ana"))).thenReturn(esperado);

        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        ResultadoCambiarMesaDto res = controlador.cambiarMesa(42, 2, 7, 3, "Sombra", "Maitre Ana");
        assertThat(res).isEqualTo(esperado);
        verify(repo).cambiarMesa(eq(42), eq(new SolicitudCambiarMesaDto(2, 7, 3, "Sombra")), eq("Maitre Ana"));
    }

    @Test
    void mesoneroSinPermisoOperarMesasEsRechazadoSinTocarRepositorio() {
        Usuario mesonero = new Usuario(9, "Luis", "luis@r.com", "x", RolesSistema.MESONERO);
        PoliticaAcceso politica = new PoliticaAcceso(mesonero, () -> true,
                Set.of(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS, PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);

        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        assertThatThrownBy(() -> controlador.cambiarMesa(42, 2, 7, 3, "Sombra", "Luis"))
                .isInstanceOf(ErrorAplicacionException.class);
        verifyNoInteractions(repo);
    }
}
