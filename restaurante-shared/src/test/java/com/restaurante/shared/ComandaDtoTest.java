package com.restaurante.shared;

import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ComandaDtoTest {

    @Test
    void conservaMarchaInmutableYMovimientosValidados() {
        List<MovimientoComandaDto> movimientos = new ArrayList<>(List.of(
                new MovimientoComandaDto("PREPARAR", 5, "Arepa", 2, "Sin sal", 4, "USD",
                        new BigDecimal("3.00"), true, false, new BigDecimal("16.00"))));
        ComandaDto comanda = new ComandaDto(99L, 17, 3, "INCREMENTO", movimientos);
        movimientos.clear();

        assertThat(comanda.movimientos()).hasSize(1);
        assertThatThrownBy(() -> comanda.movimientos().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rechazaAccionYCantidadDesconocidas() {
        assertThatThrownBy(() -> new MovimientoComandaDto("BORRAR", 5, "Arepa", 2, "", null, "USD",
                BigDecimal.ONE, true, false, BigDecimal.ZERO))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new MovimientoComandaDto("PREPARAR", 5, "Arepa", 0, "", null, "USD",
                BigDecimal.ONE, true, false, BigDecimal.ZERO))
                .isInstanceOf(ExcepcionApi.class);
    }
}
