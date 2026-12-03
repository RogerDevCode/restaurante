package com.restaurante.shared;

import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PedidoDtoTest {

    @Test
    void conservaVersionYDetallesSinExponerListaMutable() {
        List<DetallePedidoDto> detalles = new ArrayList<>(List.of(
                new DetallePedidoDto(7, 12, "Arepa", new BigDecimal("3.00"), 2, "", "USD", true, false,
                        new BigDecimal("16.00"), false)));
        PedidoDto pedido = new PedidoDto(9, 1, 3, "MESA", "PENDIENTE", 4,
                new BigDecimal("16.00"), new BigDecimal("6.00"), new BigDecimal("0.96"), new BigDecimal("6.96"),
                new BigDecimal("40.0000"), new BigDecimal("240.00"), new BigDecimal("38.40"),
                new BigDecimal("278.40"), "Ana", null, detalles);
        detalles.clear();

        assertThat(pedido.version()).isEqualTo(4);
        assertThat(pedido.ivaPorcentaje()).isEqualByComparingTo("16.00");
        assertThat(pedido.detalles()).hasSize(1);
        assertThatThrownBy(() -> pedido.detalles().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rechazaPedidoSinVersionPositiva() {
        assertThatThrownBy(() -> new PedidoDto(9, 1, 3, "MESA", "PENDIENTE", 0,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "Ana", null, List.of()))
                .isInstanceOf(ExcepcionApi.class);
    }
}
