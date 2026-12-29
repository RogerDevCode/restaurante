package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ImpresorComandaBackendTest {
    @Test
    void imprimeIdentidadYNotasDeCocinaSinImportes() {
        MovimientoComandaDto movimiento = new MovimientoComandaDto("PREPARAR", 3, "Pollo asado", 2,
                "sin cebolla", 12, "USD", new BigDecimal("9.50"), true, false, new BigDecimal("16.00"));
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 2, 7, 2, 98, 4, 6, false,
                new ComandaDto(98, 41, 4, "INCREMENTO", List.of(movimiento)));
        SolicitudComandaDto solicitud = new SolicitudComandaDto(2, 7,
                List.of(new ItemComandaDto(12, 2, "sin cebolla")), 5);

        String texto = new String(ImpresorComandaBackend.formato(solicitud, resultado, "Ana"), StandardCharsets.UTF_8);

        assertThat(texto).contains("Pedido: #41", "Marcha: 4", "Sala: 2  Mesa: 7", "2 x Pollo asado", "NOTA: sin cebolla")
                .doesNotContain("9.50", "16.00", "USD");
    }

    @Test
    void eliminaControlesQuePodrianManipularLaImpresora() {
        MovimientoComandaDto movimiento = new MovimientoComandaDto("PREPARAR", 3, "Pollo\u001b@asado", 1,
                "normal\u001b\u0000", 12, "USD", BigDecimal.ONE, true, false, BigDecimal.ZERO);
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 2, 7, 1, 98, 4, 6, false,
                new ComandaDto(98, 41, 4, "INICIAL", List.of(movimiento)));
        SolicitudComandaDto solicitud = new SolicitudComandaDto(2, 7,
                List.of(new ItemComandaDto(12, 1, "nota")), 0);

        String texto = new String(ImpresorComandaBackend.formato(solicitud, resultado, "Ana\u001b"), StandardCharsets.UTF_8);

        assertThat(texto).doesNotContain("\u001b", "\u0000").contains("Pollo @asado", "normal");
    }

    @Test
    void identificaAjusteYAccionDeRetiroEnTicketDeCocina() {
        MovimientoComandaDto retiro = new MovimientoComandaDto("RETIRAR", 4, "Pollo asado", 1,
                "sin cebolla", 12, "USD", new BigDecimal("9.50"), true, false, new BigDecimal("16.00"));
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 2, 7, 1, 98, 4, 8, false,
                new ComandaDto(98, 41, 4, "AJUSTE", List.of(retiro)));
        SolicitudComandaDto solicitud = new SolicitudComandaDto(2, 7,
                List.of(new ItemComandaDto(12, 1, "sin cebolla")), 7);

        String texto = new String(ImpresorComandaBackend.formato(solicitud, resultado, "Ana"), StandardCharsets.UTF_8);

        assertThat(texto).contains("AJUSTE DE COMANDA", "RETIRAR [1] Pollo asado", "NOTA: sin cebolla");
    }

    @Test
    void imprimeVariantesEnNotaJuntoAlComentario() {
        MovimientoComandaDto movimiento = new MovimientoComandaDto("PREPARAR", 3, "Pollo asado", 2,
                "sin cebolla", 12, "USD", new BigDecimal("9.50"), true, false, new BigDecimal("16.00"),
                "Término: Medio");
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 2, 7, 2, 98, 4, 6, false,
                new ComandaDto(98, 41, 4, "INCREMENTO", List.of(movimiento)));
        SolicitudComandaDto solicitud = new SolicitudComandaDto(2, 7,
                List.of(new ItemComandaDto(12, 2, "sin cebolla", List.of(31))), 5);

        String texto = new String(ImpresorComandaBackend.formato(solicitud, resultado, "Ana"), StandardCharsets.UTF_8);

        assertThat(texto).contains("NOTA: Término: Medio | sin cebolla");
    }

    @Test
    void imprimeVariantesEnNotaSinComentario() {
        MovimientoComandaDto movimiento = new MovimientoComandaDto("PREPARAR", 3, "Pollo asado", 1,
                "", 12, "USD", new BigDecimal("9.50"), true, false, new BigDecimal("16.00"),
                "Término: Medio | Extras: Sin cebolla");
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 2, 7, 1, 98, 4, 6, false,
                new ComandaDto(98, 41, 4, "INICIAL", List.of(movimiento)));
        SolicitudComandaDto solicitud = new SolicitudComandaDto(2, 7,
                List.of(new ItemComandaDto(12, 1, "", List.of(31, 41))), 5);

        String texto = new String(ImpresorComandaBackend.formato(solicitud, resultado, "Ana"), StandardCharsets.UTF_8);

        assertThat(texto).contains("NOTA: Término: Medio | Extras: Sin cebolla\n");
    }

    @Test
    void identificaPedidoRapidoSinSalaNiMesa() {
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 0, 0, 1, 98, 4, 1, false,
                new ComandaDto(98, 41, 4, "INICIAL", List.of()));
        SolicitudComandaDto solicitud = new SolicitudComandaDto(0, 0,
                List.of(new ItemComandaDto(12, 1, "")), 0, true, "RAPIDO");

        String texto = new String(ImpresorComandaBackend.formato(solicitud, resultado, "Ana"), StandardCharsets.UTF_8);

        assertThat(texto).contains("Pedido rápido").doesNotContain("Sala: 0", "Mesa: 0");
    }

    @Test
    void imprimeAnexasYAliasTransliteradoSinBytesDeControlEscPos() {
        ResultadoComandaDto resultado = new ResultadoComandaDto(41, 1, 2, 1, 98, 1, 1, false,
                new ComandaDto(98, 41, 1, "INICIAL", List.of()));
        SolicitudComandaDto solicitud = new SolicitudComandaDto(1, 2,
                List.of(new ItemComandaDto(12, 1, "")), 0, true, "MESA");

        String texto = new String(ImpresorComandaBackend.formato(
                solicitud, resultado, "Ana", List.of("P-5"), "Cumpleaños\u001b\u0070\u0000 José"),
                StandardCharsets.UTF_8);

        assertThat(texto).contains("(+ P-5)")
                .contains("Grupo: Cumpleanosp Jose")
                .doesNotContain("\u001b")
                .doesNotContain("\u0000");
    }

}
