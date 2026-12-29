package Vista;

import Modelo.Salas;
import com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto;
import java.awt.GraphicsEnvironment;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DialogoAnexarMesaLibreUiTest {

    @Test
    void filtraSoloMesasLibresYAnexaFueraDelEdt() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico");

        Salas salon = new Salas(1, "Salón Principal", 4);
        Salas terraza = new Salas(2, "Terraza", 2);
        Map<Integer, Map<Integer, Integer>> ocupacion = Map.of(
                1, Map.of(1, 42, 2, 43),
                2, Map.of(1, 44, 2, 45)
        );
        AtomicBoolean fueraEdt = new AtomicBoolean(false);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<DialogoAnexarMesaLibre> ref = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            DialogoAnexarMesaLibre dlg = new DialogoAnexarMesaLibre(
                    null,
                    42, 1, "Salón Principal", 1,
                    List.of(salon, terraza),
                    idSala -> ocupacion.getOrDefault(idSala, Map.of()),
                    (idSalaSec, numMesaSec, motivo) -> {
                        fueraEdt.set(!SwingUtilities.isEventDispatchThread());
                        latch.countDown();
                        return new ResultadoAnexarMesaLibreDto(42, 1, 1, idSalaSec, numMesaSec, "P-" + numMesaSec, false);
                    }
            );
            dlg.cargarMesasSincronoParaTest();
            ref.set(dlg);
        });

        DialogoAnexarMesaLibre dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                assertThat(dlg.getMesasLibresMostradas()).containsExactly(3, 4);
                assertThat(dlg.isConfirmarHabilitado()).isTrue();
                dlg.seleccionarSalaParaTest(2);
                dlg.cargarMesasSincronoParaTest();
                assertThat(dlg.getMesasLibresMostradas()).isEmpty();
                assertThat(dlg.isConfirmarHabilitado()).isFalse();

                dlg.seleccionarSalaParaTest(1);
                dlg.cargarMesasSincronoParaTest();
                dlg.setMotivoParaTest("Grupo de 10 personas");
                dlg.dispararConfirmarParaTest();
            });
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
            long lim = System.currentTimeMillis() + 5_000L;
            while (dlg.getResultado() == null && System.currentTimeMillis() < lim) {
                Thread.sleep(20);
                SwingUtilities.invokeAndWait(() -> {});
            }
            assertThat(fueraEdt.get()).isTrue();
            assertThat(dlg.getResultado()).isNotNull();
            assertThat(dlg.getResultado().numMesaSecundaria()).isEqualTo(3);
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }
}
