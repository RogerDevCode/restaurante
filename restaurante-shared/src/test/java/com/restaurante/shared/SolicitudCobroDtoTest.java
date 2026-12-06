package com.restaurante.shared;

import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SolicitudCobroDtoTest {
    private static final PagoCobroDto PAGO = new PagoCobroDto("EFECTIVO_USD", "USD",
            new BigDecimal("10.00"), new BigDecimal("10.00"), BigDecimal.ZERO);

    @Test
    void exigeVersionPositiva() {
        assertThatThrownBy(() -> new SolicitudCobroDto(0, "Cliente", "V-1", List.of(PAGO), null))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void exigeMotivoParaCortesia() {
        PagoCobroDto cortesia = new PagoCobroDto("CORTESIA", "VES", new BigDecimal("10.00"),
                new BigDecimal("10.00"), BigDecimal.ZERO);
        assertThatThrownBy(() -> new SolicitudCobroDto(1, "Cliente", "V-1", List.of(cortesia), null))
                .isInstanceOf(ExcepcionApi.class);
    }
}
