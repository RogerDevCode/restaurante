package com.restaurante.backend.configuracion;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.IndicacionesCocinaDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ServicioConfiguracionBackendTest {

    private static final Instant MEDIODIA_HOY = Instant.parse("2026-12-02T12:00:00Z");

    @Test
    void evaluaFrescuraDeTasaConClockYZonaHorariaYLanza404SiFaltaEmpresa() {
        RepositorioConfiguracionBackend repo = mock(RepositorioConfiguracionBackend.class);
        Clock clock = Clock.fixed(MEDIODIA_HOY, ZoneOffset.UTC);
        ServicioConfiguracionBackend servicio = new ServicioConfiguracionBackend(repo, clock, ZoneOffset.UTC);

        when(repo.consultarEmpresa()).thenReturn(Optional.empty());
        assertThatThrownBy(servicio::consultarEmpresa)
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.NO_ENCONTRADO);

        // Null -> desactualizada
        when(repo.consultarTasaCambioCruda()).thenReturn(
                new RepositorioConfiguracionBackend.TasaCambioCruda(new BigDecimal("40.0000"), null, 1));
        assertThat(servicio.consultarEstadoTasaCambio().desactualizada()).isTrue();

        // Ayer 23:59:59 -> desactualizada
        when(repo.consultarTasaCambioCruda()).thenReturn(
                new RepositorioConfiguracionBackend.TasaCambioCruda(
                        new BigDecimal("40.0000"), Instant.parse("2026-12-01T23:59:59Z"), 4));
        EstadoTasaCambioDto ayer = servicio.consultarEstadoTasaCambio();
        assertThat(ayer.desactualizada()).isTrue();
        assertThat(ayer.pedidosAbiertosAfectados()).isEqualTo(4);

        // Hoy 00:00:01 -> vigente
        when(repo.consultarTasaCambioCruda()).thenReturn(
                new RepositorioConfiguracionBackend.TasaCambioCruda(
                        new BigDecimal("40.0000"), Instant.parse("2026-12-02T00:00:01Z"), 0));
        assertThat(servicio.consultarEstadoTasaCambio().desactualizada()).isFalse();

        // Ventana 00:00-03:59 UTC con Clock UTC y ZoneId America/Caracas (UTC-4):
        // Reloj en 2026-12-03T01:30:00Z = 2026-12-02 21:30 Caracas; tasa actualizada 2026-12-02T22:00:00Z = 18:00 Caracas -> VIGENTE
        ServicioConfiguracionBackend servicioCaracas = new ServicioConfiguracionBackend(
                repo,
                Clock.fixed(Instant.parse("2026-12-03T01:30:00Z"), ZoneOffset.UTC),
                java.time.ZoneId.of("America/Caracas"));
        when(repo.consultarTasaCambioCruda()).thenReturn(
                new RepositorioConfiguracionBackend.TasaCambioCruda(
                        new BigDecimal("40.0000"), Instant.parse("2026-12-02T22:00:00Z"), 0));
        assertThat(servicioCaracas.consultarEstadoTasaCambio().desactualizada()).isFalse();
    }

    @Test
    void delegaEmpresaYValidaNulosYFiltraClavesSensiblesTrasActualizarConfiguracion() {
        RepositorioConfiguracionBackend repo = mock(RepositorioConfiguracionBackend.class);
        ServicioConfiguracionBackend servicio = new ServicioConfiguracionBackend(
                repo, Clock.fixed(MEDIODIA_HOY, ZoneOffset.UTC), ZoneOffset.UTC);

        SolicitudActualizarEmpresaDto solEmp = new SolicitudActualizarEmpresaDto(
                1, "J-1", "Rest", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B");
        EmpresaConfigDto empDto = new EmpresaConfigDto(
                1, "J-1", "Rest", "0212", "Dir", "",
                new BigDecimal("40.0000"), new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B");
        when(repo.actualizarEmpresa(solEmp)).thenReturn(empDto);
        assertThat(servicio.actualizarEmpresa(solEmp)).isEqualTo(empDto);

        SolicitudActualizarConfiguracionDto solCfg = new SolicitudActualizarConfiguracionDto(
                Map.of("modo_atencion", "OPCION_A"));
        when(repo.actualizarConfiguracionOperativa(solCfg)).thenReturn(new ConfiguracionOperativaDto(
                Map.of("modo_atencion", "OPCION_A", "pantalla_cocina_token", "secreto"),
                Map.of("modo_atencion", MEDIODIA_HOY, "pantalla_cocina_token", MEDIODIA_HOY)));
        ConfiguracionOperativaDto cfgRes = servicio.actualizarConfiguracionOperativa(solCfg);
        assertThat(cfgRes.valores()).containsExactlyEntriesOf(Map.of("modo_atencion", "OPCION_A"));
        assertThat(cfgRes.actualizadoEn()).containsOnlyKeys("modo_atencion");

        assertThatThrownBy(() -> servicio.actualizarEmpresa(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> servicio.actualizarConfiguracionOperativa(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> servicio.actualizarTasa(null, "Admin")).isInstanceOf(NullPointerException.class);
    }

    @Test
    void filtraClavesSensiblesEnLecturaYNormalizaActorEnCambioDeTasa() {
        RepositorioConfiguracionBackend repo = mock(RepositorioConfiguracionBackend.class);
        ServicioConfiguracionBackend servicio = new ServicioConfiguracionBackend(
                repo, Clock.fixed(MEDIODIA_HOY, ZoneOffset.UTC), ZoneOffset.UTC);

        when(repo.consultarConfiguracionOperativa()).thenReturn(new ConfiguracionOperativaDto(
                Map.of(
                        "modo_atencion", "OPCION_C",
                        "seguridad.rol.cajero.anular_factura_cobrada", "0",
                        "fiscal_proveedor_token", "secret"
                ),
                Map.of(
                        "modo_atencion", MEDIODIA_HOY,
                        "seguridad.rol.cajero.anular_factura_cobrada", MEDIODIA_HOY
                )
        ));

        ConfiguracionOperativaDto filtrada = servicio.consultarConfiguracionOperativa();
        assertThat(filtrada.valores()).containsExactlyEntriesOf(Map.of("modo_atencion", "OPCION_C"));
        assertThat(filtrada.actualizadoEn()).containsOnlyKeys("modo_atencion");

        when(repo.consultarConfiguracionOperativa()).thenReturn(new ConfiguracionOperativaDto(
                Map.of(
                        "imprimir_comanda_local", "1",
                        "impresora_cocina_ip", "192.168.1.50",
                        "impresora_cocina_puerto", "9100",
                        "pantalla_cocina_token", "secret"
                ),
                Map.of(
                        "imprimir_comanda_local", MEDIODIA_HOY,
                        "impresora_cocina_ip", MEDIODIA_HOY,
                        "impresora_cocina_puerto", MEDIODIA_HOY
                )
        ));
        ConfiguracionOperativaDto impresionLocal = servicio.consultarConfiguracionOperativa();
        assertThat(impresionLocal.valores()).containsOnly(
                Map.entry("imprimir_comanda_local", "1"),
                Map.entry("impresora_cocina_ip", "192.168.1.50"),
                Map.entry("impresora_cocina_puerto", "9100"));
        assertThat(impresionLocal.actualizadoEn()).containsOnlyKeys(
                "imprimir_comanda_local", "impresora_cocina_ip", "impresora_cocina_puerto");

        ResultadoTasaCambioDto esperado = new ResultadoTasaCambioDto(
                new BigDecimal("40.0000"), new BigDecimal("45.0000"), 1,
                new BigDecimal("100.00"), new BigDecimal("112.50"), List.of(7), false);
        when(repo.actualizarTasaYRecalcularPendientes(any(), eq("Sistema"))).thenReturn(esperado);

        ResultadoTasaCambioDto res = servicio.actualizarTasa(
                new SolicitudActualizarTasaDto(new BigDecimal("45.00"), "id-1"), "   ");
        assertThat(res).isEqualTo(esperado);
        verify(repo).actualizarTasaYRecalcularPendientes(any(), eq("Sistema"));
    }

    @Test
    void obtenerIndicacionesCocinaDevuelveConfiguradasDefectoSiFaltaYVaciaSiValorVacio() {
        RepositorioConfiguracionBackend repo = mock(RepositorioConfiguracionBackend.class);
        ServicioConfiguracionBackend servicio = new ServicioConfiguracionBackend(
                repo, Clock.fixed(MEDIODIA_HOY, ZoneOffset.UTC), ZoneOffset.UTC);

        when(repo.consultarConfiguracionOperativa()).thenReturn(new ConfiguracionOperativaDto(
                Map.of("indicaciones_cocina", "Sin cebolla\nBien fría\nPara llevar", "modo_atencion", "OPCION_B"),
                Map.of()));
        IndicacionesCocinaDto configuradas = servicio.obtenerIndicacionesCocina();
        assertThat(configuradas.indicaciones()).containsExactly("Sin cebolla", "Bien fría", "Para llevar");

        when(repo.consultarConfiguracionOperativa()).thenReturn(new ConfiguracionOperativaDto(
                Map.of("modo_atencion", "OPCION_B"), Map.of()));
        IndicacionesCocinaDto porDefecto = servicio.obtenerIndicacionesCocina();
        assertThat(porDefecto.indicaciones())
                .containsExactlyElementsOf(CatalogoConfiguracionOperativa.INDICACIONES_COCINA_DEFECTO);
        assertThat(porDefecto.indicaciones()).hasSize(7);

        when(repo.consultarConfiguracionOperativa()).thenReturn(new ConfiguracionOperativaDto(
                Map.of("indicaciones_cocina", ""), Map.of()));
        IndicacionesCocinaDto vacia = servicio.obtenerIndicacionesCocina();
        assertThat(vacia.indicaciones()).isEmpty();
    }
}
