package Vista;

import Modelo.Salas;
import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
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

class DialogoCambiarMesaUiTest {

    @Test
    void filtraSoloMesasLibresYCheckboxMarcadoPorDefectoConComandas() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico (Xvfb o DISPLAY)");

        Salas salon = new Salas(1, "Salón Principal", 4);
        Salas terraza = new Salas(2, "Terraza", 2);
        List<Salas> salas = List.of(salon, terraza);

        // Salón: mesa 1 ocupada (origen #42), mesa 2 ocupada (#43), mesas 3 y 4 libres.
        // Terraza: mesas 1 y 2 ambas ocupadas (0 libres).
        Map<Integer, Map<Integer, Integer>> ocupacionPorSala = Map.of(
                1, Map.of(1, 42, 2, 43),
                2, Map.of(1, 44, 2, 45)
        );

        AtomicReference<DialogoCambiarMesa> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            DialogoCambiarMesa dlg = new DialogoCambiarMesa(
                    null,
                    42, 1, "Salón Principal", 1, 3,
                    true,
                    salas,
                    idSala -> ocupacionPorSala.getOrDefault(idSala, Map.of()),
                    (idSalaDest, numMesaDest, motivo) -> new ResultadoCambiarMesaDto(
                            42, 1, "Salón Principal", 1, idSalaDest, "Salón Principal", numMesaDest,
                            4, "Carlos", motivo, true, List.of("COCINA"))
            );
            dlg.cargarMesasSincronoParaTest();
            ref.set(dlg);
        });

        DialogoCambiarMesa dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                assertThat(dlg.getTextoOrigen()).contains("Salón Principal").contains("Mesa 1").contains("#42");
                assertThat(dlg.getMesasLibresMostradas()).containsExactly(3, 4);
                assertThat(dlg.isAvisarCocinaSeleccionado()).isTrue();
                assertThat(dlg.isAvisarCocinaHabilitado()).isTrue();
                assertThat(dlg.isConfirmarHabilitado()).isTrue();

                // Cambiar a Terraza (todas ocupadas -> 0 libres -> Confirmar deshabilitado)
                dlg.seleccionarSalaParaTest(2);
                dlg.cargarMesasSincronoParaTest();
                assertThat(dlg.getMesasLibresMostradas()).isEmpty();
                assertThat(dlg.isConfirmarHabilitado()).isFalse();
                assertThat(dlg.getMensajeEstado()).containsIgnoringCase("No hay mesas libres");
            });
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }

    @Test
    void sinComandasDeshabilitaCheckboxDeAvisoACocina() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico (Xvfb o DISPLAY)");

        Salas salon = new Salas(1, "Salón", 3);
        AtomicReference<DialogoCambiarMesa> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            DialogoCambiarMesa dlg = new DialogoCambiarMesa(
                    null,
                    50, 1, "Salón", 1, 1,
                    false,
                    List.of(salon),
                    idSala -> Map.of(1, 50),
                    (idSalaDest, numMesaDest, motivo) -> new ResultadoCambiarMesaDto(
                            50, 1, "Salón", 1, idSalaDest, "Salón", numMesaDest,
                            2, "", motivo, false, List.of())
            );
            dlg.cargarMesasSincronoParaTest();
            ref.set(dlg);
        });

        DialogoCambiarMesa dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                assertThat(dlg.isAvisarCocinaHabilitado()).isFalse();
                assertThat(dlg.isAvisarCocinaSeleccionado()).isFalse();
                assertThat(dlg.getTooltipAvisarCocina()).containsIgnoringCase("comandas");
            });
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }

    @Test
    void confirmarEjecutaTrasladoFueraDelEdtYDevuelveResultado() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico (Xvfb o DISPLAY)");

        Salas salon = new Salas(1, "Salón", 4);
        AtomicBoolean corrioFueraDelEdt = new AtomicBoolean(false);
        CountDownLatch ejecutado = new CountDownLatch(1);
        AtomicReference<DialogoCambiarMesa> ref = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            DialogoCambiarMesa dlg = new DialogoCambiarMesa(
                    null,
                    42, 1, "Salón", 1, 3,
                    true,
                    List.of(salon),
                    idSala -> Map.of(1, 42),
                    (idSalaDest, numMesaDest, motivo) -> {
                        corrioFueraDelEdt.set(!SwingUtilities.isEventDispatchThread());
                        ejecutado.countDown();
                        return new ResultadoCambiarMesaDto(
                                42, 1, "Salón", 1, idSalaDest, "Salón", numMesaDest,
                                4, "Carlos", motivo, true, List.of("COCINA"));
                    }
            );
            dlg.cargarMesasSincronoParaTest();
            dlg.setMotivoParaTest("Piden ventana");
            ref.set(dlg);
            dlg.dispararConfirmarParaTest();
        });

        assertThat(ejecutado.await(5, TimeUnit.SECONDS)).isTrue();
        DialogoCambiarMesa dlg = ref.get();
        long limite = System.currentTimeMillis() + 5_000L;
        while (dlg.getResultado() == null && System.currentTimeMillis() < limite) {
            Thread.sleep(25);
            SwingUtilities.invokeAndWait(() -> { });
        }

        try {
            assertThat(corrioFueraDelEdt.get()).isTrue();
            assertThat(dlg.getResultado()).isNotNull();
            assertThat(dlg.getResultado().numeroMesaDestino()).isEqualTo(2);
            assertThat(dlg.getResultado().motivo()).isEqualTo("Piden ventana");
            assertThat(dlg.debeAvisarCocina()).isTrue();
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }

    @Test
    void muestraAvisoPreventivoCuandoCuentaTieneMesasAnexas() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico");

        Salas salon = new Salas(1, "Salón", 5);
        AtomicReference<DialogoCambiarMesa> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            DialogoCambiarMesa dlg = new DialogoCambiarMesa(
                    null,
                    42, 1, "Salón", 2, 3,
                    true,
                    List.of(salon),
                    idSala -> Map.of(2, 42, 5, 42),
                    (idSalaDest, numMesaDest, motivo) -> new ResultadoCambiarMesaDto(
                            42, 1, "Salón", 2, idSalaDest, "Salón", numMesaDest,
                            4, "Carlos", motivo, true, List.of("COCINA")),
                    List.of("P-5", "P-6")
            );
            dlg.cargarMesasSincronoParaTest();
            ref.set(dlg);
        });

        DialogoCambiarMesa dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                assertThat(dlg.getTextoAvisoAnexas()).contains("P-5").contains("P-6").containsIgnoringCase("libres");
            });
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }
}
