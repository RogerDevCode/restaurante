package com.restaurante.shared;

import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.dto.SolicitudCierreCajaDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

class SolicitudesFinancierasDtoTest {
    @Test
    void exigeMotivoEnAnulacion() {
        assertThatThrownBy(() -> new SolicitudAnularFacturaDto(1," ")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudAnularFacturaDto(0,"motivo válido")).isInstanceOf(ExcepcionApi.class);
        assertThat(new SolicitudAnularFacturaDto(3,"  error de cobro  ").motivo()).isEqualTo("error de cobro");
    }

    @Test
    void rechazaFechaOMontoInvalidosEnArqueo() {
        assertThatThrownBy(() -> new SolicitudCierreCajaDto("TOTAL", LocalDate.now(),
                new BigDecimal("1.001"), BigDecimal.ZERO)).isInstanceOf(ExcepcionApi.class);
    }
}
