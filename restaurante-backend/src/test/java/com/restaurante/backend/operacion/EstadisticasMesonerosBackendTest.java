package com.restaurante.backend.operacion;

import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EstadisticasMesonerosBackendTest {

    @Test
    void aceptaHistoricoConAmbasFechasNulasYRangoValidoInclusoFechaLocalFuturaFrenteAUtc() {
        RepositorioOperacionBackend repo = Mockito.mock(RepositorioOperacionBackend.class);
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(
                repo, new com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2(), java.time.Clock.systemUTC());
        List<ItemEstadisticaMesoneroDto> esperado = List.of(
                new ItemEstadisticaMesoneroDto("Carlos", true, 4, 1,
                        new BigDecimal("120.00"), new BigDecimal("4800.00"), new BigDecimal("10.00")));
        when(repo.listarEstadisticasMesoneros(null, null)).thenReturn(esperado);

        assertThat(servicio.listarEstadisticasMesoneros(null, null)).isEqualTo(esperado);
        verify(repo).listarEstadisticasMesoneros(null, null);

        LocalDate manana = LocalDate.now().plusDays(1);
        when(repo.listarEstadisticasMesoneros(manana, manana)).thenReturn(List.of());
        assertThat(servicio.listarEstadisticasMesoneros(manana, manana)).isEmpty();
        verify(repo).listarEstadisticasMesoneros(manana, manana);
    }

    @Test
    void rechazaFechaUnicaInvertidaOSuperiorA366DiasConValidacion() {
        RepositorioOperacionBackend repo = Mockito.mock(RepositorioOperacionBackend.class);
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(
                repo, new com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2(), java.time.Clock.systemUTC());
        LocalDate hoy = LocalDate.of(2026, 12, 29);

        assertThatThrownBy(() -> servicio.listarEstadisticasMesoneros(hoy, null))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> servicio.listarEstadisticasMesoneros(null, hoy))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> servicio.listarEstadisticasMesoneros(hoy, hoy.minusDays(1)))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> servicio.listarEstadisticasMesoneros(hoy.minusDays(366), hoy))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);

        verifyNoInteractions(repo);
    }
}
