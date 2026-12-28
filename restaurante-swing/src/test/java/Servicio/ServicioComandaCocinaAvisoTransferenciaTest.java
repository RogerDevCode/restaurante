package Servicio;

import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.ResultadoTransferirItemsDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServicioComandaCocinaAvisoTransferenciaTest {

    @Test
    void formateaTicketCortoConListaDeItemsTransferidosYDestinos() throws Exception {
        var res = new ResultadoTransferirItemsDto(
                42, 1, "Salón", 1, false, 3, new BigDecimal("18.00"),
                55, 2, "Terraza", 4, 5, new BigDecimal("42.00"), new BigDecimal("1680.00"),
                List.of(
                        new ItemTransferidoResumenDto("Pabellón Criollo", 1, "Sin plátano", ""),
                        new ItemTransferidoResumenDto("Jugo de Parchita", 2, "", "sin azúcar")
                ),
                "Carlos", "Se movió de mesa", true, List.of("COCINA", "BARRA"));

        String texto = ServicioComandaCocina.formatearAvisoTransferenciaItems(
                res, "COCINA", "Maitre Ana", LocalDateTime.of(2026, 12, 28, 15, 0, 0));

        assertThat(texto).contains("*** TRANSFERENCIA DE ÍTEMS ***")
                .contains("DE: Salón - Mesa 1 (Pedido #42)")
                .contains("A:  Terraza - Mesa 4 (Pedido #55)")
                .contains("1x Pabellón Criollo")
                .contains("2x Jugo de Parchita")
                .contains("Por: Maitre Ana")
                .contains("Motivo: Se movió de mesa");

        List<String> despachados = new ArrayList<>();
        CountDownLatch latch = new CountDownLatch(2);
        ServicioComandaCocina.imprimirAvisoTransferenciaItemsAsync(res, "Maitre Ana", (d, t) -> {
            despachados.add(d);
            latch.countDown();
        }, err -> { });
        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(despachados).containsExactly("COCINA", "BARRA");
    }
}
