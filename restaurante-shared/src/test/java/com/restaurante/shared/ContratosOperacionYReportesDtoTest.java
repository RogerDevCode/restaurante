package com.restaurante.shared;

import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.RegistroLibroVentaDto;
import com.restaurante.shared.dto.ResumenFiscalVentasDto;
import com.restaurante.shared.dto.SolicitudCambiarContrasenaDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContratosOperacionYReportesDtoTest {

    @Test
    void validaCreacionYCambioContrasenaUsuario() {
        SolicitudCrearUsuarioDto crear = new SolicitudCrearUsuarioDto("  Ana ", "ANA@Restaurante.com ", "Segura123", "Cajero");
        assertThat(crear.nombre()).isEqualTo("Ana");
        assertThat(crear.correo()).isEqualTo("ana@restaurante.com");
        assertThat(crear.rol()).isEqualTo("Cajero");

        assertThatThrownBy(() -> new SolicitudCrearUsuarioDto("Ana", "ana@r.com", "123", "Cajero"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudCrearUsuarioDto("Ana", "ana@r.com", "Segura123", "Inexistente"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SolicitudCambiarContrasenaDto("corta"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void normalizaMontosADosDecimalesEnDtosDeClientesDashboardYReportes() {
        ClienteResumenDto cli = new ClienteResumenDto(1, "V-123", "Pedro", "", "", "", 2,
                new BigDecimal("10.5"), null);
        assertThat(cli.totalGastadoDolares()).isEqualByComparingTo("10.50");
        assertThat(cli.totalGastadoBs()).isEqualByComparingTo("0.00");

        DashboardGerencialDto dash = new DashboardGerencialDto(
                new BigDecimal("100.125"), null, 3, null, null, 10, 5, 2,
                null, null, null, null);
        assertThat(dash.ventasHoyDolares()).isEqualByComparingTo("100.13");
        assertThat(dash.topPlatos()).isEmpty();

        RegistroLibroVentaDto reg = new RegistroLibroVentaDto(
                1, "2026-12-06", "", "", "", "", "", "", "", "",
                new BigDecimal("116.00"), null, new BigDecimal("100.00"), null, new BigDecimal("16.00"),
                null, null, null, null, null, null, null, null, null);
        assertThat(reg.clienteDocumento()).isEqualTo("V-00000000");
        assertThat(reg.alicuotaPorcentaje()).isEqualByComparingTo("16.00");

        LibroVentasDto libro = new LibroVentasDto(
                List.of(reg),
                new ResumenFiscalVentasDto(1, 1, 0, null, new BigDecimal("100.00"), new BigDecimal("16.00"),
                        null, null, null, null, new BigDecimal("116.00"), null, null),
                List.of());
        assertThat(libro.registros()).hasSize(1);
        assertThat(libro.resumen().totalVentasConIvaBs()).isEqualByComparingTo("116.00");

        TicketAnuladoReporteDto anulado = new TicketAnuladoReporteDto(
                44, null, 0, "RAPIDO", null, null, 1000L,
                new BigDecimal("15.00"), new BigDecimal("540.00"), new BigDecimal("36.00"),
                null, null, "admin", "Error", "ANULAR_FACTURA", true);
        assertThat(anulado.clienteNombre()).isEqualTo("Consumidor Final");
        assertThat(anulado.eraFacturaCobrada()).isTrue();

        MatrizPermisosRolDto matriz = new MatrizPermisosRolDto("Cajero", Map.of("COBRAR_PEDIDOS", true));
        assertThat(matriz.permisos()).containsEntry("COBRAR_PEDIDOS", true);
    }
}
