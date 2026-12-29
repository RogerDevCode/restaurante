package Vista;

import Modelo.PedidosRepositorio;
import Modelo.Salas;
import com.restaurante.shared.dto.ResultadoUnirMesasDto;
import java.awt.GraphicsEnvironment;
import java.math.BigDecimal;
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

class DialogoUnirMesasUiTest {

    @Test
    void filtraSoloOtrasMesasOcupadasYCheckboxMarcadoPorDefecto() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico");

        Salas salon = new Salas(1, "Salón", 4);
        Salas barra = new Salas(2, "Barra", 3);
        Map<Integer, Map<Integer, PedidosRepositorio.InfoMesaResumen>> ocupacion = Map.of(
                1, Map.of(
                        1, new PedidosRepositorio.InfoMesaResumen(1, 42, "Carlos", new BigDecimal("20.00"), new BigDecimal("800.00"), ""),
                        3, new PedidosRepositorio.InfoMesaResumen(3, 55, "Ana", new BigDecimal("35.00"), new BigDecimal("1400.00"), "")
                ),
                2, Map.of()
        );

        AtomicReference<DialogoUnirMesas> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            DialogoUnirMesas dlg = new DialogoUnirMesas(
                    null,
                    42, 1, "Salón", 1,
                    true,
                    List.of(salon, barra),
                    idSala -> ocupacion.getOrDefault(idSala, Map.of()),
                    (idPedidoDest, motivo) -> new ResultadoUnirMesasDto(
                            42, 1, "Salón", 1, idPedidoDest, 1, "Salón", 3,
                            4, 2, new BigDecimal("55.00"), new BigDecimal("2200.00"),
                            "Ana", motivo, true, List.of("COCINA"))
            );
            dlg.cargarMesasOcupadasSincronoParaTest();
            ref.set(dlg);
        });

        DialogoUnirMesas dlg = ref.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                assertThat(dlg.getTextoOrigen()).contains("Salón").contains("Mesa 1").contains("#42");
                // Solo Mesa 3 (Pedido #55), excluye la propia Mesa 1 (#42)
                assertThat(dlg.getIdsPedidosDestinoMostrados()).containsExactly(55);
                assertThat(dlg.isMantenerMesaOrigenOcupada()).isTrue();
                assertThat(dlg.getTextoOrigen()).containsIgnoringCase("ocupada hasta cobrar");
                dlg.setMantenerMesaOrigenOcupadaParaTest(false);
                assertThat(dlg.isMantenerMesaOrigenOcupada()).isFalse();
                assertThat(dlg.getTextoOrigen()).containsIgnoringCase("quedará libre");
                dlg.setMantenerMesaOrigenOcupadaParaTest(true);
                assertThat(dlg.isAvisarCocinaSeleccionado()).isTrue();
                assertThat(dlg.isConfirmarHabilitado()).isTrue();

                // Cambiar a Barra (sin mesas ocupadas -> Confirmar deshabilitado)
                dlg.seleccionarSalaParaTest(2);
                dlg.cargarMesasOcupadasSincronoParaTest();
                assertThat(dlg.getIdsPedidosDestinoMostrados()).isEmpty();
                assertThat(dlg.isConfirmarHabilitado()).isFalse();
                assertThat(dlg.getMensajeEstado()).containsIgnoringCase("No hay otras mesas ocupadas");
            });
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }

    @Test
    void confirmarEjecutaFusionFueraDelEdtYDevuelveResultado() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requiere entorno gráfico");

        Salas salon = new Salas(1, "Salón", 4);
        AtomicBoolean fueraEdt = new AtomicBoolean(false);
        CountDownLatch ejecutado = new CountDownLatch(1);
        AtomicReference<DialogoUnirMesas> ref = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            DialogoUnirMesas dlg = new DialogoUnirMesas(
                    null,
                    42, 1, "Salón", 1,
                    true,
                    List.of(salon),
                    idSala -> Map.of(
                            1, new PedidosRepositorio.InfoMesaResumen(1, 42, "Carlos", new BigDecimal("20.00"), new BigDecimal("800.00"), ""),
                            3, new PedidosRepositorio.InfoMesaResumen(3, 55, "Ana", new BigDecimal("35.00"), new BigDecimal("1400.00"), "")
                    ),
                    (idPedidoDest, motivo) -> {
                        fueraEdt.set(!SwingUtilities.isEventDispatchThread());
                        ejecutado.countDown();
                        return new ResultadoUnirMesasDto(
                                42, 1, "Salón", 1, idPedidoDest, 1, "Salón", 3,
                                4, 2, new BigDecimal("55.00"), new BigDecimal("2200.00"),
                                "Ana", motivo, true, List.of("COCINA"));
                    }
            );
            dlg.cargarMesasOcupadasSincronoParaTest();
            dlg.setMotivoParaTest("Mismo grupo");
            ref.set(dlg);
            dlg.dispararConfirmarParaTest();
        });

        assertThat(ejecutado.await(5, TimeUnit.SECONDS)).isTrue();
        DialogoUnirMesas dlg = ref.get();
        long limite = System.currentTimeMillis() + 5_000L;
        while (dlg.getResultado() == null && System.currentTimeMillis() < limite) {
            Thread.sleep(25);
            SwingUtilities.invokeAndWait(() -> { });
        }

        try {
            assertThat(fueraEdt.get()).isTrue();
            assertThat(dlg.getResultado()).isNotNull();
            assertThat(dlg.getResultado().idPedidoDestino()).isEqualTo(55);
            assertThat(dlg.getResultado().motivo()).isEqualTo("Mismo grupo");
            assertThat(dlg.debeAvisarCocina()).isTrue();
        } finally {
            SwingUtilities.invokeAndWait(dlg::dispose);
        }
    }
}
