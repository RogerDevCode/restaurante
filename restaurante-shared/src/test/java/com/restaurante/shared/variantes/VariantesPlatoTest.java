package com.restaurante.shared.variantes;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VariantesPlatoTest {

    private static GrupoVarianteDto grupoTermino() {
        return new GrupoVarianteDto(10, 7, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true, List.of(
                new OpcionVarianteDto(101, 10, "Medio", 2, true),
                new OpcionVarianteDto(100, 10, "Bien cocido", 1, true),
                new OpcionVarianteDto(102, 10, "Casi crudo", 3, false)));
    }

    private static GrupoVarianteDto grupoExtras() {
        return new GrupoVarianteDto(20, 7, "Extras", GrupoVarianteDto.Seleccion.MULTIPLE, 2, true, List.of(
                new OpcionVarianteDto(200, 20, "Sin cebolla", 1, true),
                new OpcionVarianteDto(201, 20, "Salsa aparte", 2, true)));
    }

    @Test
    void componeSnapshotEnOrdenDeCatalogoIgnorandoOrdenDeSeleccion() {
        String snapshot = CompositorVariantesPlato.componer(
                List.of(grupoExtras(), grupoTermino()),
                Map.of(20, List.of(201, 200), 10, List.of(101)));
        assertThat(snapshot).isEqualTo("Término: Medio | Extras: Sin cebolla, Salsa aparte");
    }

    @Test
    void snapshotVacioCuandoNoHaySeleccion() {
        assertThat(CompositorVariantesPlato.componer(List.of(grupoTermino()), Map.of())).isEqualTo("");
        assertThat(CompositorVariantesPlato.componer(List.of(), Map.of())).isEqualTo("");
    }

    @Test
    void rechazaOpcionDeOtroGrupoInactivaODuplicada() {
        assertThatThrownBy(() -> CompositorVariantesPlato.componer(
                List.of(grupoTermino(), grupoExtras()), Map.of(10, List.of(200))))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CompositorVariantesPlato.componer(
                List.of(grupoTermino()), Map.of(10, List.of(102))))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CompositorVariantesPlato.componer(
                List.of(grupoExtras()), Map.of(20, List.of(200, 200))))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CompositorVariantesPlato.componer(
                List.of(grupoTermino()), Map.of(99, List.of(100))))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void rechazaMasDeUnaOpcionEnGrupoUnica() {
        assertThatThrownBy(() -> CompositorVariantesPlato.componer(
                List.of(grupoTermino()), Map.of(10, List.of(100, 101))))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void validaNombresDeGrupoYOpcion() {
        assertThat(ValidadorVariantesPlato.validarNombre("  Término medio  ")).isEqualTo("Término medio");
        assertThatThrownBy(() -> ValidadorVariantesPlato.validarNombre("   "))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> ValidadorVariantesPlato.validarNombre("Mal'a"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> ValidadorVariantesPlato.validarNombre("A".repeat(61)))
                .isInstanceOf(ExcepcionApi.class);
    }
}
