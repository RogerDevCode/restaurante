package com.restaurante.shared.variantes;

import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.LineaPedidoSolicitadaDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VariantesPedidoDtoTest {

    @Test
    void itemComandaConservaOpcionesElegidasYCompatibilidadSinEllas() {
        assertThat(new ItemComandaDto(7, 2, "nota", List.of(101, 200)).idsOpcionesVariantes())
                .containsExactly(101, 200);
        assertThat(new ItemComandaDto(7, 1, "nota").idsOpcionesVariantes()).isEmpty();
        assertThat(new ItemComandaDto(7, 1, null, null).idsOpcionesVariantes()).isEmpty();
        assertThatThrownBy(() -> new ItemComandaDto(7, 1, "", List.of(0)))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new ItemComandaDto(7, 1, "", List.of(101, 101)))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void lineaSolicitadaConservaOpcionesElegidas() {
        assertThat(new LineaPedidoSolicitadaDto(0, 7, 1, "", List.of(101)).idsOpcionesVariantes())
                .containsExactly(101);
        assertThat(new LineaPedidoSolicitadaDto(0, 7, 1, "").idsOpcionesVariantes()).isEmpty();
    }

    @Test
    void detalleIncluyeSnapshotDeVariantesConDefectoVacio() {
        DetallePedidoDto completo = new DetallePedidoDto(
                5, 7, "PARRILLA", new BigDecimal("10.00"), 1, "nota",
                "USD", true, false, new BigDecimal("16.00"), false, "Término: Medio");
        assertThat(completo.variantes()).isEqualTo("Término: Medio");
        DetallePedidoDto legado = new DetallePedidoDto(
                5, 7, "PARRILLA", new BigDecimal("10.00"), 1, "nota",
                "USD", true, false, new BigDecimal("16.00"), false);
        assertThat(legado.variantes()).isEqualTo("");
    }
}
