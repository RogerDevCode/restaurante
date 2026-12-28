package Vista;

import Modelo.DetallePedido;
import Modelo.Salas;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.ResultadoDividirCuentaDto;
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

class DialogoDividirCuentaUiTest {

    @Test
    void impideSepararElCienPorCientoYPermiteCuentaIndependienteOMesaLibre() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico");

        DetallePedido det1 = new DetallePedido();
        det1.setId(101);
        det1.setNombre("Pabellón Criollo");
        det1.setCantidad(2);
        det1.setPrecioDecimal(new BigDecimal("14.00"));

        DetallePedido det2 = new DetallePedido();
        det2.setId(102);
        det2.setNombre("Jugo de Parchita");
        det2.setCantidad(1);
        det2.setPrecioDecimal(new BigDecimal("3.50"));

        Salas salon = new Salas(1, "Salón", 4);
        CountDownLatch ejecutado = new CountDownLatch(1);
        AtomicReference<List<ItemTransferenciaDto>> itemsCapturados = new AtomicReference<>();
        AtomicReference<DialogoDividirCuenta> ref = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            DialogoDividirCuenta dlg = new DialogoDividirCuenta(
                    null,
                    42, 1, "Salón", 1,
                    List.of(det1, det2),
                    List.of(salon),
                    idSala -> Map.of(1, 42),
                    (items, idSalaDest, numMesaDest, motivo) -> {
                        itemsCapturados.set(items);
                        ejecutado.countDown();
                        return new ResultadoDividirCuentaDto(
                                42, 1, "Salón", 1, 3, new BigDecimal("17.50"),
                                88, idSalaDest == null ? "RAPIDO" : "MESA",
                                idSalaDest, idSalaDest == null ? "" : "Salón", numMesaDest,
                                new BigDecimal("14.00"), new BigDecimal("560.00"),
                                List.of(new ItemTransferidoResumenDto("Pabellón Criollo", 1, "", "")),
                                motivo);
                    }
            );
            ref.set(dlg);
        });

        DialogoDividirCuenta dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                // Por defecto: cuenta independiente lista para cobrar, abrir cobro marcado, confirmar deshabilitado sin ítems
                assertThat(dlg.isConfirmarHabilitado()).isFalse();
                assertThat(dlg.debeAbrirCobroInmediato()).isTrue();

                // Si intenta marcar TODAS las unidades (2 + 1 = 3/3) -> Confirmar sigue deshabilitado con aviso
                dlg.seleccionarItemParaTest(0, true, 2);
                dlg.seleccionarItemParaTest(1, true, 1);
                assertThat(dlg.isConfirmarHabilitado()).isFalse();
                assertThat(dlg.getMensajeEstado()).containsIgnoringCase("al menos un ítem");

                // Dejar 1 unidad de det1 y desmarcar det2 -> válido!
                dlg.seleccionarItemParaTest(0, true, 1);
                dlg.seleccionarItemParaTest(1, false, 1);
                assertThat(dlg.isConfirmarHabilitado()).isTrue();
                dlg.dispararConfirmarParaTest();
            });

            assertThat(ejecutado.await(5, TimeUnit.SECONDS)).isTrue();
            long limite = System.currentTimeMillis() + 5_000L;
            while (dlg.getResultado() == null && System.currentTimeMillis() < limite) {
                Thread.sleep(25);
                SwingUtilities.invokeAndWait(() -> { });
            }
            assertThat(itemsCapturados.get()).containsExactly(new ItemTransferenciaDto(101, 1));
            assertThat(dlg.getResultado()).isNotNull();
            assertThat(dlg.getResultado().idPedidoNuevo()).isEqualTo(88);
            assertThat(dlg.getResultado().tipoPedidoNuevo()).isEqualTo("RAPIDO");
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }
}
