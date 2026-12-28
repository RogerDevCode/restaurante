package com.restaurante.shared.catalogo;

import com.restaurante.shared.dto.MesaUnidaDto;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MesasUnidasCodecTest {

    @Test
    void codificaYParseaClaveYValorMesaUnida() {
        String clave = MesasUnidasCodec.claveMesa(2, 5);
        String valor = MesasUnidasCodec.codificarValorMesa(42, 1, 3);
        assertThat(clave).isEqualTo("mesa.unida.2.5");
        assertThat(valor).isEqualTo("42|1|3");

        MesaUnidaDto dto = MesasUnidasCodec.parsearEntradaMesa(clave, valor);
        assertThat(dto).isEqualTo(new MesaUnidaDto(2, 5, 42, 1, 3));
    }

    @Test
    void parseaListaMesasDeduplicadaYOrdenada() {
        var lista = List.of(
                new MesasUnidasCodec.MesaRef(2, 6),
                new MesasUnidasCodec.MesaRef(1, 5),
                new MesasUnidasCodec.MesaRef(2, 6),
                new MesasUnidasCodec.MesaRef(1, 2));
        String csv = MesasUnidasCodec.codificarListaMesas(lista);
        assertThat(csv).isEqualTo("1:2,1:5,2:6");

        assertThat(MesasUnidasCodec.parsearListaMesas("2:6, basura, 1:5, 1:2, 0:1"))
                .containsExactly(
                        new MesasUnidasCodec.MesaRef(1, 2),
                        new MesasUnidasCodec.MesaRef(1, 5),
                        new MesasUnidasCodec.MesaRef(2, 6));
    }

    @Test
    void ignoraEntradasInvalidasYRechazaIdsNoPositivos() {
        assertThat(MesasUnidasCodec.parsearEntradaMesa("otra.clave", "42|1|3")).isNull();
        assertThat(MesasUnidasCodec.parsearEntradaMesa("mesa.unida.1.5", "invalido")).isNull();
        assertThat(MesasUnidasCodec.parsearEntradaMesa("mesa.unida.1.5", "0|1|3")).isNull();
        assertThatThrownBy(() -> MesasUnidasCodec.claveMesa(0, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MesasUnidasCodec.clavePedido(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
