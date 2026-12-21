package com.restaurante.shared;

import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PagoCobroDtoTest {
    @Test
    void aceptaPagoEfectivoConVueltoConciliado() {
        PagoCobroDto pago = new PagoCobroDto("EFECTIVO_BS", "VES", new BigDecimal("120.00"),
                new BigDecimal("100.00"), new BigDecimal("20.00"));

        assertThat(pago.montoRecibido()).isEqualByComparingTo("120.00");
        assertThat(pago.montoAplicado()).isEqualByComparingTo("100.00");
    }

    @Test
    void permiteReservaAdicionalDeIgtfSoloEnEfectivoUsd() {
        var efectivoUsd=new PagoCobroDto("EFECTIVO_USD","USD",new BigDecimal("10.30"),new BigDecimal("10.00"),new BigDecimal("0.00"));
        assertThat(efectivoUsd.montoRecibido()).isEqualByComparingTo("10.30");
        assertThatThrownBy(()->new PagoCobroDto("TRANSFERENCIA","VES",new BigDecimal("10.30"),new BigDecimal("10.00"),new BigDecimal("0.00")))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void rechazaMontoConMasDeDosDecimales() {
        assertThatThrownBy(() -> new PagoCobroDto("TRANSFERENCIA", "VES", new BigDecimal("10.001"),
                new BigDecimal("10.001"), BigDecimal.ZERO))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void rechazaVueltoEnMetodoElectronico() {
        assertThatThrownBy(() -> new PagoCobroDto("TARJETA", "VES", new BigDecimal("12.00"),
                new BigDecimal("10.00"), new BigDecimal("2.00")))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void rechazaMonedaIncompatibleConEfectivo() {
        assertThatThrownBy(() -> new PagoCobroDto("EFECTIVO_BS", "USD", new BigDecimal("10.00"),
                new BigDecimal("10.00"), BigDecimal.ZERO))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void conservaReferenciaDeMedioElectronicoYCuotasCashea() {
        PagoCobroDto pago = new PagoCobroDto("CASHEA", "VES", new BigDecimal("120.00"),
                new BigDecimal("120.00"), BigDecimal.ZERO, "CH-0098", 6);

        assertThat(pago.referencia()).isEqualTo("CH-0098");
        assertThat(pago.cuotas()).isEqualTo(6);
    }
}
