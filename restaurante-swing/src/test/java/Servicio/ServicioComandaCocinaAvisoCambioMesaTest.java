package Servicio;

import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServicioComandaCocinaAvisoCambioMesaTest {

    @Test
    void formateaTicketCortoConOrigenDestinoMesoneroOperadorYMotivo() {
        var res = new ResultadoCambiarMesaDto(
                42, 1, "Salón Principal", 3, 2, "Terraza", 7, 4,
                "Carlos", "Prefieren sombra", true, List.of("COCINA", "BARRA"));
        String texto = ServicioComandaCocina.formatearAvisoCambioMesa(
                res, "COCINA", "Maitre Ana", LocalDateTime.of(2026, 12, 28, 13, 15, 0));

        assertThat(texto).contains("*** CAMBIO DE MESA ***")
                .contains("DESTINO: COCINA")
                .contains("DE: Salón Principal - Mesa 3")
                .contains("A:  Terraza - Mesa 7")
                .contains("Pedido #42")
                .contains("Mesonero: Carlos")
                .contains("Por: Maitre Ana")
                .contains("28/12/2026 13:15:00")
                .contains("Motivo: Prefieren sombra");
    }

    @Test
    void omiteLineaDeMotivoCuandoEstaVacio() {
        var res = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 1, 1, "Salón", 5, 2,
                "", "", true, List.of("COCINA"));
        String texto = ServicioComandaCocina.formatearAvisoCambioMesa(
                res, "COCINA", "Admin", LocalDateTime.of(2026, 12, 28, 13, 15, 0));

        assertThat(texto).doesNotContain("Motivo:");
    }

    @Test
    void resuelveDestinosAfectadosYNoImprimeSiNoHayComandasEnviadas() {
        var sinComandas = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 1, 1, "Salón", 5, 2, "", "", false, List.of("COCINA"));
        assertThat(ServicioComandaCocina.resolverDestinosAvisoCambioMesa(sinComandas)).isEmpty();

        var mixto = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 1, 2, "Terraza", 5, 2, "", "", true, List.of("COCINA", "BARRA"));
        assertThat(ServicioComandaCocina.resolverDestinosAvisoCambioMesa(mixto))
                .containsExactly("COCINA", "BARRA");

        var legadoSinLista = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 1, 2, "Terraza", 5, 2, "", "", true, List.of());
        assertThat(ServicioComandaCocina.resolverDestinosAvisoCambioMesa(legadoSinLista))
                .containsExactly("COCINA");
    }

    @Test
    void despachaCadaDestinoYReportaErrorSinLanzarExcepcion() throws Exception {
        var res = new ResultadoCambiarMesaDto(
                42, 1, "Salón", 3, 2, "Terraza", 7, 4, "Carlos", "", true, List.of("COCINA", "BARRA"));
        List<String> destinosRecibidos = new ArrayList<>();
        CountDownLatch latch = new CountDownLatch(2);

        ServicioComandaCocina.imprimirAvisoCambioMesaAsync(res, "Maitre Ana", (destino, texto) -> {
            destinosRecibidos.add(destino);
            latch.countDown();
        }, err -> { });

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(destinosRecibidos).containsExactly("COCINA", "BARRA");

        CountDownLatch errorLatch = new CountDownLatch(1);
        AtomicReference<String> errorMsg = new AtomicReference<>();
        ServicioComandaCocina.imprimirAvisoCambioMesaAsync(res, "Maitre Ana", (destino, texto) -> {
            throw new IllegalStateException("Impresora sin papel");
        }, err -> {
            errorMsg.set(err);
            errorLatch.countDown();
        });

        assertThat(errorLatch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(errorMsg.get()).contains("Impresora sin papel");
    }
}
