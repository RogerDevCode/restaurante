package Servicio;

import com.restaurante.shared.dto.ResultadoUnirMesasDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServicioComandaCocinaAvisoFusionMesasTest {

    @Test
    void formateaTicketCortoDeFusionConOrigenDestinoItemsYMotivo() {
        var res = new ResultadoUnirMesasDto(
                42, 1, "Barra", 2, 55, 2, "Salón", 5,
                5, 3, new BigDecimal("48.50"), new BigDecimal("1940.00"),
                "Carlos", "Grupo se juntó", true, List.of("COCINA", "BARRA"));
        String texto = ServicioComandaCocina.formatearAvisoFusionMesas(
                res, "COCINA", "Maitre Ana", LocalDateTime.of(2026, 12, 28, 14, 0, 0));

        assertThat(texto).contains("*** FUSIÓN DE MESAS ***")
                .contains("DESTINO: COCINA")
                .contains("ABSORBIDA: Barra - Mesa 2 (Pedido #42)")
                .contains("SE UNE A:  Salón - Mesa 5 (Pedido #55)")
                .contains("Ítems sumados: 3")
                .contains("Mesonero: Carlos")
                .contains("Por: Maitre Ana")
                .contains("Motivo: Grupo se juntó");
    }

    @Test
    void despachaDestinosAfectadosYOmiteSiNoHayComandas() throws Exception {
        var sinComandas = new ResultadoUnirMesasDto(
                42, 1, "Barra", 2, 55, 2, "Salón", 5,
                5, 1, BigDecimal.TEN, BigDecimal.TEN, "", "", false, List.of("COCINA"));
        assertThat(ServicioComandaCocina.resolverDestinosAvisoFusionMesas(sinComandas)).isEmpty();

        var conComandas = new ResultadoUnirMesasDto(
                42, 1, "Barra", 2, 55, 2, "Salón", 5,
                5, 3, BigDecimal.TEN, BigDecimal.TEN, "Carlos", "", true, List.of("COCINA", "BARRA"));
        List<String> recibidos = new ArrayList<>();
        CountDownLatch latch = new CountDownLatch(2);
        ServicioComandaCocina.imprimirAvisoFusionMesasAsync(conComandas, "Maitre Ana", (dest, txt) -> {
            recibidos.add(dest);
            latch.countDown();
        }, err -> { });
        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(recibidos).containsExactly("COCINA", "BARRA");
    }
}
