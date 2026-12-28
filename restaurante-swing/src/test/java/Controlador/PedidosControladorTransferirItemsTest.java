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
import com.restaurante.shared.dto.ResultadoTransferirItemsDto;
import com.restaurante.shared.dto.SolicitudTransferirItemsDto;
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

class PedidosControladorTransferirItemsTest {

    @Test
    void maitreConPermisoOperarMesasPuedeTransferirItems() {
        Usuario maitre = new Usuario(5, "Maitre Ana", "maitre@r.com", "x", RolesSistema.MAITRE);
        PoliticaAcceso politica = new PoliticaAcceso(maitre, () -> true, Set.of(PoliticaAcceso.Accion.OPERAR_MESAS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        var esperado = new ResultadoTransferirItemsDto(
                42, 1, "Salón", 1, false, 3, new BigDecimal("18.00"),
                55, 2, "Terraza", 4, 5, new BigDecimal("42.00"), new BigDecimal("1680.00"),
                List.of(new ItemTransferidoResumenDto("Jugo", 2, "", "")),
                "Carlos", "Se movió", true, List.of("BARRA"));
        when(repo.transferirItems(eq(42), any(SolicitudTransferirItemsDto.class), eq("Maitre Ana"))).thenReturn(esperado);

        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        List<ItemTransferenciaDto> items = List.of(new ItemTransferenciaDto(10, 2));
        var res = controlador.transferirItems(42, 55, 2, 4, items, "Se movió", "Maitre Ana");
        assertThat(res).isEqualTo(esperado);
        verify(repo).transferirItems(eq(42), eq(new SolicitudTransferirItemsDto(55, 2, 4, items, "Se movió")), eq("Maitre Ana"));
    }

    @Test
    void mesoneroSinPermisoEsRechazadoSinTocarRepositorio() {
        Usuario mesonero = new Usuario(9, "Luis", "luis@r.com", "x", RolesSistema.MESONERO);
        PoliticaAcceso politica = new PoliticaAcceso(mesonero, () -> true, Set.of(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS));
        PedidosRepositorio repo = mock(PedidosRepositorio.class);
        PedidosControlador controlador = new PedidosControlador(
                new PedidoServicio(repo), mock(PedidoPdfServicio.class), politica, mock(ConsultaPedidosServicio.class));

        assertThatThrownBy(() -> controlador.transferirItems(42, 55, 2, 4, List.of(new ItemTransferenciaDto(10, 1)), "", "Luis"))
                .isInstanceOf(ErrorAplicacionException.class);
        verifyNoInteractions(repo);
    }
}
