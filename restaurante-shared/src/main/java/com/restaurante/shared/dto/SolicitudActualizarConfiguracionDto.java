package com.restaurante.shared.dto;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Solicitud de actualización parcial de claves operativas válidas en {@code configuracion_sistema}. */
public record SolicitudActualizarConfiguracionDto(Map<String, String> valores) {

    private static final int MAX_CLAVES_POR_SOLICITUD = 20;

    public SolicitudActualizarConfiguracionDto {
        if (valores == null || valores.isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Debe especificar al menos una clave operativa de configuración.");
        }
        if (valores.size() > MAX_CLAVES_POR_SOLICITUD) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Demasiadas claves en una sola solicitud de configuración.");
        }
        Map<String, String> normalizados = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : valores.entrySet()) {
            String valorNormalizado = CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                    entry.getKey(), entry.getValue());
            normalizados.put(entry.getKey().trim(), valorNormalizado);
        }
        valores = Collections.unmodifiableMap(normalizados);
    }
}
