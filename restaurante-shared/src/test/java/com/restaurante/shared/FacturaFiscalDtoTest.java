package com.restaurante.shared;

import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

class FacturaFiscalDtoTest {
    @Test
    void exigeConciliacionDeTotalFiscal() {
        PagoCobroDto pago = new PagoCobroDto("EFECTIVO_BS", "VES", new BigDecimal("100.00"),
                new BigDecimal("100.00"), BigDecimal.ZERO);
        assertThatThrownBy(() -> new FacturaFiscalDto("F-1", "C-1", "2026-12-03T12:00:00", "Cliente", "V-1",
                new BigDecimal("80.00"), new BigDecimal("10.00"), new BigDecimal("100.00"),
                new BigDecimal("100.0000"), BigDecimal.ZERO, List.of(pago), List.of()))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void conservaLineasDesglosadasYRechazaFacturaSinLineas() {
        PagoCobroDto pago = new PagoCobroDto("EFECTIVO_BS", "VES", new BigDecimal("116.00"),
                new BigDecimal("116.00"), BigDecimal.ZERO);
        DetalleFacturaFiscalDto detalle = new DetalleFacturaFiscalDto("Arepa", 2,
                new BigDecimal("50.00"), "VES", true, false, new BigDecimal("16.00"),
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("16.00"), new BigDecimal("116.00"));
        FacturaFiscalDto factura = new FacturaFiscalDto("F-2", "C-2", "2026-12-03T12:00:00", "Cliente", "V-1",
                new BigDecimal("100.00"), new BigDecimal("16.00"), new BigDecimal("116.00"),
                new BigDecimal("100.0000"), BigDecimal.ZERO, List.of(pago), List.of(detalle));
        assertThat(factura.detalles()).containsExactly(detalle);
        assertThatThrownBy(() -> new FacturaFiscalDto("F-2", "C-2", "2026-12-03T12:00:00", "Cliente", "V-1",
                new BigDecimal("100.00"), new BigDecimal("16.00"), new BigDecimal("116.00"),
                new BigDecimal("100.0000"), BigDecimal.ZERO, List.of(pago), List.of()))
                .isInstanceOf(ExcepcionApi.class);
    }
}
