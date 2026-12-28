package Vista;

import Modelo.DetallePedido;
import Modelo.PedidosRepositorio;
import Modelo.Salas;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.ResultadoTransferirItemsDto;
import java.awt.GraphicsEnvironment;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DialogoTransferirItemsUiTest {

    @Test
    void exigeAlMenosUnItemSeleccionadoYPermiteCantidadParcialFueraDelEdt() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico");

        DetallePedido det1 = new DetallePedido();
        det1.setId(101);
        det1.setNombre("Jugo de Parchita");
        det1.setCantidad(3);
        det1.setPrecioDecimal(new BigDecimal("3.50"));

        DetallePedido det2 = new DetallePedido();
        det2.setId(102);
        det2.setNombre("Pabellón Criollo");
        det2.setCantidad(1);
        det2.setPrecioDecimal(new BigDecimal("14.00"));

        Salas salon = new Salas(1, "Salón", 4);
        CountDownLatch ejecutado = new CountDownLatch(1);
        AtomicReference<List<ItemTransferenciaDto>> enviados = new AtomicReference<>();
        AtomicReference<DialogoTransferirItems> ref = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            DialogoTransferirItems dlg = new DialogoTransferirItems(
                    null,
                    42, 1, "Salón", 1,
                    List.of(det1, det2),
                    true,
                    List.of(salon),
                    idSala -> Map.of(
                            1, new PedidosRepositorio.InfoMesaResumen(1, 42, "Carlos", new BigDecimal("24.50"), new BigDecimal("980.00"), ""),
                            3, new PedidosRepositorio.InfoMesaResumen(3, 55, "Ana", new BigDecimal("15.00"), new BigDecimal("600.00"), "")
                    ),
                    (idPedDest, items, motivo) -> {
                        enviados.set(items);
                        ejecutado.countDown();
                        return new ResultadoTransferirItemsDto(
                                42, 1, "Salón", 1, false, 3, new BigDecimal("17.50"),
                                idPedDest, 1, "Salón", 3, 4, new BigDecimal("22.00"), new BigDecimal("880.00"),
                                List.of(new ItemTransferidoResumenDto("Jugo de Parchita", 2, "", "")),
                                "Ana", motivo, true, List.of("BARRA"));
                    }
            );
            dlg.cargarMesasOcupadasSincronoParaTest();
            ref.set(dlg);
        });

        DialogoTransferirItems dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                // Sin ítems marcados -> Confirmar deshabilitado
                assertThat(dlg.isConfirmarHabilitado()).isFalse();
                assertThat(dlg.isAvisarCocinaSeleccionado()).isTrue();

                // Marcar fila 0 (Jugo, cant=3) con cantidad parcial = 2
                dlg.seleccionarItemParaTest(0, true, 2);
                assertThat(dlg.isConfirmarHabilitado()).isTrue();
                dlg.dispararConfirmarParaTest();
            });

            assertThat(ejecutado.await(5, TimeUnit.SECONDS)).isTrue();
            long limite = System.currentTimeMillis() + 5_000L;
            while (dlg.getResultado() == null && System.currentTimeMillis() < limite) {
                Thread.sleep(25);
                SwingUtilities.invokeAndWait(() -> { });
            }
            assertThat(enviados.get()).containsExactly(new ItemTransferenciaDto(101, 2));
            assertThat(dlg.getResultado()).isNotNull();
            assertThat(dlg.getResultado().idPedidoDestino()).isEqualTo(55);
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }
}
