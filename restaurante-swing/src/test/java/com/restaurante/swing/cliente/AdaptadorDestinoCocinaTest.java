package com.restaurante.swing.cliente;

import Modelo.Categoria;
import Modelo.Platos;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mapping del destino a cocina (categoría + override del plato) entre DTOs Shared
 * y los modelos legacy que consume la vista Swing en modo remoto.
 */
class AdaptadorDestinoCocinaTest {

    @Test
    void categoriaDtoSeConvierteConSuFlagYLaSolicitudLlevaElOverride() throws Exception {
        Method aModelo = AdaptadorCatalogoHttp.class.getDeclaredMethod("aModeloCategoria", CategoriaDto.class);
        aModelo.setAccessible(true);
        Categoria sinCocina = (Categoria) aModelo.invoke(null,
                new CategoriaDto(4, "Bebidas", "#558EDD", 4, true, 3, Boolean.FALSE));
        assertThat(sinCocina.isVaACocina()).isFalse();

        Categoria heredadaNula = (Categoria) aModelo.invoke(null,
                new CategoriaDto(4, "Bebidas", "#558EDD", 4, true, 3, null));
        assertThat(heredadaNula.isVaACocina()).isTrue();
    }

    @Test
    void platoOverrideViajaEnLaSolicitudYLlegaDeVueltaEnElModelo() throws Exception {
        Platos plato = platoBase();
        plato.setEnviarCocina(Boolean.TRUE);
        plato.setCategoriaVaACocina(false);

        Method aSolicitud = AdaptadorCatalogoHttp.class.getDeclaredMethod(
                "aSolicitudPlato", Platos.class, String.class);
        aSolicitud.setAccessible(true);
        SolicitudGuardarPlatoDto solicitud = (SolicitudGuardarPlatoDto) aSolicitud.invoke(null, plato, null);
        assertThat(solicitud.enviarCocina()).isTrue();

        PlatoDto dto = new PlatoDto(
                7, "Jugo licuado", "2026-12-15", "USD", new BigDecimal("6.00"),
                new BigDecimal("6.00"), null, false, Boolean.FALSE, true,
                true, null, 2, "Bebidas", "#558EDD", false, null,
                false, 0, 0, Boolean.FALSE, Boolean.FALSE);
        Method copiar = AdaptadorCatalogoHttp.class.getDeclaredMethod("copiarAPlato", PlatoDto.class, Platos.class);
        copiar.setAccessible(true);
        Platos destino = platoBase();
        copiar.invoke(null, dto, destino);
        assertThat(destino.getEnviarCocina()).isFalse();
        assertThat(destino.isCategoriaVaACocina()).isFalse();
        assertThat(destino.enviarCocinaEfectivo()).isFalse();
    }

    private static Platos platoBase() {
        Platos plato = new Platos();
        plato.setNombre("Jugo licuado");
        plato.setPrecioDecimal(new BigDecimal("6.00"));
        plato.setFecha("2026-12-15");
        plato.setMonedaBase("USD");
        plato.setPrecioUsd(new BigDecimal("6.00"));
        plato.setPrecioVes(new BigDecimal("240.00"));
        plato.setPrecioClasificado(true);
        plato.setPrecioIncluyeIva(false);
        plato.setAplicaIva(false);
        return plato;
    }
}
