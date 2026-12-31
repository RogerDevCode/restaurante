package Vista;

import Modelo.DetallePedido;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RetiroItemsSupervisorSplitUiTest extends UiTestBase {

    @Test
    void borradorLocalYEdicionSoloComentarioNoSeConsideranRetiroPeroReduccionSi() {
        DetallePedido parrilla = crearDetalle(1, "Parrilla Mixta", 2, "Término medio", "Sin sal", true);
        DetallePedido agua = crearDetalle(2, "Agua Mineral", 2, "", "", false);

        Map<String, Integer> persistidas = PanelAtencionMesasSplit.construirMapaCantidadesPersistidas(
                List.of(parrilla, agua));

        // 1. Misma cantidad + borrador nuevo añadido → NO es retiro
        DetallePedido limonadaNueva = crearDetalle(3, "Limonada", 1, "", "", true);
        assertThat(PanelAtencionMesasSplit.detectarRetirosContraPersistido(
                persistidas, List.of(parrilla, agua, limonadaNueva))).isNull();

        // 2. Solo cambia el comentario sin bajar cantidad → NO es retiro
        DetallePedido parrillaNotaEditada = crearDetalle(1, "Parrilla Mixta", 2, "Término medio", "Poco picante", true);
        assertThat(PanelAtencionMesasSplit.detectarRetirosContraPersistido(
                persistidas, List.of(parrillaNotaEditada, agua))).isNull();

        // 3. Reduce ítem de cocina (2 -> 1) → SÍ es retiro
        DetallePedido parrillaMenos = crearDetalle(1, "Parrilla Mixta", 1, "Término medio", "Sin sal", true);
        assertThat(PanelAtencionMesasSplit.detectarRetirosContraPersistido(
                persistidas, List.of(parrillaMenos, agua)))
                .isNotNull()
                .contains("1x");

        // 4. Quita bebida con enviarCocina = false → SÍ es retiro (cierra bypass enviarCocina=false)
        assertThat(PanelAtencionMesasSplit.detectarRetirosContraPersistido(
                persistidas, List.of(parrilla)))
                .isNotNull()
                .contains("2x");
    }

    private static DetallePedido crearDetalle(int idPlato, String nombre, int cant,
            String variantes, String comentario, boolean enviarCocina) {
        DetallePedido d = new DetallePedido();
        d.setIdPlato(idPlato);
        d.setNombre(nombre);
        d.setCantidad(cant);
        d.setPrecioDecimal(BigDecimal.TEN);
        d.setVariantes(variantes);
        d.setComentario(comentario);
        d.setEnviarCocina(enviarCocina);
        return d;
    }
}
