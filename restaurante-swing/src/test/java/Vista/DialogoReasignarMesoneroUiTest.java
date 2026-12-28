package Vista;

import Modelo.Mesonero;
import com.restaurante.shared.dto.ResultadoReasignarMesoneroDto;
import java.awt.GraphicsEnvironment;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DialogoReasignarMesoneroUiTest {

    @Test
    void excluyeMesoneroActualYEjecutaReasignacionFueraDelEdt() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico");

        Mesonero carlos = new Mesonero();
        carlos.setId(2);
        carlos.setNombreCompleto("Carlos Pérez");
        carlos.setActivo(true);

        Mesonero maria = new Mesonero();
        maria.setId(7);
        maria.setNombreCompleto("María López");
        maria.setActivo(true);

        AtomicBoolean fueraEdt = new AtomicBoolean(false);
        CountDownLatch ejecutado = new CountDownLatch(1);
        AtomicReference<DialogoReasignarMesonero> ref = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            DialogoReasignarMesonero dlg = new DialogoReasignarMesonero(
                    null,
                    42, "Salón", 3,
                    2, "Carlos Pérez",
                    List.of(carlos, maria),
                    (idMesNuevo, motivo) -> {
                        fueraEdt.set(!SwingUtilities.isEventDispatchThread());
                        ejecutado.countDown();
                        return new ResultadoReasignarMesoneroDto(
                                42, 1, "Salón", 3, 2, "Carlos Pérez", idMesNuevo, "María López", 4, motivo);
                    }
            );
            ref.set(dlg);
        });

        DialogoReasignarMesonero dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                assertThat(dlg.getIdsMesonerosMostrados()).containsExactly(7);
                assertThat(dlg.isConfirmarHabilitado()).isTrue();
                dlg.setMotivoParaTest("Cambio de turno");
                dlg.dispararConfirmarParaTest();
            });

            assertThat(ejecutado.await(5, TimeUnit.SECONDS)).isTrue();
            long limite = System.currentTimeMillis() + 5_000L;
            while (dlg.getResultado() == null && System.currentTimeMillis() < limite) {
                Thread.sleep(25);
                SwingUtilities.invokeAndWait(() -> { });
            }
            assertThat(fueraEdt.get()).isTrue();
            assertThat(dlg.getResultado()).isNotNull();
            assertThat(dlg.getResultado().idMesoneroNuevo()).isEqualTo(7);
            assertThat(dlg.getResultado().motivo()).isEqualTo("Cambio de turno");
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }
}
