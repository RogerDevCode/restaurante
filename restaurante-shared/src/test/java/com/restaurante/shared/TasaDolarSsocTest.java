package com.restaurante.shared;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SSOT de la tasa: {@code configuracion_sistema[tasa_dolar]} manda sobre el espejo
 * legado {@code config.tasa_dolar}; el espejo solo resuelve si el KV falta o es inválido.
 */
class TasaDolarSsocTest {

    @Test
    void kvValidaGanaSobreConfigDistinta() {
        BigDecimal resuelta = CatalogoConfiguracionOperativa.resolverTasaDolar(
                new BigDecimal("947.4000"), new BigDecimal("1014.0000"));
        assertThat(resuelta).isEqualByComparingTo("947.4000");
    }

    @Test
    void kvAusenteOCeroUsaElEspejoConfig() {
        assertThat(CatalogoConfiguracionOperativa.resolverTasaDolar(null, new BigDecimal("1014.0000")))
                .isEqualByComparingTo("1014.0000");
        assertThat(CatalogoConfiguracionOperativa.resolverTasaDolar(BigDecimal.ZERO, new BigDecimal("1014.0000")))
                .isEqualByComparingTo("1014.0000");
    }

    @Test
    void ambasInvalidasResuelvenNull() {
        assertThat(CatalogoConfiguracionOperativa.resolverTasaDolar(null, null)).isNull();
        assertThat(CatalogoConfiguracionOperativa.resolverTasaDolar(new BigDecimal("-5"), BigDecimal.ZERO)).isNull();
    }

    @Test
    void parsearKvExigeNumeroPositivo() {
        assertThat(CatalogoConfiguracionOperativa.parsearTasaDolar(" 947.40 ")).isEqualByComparingTo("947.40");
        assertThat(CatalogoConfiguracionOperativa.parsearTasaDolar("0.0000")).isNull();
        assertThat(CatalogoConfiguracionOperativa.parsearTasaDolar("-3")).isNull();
        assertThat(CatalogoConfiguracionOperativa.parsearTasaDolar("abc")).isNull();
        assertThat(CatalogoConfiguracionOperativa.parsearTasaDolar(null)).isNull();
        assertThat(CatalogoConfiguracionOperativa.parsearTasaDolar("")).isNull();
    }
}
