package com.restaurante.backend.informes;

import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.TipoInforme;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GeneradorPdfInformeTest {
    @Test
    void generaUnPdfValidoConTituloTablaYPie() {
        InformeTabla tabla = new InformeTabla("Informe de Ventas",
                List.of("Fecha", "Total USD", "Total Bs"),
                List.of(List.of("2026-12-01", "10.00", "365.00"), List.of("2026-12-02", "20.50", "749.28")),
                List.of("TOTAL: USD 30.50 | Bs 1114.28"));
        var solicitud = new SolicitudInformeDto(TipoInforme.VENTAS,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 12), FormatoInforme.PDF);

        byte[] pdf = GeneradorPdfInforme.generar(tabla, solicitud, "admin");

        assertThat(pdf.length).isGreaterThan(500);
        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }
}
