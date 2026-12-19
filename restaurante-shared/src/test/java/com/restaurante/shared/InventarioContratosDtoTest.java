package com.restaurante.shared;

import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InventarioContratosDtoTest {

    @Test
    void validaSolicitudMovimientoInventarioEntradaYAjuste() {
        var entrada = new SolicitudMovimientoInventarioDto(7, "entrada", 12, null);
        assertThat(entrada.tipo()).isEqualTo("ENTRADA");
        assertThat(entrada.cantidad()).isEqualTo(12);
        assertThat(entrada.motivo()).isEmpty();

        var ajuste = new SolicitudMovimientoInventarioDto(7, "ajuste", -3, "  Botella rota en barra ");
        assertThat(ajuste.tipo()).isEqualTo("AJUSTE");
        assertThat(ajuste.cantidad()).isEqualTo(-3);
        assertThat(ajuste.motivo()).isEqualTo("Botella rota en barra");

        assertThatThrownBy(() -> new SolicitudMovimientoInventarioDto(0, "ENTRADA", 5, ""))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudMovimientoInventarioDto(7, "ENTRADA", 0, ""))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudMovimientoInventarioDto(7, "ENTRADA", -2, ""))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudMovimientoInventarioDto(7, "AJUSTE", 0, "Conteo"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudMovimientoInventarioDto(7, "AJUSTE", -1, "ok"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudMovimientoInventarioDto(7, "SALIDA_MANUAL", -1, "Otro"))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void normalizaCamposInventarioEnSolicitudGuardarPlatoYDtosLectura() {
        var platoCocina = new SolicitudGuardarPlatoDto(
                "Pabellón", "USD", new BigDecimal("8.00"), "2026-12-09", true, false, null, false, 15, 5);
        assertThat(platoCocina.controlaStock()).isFalse();
        assertThat(platoCocina.stockActual()).isZero();
        assertThat(platoCocina.stockMinimo()).isZero();

        var bebida = new SolicitudGuardarPlatoDto(
                "Cerveza", "USD", new BigDecimal("2.50"), "2026-12-09", true, false, null, true, 24, 6);
        assertThat(bebida.controlaStock()).isTrue();
        assertThat(bebida.stockActual()).isEqualTo(24);
        assertThat(bebida.stockMinimo()).isEqualTo(6);

        assertThatThrownBy(() -> new SolicitudGuardarPlatoDto(
                "Cerveza", "USD", new BigDecimal("2.50"), "2026-12-09", true, false, null, true, 10, -1))
                .isInstanceOf(ExcepcionApi.class);

        var item = new ItemInventarioDto(1, "Cerveza", "Bebidas", -2, 6, true, true);
        assertThat(item.negativo()).isTrue();
        assertThat(item.totalVendido()).isZero();
        assertThat(item.totalEntradas()).isZero();
        var itemConVentas = new ItemInventarioDto(2, "Malta", "Bebidas", 10, 4, false, false, 17);
        assertThat(itemConVentas.totalVendido()).isEqualTo(17);
        assertThat(itemConVentas.totalEntradas()).isZero();
        var itemConEntradas = new ItemInventarioDto(3, "Quesillo", "Postres", 4, 5, true, false, 9, 13);
        assertThat(itemConEntradas.totalVendido()).isEqualTo(9);
        assertThat(itemConEntradas.totalEntradas()).isEqualTo(13);
        var mov = new MovimientoInventarioDto(10L, 1, "Cerveza", "SALIDA_COMANDA", -2, 0, -2, 44, "Comanda #44", "admin", "2026-12-09 10:00:00");
        assertThat(mov.referenciaPedidoId()).isEqualTo(44);
    }
}
