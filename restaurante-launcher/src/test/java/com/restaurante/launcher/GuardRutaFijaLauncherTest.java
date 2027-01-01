package com.restaurante.launcher;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GuardRutaFijaLauncherTest {

    @Test
    void permiteCarpetaFijaEnWindowsYBloqueaOtrasRutas() {
        assertThat(RestauranteLauncherMain.esRutaEjecucionValida(
                "Windows 11", "C:\\Restaurant-CAPIP_Sistemas", false)).isTrue();
        assertThat(RestauranteLauncherMain.esRutaEjecucionValida(
                "Windows 10", "c:/restaurant-capip_sistemas/", false)).isTrue();
        assertThat(RestauranteLauncherMain.esRutaEjecucionValida(
                "Windows 11", "C:\\Users\\Admin\\Downloads\\Restaurante", false)).isFalse();
        assertThat(RestauranteLauncherMain.esRutaEjecucionValida(
                "Linux", "/home/dev/Restaurante", false)).isTrue();
        assertThat(RestauranteLauncherMain.esRutaEjecucionValida(
                "Windows 11", "D:\\Dev\\Restaurante", true)).isTrue();
    }
}
