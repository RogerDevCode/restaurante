package com.restaurante.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrato del destino a cocina a dos niveles (categoría + plato):
 * el plato con {@code enviarCocina == null} hereda de su categoría.
 */
class DestinoCocinaContratosTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void resolver_overrideDelPlatoGanaEnAmbosSentidos() {
        assertThat(ReglasCatalogo.resolverEnviarCocina(Boolean.TRUE, false)).isTrue();
        assertThat(ReglasCatalogo.resolverEnviarCocina(Boolean.FALSE, true)).isFalse();
        assertThat(ReglasCatalogo.resolverEnviarCocina(Boolean.TRUE, true)).isTrue();
        assertThat(ReglasCatalogo.resolverEnviarCocina(Boolean.FALSE, false)).isFalse();
    }

    @Test
    void resolver_sinOverrideHeredaDeLaCategoria() {
        assertThat(ReglasCatalogo.resolverEnviarCocina(null, true)).isTrue();
        assertThat(ReglasCatalogo.resolverEnviarCocina(null, false)).isFalse();
    }

    @Test
    void solicitudCategoria_nullNormalizaATrueYFalseSeConserva() {
        SolicitudGuardarCategoriaDto sinCampo = new SolicitudGuardarCategoriaDto(
                "Bebidas", "#2563EB", 1, true, null);
        assertThat(sinCampo.vaACocina()).isTrue();

        SolicitudGuardarCategoriaDto noCocina = new SolicitudGuardarCategoriaDto(
                "Bebidas", "#2563EB", 1, true, Boolean.FALSE);
        assertThat(noCocina.vaACocina()).isFalse();
    }

    @Test
    void solicitudCategoria_constructorCompatibleNaceEnTrue() {
        SolicitudGuardarCategoriaDto compat = new SolicitudGuardarCategoriaDto(
                "Bebidas", "#2563EB", 1, true);
        assertThat(compat.vaACocina()).isTrue();
    }

    @Test
    void solicitudPlato_constructorCompatibleHereda() {
        SolicitudGuardarPlatoDto compat = new SolicitudGuardarPlatoDto(
                "Coca Cola", "USD", new BigDecimal("3.00"), "2026-12-15", false, null, null);
        assertThat(compat.enviarCocina()).isNull();

        SolicitudGuardarPlatoDto override = new SolicitudGuardarPlatoDto(
                "Jugo licuado", "USD", new BigDecimal("6.00"), "2026-12-15", false, null, null,
                false, 0, 0, Boolean.TRUE);
        assertThat(override.enviarCocina()).isTrue();
    }

    @Test
    void platoDto_constructorCompatibleHeredaDeCategoriaQueVaACocina() {
        PlatoDto compat = new PlatoDto(
                7, "Coca Cola", "2026-12-15", "USD", new BigDecimal("3.00"),
                new BigDecimal("3.00"), null, false, Boolean.FALSE, true,
                true, null, 2, "Bebidas", "#2563EB", false, null);
        assertThat(compat.enviarCocina()).isNull();
        assertThat(compat.categoriaVaACocina()).isTrue();

        PlatoDto explicito = new PlatoDto(
                8, "Jugo licuado", "2026-12-15", "USD", new BigDecimal("6.00"),
                new BigDecimal("6.00"), null, false, Boolean.FALSE, true,
                true, null, 2, "Bebidas", "#2563EB", false, null,
                false, 0, 0, Boolean.TRUE, false);
        assertThat(explicito.enviarCocina()).isTrue();
        assertThat(explicito.categoriaVaACocina()).isFalse();
    }

    @Test
    void categoriaDto_constructorCompatibleNaceEnTrue() {
        CategoriaDto compat = new CategoriaDto(2, "Bebidas", "#2563EB", 1, true, 5);
        assertThat(compat.vaACocina()).isTrue();

        CategoriaDto explicita = new CategoriaDto(2, "Bebidas", "#2563EB", 1, true, 5, false);
        assertThat(explicita.vaACocina()).isFalse();
    }

    @Test
    void json_solicitudCategoriaSinCampoNoPierdeElDefault() throws Exception {
        // Cliente viejo: el JSON no trae vaACocina; debe normalizar a true, nunca false.
        String jsonViejo = "{\"nombre\":\"Bebidas\",\"color\":\"#2563EB\",\"orden\":1,\"activo\":true}";
        SolicitudGuardarCategoriaDto dto = mapper.readValue(jsonViejo, SolicitudGuardarCategoriaDto.class);
        assertThat(dto.vaACocina()).isTrue();

        String jsonNo = "{\"nombre\":\"Bebidas\",\"color\":\"#2563EB\",\"orden\":1,\"activo\":true,\"vaACocina\":false}";
        assertThat(mapper.readValue(jsonNo, SolicitudGuardarCategoriaDto.class).vaACocina()).isFalse();
    }
}
