package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Representación de la tasa de cambio secundaria oculta USD <-> VES y del switch global
 * Tasa 1 <-> Tasa 2 persistidos en {@code configuracion_sistema}.
 */
public record TasaSecundariaDto(
        BigDecimal tasa,
        boolean configurada,
        BigDecimal tasaPrincipal,
        BigDecimal tasaVigente,
        boolean tasaSecundariaActiva,
        String fechaActivacionT2,
        int pedidosRecalculados
) {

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
            if (tasaSecundariaActiva) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "No se puede activar la Tasa 2 sin haber configurado un valor válido primero.");
            }
        }
        if (tasaPrincipal != null) {
            tasaPrincipal = tasaPrincipal.signum() > 0 ? tasaPrincipal.setScale(4, RoundingMode.HALF_UP) : null;
        }
        if (tasaVigente != null) {
            tasaVigente = tasaVigente.signum() > 0 ? tasaVigente.setScale(4, RoundingMode.HALF_UP) : null;
        }
        fechaActivacionT2 = (fechaActivacionT2 == null || fechaActivacionT2.isBlank()) ? null : fechaActivacionT2.trim();
        if (pedidosRecalculados < 0) {
            pedidosRecalculados = 0;
        }
    }

    public TasaSecundariaDto(BigDecimal tasa, boolean configurada) {
        this(tasa, configurada, null, null, false, null, 0);
    }

    public static TasaSecundariaDto noConfigurada() {
        return new TasaSecundariaDto(null, false, null, null, false, null, 0);
    }

    public static TasaSecundariaDto activa(BigDecimal tasa) {
        return new TasaSecundariaDto(tasa, true, null, null, false, null, 0);
    }

    public static TasaSecundariaDto estado(
            BigDecimal tasaSecundaria,
            BigDecimal tasaPrincipal,
            BigDecimal tasaVigente,
            boolean tasaSecundariaActiva,
            String fechaActivacionT2,
            int pedidosRecalculados) {
        boolean conf = tasaSecundaria != null && tasaSecundaria.signum() > 0;
        return new TasaSecundariaDto(
                conf ? tasaSecundaria : null,
                conf,
                tasaPrincipal,
                tasaVigente,
                conf && tasaSecundariaActiva,
                conf && tasaSecundariaActiva ? fechaActivacionT2 : null,
                pedidosRecalculados);
    }
}
