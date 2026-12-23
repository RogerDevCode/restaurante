package com.restaurante.shared;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModoCobroConfigTest {

    @Test
    void modoCobroPorDefectoEsMultimetodoYValidaLasTresPantallas() {
        assertThat(CatalogoConfiguracionOperativa.esClaveVisible(CatalogoConfiguracionOperativa.MODO_COBRO)).isTrue();
        assertThat(CatalogoConfiguracionOperativa.normalizarModoCobro(null, false))
                .isEqualTo(CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO);
        assertThat(CatalogoConfiguracionOperativa.normalizarModoCobro("", false))
                .isEqualTo(CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO);
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada("modo_cobro", "clasico"))
                .isEqualTo("CLASICO");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada("modo_cobro", "multimetodo"))
                .isEqualTo("MULTIMETODO");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada("modo_cobro", "grilla_directa"))
                .isEqualTo("GRILLA_DIRECTA");

        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada("modo_cobro", "INEXISTENTE"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);
    }
}
