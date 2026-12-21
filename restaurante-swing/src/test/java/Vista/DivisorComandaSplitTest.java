package Vista;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Divisor adaptativo del Split: la comanda (tabla del pedido) y el catalogo
 * deben repartir la altura sin colapsar ninguno de los dos.
 */
class DivisorComandaSplitTest {

    @Test
    void conEspacioSuficienteLaComandaConservaSuAlturaMinima() {
        int fila = 28;
        int divisor = PanelAtencionMesasSplit.calcularDivisorComanda(480, fila);
        assertThat(480 - divisor)
                .as("altura restante para la comanda")
                .isGreaterThanOrEqualTo(PanelAtencionMesasSplit.alturaMinimaComanda(fila));
        assertThat(divisor)
                .as("el catalogo no queda por debajo de su minimo")
                .isGreaterThanOrEqualTo(3 * fila);
    }

    @Test
    void nuncaSuperaElDivisorPorDefecto() {
        assertThat(PanelAtencionMesasSplit.calcularDivisorComanda(2000, 28)).isEqualTo(180);
    }

    @Test
    void reparteEquilibradoCuandoNoAlcanzaParaAmbos() {
        // ~320 px es el alto real del area catalogo+comanda a 1366x711.
        int divisor = PanelAtencionMesasSplit.calcularDivisorComanda(320, 28);
        assertThat(divisor).isEqualTo(144); // 45% del alto
        assertThat(320 - divisor).as("la comanda recibe mas que el catalogo").isGreaterThan(divisor);
    }

    @Test
    void mantieneUnPisoEnVentanasAjustadas() {
        assertThat(PanelAtencionMesasSplit.calcularDivisorComanda(200, 28)).isEqualTo(90);
        assertThat(PanelAtencionMesasSplit.calcularDivisorComanda(0, 28)).isEqualTo(180);
    }

    @Test
    void alturaMinimaCubreSeisFilasMasCabeceraYBarra() {
        assertThat(PanelAtencionMesasSplit.alturaMinimaComanda(28)).isEqualTo(6 * 28 + 72);
    }
}
