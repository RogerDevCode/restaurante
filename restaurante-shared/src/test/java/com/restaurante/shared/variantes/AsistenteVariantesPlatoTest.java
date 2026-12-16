package com.restaurante.shared.variantes;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AsistenteVariantesPlatoTest {

    @Test
    void parsearOpcionesRapidasSeparaPorComaPuntoYComaYSaltoDeLineaEliminandoDuplicados() {
        List<String> opciones = AsistenteVariantesPlato.parsearOpcionesRapidas(
                " Personal , mediana;\nFAMILIAR, personal , ,  Extra Grande \n");
        assertThat(opciones).containsExactly("Personal", "mediana", "FAMILIAR", "Extra Grande");
    }

    @Test
    void parsearOpcionesRapidasRechazaEntradaVaciaOCaracterProhibido() {
        assertThatThrownBy(() -> AsistenteVariantesPlato.parsearOpcionesRapidas("   , ; \n "))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> AsistenteVariantesPlato.parsearOpcionesRapidas("Normal, Mal'o"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> AsistenteVariantesPlato.parsearOpcionesRapidas("A".repeat(61)))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void plantillasPredefinidasIncluyenTerminoTamanoExtrasYTemperaturaValidas() {
        List<AsistenteVariantesPlato.PlantillaVariante> plantillas =
                AsistenteVariantesPlato.plantillasPredefinidas();
        assertThat(plantillas).hasSizeGreaterThanOrEqualTo(4);
        for (AsistenteVariantesPlato.PlantillaVariante p : plantillas) {
            assertThat(ValidadorVariantesPlato.validarNombre(p.nombreGrupo())).isEqualTo(p.nombreGrupo());
            assertThat(p.opciones()).isNotEmpty();
            for (String op : p.opciones()) {
                assertThat(ValidadorVariantesPlato.validarNombre(op)).isEqualTo(op);
            }
        }
        assertThat(plantillas)
                .anyMatch(p -> p.seleccion() == GrupoVarianteDto.Seleccion.UNICA)
                .anyMatch(p -> p.seleccion() == GrupoVarianteDto.Seleccion.MULTIPLE);
    }

    @Test
    void planificarCopiaDesdePlatoOmiteGruposYaExistentesYConservaOrden() {
        List<GrupoVarianteDto> origen = List.of(
                new GrupoVarianteDto(1, 10, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true, List.of(
                        new OpcionVarianteDto(11, 1, "Medio", 1, true),
                        new OpcionVarianteDto(12, 1, "Bien cocido", 2, true))),
                new GrupoVarianteDto(2, 10, "Extras", GrupoVarianteDto.Seleccion.MULTIPLE, 2, true, List.of(
                        new OpcionVarianteDto(21, 2, "Sin cebolla", 1, true),
                        new OpcionVarianteDto(22, 2, "Queso", 2, false))));

        List<GrupoVarianteDto> destinoActual = List.of(
                new GrupoVarianteDto(9, 20, "término", GrupoVarianteDto.Seleccion.UNICA, 1, true, List.of()));

        List<AsistenteVariantesPlato.GrupoACopiar> plan =
                AsistenteVariantesPlato.planificarCopiaDesdePlato(origen, destinoActual);

        assertThat(plan).hasSize(1);
        assertThat(plan.get(0).nombre()).isEqualTo("Extras");
        assertThat(plan.get(0).seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.MULTIPLE);
        assertThat(plan.get(0).orden()).isEqualTo(2);
        assertThat(plan.get(0).opciones()).hasSize(2);
        assertThat(plan.get(0).opciones().get(1).activo()).isFalse();
    }
}
