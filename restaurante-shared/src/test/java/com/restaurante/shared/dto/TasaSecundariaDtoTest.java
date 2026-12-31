package com.restaurante.shared.dto;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TasaSecundariaDtoTest {

    @Test
    void clavesSwitchTasa2PermanecenOcultasFueraDeClavesOperativasPermitidas() {
        assertThat(CatalogoConfiguracionOperativa.CLAVES_OPERATIVAS_PERMITIDAS)
                .doesNotContain(
                        CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA,
                        CatalogoConfiguracionOperativa.TASA_DOLAR_PRINCIPAL_RESPALDO,
                        CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO,
                        CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA);
    }

    @Test
    void validarEstadoSwitchYCompatibilidadDto() {
        TasaSecundariaDto estadoT2 = TasaSecundariaDto.estado(
                new BigDecimal("62.5"), new BigDecimal("50"), new BigDecimal("62.5"),
                true, "2026-12-31", 4);
        assertThat(estadoT2.configurada()).isTrue();
        assertThat(estadoT2.tasa()).isEqualByComparingTo("62.5000");
        assertThat(estadoT2.tasaPrincipal()).isEqualByComparingTo("50.0000");
        assertThat(estadoT2.tasaVigente()).isEqualByComparingTo("62.5000");
        assertThat(estadoT2.tasaSecundariaActiva()).isTrue();
        assertThat(estadoT2.fechaActivacionT2()).isEqualTo("2026-12-31");
        assertThat(estadoT2.pedidosRecalculados()).isEqualTo(4);

        assertThatThrownBy(() -> new TasaSecundariaDto(null, false, new BigDecimal("50"), new BigDecimal("50"), true, "2026-12-31", 0))
                .isInstanceOf(ExcepcionApi.class)
                .hasMessageContaining("Tasa 2");

        EstadoTasaCambioDto compat = new EstadoTasaCambioDto(new BigDecimal("50.0000"), Instant.now(), false, 2);
        assertThat(compat.tasaSecundariaActiva()).isFalse();
        EstadoTasaCambioDto conT2 = new EstadoTasaCambioDto(new BigDecimal("62.5000"), Instant.now(), false, 2, true);
        assertThat(conT2.tasaSecundariaActiva()).isTrue();
    }

    @Test
    void vigenciaFechaTasaSecundariaSoloCoincideConHoy() {
        LocalDate hoy = LocalDate.of(2026, 12, 31);
        assertThat(CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente("2026-12-31", hoy)).isTrue();
        assertThat(CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente("2026-12-30", hoy)).isFalse();
        assertThat(CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente("2027-01-01", hoy)).isFalse();
        assertThat(CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente("", hoy)).isFalse();
        assertThat(CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente("no-es-fecha", hoy)).isFalse();
    }
}
