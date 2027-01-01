package restaurante;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuardRutaFijaMonolitoTest {

    @Test
    void permiteCarpetaFijaEnWindowsYBloqueaOtrasRutas() {
        assertThat(Restaurante.esRutaEjecucionValida(
                "Windows 11", "C:\\Restaurant-CAPIP_Sistemas", false)).isTrue();
        assertThat(Restaurante.esRutaEjecucionValida(
                "Windows 10", "c:/restaurant-capip_sistemas/", false)).isTrue();
        assertThat(Restaurante.esRutaEjecucionValida(
                "Windows 11", "C:\\Users\\Admin\\Desktop\\Restaurante", false)).isFalse();
        assertThat(Restaurante.esRutaEjecucionValida(
                "Linux", "/home/dev/Restaurante", false)).isTrue();
        assertThat(Restaurante.esRutaEjecucionValida(
                "Windows 11", "D:\\Pruebas\\Restaurante", true)).isTrue();
    }
}
