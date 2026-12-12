package com.restaurante.backend.informes;

import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.TipoInforme;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GeneradorCsvInformeTest {
    private static final SolicitudInformeDto SOLICITUD = new SolicitudInformeDto(TipoInforme.VENTAS,
            LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 12), FormatoInforme.CSV);

    @Test
    void emiteBomUtf8EncabezadoFilasYPieConSeparadorPuntoYComa() {
        InformeTabla tabla = new InformeTabla("Ventas",
                List.of("Fecha", "Total USD"),
                List.of(List.of("2026-12-01", "10.00"), List.of("2026-12-02", "20.50")),
                List.of("TOTAL: USD 30.50"));

        byte[] bytes = GeneradorCsvInforme.generar(tabla, SOLICITUD, "admin");
        String texto = new String(bytes, StandardCharsets.UTF_8);

        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);
        assertThat(texto).contains("Fecha;Total USD");
        assertThat(texto).contains("2026-12-01;10.00");
        assertThat(texto).contains("TOTAL: USD 30.50");
    }

    @Test
    void entrecomillaCeldasConSeparadorComillasOSalto() {
        InformeTabla tabla = new InformeTabla("Ventas", List.of("Cliente"),
                List.of(List.of("Pérez; \"El Buen Sabor\"")), List.of());

        String texto = new String(GeneradorCsvInforme.generar(tabla, SOLICITUD, "admin"), StandardCharsets.UTF_8);

        assertThat(texto).contains("\"Pérez; \"\"El Buen Sabor\"\"\"");
    }

    @Test
    void neutralizaInyeccionDeFormulasEnCeldas() {
        InformeTabla tabla = new InformeTabla("Ventas", List.of("Dato"),
                List.of(List.of("=2+2"), List.of("+cmd"), List.of("-1"), List.of("@suma"),
                        List.of("\t=oculto"), List.of("normal")),
                List.of());

        String texto = new String(GeneradorCsvInforme.generar(tabla, SOLICITUD, "admin"), StandardCharsets.UTF_8);

        assertThat(texto).contains("'=2+2");
        assertThat(texto).contains("'+cmd");
        assertThat(texto).contains("'-1");
        assertThat(texto).contains("'@suma");
        assertThat(texto).contains("'\t=oculto");
        assertThat(texto).contains("\nnormal");
    }
}
