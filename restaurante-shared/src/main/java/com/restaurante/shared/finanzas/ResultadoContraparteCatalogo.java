package com.restaurante.shared.finanzas;

import java.math.BigDecimal;

/** Par USD/VES recalculado para una fila del catálogo maestro tras cambiar la tasa oficial. */
public record ResultadoContraparteCatalogo(
        BigDecimal precioUsd,
        BigDecimal precioVes,
        BigDecimal precioReferencia
) {
}
