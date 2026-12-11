package com.restaurante.shared.variantes;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.Locale;

public final class ValidadorVariantesPlato {

    private ValidadorVariantesPlato() {
    }

    public static String validarNombre(String nombreCrudo) {
        if (nombreCrudo == null || nombreCrudo.isBlank()) {
            throw validacion("El nombre de la variante es obligatorio.");
        }
        String nombre = nombreCrudo.trim();
        CatalogoConfiguracionOperativa.validarLineaIndicacion(nombre);
        return nombre;
    }

    public static GrupoVarianteDto.Seleccion parsearSeleccion(String crudo) {
        if (crudo == null || crudo.isBlank()) {
            throw validacion("El tipo de selección de la variante es obligatorio.");
        }
        try {
            return GrupoVarianteDto.Seleccion.valueOf(crudo.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw validacion("Tipo de selección de variante inválido: " + crudo);
        }
    }

    static ExcepcionApi validacion(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
