package com.restaurante.backend.informes;

import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.TipoInforme;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ServicioInformesBackendTest {
    @Test
    void generaCsvYPdfDesdeLaTablaDelRepositorio() {
        InformeTabla tabla = new InformeTabla("Ventas", List.of("Fecha"),
                List.of(List.of("2026-12-01")), List.of());
        AtomicReference<SolicitudInformeDto> recibida = new AtomicReference<>();
        var servicio = new ServicioInformesBackend(solicitud -> {
            recibida.set(solicitud);
            return tabla;
        });

        byte[] csv = servicio.generar(new SolicitudInformeDto(TipoInforme.VENTAS,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), FormatoInforme.CSV), "admin");
        assertThat(new String(csv, StandardCharsets.UTF_8)).contains("2026-12-01");
        assertThat(recibida.get().tipo()).isEqualTo(TipoInforme.VENTAS);

        byte[] pdf = servicio.generar(new SolicitudInformeDto(TipoInforme.VENTAS,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), FormatoInforme.PDF), "admin");
        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void tipoSinImplementarPropagaErrorDelRepositorio() {
        var servicio = new ServicioInformesBackend(solicitud -> {
            throw new IllegalStateException("sin implementar");
        });

        try {
            servicio.generar(new SolicitudInformeDto(TipoInforme.CAJA,
                    LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), FormatoInforme.CSV), "admin");
            org.junit.jupiter.api.Assertions.fail("debió fallar");
        } catch (IllegalStateException esperado) {
            assertThat(esperado.getMessage()).isEqualTo("sin implementar");
        }
    }
}
