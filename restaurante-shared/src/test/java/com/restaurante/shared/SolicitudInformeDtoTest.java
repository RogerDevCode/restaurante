package com.restaurante.shared;

import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.TipoInforme;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SolicitudInformeDtoTest {
    @Test
    void aceptaTipoRangoYFormatoValidos() {
        var solicitud = new SolicitudInformeDto(TipoInforme.VENTAS,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 12), FormatoInforme.CSV);

        assertThat(solicitud.tipo()).isEqualTo(TipoInforme.VENTAS);
        assertThat(solicitud.dias()).isEqualTo(12);
        assertThat(solicitud.nombreArchivo()).isEqualTo("informe-ventas-2026-12-01-2026-12-12.csv");
    }

    @Test
    void nombreArchivoUsaSlugDelTipoYEextensionDelFormato() {
        var solicitud = new SolicitudInformeDto(TipoInforme.PLATOS_MAS_VENDIDOS,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), FormatoInforme.PDF);

        assertThat(solicitud.nombreArchivo()).isEqualTo("informe-platos-mas-vendidos-2026-01-01-2026-01-31.pdf");
    }

    @Test
    void rechazaNulosRangoInvertidoYExcesivo() {
        LocalDate desde = LocalDate.of(2026, 1, 1);
        LocalDate hasta = LocalDate.of(2026, 1, 31);

        assertThatThrownBy(() -> new SolicitudInformeDto(null, desde, hasta, FormatoInforme.CSV))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> new SolicitudInformeDto(TipoInforme.VENTAS, null, hasta, FormatoInforme.CSV))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudInformeDto(TipoInforme.VENTAS, desde, null, FormatoInforme.CSV))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudInformeDto(TipoInforme.VENTAS, desde, hasta, null))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudInformeDto(TipoInforme.VENTAS, hasta, desde, FormatoInforme.CSV))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudInformeDto(TipoInforme.VENTAS, desde,
                desde.plusDays(SolicitudInformeDto.MAX_DIAS_RANGO), FormatoInforme.CSV))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void aceptaExactamenteElMaximoDeDias() {
        LocalDate desde = LocalDate.of(2025, 1, 1);
        var solicitud = new SolicitudInformeDto(TipoInforme.INVENTARIO, desde,
                desde.plusDays(SolicitudInformeDto.MAX_DIAS_RANGO - 1L), FormatoInforme.PDF);

        assertThat(solicitud.dias()).isEqualTo(SolicitudInformeDto.MAX_DIAS_RANGO);
    }
}
