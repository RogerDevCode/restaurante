package com.restaurante.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.ConteoPedidosPlatoDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudCambiarEstadoCategoriaDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.dto.SolicitudReasignarCategoriaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogoContratosYReglasTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void roundtripJsonYNormalizacionNormal() throws Exception {
        SalaDto sala = new SalaDto(1, "Barra Central", 12, "BARRA");
        assertThat(mapper.readValue(mapper.writeValueAsString(sala), SalaDto.class)).isEqualTo(sala);

        SolicitudGuardarSalaDto solSala = new SolicitudGuardarSalaDto("  Terraza Norte ", 8, " barra ");
        assertThat(solSala.nombre()).isEqualTo("Terraza Norte");
        assertThat(solSala.tipo()).isEqualTo("BARRA");
        assertThat(new SolicitudGuardarSalaDto("Salon Con Tilde", 4, "salón").tipo()).isEqualTo("SALON");
        assertThat(new SolicitudGuardarSalaDto("Salon 1", 1, null).tipo()).isEqualTo("SALON");

        CategoriaDto cat = new CategoriaDto(2, "Bebidas", "#2563EB", 1, true, 5);
        assertThat(mapper.readValue(mapper.writeValueAsString(cat), CategoriaDto.class)).isEqualTo(cat);

        SolicitudGuardarCategoriaDto solCat = new SolicitudGuardarCategoriaDto("  Entradas ", " #e45a4e ", 3, true);
        assertThat(solCat.nombre()).isEqualTo("Entradas");
        assertThat(solCat.color()).isEqualTo("#E45A4E");

        PlatoDto plato = new PlatoDto(
                10, "Pabellón Criollo", "2026-12-03", "USD",
                new BigDecimal("12.50"), new BigDecimal("12.50"), new BigDecimal("500.00"),
                true, false, true, true, LocalDateTime.of(2026, 12, 3, 10, 0),
                2, "Principales", "#E45A4E", true, new BigDecimal("15.00")
        );
        assertThat(mapper.readValue(mapper.writeValueAsString(plato), PlatoDto.class)).isEqualTo(plato);

        ResultadoActualizacionPreciosPlatoDto resPrecio = new ResultadoActualizacionPreciosPlatoDto(
                plato, 2, new BigDecimal("400.00"), new BigDecimal("500.00"),
                List.of(7, 8), 1, false
        );
        assertThat(mapper.readValue(mapper.writeValueAsString(resPrecio), ResultadoActualizacionPreciosPlatoDto.class))
                .isEqualTo(resPrecio);

        ConteoPedidosPlatoDto conteo = new ConteoPedidosPlatoDto(10, 4);
        assertThat(mapper.readValue(mapper.writeValueAsString(conteo), ConteoPedidosPlatoDto.class))
                .isEqualTo(conteo);

        SolicitudFavoritoDto fav = new SolicitudFavoritoDto("  Tequeños ", true);
        assertThat(fav.nombrePlato()).isEqualTo("Tequeños");

        SolicitudCambiarEstadoCategoriaDto estado = new SolicitudCambiarEstadoCategoriaDto(false);
        assertThat(mapper.readValue(mapper.writeValueAsString(estado), SolicitudCambiarEstadoCategoriaDto.class))
                .isEqualTo(estado);
    }

    @Test
    void limitesDeLongitudMesasYPrecios() {
        String nombre100 = "S".repeat(100);
        assertThat(new SolicitudGuardarSalaDto(nombre100, 1, "SALON").mesas()).isEqualTo(1);
        assertThat(new SolicitudGuardarSalaDto(nombre100, 500, "BARRA").mesas()).isEqualTo(500);

        String cat60 = "C".repeat(60);
        assertThat(new SolicitudGuardarCategoriaDto(cat60, "#6b7280", 0, true).nombre()).hasSize(60);

        String plato200 = "P".repeat(200);
        SolicitudGuardarPlatoDto minPlato = new SolicitudGuardarPlatoDto(
                plato200, "usd", new BigDecimal("0.01"), "2026-12-03", true, true, "k".repeat(100)
        );
        assertThat(minPlato.precio()).isEqualByComparingTo("0.01");
        assertThat(minPlato.monedaBase()).isEqualTo("USD");

        SolicitudGuardarPlatoDto maxPlato = new SolicitudGuardarPlatoDto(
                "Plato Tope", "ves", new BigDecimal("99999999.99"), "2026-12-03", false, null, "   "
        );
        assertThat(maxPlato.precio()).isEqualByComparingTo("99999999.99");
        assertThat(maxPlato.precioIncluyeIva()).isFalse();
        assertThat(maxPlato.idempotencyKey()).isNull();

        assertThat(new SolicitudAsignarCategoriaPlatoDto("Pizza", 0).idCategoria()).isNull();
        assertThat(new SolicitudAsignarCategoriaPlatoDto("Pizza", -5).idCategoria()).isNull();
        assertThat(new SolicitudAsignarCategoriaPlatoDto("Pizza", 3).idCategoria()).isEqualTo(3);
    }

    @Test
    void entradasInvalidasSalasCategoriasYPlatos() {
        assertValidacion(() -> new SolicitudGuardarSalaDto("   ", 5, "SALON"));
        assertValidacion(() -> new SolicitudGuardarSalaDto("S".repeat(101), 5, "SALON"));
        assertValidacion(() -> new SolicitudGuardarSalaDto("Principal", 0, "SALON"));
        assertValidacion(() -> new SolicitudGuardarSalaDto("Principal", 501, "SALON"));
        assertValidacion(() -> new SolicitudGuardarSalaDto("Principal", 5, "TERRAZA"));

        assertValidacion(() -> new SolicitudGuardarCategoriaDto(" ", "#E45A4E", 1, true));
        assertValidacion(() -> new SolicitudGuardarCategoriaDto("C".repeat(61), "#E45A4E", 1, true));
        assertValidacion(() -> new SolicitudGuardarCategoriaDto("Postres", "#FFF", 1, true));
        assertValidacion(() -> new SolicitudGuardarCategoriaDto("Postres", "E45A4E", 1, true));
        assertValidacion(() -> new SolicitudGuardarCategoriaDto("Postres", "#GGGGGG", 1, true));
        assertValidacion(() -> new SolicitudReasignarCategoriaDto(0));

        assertValidacion(() -> new SolicitudGuardarPlatoDto(" ", "USD", BigDecimal.ONE, "2026-12-03", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("P".repeat(201), "USD", BigDecimal.ONE, "2026-12-03", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("Arepa", "EUR", BigDecimal.ONE, "2026-12-03", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("Arepa", "USD", BigDecimal.ZERO, "2026-12-03", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("Arepa", "USD", new BigDecimal("10.123"), "2026-12-03", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("Arepa", "USD", new BigDecimal("100000000.00"), "2026-12-03", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("Arepa", "USD", BigDecimal.TEN, "2026-02-30", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("Arepa", "USD", BigDecimal.TEN, "03/12/2026", false, false, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto("Arepa", "USD", BigDecimal.TEN, "2026-12-03", false, false, "x".repeat(101)));
    }

    @Test
    void reglasNegocioCriticasIvaGeneralYClavePlato() throws Exception {
        assertValidacion(() -> new SolicitudGuardarPlatoDto(
                "Agua", "USD", new BigDecimal("2.00"), "2026-12-03", false, true, null));
        assertValidacion(() -> new SolicitudGuardarPlatoDto(
                "Pasta", "USD", new BigDecimal("8.00"), "2026-12-03", true, null, null));

        assertThat(ReglasCatalogo.esCategoriaGeneral(" general ")).isTrue();
        assertThat(ReglasCatalogo.esCategoriaGeneral("Bebidas")).isFalse();
        assertThat(ReglasCatalogo.clavePlato("  Cachapa Con Queso  ")).isEqualTo("cachapa con queso");
        assertValidacion(() -> ReglasCatalogo.clavePlato("   "));

        var prefijos = ReglasCatalogo.generarPrefijosSalas(List.of(
                new SalaDto(1, "Salon Principal", 10, "SALON"),
                new SalaDto(2, "Patio Central", 6, "SALON"),
                new SalaDto(3, "Barra", 8, "BARRA")
        ));
        assertThat(prefijos).containsEntry(1, "P").containsEntry(2, "PA").containsEntry(3, "B");
        assertThat(ReglasCatalogo.formatearCodigoMesa("p", 3)).isEqualTo("P-3");
        MesaDto mesa = new MesaDto(1, "Salón Principal", "P", 3, "P-3", "SALON", false, true, 42, "Carlos");
        assertThat(mapper.readValue(mapper.writeValueAsString(mesa), MesaDto.class)).isEqualTo(mesa);
    }

    private static void assertValidacion(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
    }
}
