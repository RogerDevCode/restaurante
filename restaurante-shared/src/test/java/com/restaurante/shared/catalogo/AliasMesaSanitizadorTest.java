package com.restaurante.shared.catalogo;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AliasMesaSanitizadorTest {

    @Test
    void aceptaAliasCortosValidosYNormalizaEspacios() {
        assertThat(AliasMesaSanitizador.validarYNormalizar("  Cumpleaños Ana (VIP)  "))
                .isEqualTo("Cumpleaños Ana (VIP)");
        assertThat(AliasMesaSanitizador.validarYNormalizar("Grupo Oficina #3 - A/B"))
                .isEqualTo("Grupo Oficina #3 - A/B");
        assertThat(AliasMesaSanitizador.validarYNormalizar("   ")).isEmpty();
        assertThat(AliasMesaSanitizador.validarYNormalizar(null)).isEmpty();
    }

    @Test
    void rechazaEscPosXssHtmlYSobrelongitud() {
        // Payload de apertura de gaveta ESC/POS: ESC p 0 25 250
        assertThatThrownBy(() -> AliasMesaSanitizador.validarYNormalizar("VIP\u001b\u0070\u0000\u0019\u00fa"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> AliasMesaSanitizador.validarYNormalizar("Linea1\nLinea2"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> AliasMesaSanitizador.validarYNormalizar("<img src=x onerror=alert(1)>"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> AliasMesaSanitizador.validarYNormalizar("<html><b>Hacked</b>"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> AliasMesaSanitizador.validarYNormalizar("A".repeat(41)))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void transliteraEscPosSinBytesDeControlNiAcentos() {
        String limpio = AliasMesaSanitizador.transliterarEscPos("Cumpleaños Niño (José)");
        assertThat(limpio).isEqualTo("Cumpleanos Nino (Jose)");

        // Defensa en profundidad aunque entren bytes crudos
        String defensivo = AliasMesaSanitizador.transliterarEscPos("OK\u001b\u0070\u0000\n\rTest");
        for (int i = 0; i < defensivo.length(); i++) {
            char c = defensivo.charAt(i);
            assertThat((int) c).isBetween(0x20, 0x7E);
        }
        assertThat(defensivo).doesNotContain("\u001b").doesNotContain("\u0000");
    }
}
