package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Representación de la tasa de cambio secundaria oculta USD <-> VES persistida en
 * {@code configuracion_sistema} bajo {@code tasa_dolar_secundaria}.
 */
public record TasaSecundariaDto(BigDecimal tasa, boolean configurada) {

    public static final BigDecimal MAX_TASA = new BigDecimal("99999999.9999");

    public TasaSecundariaDto {
        if (configurada) {
            if (tasa == null || tasa.signum() <= 0 || tasa.compareTo(MAX_TASA) > 0) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "La tasa secundaria debe ser mayor que cero y no superar " + MAX_TASA.toPlainString() + ".");
            }
            tasa = tasa.setScale(4, RoundingMode.HALF_UP);
        } else {
            tasa = null;
        }
    }

    public static TasaSecundariaDto noConfigurada() {
        return new TasaSecundariaDto(null, false);
    }

    public static TasaSecundariaDto activa(BigDecimal tasa) {
        return new TasaSecundariaDto(tasa, true);
    }
}
