package com.restaurante.shared.catalogo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto;
import com.restaurante.shared.dto.SolicitudAliasMesaDto;
import com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetadatosMesaCodecTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void clavesYValoresDeMetadatosSonDeterministasYAcotados() {
        assertThat(MetadatosMesaCodec.claveAlias(42)).isEqualTo("pedido.alias.42");
        assertThat(MetadatosMesaCodec.clavePreFactura(42)).isEqualTo("pedido.prefactura.42");
        assertThat(MetadatosMesaCodec.clavePorLimpiar(2, 5)).isEqualTo("mesa.por_limpiar.2.5");
        assertThat(MetadatosMesaCodec.clavePorLimpiar(99999, 99999).length()).isLessThanOrEqualTo(80);

        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("mesa.unida.1.5")).isTrue();
        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("pedido.mesas_unidas.42")).isTrue();
        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("pedido.alias.42")).isTrue();
        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("pedido.prefactura.42")).isTrue();
        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("mesa.por_limpiar.1.5")).isTrue();
        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("lock.cobro.pedido.42")).isTrue();
        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("tasa_dolar")).isFalse();
        assertThat(MetadatosMesaCodec.esClaveOperativaInterna("seguridad.rol.CAJERO")).isFalse();
    }

    @Test
    void evaluaAlertasRotacionYDesactivaConUmbralCero() {
        assertThat(MetadatosMesaCodec.evaluarAlertaRotacion(20, null, 45, 15))
                .isEqualTo(AlertaRotacionMesa.NONE);
        assertThat(MetadatosMesaCodec.evaluarAlertaRotacion(45, null, 45, 15))
                .isEqualTo(AlertaRotacionMesa.ESPERA_ALTA);
        assertThat(MetadatosMesaCodec.evaluarAlertaRotacion(50, 15L, 45, 15))
                .isEqualTo(AlertaRotacionMesa.CUENTA_DEMORADA);
        assertThat(MetadatosMesaCodec.evaluarAlertaRotacion(120, 60L, 0, 0))
                .isEqualTo(AlertaRotacionMesa.NONE);
    }

    @Test
    void dtosNuevosYExtensionMesaDtoMantienenRetrocompatibilidadJson() throws Exception {
        var solAnexar = new SolicitudAnexarMesaLibreDto(1, 5, "  Grupo grande  ");
        assertThat(solAnexar.motivo()).isEqualTo("Grupo grande");
        assertThat(mapper.readValue(mapper.writeValueAsString(solAnexar), SolicitudAnexarMesaLibreDto.class))
                .isEqualTo(solAnexar);

        assertThatThrownBy(() -> new SolicitudAnexarMesaLibreDto(0, 5, ""))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudAnexarMesaLibreDto(1, 5, "x".repeat(201)))
                .isInstanceOf(ExcepcionApi.class).extracting("codigo").isEqualTo(CodigoErrorApi.VALIDACION);

        var resAnexar = new ResultadoAnexarMesaLibreDto(10, 1, 2, 1, 5, "P-5", false);
        assertThat(mapper.readValue(mapper.writeValueAsString(resAnexar), ResultadoAnexarMesaLibreDto.class))
                .isEqualTo(resAnexar);

        var solAlias = new SolicitudAliasMesaDto("Cumpleaños Ana");
        assertThat(mapper.readValue(mapper.writeValueAsString(solAlias), SolicitudAliasMesaDto.class))
                .isEqualTo(solAlias);

        var mesaExt = new MesaDto(1, "Salón", "P", 2, "P-2", "SALON", false, true, 10, "Ana",
                null, null, null, false, "Cumpleaños Ana", List.of("P-5"), 48, 16, AlertaRotacionMesa.CUENTA_DEMORADA);
        assertThat(mesaExt.mesasAnexas()).containsExactly("P-5");
        assertThat(mesaExt.alertaRotacion()).isEqualTo(AlertaRotacionMesa.CUENTA_DEMORADA);

        String jsonLegado = "{\"idSala\":1,\"nombreSala\":\"Salón\",\"prefijoSala\":\"P\",\"numMesa\":2,"
                + "\"codigoMesa\":\"P-2\",\"tipoSala\":\"SALON\",\"esBarra\":false,\"ocupada\":true,"
                + "\"idPedidoPendiente\":10,\"mesoneroNombre\":\"Ana\"}";
        var desdeLegado = mapper.readValue(jsonLegado, MesaDto.class);
        assertThat(desdeLegado.porLimpiar()).isFalse();
        assertThat(desdeLegado.mesasAnexas()).isEmpty();
        assertThat(desdeLegado.alertaRotacion()).isEqualTo(AlertaRotacionMesa.NONE);
    }
}
