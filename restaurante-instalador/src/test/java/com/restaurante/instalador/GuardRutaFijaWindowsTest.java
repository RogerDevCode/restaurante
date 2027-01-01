package com.restaurante.instalador;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuardRutaFijaWindowsTest {

    @Test
    void permiteCarpetaFijaEnWindowsIgnorandoMayusculasYBarraFinal() {
        assertThat(GuardRutaFijaWindows.esRutaPermitida(
                "Windows 11", "C:\\Restaurant-CAPIP_Sistemas", false)).isTrue();
        assertThat(GuardRutaFijaWindows.esRutaPermitida(
                "Windows 10", "c:/restaurant-capip_sistemas/", false)).isTrue();
    }

    @Test
    void bloqueaEjecucionEnOtraCarpetaEnWindows() {
        assertThat(GuardRutaFijaWindows.esRutaPermitida(
                "Windows 11", "C:\\Users\\Admin\\Desktop\\Restaurante", false)).isFalse();
        assertThat(GuardRutaFijaWindows.esRutaPermitida(
                "Windows 10", "C:\\Restaurante", false)).isFalse();
    }

    @Test
    void permiteLinuxOModoDev() {
        assertThat(GuardRutaFijaWindows.esRutaPermitida(
                "Linux", "/home/dev/Restaurante", false)).isTrue();
        assertThat(GuardRutaFijaWindows.esRutaPermitida(
                "Windows 11", "D:\\Pruebas\\Restaurante", true)).isTrue();
    }
}
